// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.ContentResolver
import android.net.Uri
import android.os.CancellationSignal
import android.os.OperationCanceledException
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.CancellationException
import java.util.concurrent.ExecutionException
import java.util.concurrent.FutureTask
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/** One picker result. Call [read] from a worker and [cancel] from any thread. */
internal class LocalDocument(
    private val timeoutMillis: Long,
    private val open: (CancellationSignal) -> InputStream
) {
    constructor(resolver: ContentResolver, uri: Uri) : this(TIMEOUT_MILLIS, opener(resolver, uri))

    private val opening = CancellationSignal()
    private val stopped = AtomicBoolean()
    private val operation = AtomicReference<FutureTask<*>?>()
    private val active = AtomicReference<CancelableStream?>()
    val cancelled: Boolean get() = stopped.get()

    init {
        require(timeoutMillis > 0)
    }

    fun <T> read(use: (InputStream) -> T): T {
        checkRunning()
        val task = FutureTask {
            checkRunning()
            val input = CancelableStream(open(opening))
            active.set(input)
            try {
                input.use {
                    checkRunning()
                    val result = use(it)
                    checkRunning()
                    result
                }
            } finally {
                active.set(null)
            }
        }
        check(operation.compareAndSet(null, task)) { "Document has already been read" }
        if (stopped.get()) {
            task.cancel(false)
            throw OperationCanceledException()
        }
        try {
            readers.execute(task)
        } catch (_: RejectedExecutionException) {
            task.cancel(false)
            checkRunning()
            throw IOException("Document readers are busy")
        }
        try {
            return task.get(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (_: CancellationException) {
            throw OperationCanceledException()
        } catch (error: ExecutionException) {
            throw error.cause ?: error
        } catch (_: TimeoutException) {
            cancel()
            throw InterruptedIOException("Document read timed out")
        } catch (_: InterruptedException) {
            cancel()
            Thread.currentThread().interrupt()
            throw InterruptedIOException("Document read interrupted")
        } finally {
            if (task.isCancelled) readers.remove(task)
        }
    }

    fun cancel() {
        if (!stopped.compareAndSet(false, true)) return
        // Interrupting a provider's NIO channel could synchronously close it on this thread.
        // Release the waiting caller without delegating a provider call to this thread.
        operation.get()?.cancel(false)
        val stream = active.get()
        try {
            cancellations.execute {
                try {
                    if (stream == null) opening.cancel() else stream.close()
                } catch (_: IOException) {
                    // Closing a failed or disconnected provider is best effort.
                } catch (_: RuntimeException) {
                    // Providers may also report closure failures as runtime exceptions.
                }
            }
        } catch (_: RejectedExecutionException) {
            // The caller has stopped waiting. The reader still owns eventual stream closure.
        }
    }

    private fun checkRunning() {
        if (stopped.get()) throw OperationCanceledException()
    }

    private inner class CancelableStream(private val source: InputStream) : InputStream() {
        private val closed = AtomicBoolean()

        private inline fun <T> guarded(read: () -> T): T {
            checkRunning()
            check(!closed.get()) { "Document stream is closed" }
            val result = read()
            checkRunning()
            return result
        }

        override fun read(): Int = guarded { source.read() }
        override fun read(bytes: ByteArray, offset: Int, length: Int): Int =
            guarded { source.read(bytes, offset, length) }
        override fun skip(count: Long): Long = guarded { source.skip(count) }
        override fun available(): Int = guarded { source.available() }

        override fun close() {
            if (closed.compareAndSet(false, true)) source.close()
        }
    }

    private companion object {
        const val TIMEOUT_MILLIS = 15_000L
        val readers = pool("nbt-document-read")
        val cancellations = pool("nbt-document-cancel")

        fun pool(name: String) = ThreadPoolExecutor(
            2, 2, 30, TimeUnit.SECONDS, ArrayBlockingQueue(2),
            { command -> Thread(command, name).apply { isDaemon = true } }
        ).apply { allowCoreThreadTimeOut(true) }

        fun opener(resolver: ContentResolver, uri: Uri): (CancellationSignal) -> InputStream {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrEmpty())
            return { signal ->
                val descriptor = resolver.openAssetFileDescriptor(uri, "r", signal)
                    ?: throw FileNotFoundException("Document provider returned no file")
                try {
                    descriptor.createInputStream()
                } catch (error: Exception) {
                    try {
                        descriptor.close()
                    } catch (closeError: IOException) {
                        error.addSuppressed(closeError)
                    }
                    throw error
                }
            }
        }
    }
}

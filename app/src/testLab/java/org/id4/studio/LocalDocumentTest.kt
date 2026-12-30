// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.os.OperationCanceledException
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.io.InterruptedIOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE)
class LocalDocumentTest {
    @Test fun readsAndClosesTheStreamOnce() {
        val closed = AtomicInteger()
        val document = LocalDocument(4_000) {
            object : ByteArrayInputStream(byteArrayOf(1, 2, 3)) {
                override fun close() { closed.incrementAndGet() }
            }
        }
        assertArrayEquals(byteArrayOf(1, 2, 3), document.read { it.readBytes() })
        assertEquals(1, closed.get())
        assertThrows(IllegalStateException::class.java) { document.read { it.read() } }
    }

    @Test fun closesAfterTheConsumerFails() {
        val closed = AtomicBoolean()
        val document = LocalDocument(4_000) {
            object : ByteArrayInputStream(byteArrayOf(1)) {
                override fun close() { closed.set(true) }
            }
        }
        val failure = IOException("synthetic decoder error")
        val actual = assertThrows(IOException::class.java) { document.read { throw failure } }
        assertSame(failure, actual)
        assertTrue(closed.get())
    }

    @Test fun preCancellationDoesNotOpenTheProvider() {
        val opened = AtomicBoolean()
        val document = LocalDocument(4_000) {
            opened.set(true)
            ByteArrayInputStream(byteArrayOf(1))
        }
        document.cancel()
        assertTrue(document.cancelled)
        assertThrows(OperationCanceledException::class.java) { document.read { it.read() } }
        assertFalse(opened.get())
    }

    @Test fun stopsWaitingWhileTheProviderAndItsCancellationListenerAreBlocked() {
        val entered = CountDownLatch(1)
        val signalReceived = CountDownLatch(1)
        val allowListener = CountDownLatch(1)
        val allowOpen = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        val document = LocalDocument(4_000) { signal ->
            signal.setOnCancelListener {
                signalReceived.countDown()
                awaitIgnoringInterrupt(allowListener)
            }
            entered.countDown()
            awaitIgnoringInterrupt(allowOpen)
            object : ByteArrayInputStream(byteArrayOf(1)) {
                override fun close() { closed.countDown() }
            }
        }
        try {
            val read = executor.submit<Int> { document.read { it.read() } }
            assertTrue(entered.await(2, TimeUnit.SECONDS))
            executor.submit { document.cancel() }.get(2, TimeUnit.SECONDS)
            assertTrue(signalReceived.await(2, TimeUnit.SECONDS))
            val error = assertThrows(ExecutionException::class.java) { read.get(2, TimeUnit.SECONDS) }
            assertTrue(error.cause is OperationCanceledException)
            assertEquals(1L, allowListener.count)
        } finally {
            allowListener.countDown()
            allowOpen.countDown()
            executor.shutdownNow()
        }
        assertTrue(closed.await(2, TimeUnit.SECONDS))
    }

    @Test fun timesOutAnUnresponsiveReadAndClosesItsStream() {
        val entered = CountDownLatch(1)
        val releaseRead = CountDownLatch(1)
        val closed = CountDownLatch(1)
        val closeCalls = AtomicInteger()
        val document = LocalDocument(750) {
            object : InputStream() {
                override fun read(): Int {
                    entered.countDown()
                    awaitIgnoringInterrupt(releaseRead)
                    return 1
                }

                override fun close() {
                    closeCalls.incrementAndGet()
                    closed.countDown()
                }
            }
        }
        try {
            val error = assertThrows(InterruptedIOException::class.java) { document.read { it.read() } }
            assertEquals("Document read timed out", error.message)
            assertEquals(0L, entered.count)
            assertTrue(document.cancelled)
            assertTrue(closed.await(2, TimeUnit.SECONDS))
            assertEquals(1, closeCalls.get())
        } finally {
            releaseRead.countDown()
        }
    }

    private fun awaitIgnoringInterrupt(latch: CountDownLatch) {
        while (true) {
            try {
                check(latch.await(5, TimeUnit.SECONDS))
                return
            } catch (_: InterruptedException) {
                // Simulates a peer that ignores a thread interruption.
            }
        }
    }
}

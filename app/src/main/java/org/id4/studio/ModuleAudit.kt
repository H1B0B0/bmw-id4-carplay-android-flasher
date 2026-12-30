// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile

/** The sole source is the pinned publisher asset. No extraction, command or vehicle API. */
internal class ModuleAudit(private val context: Context) {
    companion object {
        const val SIZE = 3_171_886L
        val URL = "https://github.com/cars-done/NBT-EVO-ID4-AACP/releases/download/v1.7.2-beta/" +
            Catalog.AACP.filename
    }

    data class Entry(val path: String, val size: Long, val sha: String)
    data class Report(val files: Int, val pluginBytes: Long, val sha: String, val entries: List<Entry>) {
        // Local inventory only. The optional USB Wi-Fi adapter is outside this selection.
        fun plan(carPlay: Boolean): List<Entry> = entries.filter {
            val path = it.path
            when (path) {
                "NbtAad4/nbt-wifi", "NbtAad4/wifi/wifi-firmware.pack" -> false
                "NbtAad4/nbt-carplay" -> carPlay
                else -> path.startsWith("NbtAad4/") || (carPlay && path.startsWith("NbtCarPlay4/"))
            }
        }
    }

    private val dir get() = File(context.noBackupFilesDir, "projection")
    private val archive get() = File(dir, Catalog.AACP.filename)
    private fun clean() {
        check(dir.mkdirs() || dir.isDirectory)
        check(!Files.isSymbolicLink(dir.toPath()))
        dir.listFiles()?.filter { it.name.startsWith("fetch-") && it.name.endsWith(".part") }
            ?.forEach { Files.deleteIfExists(it.toPath()) }
    }

    /** Called under the activity-wide single operation guard. Re-read all hashes after a restart. */
    fun cached(): Report? {
        clean()
        if (!Files.exists(archive.toPath(), LinkOption.NOFOLLOW_LINKS)) return null
        return try { verify(archive) } catch (e: Exception) {
            Files.deleteIfExists(archive.toPath())
            throw e
        }
    }

    fun forget() {
        clean()
        Files.deleteIfExists(archive.toPath())
    }

    fun prepare(source: ((InputStream) -> Unit) -> Unit): Report {
        clean()
        val tmp = File.createTempFile("fetch-", ".part", dir)
        try {
            var received = false
            source { input ->
                check(!received)
                tmp.outputStream().use { out ->
                    val buffer = ByteArray(32768)
                    var size = 0L
                    while (true) {
                        val n = input.read(buffer)
                        if (n == -1) break
                        check(n > 0 && n <= SIZE - size)
                        size += n
                        out.write(buffer,0,n)
                    }
                    check(size == SIZE)
                    out.fd.sync()
                }
                received = true
            }
            check(received && tmp.setReadOnly())
            val report = verify(tmp)
            Files.move(tmp.toPath(), archive.toPath(), StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING)
            return report
        } finally { tmp.delete() }
    }

    private fun verify(file: File): Report {
        check(Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS) && file.length() == SIZE)
        check(file.inputStream().use { Catalog.AACP.matches(it) })
        val pins = context.assets.open("manual.sha256").bufferedReader().use { it.readLines() }
        check(pins.size == 26)
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            check(entries.size == pins.size)
            val plugins = mutableListOf<Entry>()
            entries.forEachIndexed { index, entry ->
                check(!entry.isDirectory && entry.size in 0..32_000_000L)
                val hash = zip.getInputStream(entry).use { Catalog.hash(it) }
                check(pins[index] == hash + "  " + entry.name)
                val path = entry.name.substringAfter('/')
                if (path.substringBefore('/') in setOf("NbtAad4","NbtCarPlay4"))
                    plugins += Entry(path, entry.size, hash)
            }
            check(plugins.size == 18)
            for (folder in listOf("NbtAad4","NbtCarPlay4")) {
                check(plugins.any { it.path == "$folder/$folder.manifest" })
                check(plugins.any { it.path == "$folder/.installed-by-nbt-aad" })
            }
            return Report(entries.size,plugins.sumOf { it.size },Catalog.AACP.digest,plugins)
        }
    }
}

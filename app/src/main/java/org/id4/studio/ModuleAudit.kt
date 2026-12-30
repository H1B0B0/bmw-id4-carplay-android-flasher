// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** The sole source is the pinned publisher asset. No extraction, command or vehicle API. */
internal class ModuleAudit(private val context: Context) {
    companion object { const val SIZE = 3_171_886L }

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

    fun embedded(): Report = context.assets.open(Catalog.AACP.filename).use(::inspect)

    /** Check the unmodified APK asset. No network, external storage or vehicle access. */
    internal fun inspect(input: InputStream): Report {
        val dir = File(context.cacheDir, "audit")
        check(dir.mkdirs() || dir.isDirectory)
        dir.listFiles()?.filter { it.name.startsWith("verify-") && it.name.endsWith(".part") }
            ?.forEach { check(it.delete()) }
        val tmp = File.createTempFile("verify-", ".part", dir)
        try {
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
            }
            return verify(tmp)
        } finally { tmp.delete() }
    }

    private fun verify(file: File): Report {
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

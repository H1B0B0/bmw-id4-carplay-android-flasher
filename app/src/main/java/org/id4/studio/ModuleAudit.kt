package org.id4.studio

import android.content.Context
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** Verify a local Cars Done archive without extracting or executing it. */
internal class ModuleAudit(private val context: Context) {
    data class Report(val files: Int, val pluginBytes: Long, val sha: String)

    fun inspect(input: InputStream): Report {
        val tmp = File.createTempFile("id4-audit-", ".zip", context.cacheDir)
        try {
            tmp.outputStream().use { out ->
                val buffer = ByteArray(32768)
                var size = 0
                while (true) {
                    val n = input.read(buffer)
                    if (n == -1) break
                    check(n > 0 && n <= 3171886 - size)
                    size += n
                    out.write(buffer,0,n)
                }
                check(size == 3171886)
            }
            check(tmp.inputStream().use { Catalog.AACP.matches(it) })
            val pins = context.assets.open("manual.sha256").bufferedReader().use { it.readLines() }
            check(pins.size == 26)
            ZipFile(tmp).use { zip ->
                val entries = zip.entries().asSequence().toList()
                check(entries.size == pins.size)
                entries.forEachIndexed { index, entry ->
                    check(!entry.isDirectory && entry.size in 0..32_000_000L)
                    val hash = zip.getInputStream(entry).use { Catalog.hash(it) }
                    check(pins[index] == hash + "  " + entry.name)
                }
                val plugins = entries.filter { it.name.substringAfter('/').substringBefore('/') in
                    setOf("NbtAad4","NbtCarPlay4") }
                check(plugins.size == 18)
                for (folder in listOf("NbtAad4","NbtCarPlay4")) {
                    check(plugins.any { it.name.endsWith("/$folder/$folder.manifest") })
                    check(plugins.any { it.name.endsWith("/$folder/.installed-by-nbt-aad") })
                }
                return Report(entries.size,plugins.sumOf { it.size },Catalog.AACP.digest)
            }
        } finally { tmp.delete() }
    }
}

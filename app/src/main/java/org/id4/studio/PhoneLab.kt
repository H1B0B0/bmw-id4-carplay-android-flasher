package org.id4.studio

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** Private Android storage only. No network, plugin execution or executable extraction.
 * A verified immutable ZIP is the content store. Two virtual mounts refer to it.
 */
internal class PhoneLab(context: Context) {
    enum class Action { INSTALL, INTERRUPT, REMOVE, RESTORE, RECOVER }
    data class State(val active: Int, val backup: Int, val pending: Boolean)
    private val folder = File(context.noBackupFilesDir, "offline-lab")
    private val archive = File(folder, "manual.zip")
    private val journal = File(folder, "state")
    private val assets = context.assets
    private val digest = Catalog.AACP.digest

    private fun audit(file: File) {
        check(file.length() == 3171886L && file.inputStream().use { Catalog.AACP.matches(it) })
        val expected = assets.open("manual.sha256").bufferedReader().use { it.readLines() }
        check(expected.size == 26)
        ZipFile(file).use { zip ->
            val entries = zip.entries().asSequence().toList()
            check(entries.size == 26)
            val inventory = entries.map {
                check(!it.isDirectory && it.size in 0..32_000_000L)
                zip.getInputStream(it).use { stream -> Catalog.hash(stream) } + "  " + it.name
            }
            check(inventory == expected)
            val plugins = entries.map { it.name.substringAfter('/') }.filter {
                it.startsWith("NbtAad4/") || it.startsWith("NbtCarPlay4/")
            }
            check(plugins.size == 18)
            for (name in listOf("NbtAad4", "NbtCarPlay4")) {
                check("$name/$name.manifest" in plugins && "$name/.installed-by-nbt-aad" in plugins)
            }
        }
    }

    fun prepare(input: InputStream): State {
        check(folder.isDirectory || folder.mkdirs())
        check(folder.usableSpace >= 8L * 1024 * 1024)
        val tmp = File.createTempFile("check-", ".part", folder)
        try {
            tmp.outputStream().use { out ->
                val bytes = ByteArray(32768)
                var size = 0
                while (true) {
                    val n = input.read(bytes)
                    if (n == -1) break
                    check(n > 0 && n <= 3171886 - size)
                    size += n
                    out.write(bytes, 0, n)
                }
                out.fd.sync()
            }
            audit(tmp)
            check(tmp.renameTo(archive))
        } finally { tmp.delete() }
        if (!journal.exists() && !File(folder, "state.bak").exists()) save(State(0,-1,false))
        return open()
    }

    fun exists() = archive.exists()
    fun blocked(): Boolean = exists() && runCatching { read().pending }.getOrDefault(true)

    private fun seal(s: State): String {
        val data = "v1 $digest " + s.active + " " + s.backup + " " + s.pending
        return data + " " + data.byteInputStream().use { Catalog.hash(it) }
    }

    private fun read(): State {
        val raw = AtomicFile(journal).readFully().decodeToString()
        val parts = raw.split(' ')
        check(parts.size == 6)
        val s = State(parts[2].toInt(), parts[3].toInt(), parts[4].toBooleanStrict())
        check(raw == seal(s) && s.active in 0..3 && s.backup in listOf(-1,0,3))
        check(if (s.pending) s.backup != -1 else s.active == 0 || s.active == 3)
        return s
    }

    private fun save(s: State): State {
        val file = AtomicFile(journal)
        val out = file.startWrite()
        try {
            out.write(seal(s).toByteArray())
            out.fd.sync()
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        return read().also { check(it == s) }
    }

    fun open(): State {
        audit(archive)
        return read()
    }

    fun apply(action: Action, consent: Boolean): State {
        check(consent)
        val before = open()
        if (action == Action.RECOVER) {
            if (!before.pending) return before
            return save(State(before.backup, -1, false))
        }
        check(!before.pending)
        val target = when (action) {
            Action.INSTALL, Action.INTERRUPT -> { check(before.active == 0); 3 }
            Action.REMOVE -> { check(before.active == 3); 0 }
            Action.RESTORE -> { check(before.backup != -1); before.backup }
            else -> error("Invalid transition")
        }
        save(State(before.active, before.active, true))
        val halfway = save(State(if (target == 3) 1 else 2, before.active, true))
        if (action == Action.INTERRUPT) return halfway
        return save(State(target, before.active, false))
    }
}

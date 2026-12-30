// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.ClassicSlots
import org.id4.studio.modules.ClassicSlots.Selection
import org.id4.studio.modules.ClassicSlots.Slot
import org.id4.studio.modules.ProjectionModule.Archive
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Rehearses the app-private slot journal. The candidate ZIP is treated as opaque bytes. */
internal object ClassicTrial {
    fun run(cache: File, source: File, pin: Archive): Boolean {
        return try {
            val root = cache.toPath()
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return false
            val trial = Files.createTempDirectory(root, "nbt-trial-")
            try {
                rehearse(trial, source.toPath(), pin)
            } finally {
                removeTrial(trial)
            }
        } catch (_: IOException) {
            false
        } catch (_: IllegalArgumentException) {
            false
        } catch (_: IllegalStateException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun rehearse(trial: Path, candidate: Path, pin: Archive): Boolean {
        val baseline = trial.resolve("baseline.zip")
        val baselinePin = createBaseline(baseline)
        val slots = trial.resolve("slots")
        val start = Instant.parse("2000-01-01T00:00:00Z")
        val expires = start.plusMillis(ClassicSlots.HEALTH_WINDOW_MILLIS)
        val firstStore = ClassicSlots(slots, Clock.fixed(start, ZoneOffset.UTC))
        if (!matches(firstStore.initialize(baseline, baselinePin), Slot.A, baselinePin)) return false
        val pending = firstStore.activate(candidate, pin)
        val firstAttempt = pending.attempt ?: return false
        if (pending.slot != Slot.B || pending.archive.sha256 != pin.sha256 ||
            pending.deadlineMillis != expires.toEpochMilli()) return false
        val almostExpired = ClassicSlots(slots, Clock.fixed(expires.minusMillis(1), ZoneOffset.UTC))
        if (almostExpired.current().attempt != firstAttempt) return false

        val reopened = ClassicSlots(slots, Clock.fixed(expires, ZoneOffset.UTC))
        if (!matches(reopened.current(), Slot.A, baselinePin)) return false
        val retry = reopened.activate(candidate, pin)
        val secondAttempt = retry.attempt ?: return false
        if (secondAttempt == firstAttempt || retry.slot != Slot.B ||
            retry.archive.sha256 != pin.sha256) return false
        if (!matches(reopened.reportHealth(secondAttempt, true), Slot.B, pin)) return false

        val afterRetryWindow = Instant.ofEpochMilli(retry.deadlineMillis).plusMillis(1)
        val confirmed = ClassicSlots(slots, Clock.fixed(afterRetryWindow, ZoneOffset.UTC))
        return matches(confirmed.current(), Slot.B, pin)
    }

    private fun matches(selection: Selection, slot: Slot, pin: Archive): Boolean =
        selection.slot == slot && selection.attempt == null && selection.deadlineMillis == 0L &&
            selection.archive.sha256 == pin.sha256 && selection.archive.size == pin.size

    private fun createBaseline(path: Path): Archive {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("fixture.txt").apply { time = 946_684_800_000L })
            zip.write("NBT Studio A/B test fixture".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        val bytes = output.toByteArray()
        Files.write(path, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") {
            String.format(Locale.ROOT, "%02x", it.toInt() and 0xff)
        }
        return Archive("baseline.zip", bytes.size.toLong(), digest)
    }

    private fun removeTrial(trial: Path) {
        Files.walkFileTree(trial, object : SimpleFileVisitor<Path>() {
            override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
                Files.delete(file)
                return FileVisitResult.CONTINUE
            }

            override fun postVisitDirectory(dir: Path, failure: IOException?): FileVisitResult {
                if (failure != null) throw failure
                Files.delete(dir)
                return FileVisitResult.CONTINUE
            }
        })
    }
}

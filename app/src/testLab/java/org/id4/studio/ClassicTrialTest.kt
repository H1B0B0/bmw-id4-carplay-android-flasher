// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio

import org.id4.studio.modules.NbtClassicModule
import org.id4.studio.modules.ProjectionModule.Archive
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ClassicTrialTest {
    @Rule @JvmField val folder = TemporaryFolder()

    @Test fun simulatesExpirationAndConfirmationWithoutChangingTheCandidateOrOtherCacheFiles() {
        val cache = folder.newFolder("cache")
        val sibling = File(cache, "existing.txt").apply { writeText("keep") }
        val candidate = fixture()
        val bytes = candidate.readBytes()

        assertTrue(ClassicTrial.run(cache, candidate, pin(bytes)))

        assertArrayEquals(bytes, candidate.readBytes())
        assertEquals("keep", sibling.readText())
        assertEquals(listOf(sibling.name), cache.list()?.toList())
    }

    @Test fun refusesAMismatchedCandidateAndCleansUp() {
        val cache = folder.newFolder("cache")
        val candidate = fixture()
        val bytes = candidate.readBytes()
        val expectedBytes = bytes.clone().apply { set(0, 0) }

        assertFalse(ClassicTrial.run(cache, candidate, pin(expectedBytes)))

        assertArrayEquals(bytes, candidate.readBytes())
        assertEquals(emptyList<String>(), cache.list()?.toList())
    }

    @Test fun acceptsThePinnedClassicZipWhenProvided() {
        val path = System.getenv("NBT_CLASSIC_ZIP")
        assumeTrue(!path.isNullOrBlank())
        val candidate = File(requireNotNull(path))
        val cache = folder.newFolder("cache")
        val pin = NbtClassicModule().archive()

        assertTrue(ClassicTrial.run(cache, candidate, pin))

        assertTrue(candidate.inputStream().use(pin::matches))
        assertEquals(emptyList<String>(), cache.list()?.toList())
    }

    private fun pin(bytes: ByteArray): Archive =
        Archive("candidate.zip", bytes.size.toLong(),
            HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)))

    private fun fixture(): File = folder.newFile("candidate.zip").apply {
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("candidate.txt"))
            zip.write("Candidate fixture".toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
    }
}

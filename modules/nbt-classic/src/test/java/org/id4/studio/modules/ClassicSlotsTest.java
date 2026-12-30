// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HexFormat;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.id4.studio.modules.ClassicSlots.Selection;
import org.id4.studio.modules.ClassicSlots.Slot;
import org.id4.studio.modules.ProjectionModule.Archive;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

public final class ClassicSlotsTest {
    @Rule public final TemporaryFolder files = new TemporaryFolder();
    private final TestClock clock = new TestClock();

    @Test
    public void positiveHealthPromotesAfterReopeningAndTheNextTrialUsesTheOtherSlot() throws Exception {
        Fixture fixture = new Fixture();
        Selection first = fixture.slots.initialize(fixture.original, fixture.originalPin);
        assertEquals(Slot.A, first.slot);
        assertNull(first.attempt);
        assertArrayEquals(Files.readAllBytes(fixture.original), Files.readAllBytes(first.packageFile));
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        assertEquals(Slot.B, pending.slot);
        assertNotNull(pending.attempt);
        assertEquals(clock.millis() + 120_000L, pending.deadlineMillis);
        assertArrayEquals(Files.readAllBytes(fixture.candidate), Files.readAllBytes(pending.packageFile));

        ClassicSlots reopened = fixture.reopen();
        assertEquals(pending.attempt, reopened.current().attempt);
        clock.advance(119_999L);
        assertEquals(Slot.B, reopened.reportHealth(pending.attempt, true).slot);
        assertNull(fixture.reopen().current().attempt);
        assertEquals(Slot.B, fixture.reopen().current().slot);

        Selection next = reopened.activate(fixture.original, fixture.originalPin);
        assertEquals(Slot.A, next.slot);
        assertNotEquals(pending.attempt, next.attempt);
    }

    @Test
    public void rejectsDoubleActivationAndStaleReports() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        ClassicSlots reopened = fixture.reopen();
        assertThrows(IllegalStateException.class,
                () -> reopened.activate(fixture.candidate, fixture.candidatePin));
        assertEquals(pending.attempt, reopened.current().attempt);
        assertEquals(Slot.A, reopened.reportHealth(pending.attempt, false).slot);
        assertNull(fixture.reopen().current().attempt);

        Selection retry = reopened.activate(fixture.candidate, fixture.candidatePin);
        assertNotEquals(retry.attempt, pending.attempt);
        assertThrows(IllegalStateException.class, () -> reopened.reportHealth(pending.attempt, true));
        assertEquals(retry.attempt, reopened.current().attempt);
    }

    @Test
    public void concurrentInstancesAllowExactlyOneActivation() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        ExecutorService workers = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Future<Selection> first = workers.submit(() -> tryActivation(fixture, start));
            Future<Selection> second = workers.submit(() -> tryActivation(fixture, start));
            start.countDown();
            Selection left = first.get(5, TimeUnit.SECONDS);
            Selection right = second.get(5, TimeUnit.SECONDS);
            assertNotEquals(left == null, right == null);
            Selection accepted = left != null ? left : right;
            assertEquals(accepted.attempt, fixture.reopen().current().attempt);
        } finally {
            workers.shutdownNow();
        }
    }

    @Test
    public void expiryRollsBackAtTheExactDeadlineAcrossReopen() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        clock.advance(119_999L);
        assertEquals(pending.attempt, fixture.reopen().current().attempt);
        clock.advance(1);
        assertEquals(Slot.A, fixture.reopen().current().slot);
        assertNull(fixture.reopen().current().attempt);
        assertThrows(IllegalStateException.class,
                () -> fixture.reopen().reportHealth(pending.attempt, true));
        assertEquals(fixture.originalPin.sha256, fixture.reopen().current().archive.sha256);
    }

    @Test
    public void aLatePositiveReportRollsBackEvenWithoutAnEarlierPoll() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        clock.advance(120_000L);

        assertThrows(IllegalStateException.class,
                () -> fixture.reopen().reportHealth(pending.attempt, true));
        assertEquals(Slot.A, fixture.reopen().current().slot);
        assertNull(fixture.reopen().current().attempt);
    }

    @Test
    public void mismatchedPackageCannotStartATrial() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        Archive unexpected = new Archive(fixture.candidatePin.filename, fixture.candidatePin.size,
                "0".repeat(64));
        assertThrows(IOException.class, () -> fixture.slots.activate(fixture.candidate, unexpected));
        assertEquals(Slot.A, fixture.reopen().current().slot);
        assertNull(fixture.reopen().current().attempt);
        assertEquals(Slot.B, fixture.slots.activate(fixture.candidate, fixture.candidatePin).slot);
    }

    @Test
    public void damagedCandidateRollsBackAndDamagedStableVersionFailsClosed() throws Exception {
        Fixture fixture = new Fixture();
        Selection stable = fixture.initialize();
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        byte[] altered = Files.readAllBytes(pending.packageFile);
        altered[0] ^= 1;
        Files.write(pending.packageFile, altered);
        assertEquals(Slot.A, fixture.reopen().current().slot);
        assertNull(fixture.reopen().current().attempt);
        assertThrows(IllegalStateException.class,
                () -> fixture.reopen().reportHealth(pending.attempt, true));

        Files.write(stable.packageFile, new byte[] {1});
        assertThrows(IOException.class, () -> fixture.reopen().current());
        assertThrows(IOException.class, () -> fixture.slots.activate(fixture.candidate, fixture.candidatePin));
    }

    @Test
    public void corruptedJournalIsRejectedWithoutReplacingSlotsOrJournal() throws Exception {
        Fixture fixture = new Fixture();
        Selection stable = fixture.initialize();
        Selection pending = fixture.slots.activate(fixture.candidate, fixture.candidatePin);
        Path journal = fixture.directory.resolve("selection.bin");
        byte[] corrupted = Files.readAllBytes(journal);
        corrupted[corrupted.length - 1] ^= 1;
        Files.write(journal, corrupted);

        ClassicSlots reopened = fixture.reopen();
        assertThrows(IOException.class, reopened::current);
        assertThrows(IOException.class, () -> reopened.reportHealth(pending.attempt, true));
        assertThrows(IOException.class, () -> reopened.activate(fixture.candidate, fixture.candidatePin));
        assertThrows(IOException.class, () -> reopened.initialize(fixture.original, fixture.originalPin));
        assertArrayEquals(corrupted, Files.readAllBytes(journal));
        assertArrayEquals(Files.readAllBytes(fixture.original), Files.readAllBytes(stable.packageFile));
        assertArrayEquals(Files.readAllBytes(fixture.candidate), Files.readAllBytes(pending.packageFile));
    }

    @Test
    public void abandonedStageFilesAreIgnoredAndDoNotPreventTheNextActivation() throws Exception {
        Fixture fixture = new Fixture();
        fixture.initialize();
        Files.write(fixture.directory.resolve("selection.tmp"), new byte[] {1});
        Files.write(fixture.directory.resolve("package.tmp"), new byte[] {2});
        assertEquals(Slot.A, fixture.reopen().current().slot);
        Selection pending = fixture.reopen().activate(fixture.candidate, fixture.candidatePin);
        assertEquals(Slot.B, pending.slot);
        assertEquals(pending.attempt, fixture.reopen().current().attempt);
    }

    private static Selection tryActivation(Fixture fixture, CountDownLatch start)
            throws InterruptedException {
        start.await();
        try {
            return fixture.reopen().activate(fixture.candidate, fixture.candidatePin);
        } catch (IOException | IllegalStateException refused) {
            return null;
        }
    }

    private final class Fixture {
        private final Path directory = files.newFolder("slots").toPath();
        private final Path original = files.newFile("original.zip").toPath();
        private final Path candidate = files.newFile("candidate.zip").toPath();
        private final Archive originalPin = fill(original, "synthetic version 1");
        private final Archive candidatePin = fill(candidate, "synthetic version 2");
        private final ClassicSlots slots = reopen();

        private Fixture() throws Exception {}

        private ClassicSlots reopen() {
            return new ClassicSlots(directory, clock);
        }

        private Selection initialize() throws IOException {
            return slots.initialize(original, originalPin);
        }
    }

    private static Archive fill(Path path, String content) throws Exception {
        byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        Files.write(path, bytes);
        String digest = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        return new Archive(path.getFileName().toString(), bytes.length, digest);
    }

    private static final class TestClock extends Clock {
        private Instant now = Instant.parse("2026-01-01T00:00:00Z");

        private void advance(long milliseconds) {
            now = now.plusMillis(milliseconds);
        }

        @Override public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override public Instant instant() {
            return now;
        }
    }
}

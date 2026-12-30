// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.id4.studio.modules.Id4Readiness.Presence.MISSING;
import static org.id4.studio.modules.Id4Readiness.Presence.VERIFIED;
import static org.id4.studio.modules.Id4Readiness.Presence.UNKNOWN;
import static org.id4.studio.modules.Id4Readiness.Status.BENCH_PREREQUISITES_MET;
import static org.id4.studio.modules.Id4Readiness.Status.INDETERMINATE;
import static org.id4.studio.modules.Id4Readiness.Status.REFUSED;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.id4.studio.modules.Id4Readiness.Observation;
import org.id4.studio.modules.Id4Readiness.PlannedFile;
import org.id4.studio.modules.Id4Readiness.Presence;
import org.id4.studio.modules.Id4Readiness.Reason;
import org.id4.studio.modules.Id4Readiness.Result;
import org.id4.studio.modules.Id4Readiness.Slot;
import org.id4.studio.modules.Id4Readiness.Status;
import org.junit.Test;

public final class Id4ReadinessTest {
    private static final long FREE = 2L * 1024 * 1024;
    private static final List<PlannedFile> PLAN = List.of(
            new PlannedFile(1024, Slot.PRISTINE),
            new PlannedFile(2048, Slot.OWN));

    @Test
    public void verifiesKnownPrerequisitesForBenchAndRequiresAppleChipOnlyForCarPlay() {
        assertOutcome(Id4Readiness.evaluate(observed(VERIFIED, FREE), PLAN, true), BENCH_PREREQUISITES_MET);
        assertOutcome(Id4Readiness.evaluate(observed(MISSING, FREE), PLAN, false), BENCH_PREREQUISITES_MET);
        assertOutcome(Id4Readiness.evaluate(observed(MISSING, FREE), PLAN, true),
                REFUSED, Reason.APPLE_CHIP_MISSING);
        assertOutcome(Id4Readiness.evaluate(observed(UNKNOWN, FREE), PLAN, true),
                INDETERMINATE, Reason.APPLE_CHIP_UNKNOWN);
    }

    @Test
    public void reportsMissingHardwareAndBackupSeparately() {
        Observation absent = new Observation(MISSING, MISSING, MISSING, MISSING, MISSING, MISSING, FREE);
        assertOutcome(Id4Readiness.evaluate(absent, PLAN, true), REFUSED,
                Reason.NOT_EVO, Reason.NOT_ID4, Reason.DECODER_MISSING,
                Reason.APPLE_CHIP_MISSING, Reason.BLUETOOTH_MISSING, Reason.BACKUP_NOT_VERIFIED);
        assertOutcome(Id4Readiness.evaluate(absent, PLAN, false), REFUSED,
                Reason.NOT_EVO, Reason.NOT_ID4, Reason.DECODER_MISSING,
                Reason.BLUETOOTH_MISSING, Reason.BACKUP_NOT_VERIFIED);
    }

    @Test
    public void distinguishesUnknownObservationsFromAbsentPrerequisites() {
        Observation unknown = new Observation(UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, UNKNOWN, null);
        assertOutcome(Id4Readiness.evaluate(unknown, List.of(new PlannedFile(1, Slot.UNKNOWN)), true),
                INDETERMINATE, Reason.EVO_UNKNOWN, Reason.ID4_UNKNOWN, Reason.DECODER_UNKNOWN,
                Reason.APPLE_CHIP_UNKNOWN, Reason.BLUETOOTH_UNKNOWN, Reason.BACKUP_UNKNOWN,
                Reason.SLOT_UNKNOWN, Reason.FREE_SPACE_UNKNOWN);
    }

    @Test
    public void refusesForeignDestinationEvenWhenOtherEvidenceIsUnknown() {
        List<PlannedFile> plan = List.of(
                new PlannedFile(2048, Slot.FOREIGN),
                new PlannedFile(512, Slot.UNKNOWN));
        assertOutcome(Id4Readiness.evaluate(observed(VERIFIED, null), plan, false), REFUSED,
                Reason.FOREIGN_SLOT, Reason.SLOT_UNKNOWN, Reason.FREE_SPACE_UNKNOWN);
    }

    @Test
    public void reservesTheUpstreamSpareSpaceAndRoundsInWholeKibibytes() {
        long threshold = (3 + 1 + 1024) * 1024L;
        Result enough = Id4Readiness.evaluate(observed(VERIFIED, threshold), PLAN, false);
        assertOutcome(enough, BENCH_PREREQUISITES_MET);
        assertEquals(Long.valueOf(threshold), enough.requiredBytes);
        List<PlannedFile> fractionalKib = List.of(new PlannedFile(3073, Slot.OWN));
        assertEquals(Long.valueOf(threshold),
                Id4Readiness.evaluate(observed(VERIFIED, threshold), fractionalKib, false).requiredBytes);
        assertOutcome(Id4Readiness.evaluate(observed(VERIFIED, threshold - 1), PLAN, false),
                REFUSED, Reason.INSUFFICIENT_SPACE);
        assertOutcome(Id4Readiness.evaluate(observed(VERIFIED, -1L), PLAN, false),
                REFUSED, Reason.INVALID_FREE_SPACE);
    }

    @Test
    public void refusesInvalidPlansAndBothKindsOfSizeOverflow() {
        for (List<PlannedFile> plan : List.of(
                List.<PlannedFile>of(),
                List.of(new PlannedFile(0, Slot.PRISTINE)),
                Arrays.asList((PlannedFile) null),
                List.of(new PlannedFile(-1, Slot.PRISTINE)))) {
            Result result = Id4Readiness.evaluate(observed(VERIFIED, FREE), plan, true);
            assertOutcome(result, REFUSED, Reason.INVALID_PLAN);
            assertNull(result.requiredBytes);
        }
        for (List<PlannedFile> plan : List.of(
                List.of(new PlannedFile(Long.MAX_VALUE, Slot.OWN)),
                List.of(new PlannedFile(Long.MAX_VALUE, Slot.OWN), new PlannedFile(1, Slot.PRISTINE)))) {
            Result result = Id4Readiness.evaluate(observed(VERIFIED, Long.MAX_VALUE), plan, false);
            assertOutcome(result, REFUSED, Reason.PLAN_TOO_LARGE);
            assertNull(result.requiredBytes);
        }
    }

    private static Observation observed(Presence appleChip, Long freeBytes) {
        return new Observation(VERIFIED, VERIFIED, VERIFIED, appleChip, VERIFIED, VERIFIED, freeBytes);
    }

    private static void assertOutcome(Result actual, Status expected, Reason... reasons) {
        assertEquals(expected, actual.status);
        assertEquals(Set.of(reasons), actual.reasons);
    }
}

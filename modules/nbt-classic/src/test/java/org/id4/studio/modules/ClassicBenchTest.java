// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.id4.studio.modules.ClassicBench.Result;
import org.id4.studio.modules.ClassicBench.Scenario;
import org.junit.Test;

public final class ClassicBenchTest {
    @Test
    public void normalRunRestoresTheReplacedAndroidAutoMarker() {
        Result result = ClassicBench.run(false, Scenario.NORMAL);

        assertTrue(result.backupVerified);
        assertTrue(result.stagedVerified);
        assertFalse(result.interrupted);
        assertTrue(result.restored);
        assertTrue(result.unchanged);
        assertFalse(result.refused);
        assertEquals(1, result.items);
        assertEquals(1, result.mutations);
        assertTrue(result.idempotent);
    }

    @Test
    public void normalRunAlsoRemovesTheNewCarPlayMarkerOnRestore() {
        Result result = ClassicBench.run(true, Scenario.NORMAL);

        assertTrue(result.stagedVerified);
        assertTrue(result.restored);
        assertTrue(result.unchanged);
        assertFalse(result.refused);
        assertEquals(2, result.items);
        assertEquals(2, result.mutations);
        assertTrue(result.idempotent);
    }

    @Test
    public void interruptedRunRestoresFromTheJournalAfterTheFirstWrite() {
        Result result = ClassicBench.run(true, Scenario.INTERRUPTED);

        assertTrue(result.backupVerified);
        assertTrue(result.stagedVerified);
        assertTrue(result.interrupted);
        assertTrue(result.restored);
        assertTrue(result.unchanged);
        assertFalse(result.refused);
        assertEquals(2, result.items);
        assertEquals(1, result.mutations);
        assertTrue(result.idempotent);
        assertTrue(result.alteredJournalRefused);
    }

    @Test
    public void interruptedRunAlsoResumesWithOnlyOnePlannedMarker() {
        Result result = ClassicBench.run(false, Scenario.INTERRUPTED);

        assertTrue(result.interrupted);
        assertTrue(result.restored);
        assertTrue(result.unchanged);
        assertFalse(result.refused);
        assertEquals(1, result.items);
        assertEquals(1, result.mutations);
        assertTrue(result.idempotent);
        assertTrue(result.alteredJournalRefused);
    }

    @Test
    public void damagedBackupIsRefusedBeforePreparationOrTargetMutation() {
        Result result = ClassicBench.run(true, Scenario.DAMAGED_BACKUP);

        assertFalse(result.backupVerified);
        assertFalse(result.stagedVerified);
        assertFalse(result.interrupted);
        assertFalse(result.restored);
        assertTrue(result.unchanged);
        assertTrue(result.refused);
        assertEquals(0, result.items);
        assertEquals(0, result.mutations);
        assertFalse(result.idempotent);
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** In-memory transaction exercise on synthetic markers for Classic NBT. */
public final class ClassicBench {
    private static final String ANDROID_AUTO = "synthetic-aa";
    private static final String CARPLAY = "synthetic-cp";
    private static final String FOREIGN = "synthetic-foreign";

    public enum Scenario { NORMAL, INTERRUPTED, DAMAGED_BACKUP }

    public static final class Result {
        public final boolean backupVerified;
        public final boolean stagedVerified;
        public final boolean interrupted;
        public final boolean restored;
        public final boolean unchanged;
        public final boolean refused;
        public final int items;
        public final int mutations;
        public final boolean idempotent;
        public final boolean alteredJournalRefused;

        private Result(boolean backupVerified, boolean stagedVerified, boolean interrupted,
                boolean restored, boolean unchanged, boolean refused, int items, int mutations,
                boolean idempotent, boolean alteredJournalRefused) {
            this.backupVerified = backupVerified;
            this.stagedVerified = stagedVerified;
            this.interrupted = interrupted;
            this.restored = restored;
            this.unchanged = unchanged;
            this.refused = refused;
            this.items = items;
            this.mutations = mutations;
            this.idempotent = idempotent;
            this.alteredJournalRefused = alteredJournalRefused;
        }
    }

    private ClassicBench() {}

    public static Result run(boolean carPlay, Scenario scenario) {
        Objects.requireNonNull(scenario);
        Map<String, String> target = new LinkedHashMap<>(
                Map.of(ANDROID_AUTO, "original-aa", FOREIGN, "unrelated"));
        Observer observer = new Observer(target);
        Journal initialJournal = new Journal(target, List.of());
        Journal preparationJournal = scenario == Scenario.DAMAGED_BACKUP
                ? initialJournal.withDamagedBackup() : initialJournal;

        boolean backupVerified = preparationJournal.isIntact()
                && observer.matches(preparationJournal.backup);
        if (!backupVerified) {
            return new Result(false, false, false, false, observer.matches(target), true, 0,
                    0, false, false);
        }

        Map<String, String> plan = new LinkedHashMap<>();
        plan.put(ANDROID_AUTO, "prepared-aa");
        if (carPlay) {
            plan.put(CARPLAY, "prepared-cp");
        }
        Map<String, String> staged = new LinkedHashMap<>(preparationJournal.backup);
        staged.putAll(plan);
        boolean stagedVerified = staged.entrySet().containsAll(plan.entrySet())
                && preparationJournal.backup.get(FOREIGN).equals(staged.get(FOREIGN))
                && staged.size() == preparationJournal.backup.size() + (carPlay ? 1 : 0)
                && observer.matches(target);
        if (!stagedVerified) {
            return new Result(true, false, false, false, observer.matches(target), true, 0,
                    0, false, false);
        }

        List<String> writes = new ArrayList<>();
        boolean interrupted = scenario == Scenario.INTERRUPTED;
        int mutations = 0;
        for (String marker : plan.keySet()) {
            writes.add(marker);
            target.put(marker, staged.get(marker));
            mutations++;
            if (interrupted) {
                break;
            }
        }

        boolean appliedVerified = target.equals(staged);
        Journal exportedJournal = new Journal(preparationJournal.backup, writes);
        Observer beforeRecovery = new Observer(target);
        boolean alteredJournalRefused = new Recovery(exportedJournal.withDamagedBackup())
                .restore(target) == Recovery.INVALID_JOURNAL && beforeRecovery.matches(target)
                && new Recovery(exportedJournal.withMissingWrite())
                        .restore(target) == Recovery.INVALID_JOURNAL && beforeRecovery.matches(target);
        int restoredMutations = new Recovery(exportedJournal.copy()).restore(target);
        boolean restored = restoredMutations == mutations && observer.matches(target);
        boolean idempotent = restored && new Recovery(exportedJournal.copy()).restore(target) == 0;
        boolean unchanged = observer.matches(target);
        return new Result(true, true, interrupted, restored, unchanged,
                !restored || !idempotent || !unchanged || !alteredJournalRefused
                        || (!interrupted && !appliedVerified),
                plan.size(), mutations, idempotent, alteredJournalRefused);
    }

    private static final class Journal {
        private final Map<String, String> backup;
        private final List<String> writes;
        private final byte[] checksum;

        private Journal(Map<String, String> backup, List<String> writes) {
            this(backup, writes, checksum(backup, writes));
        }

        private Journal(Map<String, String> backup, List<String> writes, byte[] checksum) {
            this.backup = new LinkedHashMap<>(backup);
            this.writes = new ArrayList<>(writes);
            this.checksum = checksum.clone();
        }

        private Journal copy() {
            return new Journal(backup, writes, checksum);
        }

        private Journal withDamagedBackup() {
            Journal altered = copy();
            altered.backup.put(ANDROID_AUTO, "damaged-copy");
            return altered;
        }

        private Journal withMissingWrite() {
            return new Journal(backup, writes.subList(1, writes.size()), checksum);
        }

        private boolean isIntact() {
            return MessageDigest.isEqual(checksum, checksum(backup, writes));
        }

        private static byte[] checksum(Map<String, String> backup, List<String> writes) {
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                addField(digest, Integer.toString(backup.size()));
                for (Map.Entry<String, String> entry : backup.entrySet()) {
                    addField(digest, entry.getKey());
                    addField(digest, entry.getValue());
                }
                for (String marker : writes) {
                    addField(digest, marker);
                }
                return digest.digest();
            } catch (NoSuchAlgorithmException error) {
                throw new IllegalStateException("SHA-256 unavailable", error);
            }
        }

        private static void addField(MessageDigest digest, String value) {
            byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
            digest.update(Integer.toString(bytes.length).getBytes(StandardCharsets.US_ASCII));
            digest.update((byte) ':');
            digest.update(bytes);
        }
    }

    private static final class Recovery {
        private static final int INVALID_JOURNAL = -1;
        private final Journal journal;

        private Recovery(Journal journal) {
            this.journal = journal;
        }

        private int restore(Map<String, String> target) {
            if (!journal.isIntact()) {
                return INVALID_JOURNAL;
            }
            int mutations = 0;
            for (String marker : journal.writes) {
                String previous = journal.backup.get(marker);
                if (Objects.equals(previous, target.get(marker))) {
                    continue;
                }
                if (previous == null) {
                    target.remove(marker);
                } else {
                    target.put(marker, previous);
                }
                mutations++;
            }
            return mutations;
        }
    }

    private static final class Observer {
        private final Map<String, String> expected;

        private Observer(Map<String, String> target) {
            expected = new LinkedHashMap<>(target);
        }

        private boolean matches(Map<String, String> target) {
            return expected.equals(target);
        }
    }
}

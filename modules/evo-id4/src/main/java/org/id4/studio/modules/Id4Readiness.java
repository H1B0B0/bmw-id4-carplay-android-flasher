// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Evaluates already-collected observations for the offline Evo ID4 bench. */
public final class Id4Readiness {
    private static final long KIB = 1024L;
    private static final long SPARE_KIB = 1024L;

    public enum Presence { VERIFIED, MISSING, UNKNOWN }
    public enum Slot { PRISTINE, OWN, UNKNOWN, FOREIGN }
    public enum Status { BENCH_PREREQUISITES_MET, INDETERMINATE, REFUSED }

    public enum Reason {
        NOT_EVO(Status.REFUSED),
        EVO_UNKNOWN(Status.INDETERMINATE),
        NOT_ID4(Status.REFUSED),
        ID4_UNKNOWN(Status.INDETERMINATE),
        DECODER_MISSING(Status.REFUSED),
        DECODER_UNKNOWN(Status.INDETERMINATE),
        APPLE_CHIP_MISSING(Status.REFUSED),
        APPLE_CHIP_UNKNOWN(Status.INDETERMINATE),
        BLUETOOTH_MISSING(Status.REFUSED),
        BLUETOOTH_UNKNOWN(Status.INDETERMINATE),
        FOREIGN_SLOT(Status.REFUSED),
        SLOT_UNKNOWN(Status.INDETERMINATE),
        BACKUP_NOT_VERIFIED(Status.REFUSED),
        BACKUP_UNKNOWN(Status.INDETERMINATE),
        INVALID_PLAN(Status.REFUSED),
        PLAN_TOO_LARGE(Status.REFUSED),
        FREE_SPACE_UNKNOWN(Status.INDETERMINATE),
        INVALID_FREE_SPACE(Status.REFUSED),
        INSUFFICIENT_SPACE(Status.REFUSED);

        private final Status status;

        Reason(Status status) {
            this.status = status;
        }
    }

    public static final class Observation {
        public final Presence evo;
        public final Presence id4;
        public final Presence videoDecoder;
        public final Presence appleChip;
        public final Presence bluetooth;
        public final Presence independentBackup;
        public final Long freeBytes;

        public Observation(Presence evo, Presence id4, Presence videoDecoder, Presence appleChip,
                Presence bluetooth, Presence independentBackup, Long freeBytes) {
            this.evo = Objects.requireNonNull(evo);
            this.id4 = Objects.requireNonNull(id4);
            this.videoDecoder = Objects.requireNonNull(videoDecoder);
            this.appleChip = Objects.requireNonNull(appleChip);
            this.bluetooth = Objects.requireNonNull(bluetooth);
            this.independentBackup = Objects.requireNonNull(independentBackup);
            this.freeBytes = freeBytes;
        }
    }

    /** One planned destination's size and already-classified state. */
    public static final class PlannedFile {
        public final long bytes;
        public final Slot slot;

        public PlannedFile(long bytes, Slot slot) {
            this.bytes = bytes;
            this.slot = Objects.requireNonNull(slot);
        }
    }

    public static final class Result {
        public final Status status;
        public final Set<Reason> reasons;
        public final Long requiredBytes;

        private Result(EnumSet<Reason> reasons, Long requiredBytes) {
            this.reasons = Collections.unmodifiableSet(EnumSet.copyOf(reasons));
            this.requiredBytes = requiredBytes;
            if (reasons.stream().anyMatch(reason -> reason.status == Status.REFUSED)) {
                status = Status.REFUSED;
            } else {
                status = reasons.isEmpty() ? Status.BENCH_PREREQUISITES_MET : Status.INDETERMINATE;
            }
        }
    }

    private Id4Readiness() {}

    /** Android Auto is always in the plan. CarPlay adds its Apple chip prerequisite. */
    public static Result evaluate(Observation observation, List<PlannedFile> plan, boolean includeCarPlay) {
        Objects.requireNonNull(observation);
        Objects.requireNonNull(plan);
        EnumSet<Reason> reasons = EnumSet.noneOf(Reason.class);
        checkPresence(reasons, observation.evo, Reason.NOT_EVO, Reason.EVO_UNKNOWN);
        checkPresence(reasons, observation.id4, Reason.NOT_ID4, Reason.ID4_UNKNOWN);
        checkPresence(reasons, observation.videoDecoder, Reason.DECODER_MISSING, Reason.DECODER_UNKNOWN);
        checkPresence(reasons, observation.bluetooth, Reason.BLUETOOTH_MISSING, Reason.BLUETOOTH_UNKNOWN);
        checkPresence(reasons, observation.independentBackup, Reason.BACKUP_NOT_VERIFIED, Reason.BACKUP_UNKNOWN);
        if (includeCarPlay) {
            checkPresence(reasons, observation.appleChip, Reason.APPLE_CHIP_MISSING, Reason.APPLE_CHIP_UNKNOWN);
        }

        Long required = inspectPlan(plan, reasons);
        if (observation.freeBytes == null) {
            reasons.add(Reason.FREE_SPACE_UNKNOWN);
        } else if (observation.freeBytes < 0) {
            reasons.add(Reason.INVALID_FREE_SPACE);
        } else if (required != null && observation.freeBytes < required) {
            reasons.add(Reason.INSUFFICIENT_SPACE);
        }
        return new Result(reasons, required);
    }

    private static void checkPresence(EnumSet<Reason> reasons, Presence value, Reason missing, Reason unknown) {
        if (value == Presence.MISSING) {
            reasons.add(missing);
        } else if (value == Presence.UNKNOWN) {
            reasons.add(unknown);
        }
    }

    private static Long inspectPlan(List<PlannedFile> plan, EnumSet<Reason> reasons) {
        long bytes = 0;
        for (PlannedFile file : plan) {
            if (file == null || file.bytes < 0) {
                reasons.add(Reason.INVALID_PLAN);
                continue;
            }
            if (file.slot == Slot.FOREIGN) {
                reasons.add(Reason.FOREIGN_SLOT);
            } else if (file.slot == Slot.UNKNOWN) {
                reasons.add(Reason.SLOT_UNKNOWN);
            }
            if (!reasons.contains(Reason.PLAN_TOO_LARGE)) {
                try {
                    bytes = Math.addExact(bytes, file.bytes);
                } catch (ArithmeticException overflow) {
                    reasons.add(Reason.PLAN_TOO_LARGE);
                }
            }
        }
        if (bytes == 0 && !reasons.contains(Reason.PLAN_TOO_LARGE)) {
            reasons.add(Reason.INVALID_PLAN);
        }
        if (reasons.contains(Reason.INVALID_PLAN) || reasons.contains(Reason.PLAN_TOO_LARGE)) {
            return null;
        }
        try {
            // Cars Done 1.7.2-beta counts one whole KiB beyond the payload and keeps 1 MiB free.
            return Math.multiplyExact(bytes / KIB + 1 + SPARE_KIB, KIB);
        } catch (ArithmeticException overflow) {
            reasons.add(Reason.PLAN_TOO_LARGE);
            return null;
        }
    }
}

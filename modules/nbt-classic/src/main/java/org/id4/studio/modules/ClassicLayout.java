// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio.modules;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.id4.studio.modules.ComponentTrial.Entry;

/** Builds the application layout for a private volume from the pinned Classic NBT ZIP. */
public final class ClassicLayout {
    private static final ProjectionModule.Archive PIN = new NbtClassicModule().archive();
    private static final String PAYLOAD = PIN.filename.substring(0, PIN.filename.length() - 4)
            + "/payload/";
    private static final String HMI_RW = "/var/opt/hmi/data/rw/";
    private static final int ELF32_HEADER = 52;
    private static final int EM_386 = 3;

    private static final Set<String> APPLICATION = Set.of(
            "plugin/libNbtAndroidAuto.so", "plugin/NbtAndroidAuto.manifest",
            "rt/carplay.oem-icon.png",
            "slot/accessory_window", "slot/decode_runner", "slot/libNbtAndroidAutoMain.so",
            "slot/nbt_carplay", "slot/nbt_cluster", "slot/nbt_decoder", "slot/nbt_hwvideo",
            "slot/nbt_knob", "slot/nbt_notice.font", "slot/NbtAndroidAuto.xml",
            "slot/NbtAndroidAuto_ALL_Images.zip", "slot/NbtAndroidAuto_ALL_Texts.zip");

    private ClassicLayout() {}

    public enum Exclusion {
        IDENTITY, ACCESS_TOOL, SYSTEM_INTEGRATION, SCRIPT, FIRMWARE, NETWORK_INTEGRATION,
        UNREVIEWED
    }

    public static final class Plan {
        public final List<Entry> entries;
        /** Counts of excluded manifest rows, with every category represented. */
        public final Map<Exclusion, Integer> exclusions;

        private Plan(List<Entry> entries, EnumMap<Exclusion, Integer> exclusions) {
            this.entries = Collections.unmodifiableList(new ArrayList<>(entries));
            this.exclusions = Collections.unmodifiableMap(new EnumMap<>(exclusions));
        }
    }

    public static List<Entry> select(File archive) throws IOException {
        return inspect(archive).entries;
    }

    /** The caller keeps its private archive copy stable throughout validation and preparation. */
    public static Plan inspect(File archive) throws IOException {
        List<Entry> entries = new ArrayList<>();
        EnumMap<Exclusion, Integer> exclusions = new EnumMap<>(Exclusion.class);
        for (Exclusion category : Exclusion.values()) exclusions.put(category, 0);
        ClassicManifest.Report verified = ClassicManifest.inspect(archive, PIN, (zip, member, row) -> {
            Exclusion category = exclusion(row);
            if (category != null) {
                exclusions.put(category, exclusions.get(category) + 1);
                return false;
            }
            String relative = relativeSource(row.source);
            String target = relative.startsWith("slot/")
                    ? "{slot}/" + relative.substring("slot/".length()) : HMI_RW + relative;
            if (!target.equals(row.target) || row.size <= 0) throw unavailable();
            int machine;
            try (InputStream input = zip.getInputStream(member)) {
                machine = machine(input, (int) Math.min(row.size, ELF32_HEADER));
            }
            entries.add(new Entry(member.getName(), row.size, row.digest, machine));
            return true;
        });
        if (entries.size() != APPLICATION.size() || verified.verifiedFiles != entries.size()) {
            throw unavailable();
        }
        return new Plan(entries, exclusions);
    }

    /** Returns the path inside the private application volume for an eligible ZIP member. */
    public static String relative(Entry entry) {
        if (entry == null || entry.name == null || !entry.name.startsWith(PAYLOAD)) {
            throw new IllegalArgumentException("Invalid Classic NBT application member");
        }
        String source = entry.name.substring(PAYLOAD.length());
        if (!APPLICATION.contains(source)) {
            throw new IllegalArgumentException("Invalid Classic NBT application member");
        }
        return relativeSource(source);
    }

    private static String relativeSource(String source) {
        if (source.startsWith("plugin/")) {
            return "Plugins/NbtAndroidAuto/" + source.substring("plugin/".length());
        }
        if (source.startsWith("rt/")) {
            return "NbtAndroidAutoRT/" + source.substring("rt/".length());
        }
        return source;
    }

    private static Exclusion exclusion(ClassicManifest.Row row) {
        String source = row.source;
        if (row.isCredential()) return Exclusion.IDENTITY;
        if (APPLICATION.contains(source)) return null;
        if (source.startsWith("srm/")) return Exclusion.SYSTEM_INTEGRATION;
        if (source.startsWith("rt/wifi-firmware/")) return Exclusion.FIRMWARE;
        if (source.endsWith(".sh")) return Exclusion.SCRIPT;
        switch (source) {
            // The upstream NOTICE identifies the Android Auto core's TLS identity lineage.
            case "slot/oneplus_native":
            case "slot/nbt_keygen":
                return Exclusion.IDENTITY;
            case "slot/nbt_remote":
            case "slot/fifo_http":
            case "slot/dropbear":
            case "slot/dropbear.LICENSE":
            case "slot/sftp-server":
            case "slot/sftp-server.LICENCE":
                return Exclusion.ACCESS_TOOL;
            case "slot/native_service":
            case "slot/nbt_reset":
            case "slot/nbt_hmi_peek":
            case "slot/libnbt_a2i_shim.so":
            case "slot/libnbt_aa_hook.so":
                return Exclusion.SYSTEM_INTEGRATION;
            case "rt/wifi.conf.default":
            case "slot/nbt_wifi":
            case "slot/nbt_iapgate":
            case "slot/nbt_btlink":
                return Exclusion.NETWORK_INTEGRATION;
            default:
                return Exclusion.UNREVIEWED;
        }
    }

    private static int machine(InputStream input, int length) throws IOException {
        byte[] header = new byte[length];
        for (int offset = 0; offset < length;) {
            int read = input.read(header, offset, length - offset);
            if (read <= 0) throw unavailable();
            offset += read;
        }
        if (length < 4 || header[0] != 0x7f || header[1] != 'E'
                || header[2] != 'L' || header[3] != 'F') return 0;
        ByteBuffer fields = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        if (length != ELF32_HEADER || header[4] != 1 || header[5] != 1 || header[6] != 1
                || (fields.getShort(16) != 2 && fields.getShort(16) != 3)
                || fields.getShort(18) != EM_386 || fields.getInt(20) != 1
                || fields.getShort(40) != ELF32_HEADER) throw unavailable();
        return EM_386;
    }

    private static IOException unavailable() {
        return new IOException("Invalid Classic NBT application layout");
    }
}

package org.id4.studio;

import java.io.*;
import java.net.InetAddress;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** One user-confirmed ENET gateway. Only two display fields on the HU. */
public final class EnetIdentity {
    public enum Family { CLASSIC, EVO, UNKNOWN }
    public final Family family;
    public final String firmware;

    private EnetIdentity(Family family, String firmware) {
        this.family = family;
        this.firmware = firmware;
    }

    public static InetAddress gateway(String input) throws IOException {
        if (!input.matches("169\\.254\\.[1-9][0-9]{0,2}\\.(0|[1-9][0-9]{0,2})"))
            throw new IOException();
        String[] fields = input.split("\\.");
        int a = Integer.parseInt(fields[2]), b = Integer.parseInt(fields[3]);
        if (a > 254 || b > 255 || input.equals(Probe.HOST)) throw new IOException();
        return InetAddress.getByAddress(new byte[]{(byte)169,(byte)254,(byte)a,(byte)b});
    }

    private enum Field {
        SYSTEM(0x97), SOFTWARE(0x89);
        final int low;
        Field(int low) { this.low = low; }
    }

    private static String read(DataInputStream in, OutputStream out, Field field) throws IOException {
        byte[] request = {0,0,0,5, 0,1, (byte)0xf4,0x63, 0x22,(byte)0xf1,(byte)field.low};
        out.write(request);
        out.flush();
        for (int frame = 0; frame < 2; frame++) {
            int length = in.readInt();
            int type = in.readUnsignedShort();
            if (length < 5 || length > 69) throw new IOException();
            byte[] payload = new byte[length];
            in.readFully(payload);
            if (type == 2 && frame == 0 &&
                Arrays.equals(payload, Arrays.copyOfRange(request, 6, 11))) continue;
            if (type != 1 || payload[0] != 0x63 || payload[1] != (byte)0xf4 ||
                payload[2] != 0x62 || payload[3] != (byte)0xf1 ||
                payload[4] != (byte)field.low) throw new IOException();
            int end = length;
            while (end > 5 && (payload[end-1] == 0 || payload[end-1] == 32)) end--;
            return new String(payload, 5, end - 5, StandardCharsets.US_ASCII);
        }
        throw new IOException();
    }

    public static EnetIdentity identify(InputStream input, OutputStream output) throws IOException {
        DataInputStream in = new DataInputStream(input);
        String name = read(in, output, Field.SYSTEM);
        if (name.equals("HU_NBT")) return new EnetIdentity(Family.CLASSIC, null);
        if (!name.equals("HU_NBT2") && !name.equals("HU_NBT_EVO"))
            return new EnetIdentity(Family.UNKNOWN, null);
        String version = null;
        try {
            String answer = read(in, output, Field.SOFTWARE);
            if (answer.matches("NBTevo_[A-Z][0-9]{5}[A-Z]")) version = answer;
        } catch (IOException unavailable) {
            // The first correlated response stands. No retry or other identifier request.
        }
        return new EnetIdentity(Family.EVO, version);
    }
}

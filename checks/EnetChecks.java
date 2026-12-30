package org.id4.studio;
import java.io.*;
import java.util.Arrays;
import static org.id4.studio.Checks.*;

final class EnetChecks {
    private static byte[] response(int did, String value) throws IOException {
        var buffer = new ByteArrayOutputStream();
        var data = new DataOutputStream(buffer);
        data.writeInt(5 + value.length());
        data.writeShort(1);
        data.write(new byte[]{0x63,(byte)244,0x62,(byte)241,(byte)did});
        data.writeBytes(value);
        return buffer.toByteArray();
    }
    static void run() throws IOException {
        for (String invalid : new String[]{"", "localhost", "192.168.0.1", "169.254.255.9",
                "169.254.1.1234", Probe.HOST, "169.254.00.1"})
            refused(() -> EnetIdentity.gateway(invalid));
        expect(EnetIdentity.gateway("169.254.3.9").isLinkLocalAddress());
        var in = new ByteArrayOutputStream();
        in.write(new byte[]{0,0,0,5,0,2,(byte)244,99,34,(byte)241,(byte)151});
        in.write(response(151,"HU_NBT2"));
        in.write(response(137,"NBTevo_E15413A"));
        var out = new ByteArrayOutputStream();
        var id = EnetIdentity.identify(new ByteArrayInputStream(in.toByteArray()), out);
        expect(id.family == EnetIdentity.Family.EVO && Probe.CANDIDATE.equals(id.firmware));
        expect(Arrays.equals(out.toByteArray(),new byte[]{
            0,0,0,5,0,1,(byte)244,99,34,(byte)241,(byte)151,
            0,0,0,5,0,1,(byte)244,99,34,(byte)241,(byte)137}));
        out.reset();
        expect(EnetIdentity.identify(new ByteArrayInputStream(response(151,"HU_NBT")),out)
            .family == EnetIdentity.Family.CLASSIC && out.size()==11);
        expect(EnetIdentity.identify(new ByteArrayInputStream(response(151,"HU_NBT2?")),out)
            .family == EnetIdentity.Family.UNKNOWN);
        expect(EnetIdentity.identify(new ByteArrayInputStream(response(151,"HU_NBT2")),out).firmware == null);
        for (int i : new int[]{0,5,6,7,8,9,10}) {
            byte[] invalid = response(151,"HU_NBT2");
            invalid[i] ^= 1;
            refused(() -> EnetIdentity.identify(new ByteArrayInputStream(invalid), out));
        }
    }
}

package org.id4.studio;

import java.io.*;

public class Checks {
    interface Attempt { void run() throws IOException; }
    static int checks;
    static void expect(boolean ok) {
        if (!ok) throw new AssertionError();
        checks++;
    }
    static void refused(Attempt a) {
        try { a.run(); throw new AssertionError("Unexpected success"); }
        catch (IOException expected) { checks++; }
    }
    static class Fake implements Probe.Reader {
        String version = Probe.CANDIDATE;
        Probe.Query missing;
        public String read(Probe.Query q) throws IOException {
            if (q == missing) throw new IOException();
            switch (q) {
                case ROOT: return "0\n";
                case OS: return "QNX simulated";
                case VERSION: return version;
                default: return "";
            }
        }
    }
    public static void main(String[] args) throws IOException {
        Probe.greeting(new ByteArrayInputStream("SSH-2.0-test".getBytes()));
        refused(() -> Probe.greeting(new ByteArrayInputStream("SSH-1.0-test".getBytes())));
        refused(() -> Probe.greeting(new ByteArrayInputStream("SSH-2".getBytes())));
        EnetChecks.run();
        Fake unit = new Fake();
        Probe.inspect(unit);
        for (Probe.Query q : Probe.Query.values()) {
            unit.missing = q;
            if (q == Probe.Query.AA_DIR || q == Probe.Query.CP_DIR || q == Probe.Query.SPACE) {
                Probe.inspect(unit); continue;
            }
            refused(() -> Probe.inspect(unit));
        }
        unit.missing = null;
        expect(Probe.CANDIDATE.equals(Probe.versionField(Probe.CANDIDATE+"\r\n")));
        expect(Probe.CANDIDATE.equals(Probe.versionField(Probe.CANDIDATE+"\n")));
        for (String v : new String[]{"", "NBTevo_E15413AX", "NBTevo_D15252I", "NBTevo_E15413A NBT2",
                "NBTevo_E15413A-test", "(NBTevo_E15413A)", "NBTevo_E15413A\nextra",
                "NBTevo_E15413A.2", "NBTevo_E15413A\0", "NBTevo_E15413A\n\n"}) {
            unit.version = v;
            refused(() -> Probe.inspect(unit));
        }
        unit.version = "NBTevo_D15252I";
        try { Probe.inspect(unit); throw new AssertionError(); }
        catch (Probe.Unapproved e) { expect(e.firmware.equals(unit.version)); }
        String key = "SHA256:" + "a".repeat(43);
        expect(Probe.accepts(key,key));
        expect(!Probe.accepts(key,key.replace('a','b')));
        expect(!Probe.accepts("",""));
        expect(!Catalog.AACP.matches(new ByteArrayInputStream(new byte[]{1,2})));
        expect(Catalog.hash(new ByteArrayInputStream(new byte[0])).equals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"));
        GatewayChecks.run();
        System.out.println(checks + " checks passed");
    }
}

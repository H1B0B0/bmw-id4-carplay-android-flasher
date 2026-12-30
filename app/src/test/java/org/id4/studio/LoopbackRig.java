// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import com.jcraft.jsch.ChannelSftp;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import com.jcraft.jsch.SftpException;
import org.apache.sshd.common.config.keys.PublicKeyEntry;
import org.apache.sshd.common.file.virtualfs.VirtualFileSystemFactory;
import org.apache.sshd.common.keyprovider.KeyPairProvider;
import org.apache.sshd.server.Environment;
import org.apache.sshd.server.ExitCallback;
import org.apache.sshd.server.SshServer;
import org.apache.sshd.server.channel.ChannelSession;
import org.apache.sshd.server.command.Command;
import org.apache.sshd.server.auth.password.UserAuthPasswordFactory;
import org.apache.sshd.sftp.server.SftpFileSystemAccessor;
import org.apache.sshd.sftp.server.SftpSubsystemFactory;
import org.apache.sshd.sftp.server.SftpSubsystemProxy;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.security.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.Assert.*;

/** JVM tests only. No shell, external destination, user-provided path, host or credential. */
final class LoopbackRig implements AutoCloseable {
    private static final String LOCAL = "127.0.0.1";
    final AtomicInteger attempts = new AtomicInteger();
    final List<Probe.Query> reads = new CopyOnWriteArrayList<>();
    private final String secret = UUID.randomUUID().toString();
    private final KeyPair identity;
    private final String publicLine;
    final String pin;
    final Path workspace, jacinto, omap;
    final Payload pkg;
    DiskLab disk;
    private SshServer server;
    private Session session;
    private ChannelSftp files;
    int moved;
    boolean loseFirstFolderReply;

    LoopbackRig(Path workspace) throws Exception { this(workspace,null); }

    LoopbackRig(Path workspace, Set<String> selection) throws Exception {
        this.workspace = workspace;
        Payload original = new Payload("-",Path.of(System.getProperty("id4.inventory")));
        pkg = selection == null ? original : original.selection(selection);
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        identity = generator.generateKeyPair();
        publicLine = PublicKeyEntry.toString(identity.getPublic());
        byte[] key = Base64.getDecoder().decode(publicLine.split(" ")[1]);
        pin = "SHA256:" + Base64.getEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(key));
        jacinto = Files.createDirectory(workspace.resolve("hu-jacinto"));
        omap = Files.createDirectories(jacinto.resolve("net/hu-omap"));
        Files.createDirectories(omap.resolve("fs/sda0/opt/hmi/ID4"));
        Files.createDirectories(omap.resolve("fs/sda0/opt/sys/etc"));
        Files.createDirectories(omap.resolve("fs/sda0/lib"));
        Files.createFile(omap.resolve("fs/sda0/lib/libdce.so.1"));
        Files.createDirectories(omap.resolve("dev/i2c/i2c_1"));
        Files.createFile(omap.resolve("dev/i2c/i2c_1/acp"));
        Files.createDirectories(omap.resolve("fs/sda1/opt/hmi/data"));
        version(Probe.CANDIDATE);
        disk = DiskLab.create(omap.resolve("fs/sda1/opt/hmi/data"),pkg);
        // Mount the synthetic ID4 directory as the SFTP jail. No system paths are exposed.
        start();
    }

    void version(String value) throws IOException {
        FixtureText.write(omap.resolve("fs/sda0/opt/sys/etc/nbt_version.txt"),value);
    }
    int port() { return server.getPort(); }
    byte[] password() { return secret.getBytes(UTF_8); }

    private void start() throws Exception {
        server = SshServer.setUpDefaultServer();
        server.setHost(LOCAL);
        server.setPort(0);
        server.setKeyPairProvider(KeyPairProvider.wrap(identity));
        server.setUserAuthFactories(List.of(UserAuthPasswordFactory.INSTANCE));
        server.setPasswordAuthenticator((name, pass, channel) -> {
            attempts.incrementAndGet();
            return name.equals("root") && secret.equals(pass);
        });
        server.setCommandFactory((channel, request) -> new ReadCommand(request));
        server.setFileSystemFactory(new VirtualFileSystemFactory(disk.root));
        var sftp = new SftpSubsystemFactory.Builder();
        if ("jimfs".equals(disk.root.getFileSystem().provider().getScheme())) {
            // MINA chooses java.io.File on Windows, but this jail has a POSIX view in memory.
            sftp.withFileSystemAccessor(new SftpFileSystemAccessor() {
                @Override public void setFilePermissions(SftpSubsystemProxy subsystem, Path path,
                        Set<PosixFilePermission> permissions, LinkOption... options) throws IOException {
                    var view = Files.getFileAttributeView(path, PosixFileAttributeView.class, options);
                    if (view == null) throw new IOException("Fixture does not support POSIX permissions");
                    view.setPermissions(permissions);
                }
            });
        }
        server.setSubsystemFactories(List.of(sftp.build()));
        server.start();
        assertTrue(port() > 0);
    }

    private final class ReadCommand implements Command {
        private final String request;
        private ExitCallback callback;
        private OutputStream out;
        ReadCommand(String request) { this.request = request; }
        public void setInputStream(InputStream in) {}
        public void setOutputStream(OutputStream out) { this.out = out; }
        public void setErrorStream(OutputStream err) {}
        public void setExitCallback(ExitCallback cb) { callback = cb; }
        public void destroy(ChannelSession channel) {}
        public void start(ChannelSession channel, Environment env) throws IOException {
            var match = Arrays.stream(Probe.Query.values()).filter(q -> q.command.equals(request)).findFirst();
            if (match.isEmpty()) { callback.onExit(126); return; }
            var q = match.get();
            reads.add(q);
            String answer = switch (q) {
                case ROOT -> "0";
                case OS -> "QNX hu-jacinto 6.5.0 synthetic armle";
                case EVO -> exists("fs/sda0");
                case ID4 -> exists("fs/sda0/opt/hmi/ID4");
                case USER_DATA -> Files.isDirectory(disk.root) ? "" : null;
                case VIDEO -> exists("fs/sda0/lib/libdce.so.1");
                case ACP -> exists("dev/i2c/i2c_1/acp");
                case VERSION -> FixtureText.read(omap.resolve("fs/sda0/opt/sys/etc/nbt_version.txt"));
                case AA_DIR -> Files.isDirectory(disk.live.resolve("NbtAad4")) ? "" : null;
                case CP_DIR -> Files.isDirectory(disk.live.resolve("NbtCarPlay4")) ? "" : null;
                case SPACE -> "fixture 200000 10000 190000 5% /fs/sda1";
            };
            if (answer != null) {
                out.write((answer+"\n").getBytes(UTF_8));
                out.flush();
            }
            callback.onExit(answer == null ? 1 : 0);
        }
        private String exists(String path) { return Files.exists(omap.resolve(path)) ? "" : null; }
    }

    void connectFiles() throws Exception {
        JSch js = new JSch();
        js.setKnownHosts(new ByteArrayInputStream(("id4-test "+publicLine+"\n").getBytes(UTF_8)));
        session = js.getSession("root", LOCAL, port());
        session.setHostKeyAlias("id4-test");
        session.setPassword(password());
        session.setConfig("StrictHostKeyChecking","yes");
        session.setConfig("PreferredAuthentications","password");
        session.connect(5000);
        session.setTimeout(5000);
        files = (ChannelSftp) session.openChannel("sftp");
        files.connect(5000);
        disk = new DiskLab(disk.root,pkg,disk.unit(),this::remoteMove);
    }

    /** Rename only the in-memory fixture's app folders or manifests in the private SFTP jail. */
    private String mapped(Path file) throws IOException {
        Path root = disk.root;
        if (!file.isAbsolute() || !file.normalize().equals(file) || !file.startsWith(root)
                || !root.startsWith(omap) || !root.getFileName().toString().startsWith("id4-lab-"))
            throw new IOException("Outside local fixture");
        var relative = root.relativize(file);
        for (String app : pkg.apps) {
            String leaf = relative.getFileName().toString();
            if (leaf.equals(app) || leaf.equals(app+".manifest")) return "/"+relative;
        }
        throw new IOException("Unexpected rename target");
    }

    private void remoteMove(Path from, Path to) throws IOException {
        if (server == null || !server.isStarted() || !session.isConnected() || !files.isConnected()
                || !LOCAL.equals(session.getHost()) || session.getPort() != port())
            throw new IOException("No loopback session");
        String source = mapped(from), target = mapped(to);
        try {
            files.rename(source,target);
            moved++;
            if (loseFirstFolderReply && target.equals("/Plugins/NbtAad4")) {
                // The server has renamed the folder. Withhold success from the coordinator.
                loseFirstFolderReply = false;
                interruptLink();
                throw new IOException("Simulated missing post-rename acknowledgement");
            }
        } catch (SftpException e) {
            throw new IOException("Fixture rename rejected", e);
        }
    }

    void verifyViaSftp(String folder) throws Exception {
        for (var entry : pkg.files.entrySet()) {
            String name = folder+"/"+entry.getKey();
            var stat = files.lstat(name);
            var expected = disk.root.resolve(name.substring(1));
            assertEquals((int) Files.getAttribute(expected,"unix:uid"),stat.getUId());
            assertEquals((int) Files.getAttribute(expected,"unix:gid"),stat.getGId());
            assertEquals(Payload.mode(entry.getKey()).equals("rwxr-xr-x") ? 0755 : 0644,
                stat.getPermissions() & 07777);
            try (var in = files.get(name)) { assertArrayEquals(entry.getValue(),in.readAllBytes()); }
        }
    }

    void stage(boolean consent, boolean permittedFixture, boolean corrupt) throws Exception {
        // This method can only address this test's local SFTP instance. The input is inert.
        if (!consent || !permittedFixture) throw new IOException("Fixture refused");
        files.mkdir("/inbox");
        for (String folder : pkg.apps) files.mkdir("/inbox/"+folder);
        if (pkg.wifi) files.mkdir("/inbox/NbtAad4/wifi");
        for (var entry : pkg.files.entrySet()) {
            String name = "/inbox/"+entry.getKey();
            byte[] data = entry.getValue().clone();
            if (corrupt) { data[0] ^= 1; corrupt = false; }
            files.put(new ByteArrayInputStream(data),name);
            files.chmod(Payload.mode(entry.getKey()).equals("rwxr-xr-x") ? 0755 : 0644,name);
        }
        verifyViaSftp("/inbox");
        for (var entry : pkg.files.entrySet()) {
            byte[] bytes = Files.readAllBytes(disk.root.resolve("inbox").resolve(entry.getKey()));
            if (!Payload.sha(bytes).equals(pkg.hashes.get(entry.getKey()))) throw new IOException();
            entry.setValue(bytes);
        }
    }

    void breakDuringUpload() throws Exception {
        byte[] bytes = pkg.files.get("NbtAad4/NbtAad4.manifest");
        String partial = "transfer-interrupted.part";
        OutputStream out = files.put("/"+partial);
        try {
            out.write(bytes,0,3);
            out.flush();
            assertArrayEquals(Arrays.copyOf(bytes,3),Files.readAllBytes(disk.root.resolve(partial)));
            interruptLink();
            assertFalse(session.isConnected());
        } finally {
            // The failed transport owns the stream. Never try to flush to a replacement session.
            if (session.isConnected()) out.close();
        }
    }

    void interruptLink() throws IOException {
        server.stop(true);
        if (session != null) session.disconnect();
    }

    void reconnect() throws Exception {
        close();
        disk = new DiskLab(disk.root,pkg,disk.unit());
        start();
        connectFiles();
    }
    public void close() throws IOException {
        if (session != null) session.disconnect();
        if (server != null && server.isStarted()) server.stop(true);
    }
}

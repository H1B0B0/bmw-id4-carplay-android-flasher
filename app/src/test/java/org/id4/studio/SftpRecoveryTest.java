// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import java.io.IOException;
import java.nio.file.Files;
import static org.junit.Assert.*;
import static org.id4.studio.DiskLab.*;

public class SftpRecoveryTest {
    @Rule public final TemporaryFolder temp = new TemporaryFolder();

    @Test public void gatesAndCorruptTransfer() throws Exception {
        try (LoopbackRig rig = new LoopbackRig(temp.newFolder().toPath())) {
            rig.connectFiles();
            var root = new RestoreProof.Snapshot(rig.disk.root,true);
            assertThrows(IOException.class, () -> rig.stage(false,true,false));
            assertThrows(IOException.class, () -> rig.stage(true,false,false));
            assertThrows(IOException.class, () -> rig.disk.apply(1,Op.INSTALL,true,0,NORMAL));
            root.same(rig.disk.root);
            var prior = new RestoreProof.Snapshot(rig.disk.live,true);
            assertThrows(AssertionError.class, () -> rig.stage(true,true,true));
            prior.same(rig.disk.live);
            assertEquals(Phase.READY,rig.disk.read().phase());
        }
    }

    @Test public void incompleteSftpNeverBecomesLive() throws Exception {
        try (LoopbackRig rig = new LoopbackRig(temp.newFolder().toPath())) {
            rig.connectFiles();
            var before = new RestoreProof.Snapshot(rig.disk.live,true);
            rig.breakDuringUpload();
            rig.reconnect();
            assertEquals(Phase.READY,rig.disk.reconnect(true,NORMAL).phase());
            before.same(rig.disk.live);
            rig.stage(true,true,false);
            assertEquals(Phase.COMMITTED,rig.disk.apply(1,Op.INSTALL,true,Long.MAX_VALUE,NORMAL).phase());
            rig.verifyViaSftp("/Plugins");
        }
    }

    @Test public void lostFolderReplyIsResolvedFromDisk() throws Exception {
        try (LoopbackRig rig = new LoopbackRig(temp.newFolder().toPath())) {
            rig.connectFiles();
            rig.stage(true,true,false);
            var prior = new RestoreProof.Snapshot(rig.disk.live,false);
            rig.loseFirstFolderReply = true;
            assertThrows(IOException.class, () ->
                rig.disk.apply(1,Op.INSTALL,true,Long.MAX_VALUE,NORMAL));
            assertFalse(rig.loseFirstFolderReply);
            assertEquals(3,rig.moved); // Both manifests hidden and the first folder moved.
            assertTrue(Files.isDirectory(rig.disk.live.resolve("NbtAad4")));
            assertFalse(Files.exists(rig.disk.live.resolve("NbtAad4/NbtAad4.manifest")));
            assertFalse(Files.exists(rig.disk.live.resolve("NbtCarPlay4")));
            assertEquals(Phase.PENDING,rig.disk.read().phase());
            rig.reconnect();
            assertEquals(Phase.REVERTED,rig.disk.reconnect(true,NORMAL).phase());
            assertEquals(4,rig.moved);
            prior.same(rig.disk.live);
            assertEquals(Phase.REVERTED,rig.disk.reconnect(true,NORMAL).phase());
            assertEquals(4,rig.moved);
        }
    }

    @Test public void reconnectRestoreAndReplay() throws Exception {
        try (LoopbackRig rig = new LoopbackRig(temp.newFolder().toPath())) {
            rig.connectFiles();
            rig.stage(true,true,false);
            FixtureText.write(rig.disk.live.resolve("unrelated"),"keep");
            var empty = new RestoreProof.Snapshot(rig.disk.live,false);
            assertThrows(IOException.class, () -> rig.disk.apply(1,Op.INSTALL,true,Long.MAX_VALUE,step -> {
                if (step == Step.FIRST) {
                    rig.interruptLink();
                    throw new IOException("lost link at first rename");
                }
            }));
            rig.reconnect();
            assertEquals(Phase.PENDING,rig.disk.read().phase());
            assertThrows(IOException.class, () -> rig.disk.reconnect(false,NORMAL));
            assertEquals(Phase.REVERTED,rig.disk.reconnect(true,NORMAL).phase());
            empty.same(rig.disk.live);
            assertThrows(IOException.class, () -> rig.disk.apply(2,Op.INSTALL,true,Long.MAX_VALUE,step -> {
                if (step == Step.ACK) {
                    rig.interruptLink();
                    throw new IOException("lost acknowledgement");
                }
            }));
            rig.reconnect();
            var applied = rig.disk.reconnect(true,NORMAL);
            assertEquals(Phase.COMMITTED,applied.phase());
            assertEquals(applied,rig.disk.apply(2,Op.INSTALL,true,Long.MAX_VALUE,NORMAL));
            rig.verifyViaSftp("/Plugins");
            var installed = new RestoreProof.Snapshot(rig.disk.live,false);
            var removed = rig.disk.apply(3,Op.REMOVE,true,Long.MAX_VALUE,NORMAL);
            installed.sameBackup(rig.disk.backup(removed));
            rig.verifyViaSftp("/"+removed.tx()+"/backup");
            empty.same(rig.disk.live);
            rig.interruptLink();
            rig.reconnect();
            var restored = rig.disk.apply(4,Op.RESTORE,true,Long.MAX_VALUE,NORMAL);
            assertEquals(restored,rig.disk.apply(4,Op.RESTORE,true,Long.MAX_VALUE,NORMAL));
            rig.verifyViaSftp("/Plugins");
            installed.same(rig.disk.live);
        }
    }
}

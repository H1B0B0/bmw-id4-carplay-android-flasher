// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import java.io.IOException;
import java.nio.file.Path;
import org.junit.Rule;
import org.junit.Test;

/** Reuse the standalone test matrix without depending on the JVM working directory. */
public class RecoveryScenariosTest {
    @Rule public final LabFolders folders = new LabFolders();

    private Payload fixture() throws IOException {
        return new Payload("-", Path.of(System.getProperty("id4.inventory")));
    }

    @Test public void renameLossAndRollback() throws IOException {
        CatalogRecovery.run(folders.fresh(), fixture());
    }

    @Test public void secondCopyAndRefusals() throws IOException {
        RecoveryVaultTest.run(folders.fresh(), fixture());
    }
}

// SPDX-License-Identifier: GPL-3.0-only
package org.id4.studio;

import com.google.common.jimfs.Configuration;
import com.google.common.jimfs.Jimfs;
import org.junit.rules.TemporaryFolder;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.*;

/** Preserve native Linux coverage. NTFS lacks the Unix attributes used by the fixture. */
public final class LabFolders extends TemporaryFolder {
    private FileSystem memory;

    public Path fresh() throws IOException {
        if (File.separatorChar != '\\') return newFolder().toPath().toRealPath();
        if (memory == null) {
            // JDK providers (including MINA SFTP) must discover services outside
            // Robolectric's per-Android-SDK class loader on their first load.
            Thread worker = Thread.currentThread();
            ClassLoader original = worker.getContextClassLoader();
            try {
                worker.setContextClassLoader(ClassLoader.getSystemClassLoader());
                java.nio.file.spi.FileSystemProvider.installedProviders();
            } finally {
                worker.setContextClassLoader(original);
            }
            memory = Jimfs.newFileSystem(Configuration.unix().toBuilder()
                .setAttributeViews("basic", "owner", "posix", "unix")
                .setDefaultAttributeValue("posix:permissions", "rwx------")
                .build());
        }
        return Files.createTempDirectory(memory.getPath("/"), "lab-");
    }

    @Override protected void after() {
        try {
            if (memory != null) memory.close();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } finally {
            super.after();
        }
    }
}

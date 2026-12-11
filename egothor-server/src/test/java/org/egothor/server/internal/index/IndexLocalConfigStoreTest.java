/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.server.internal.index;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class IndexLocalConfigStoreTest {

    @TempDir
    private Path temporaryDirectory;

    @Test
    void rejectedGroupIdLockCannotCreatePhysicalIndexDirectory() throws IOException {
        final IndexLocalConfigStore firstStore = new IndexLocalConfigStore(temporaryDirectory);
        final IndexLocalConfigStore secondStore = new IndexLocalConfigStore(temporaryDirectory);
        final Path physical = temporaryDirectory.resolve("indexes/idx-group");
        final Path detached = temporaryDirectory.resolve("locks/index-config/idx-group.lock");
        try (IndexConfigLock held = firstStore.acquireLock("idx-group")) {
            assertNotNull(held);
            assertFalse(Files.exists(physical));
            assertTrue(Files.isRegularFile(detached));
            assertThrows(IndexLifecycleException.class, () -> secondStore.acquireLock("idx-group"));
            Files.createDirectories(physical);
            secondStore.deleteIndexDirectory("idx-group");
            assertFalse(Files.exists(physical));
            assertThrows(IndexLifecycleException.class, () -> secondStore.acquireLock("idx-group"));
        }
        try (IndexConfigLock reopened = secondStore.acquireLock("idx-group")) {
            assertNotNull(reopened);
            assertTrue(Files.isRegularFile(detached));
            assertFalse(Files.exists(physical));
        }
    }
}

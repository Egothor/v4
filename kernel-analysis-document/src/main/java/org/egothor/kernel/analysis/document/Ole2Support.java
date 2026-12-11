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

package org.egothor.kernel.analysis.document;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;

final class Ole2Support {

    private Ole2Support() {
    }

    static boolean hasEncryptionInfo(final byte[] bytes) {
        try (POIFSFileSystem fileSystem = new POIFSFileSystem(new ByteArrayInputStream(bytes))) {
            final DirectoryEntry root = fileSystem.getRoot();
            return root.hasEntry("EncryptionInfo") || root.hasEntry("EncryptedPackage");
        } catch (IOException exception) {
            return false;
        }
    }

    static void rejectEncryptedOrActiveContent(final byte[] bytes) throws IOException {
        try (POIFSFileSystem fileSystem = new POIFSFileSystem(new ByteArrayInputStream(bytes))) {
            final DirectoryEntry root = fileSystem.getRoot();
            if (root.hasEntry("EncryptionInfo") || root.hasEntry("EncryptedPackage")) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_ENCRYPTED_OR_PASSWORD_PROTECTED,
                        ExtractionDiagnosticCode.ENCRYPTED_OR_PASSWORD_PROTECTED);
            }
            rejectActiveEntries(root);
        }
    }

    private static void rejectActiveEntries(final DirectoryEntry directory) {
        for (Entry entry : directory) {
            final String name = entry.getName();
            if ("_VBA_PROJECT_CUR".equalsIgnoreCase(name)
                    || "Macros".equalsIgnoreCase(name)
                    || "VBA".equalsIgnoreCase(name)
                    || "ObjectPool".equalsIgnoreCase(name)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_ACTIVE_CONTENT,
                        ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
            }
            if (entry instanceof DirectoryEntry childDirectory) {
                rejectActiveEntries(childDirectory);
            }
        }
    }
}

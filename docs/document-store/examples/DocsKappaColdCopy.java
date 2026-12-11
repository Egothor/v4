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

package org.egothor.documentstore.internal.kappa;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

/**
 * Demonstrates a stopped-writer copy of the internal Kappa source-store root.
 * The program creates two synthetic versions, copies the entire quiescent root into a separate
 * disposable directory, reopens the selected catalog generation, and checks current and historical
 * payload bytes. It is intended for documentation verification from the repository root with Java 25.
 *
 * <p>This example uses package-private persistence classes and is not a supported application API
 * or a complete backend/document-server recovery utility. It does not exercise authorization,
 * token verification, audit, or backend index restoration.</p>
 */
public final class DocsKappaColdCopy {

    private DocsKappaColdCopy() {
        throw new AssertionError("No instances");
    }

    /**
     * Writes two synthetic source versions, copies a quiescent store root, and verifies the copy.
     * The disposable roots are created below the repository's {@code build/} directory and their
     * location is intentionally not printed with the verification result.
     *
     * @param args unused command-line arguments
     * @throws IOException if a store, copy, reopen, or payload read fails
     */
    public static void main(final String[] args) throws IOException {
        final Path work = Files.createTempDirectory(Path.of("build").toAbsolutePath(), "docs-kappa-copy-");
        final Path originalPath = work.resolve("original");
        final Path restoredPath = work.resolve("restored");
        final KappaStorageRoot original = new KappaStorageRoot(originalPath);
        final KappaStorageRoot restored = new KappaStorageRoot(restoredPath);
        final DocumentStoreDomainId domain = new DocumentStoreDomainId("kds-docs-example");
        final KappaSha256Fingerprint policy = KappaSha256Fingerprint.digestUtf8("synthetic-policy");
        final StoredItemId item = new StoredItemId("itm-example");
        final StoredFileEntryId file = new StoredFileEntryId("fle-main");
        final StoredItemVersionId firstVersion = new StoredItemVersionId("ivn-example-v1");
        final byte[] firstBytes = "alpha".getBytes(StandardCharsets.UTF_8);
        final byte[] secondBytes = "bravo".getBytes(StandardCharsets.UTF_8);

        KappaDomainStore.storeCurrentItem(original, domain, policy,
                new KappaStoreItemRequest(item, firstVersion, List.of(
                        new KappaStoreFileInput(file, new StoredFileVersionId("fvn-example-v1"), firstBytes))));
        KappaDomainStore.storeCurrentItem(original, domain, policy,
                new KappaStoreItemRequest(item, new StoredItemVersionId("ivn-example-v2"), List.of(
                        new KappaStoreFileInput(file, new StoredFileVersionId("fvn-example-v2"), secondBytes))));
        final KappaScalableDomainSnapshot before = KappaScalableCatalogStore.openCurrentDomain(original, domain);

        // All writes have completed before this copy. Copy the full root, including older generations.
        try (Stream<Path> paths = Files.walk(originalPath)) {
            for (final Path path : paths.toList()) {
                final Path target = restoredPath.resolve(originalPath.relativize(path));
                if (Files.isDirectory(path)) {
                    Files.createDirectories(target);
                } else {
                    Files.copy(path, target, StandardCopyOption.COPY_ATTRIBUTES);
                }
            }
        }

        final KappaScalableDomainSnapshot after = KappaScalableCatalogStore.openCurrentDomain(restored, domain);
        final boolean selectedGenerationMatches = before.equals(after);
        final boolean policyMatches = policy.equals(after.policyFingerprint());
        final boolean currentMatches = Arrays.equals(secondBytes,
                KappaDomainStore.readCurrentFilePayload(restored, after, item, file).payload());
        final boolean historicalMatches = Arrays.equals(firstBytes,
                KappaDomainStore.readHistoricalFilePayload(restored, after, item, firstVersion, file).payload());
        try (Stream<Path> files = Files.walk(restoredPath)) {
            System.out.println("copiedFiles=" + files.filter(Files::isRegularFile).count());
        }
        System.out.println("selectedGeneration=" + after.generationId().sequence());
        System.out.println("selectedGenerationMatches=" + selectedGenerationMatches);
        System.out.println("policyFingerprintMatches=" + policyMatches);
        System.out.println("currentBytesMatch=" + currentMatches);
        System.out.println("historicalBytesMatch=" + historicalMatches);
        if (!selectedGenerationMatches || !policyMatches || !currentMatches || !historicalMatches) {
            throw new IllegalStateException("Isolated cold-copy validation failed");
        }
    }
}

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

package org.egothor.kernel.resident.internal.persistence;

import java.io.IOException;
import java.util.Objects;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Snapshot-bound source for a validated persistent local lexicon.
 *
 * <p>This type is public only for same-module use by the exported resident facade package. The
 * package is not exported and this type is not part of the supported downstream API. Instances are
 * immutable and are created only after full owner, checksum, format, bounds, and posting-dictionary
 * validation has succeeded. Cursor creation revalidates the descriptor-bound file length and
 * checksum so a same-length mutation of a cached sidecar fails closed instead of being trusted by
 * prefix planning.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. Cursors returned by
 * {@link #openCursor()} are mutable, single-consumer resources and must be closed by the caller.</p>
 */
public final class ResidentPersistentLocalLexiconSource {

    private final ResidentPersistentLocalLexicon.Descriptor descriptor;
    private final ResidentPersistentLocalLexiconFileReference reference;
    private final boolean mandatory;

    private ResidentPersistentLocalLexiconSource(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final ResidentPersistentLocalLexiconFileReference reference,
            final boolean mandatory) {
        this.descriptor = Objects.requireNonNull(descriptor, "descriptor");
        this.reference = reference;
        this.mandatory = mandatory;
    }

    static ResidentPersistentLocalLexiconSource mandatory(
            final java.nio.file.Path file,
            final ResidentPersistentLocalLexiconFileReference reference,
            final ResidentPersistentBarrelFileReference owner,
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentResourceBounds bounds) throws IOException {
        Objects.requireNonNull(reference, "reference");
        final ResidentPersistentLocalLexicon.Descriptor descriptor =
                ResidentPersistentLocalLexicon.readMandatoryDescriptor(file, reference, owner, postingIndex, bounds);
        return new ResidentPersistentLocalLexiconSource(descriptor, reference, true);
    }

    static ResidentPersistentLocalLexiconSource lazy(
            final ResidentPersistentLocalLexicon.Descriptor descriptor) {
        return new ResidentPersistentLocalLexiconSource(descriptor, null, false);
    }

    /**
     * Opens a cursor over this already validated source.
     *
     * @return cursor positioned before the first term
     * @throws IOException if the local lexicon file cannot be opened or no longer matches the
     *         descriptor-bound file size and checksum
     */
    public ResidentLocalLexiconCursor openCursor() throws IOException {
        return ResidentPersistentLocalLexiconCursor.open(this.descriptor);
    }

    /**
     * Returns the validated term count in this source.
     *
     * @return positive term count
     */
    public int termCount() {
        return this.descriptor.termCount();
    }

    /**
     * Returns whether this source is manifest-referenced mandatory local lexicon evidence.
     *
     * @return {@code true} for mandatory manifest-referenced local lexicons
     */
    public boolean mandatory() {
        return this.mandatory;
    }

    /**
     * Returns the manifest reference for a mandatory local lexicon source.
     *
     * @return mandatory local lexicon reference, or {@code null} for lazy sources
     */
    public ResidentPersistentLocalLexiconFileReference reference() {
        return this.reference;
    }
}

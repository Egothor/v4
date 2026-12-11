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

package org.egothor.kernel.api.internal.identity;

import java.util.List;
import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHash;

/**
 * Qualified internal access point for trusted document-server-backed indexing keys.
 *
 * <p>This package is not ordinary public API. It is qualified-exported only to the modules that
 * create document-server-backed index entries or reconstruct already-persisted resident document
 * identity evidence.</p>
 */
public final class DocumentServerBackedIndexingAccess {

    private DocumentServerBackedIndexingAccess() {
        throw new AssertionError("No instances of DocumentServerBackedIndexingAccess are allowed.");
    }

    /**
     * Creates a trusted document-server-backed key.
     *
     * @param keyPolicyId stable key policy identifier
     * @param materializationToken bounded lowercase hexadecimal materialization token
     * @param keyHash deterministic 128-bit key hash for the constructed key
     * @return trusted document-server-backed document key
     */
    public static DocumentKey documentKey(
            final String keyPolicyId,
            final String materializationToken,
            final TermHash keyHash) {
        return DocumentKey.forDocumentServerBackedIndexing(
                keyPolicyId,
                materializationToken,
                keyHash,
                DefaultDocumentServerBackedIndexingCapability.INSTANCE);
    }

    /**
     * Creates trusted document-server-backed indexing input.
     *
     * @param externalId stable external identity used by external-id workflows
     * @param fields ordered input fields
     * @param documentKey trusted document-server-backed document key
     * @param materializationToken bounded token that must match {@code documentKey}
     * @return trusted document-server-backed document input
     */
    public static DocumentInput documentInput(
            final String externalId,
            final List<DocumentField> fields,
            final DocumentKey documentKey,
            final String materializationToken) {
        return DocumentInput.withDocumentServerBackedDocumentKey(
                externalId,
                fields,
                documentKey,
                materializationToken,
                DefaultDocumentServerBackedIndexingCapability.INSTANCE);
    }
}

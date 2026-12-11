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

import java.util.Objects;

/**
 * Persistent source-key catalog entry decoded from a scalable catalog source-key page.
 *
 * <p>The scalable page stores an 8-byte hash-slot chain locator separately from variable-length
 * source-key records. This logical entry contains the reconstructed evidence used for byte-equal
 * collision-safe lookup.</p>
 *
 * @param domainId owning document-store domain
 * @param sourceKeyHash fixed-width source-key lookup hash
 * @param sourceKey canonical source-key evidence
 * @param itemId internal item id assigned to the source key
 */
record KappaSourceKeyCatalogEntry(
        DocumentStoreDomainId domainId,
        DocumentSourceKeyHash sourceKeyHash,
        DocumentSourceKey sourceKey,
        StoredItemId itemId) {

    KappaSourceKeyCatalogEntry {
        domainId = Objects.requireNonNull(domainId, "domainId");
        sourceKeyHash = Objects.requireNonNull(sourceKeyHash, "sourceKeyHash");
        sourceKey = Objects.requireNonNull(sourceKey, "sourceKey");
        itemId = Objects.requireNonNull(itemId, "itemId");
    }

    boolean matches(final DocumentSourceKeyHash hash, final DocumentSourceKey candidateSourceKey) {
        return sourceKeyHash.equals(hash) && sourceKey.canonicalBytesEqual(candidateSourceKey);
    }
}

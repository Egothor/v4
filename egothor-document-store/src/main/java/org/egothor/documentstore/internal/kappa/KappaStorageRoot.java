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

import java.nio.file.Path;
import java.util.Objects;

/**
 * Operator-configured Kappa document-store root with deterministic internal path derivation.
 *
 * @param root normalized absolute operator-configured root path
 */
record KappaStorageRoot(Path root) {

    KappaStorageRoot {
        root = KappaValidation.validateOperatorRoot(root);
    }

    Path storeCatalogFile() {
        return root.resolve("kappa-store.catalog");
    }

    Path storeCurrentFile() {
        return root.resolve("kappa-store.current");
    }

    Path defaultDomainRoot(final DocumentStoreDomainId domainId) {
        Objects.requireNonNull(domainId, "domainId");
        final String shard = KappaSha256Fingerprint.digestUtf8(domainId.value()).toHex();
        return resolveOwnedRelative(Path.of(
                "domains",
                shard.substring(0, 2),
                shard.substring(2, 4),
                domainId.value()));
    }

    Path resolveOwnedRelative(final Path relativePath) {
        final Path normalizedRelative = KappaValidation.validateOwnedRelativePath(relativePath, "relativePath");
        final Path target = root.resolve(normalizedRelative).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("relativePath must not escape the document-store root.");
        }
        return target;
    }
}

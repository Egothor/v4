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

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;

/**
 * Package-private source-key hash strategy used by production code and deterministic collision tests.
 */
interface DocumentSourceKeyHashStrategy {

    DocumentSourceKeyHash hash(DocumentStoreDomainId domainId, DocumentSourceKey sourceKey);

    static DocumentSourceKeyHashStrategy sha256() {
        return Sha256DocumentSourceKeyHashStrategy.INSTANCE;
    }

    final class Sha256DocumentSourceKeyHashStrategy implements DocumentSourceKeyHashStrategy {
        private static final Sha256DocumentSourceKeyHashStrategy INSTANCE = new Sha256DocumentSourceKeyHashStrategy();
        private static final byte[] DOMAIN_SEPARATOR =
                "egothor-kappa-source-key-lookup-hash-v1".getBytes(StandardCharsets.UTF_8);

        private Sha256DocumentSourceKeyHashStrategy() {
        }

        @Override
        public DocumentSourceKeyHash hash(
                final DocumentStoreDomainId domainId,
                final DocumentSourceKey sourceKey) {
            Objects.requireNonNull(domainId, "domainId");
            Objects.requireNonNull(sourceKey, "sourceKey");
            final MessageDigest digest = sha256Digest();
            updateBytes(digest, DOMAIN_SEPARATOR);
            updateInt(digest, sourceKey.kind().code());
            updateInt(digest, sourceKey.canonicalizationVersion().code());
            updateUtf8(digest, domainId.value());
            updateBytes(digest, sourceKey.canonicalBytes());
            return new DocumentSourceKeyHash(digest.digest());
        }

        private static MessageDigest sha256Digest() {
            try {
                return MessageDigest.getInstance("SHA-256");
            } catch (final NoSuchAlgorithmException exception) {
                throw new IllegalStateException("SHA-256 is required by the Java platform.", exception);
            }
        }

        private static void updateUtf8(final MessageDigest digest, final String value) {
            updateBytes(digest, value.getBytes(StandardCharsets.UTF_8));
        }

        private static void updateBytes(final MessageDigest digest, final byte[] bytes) {
            updateInt(digest, bytes.length);
            digest.update(bytes);
        }

        private static void updateInt(final MessageDigest digest, final int value) {
            digest.update((byte) (value >>> 24));
            digest.update((byte) (value >>> 16));
            digest.update((byte) (value >>> 8));
            digest.update((byte) value);
        }
    }
}

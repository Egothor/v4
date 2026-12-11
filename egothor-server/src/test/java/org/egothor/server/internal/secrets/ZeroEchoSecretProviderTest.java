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

package org.egothor.server.internal.secrets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Exercises the real encrypted keyring provider and its public alias contract. */
final class ZeroEchoSecretProviderTest {

    @TempDir
    Path temporaryDirectory;

    @Test
    void generatesPairAndRejectsOccupiedAlias() {
        try (ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(
                temporaryDirectory.resolve("keys.kr"), "test-password".toCharArray())) {
            assertEquals(SecretLifecycleStatus.SUCCESS,
                    provider.generateEd25519KeyPair("signing-key").status());
            assertEquals(SecretLifecycleStatus.FAILED,
                    provider.generateEd25519KeyPair("signing-key").status());
            assertEquals(SecretLifecycleStatus.SUCCESS,
                    provider.generateEd25519KeyPair("s".repeat(64)).status());
        }
    }

    @Test
    void validatesSafeAliasBoundaryAndFailure() {
        assertEquals("a", ZeroEchoSecretProvider.requireSafeProviderKeyAlias("a"));
        assertEquals(64, ZeroEchoSecretProvider.requireSafeProviderKeyAlias("a".repeat(64)).length());
        assertThrows(SecretProviderException.class,
                () -> ZeroEchoSecretProvider.requireSafeProviderKeyAlias("a".repeat(65)));
        assertThrows(SecretProviderException.class,
                () -> ZeroEchoSecretProvider.requireSafeProviderKeyAlias("reserved.pub"));
    }

    @Test
    void deleteRemovesBothPairComponentsAcrossReopen() {
        final Path keyring = temporaryDirectory.resolve("pair.kr");
        final KeyReference reference = KeyReference.parse("zeroecho:signing-key");
        try (ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(keyring, "test-password".toCharArray())) {
            assertEquals(SecretLifecycleStatus.SUCCESS, provider.generateEd25519KeyPair("signing-key").status());
            final SecretLifecycleResult deleted = provider.delete("signing-key", reference);
            assertEquals(SecretLifecycleStatus.SUCCESS, deleted.status());
            assertEquals("unknown", deleted.metadata().get("algorithmId"));
            assertEquals(SecretLifecycleStatus.FAILED, provider.delete("signing-key", reference).status());
        }
        try (ZeroEchoSecretProvider reopened = new ZeroEchoSecretProvider(keyring, "test-password".toCharArray())) {
            assertEquals(KeyAvailabilityStatus.UNAVAILABLE,
                    reopened.resolvePrivateKeyMaterial("signing-key", reference, "Ed25519").status());
            assertThrows(SecretProviderException.class,
                    () -> reopened.resolvePublicKeyMaterial("signing-key", reference, "Ed25519"));
        }
    }

    @Test
    void missingPasswordAndClosedProviderFailWithoutKeyMaterial() {
        final Path keyring = temporaryDirectory.resolve("password.kr");
        assertThrows(IllegalStateException.class,
                () -> new ZeroEchoSecretProvider(keyring, name -> null));
        final ZeroEchoSecretProvider provider = new ZeroEchoSecretProvider(keyring, "test-password".toCharArray());
        provider.close();
        assertThrows(IllegalStateException.class, () -> provider.generateEd25519KeyPair("signing-key"));
        try (ZeroEchoSecretProvider initialized = new ZeroEchoSecretProvider(
                keyring, "test-password".toCharArray())) {
            assertEquals(SecretLifecycleStatus.SUCCESS, initialized.generateEd25519KeyPair("signing-key").status());
        }
        assertThrows(IllegalStateException.class,
                () -> new ZeroEchoSecretProvider(keyring, "wrong-password".toCharArray()));
    }
}

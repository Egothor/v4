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

package org.egothor.kernel.api.term;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class TermHashCompatibilityDescriptorTest {

    @Test
    void builtInDescriptorHasStableSecretFreeFingerprint() {
        final TermHashCompatibilityDescriptor first =
                TermHashCompatibilityDescriptor.builtIn("fnv1a-128", 0, "fnv1a-default");
        final TermHashCompatibilityDescriptor second =
                TermHashCompatibilityDescriptor.builtIn("fnv1a-128", 0, "fnv1a-default");

        assertEquals(TermHashFunctionKind.BUILT_IN, first.functionKind());
        assertEquals("", first.externalContextFingerprint());
        assertEquals(TermHashCompatibilityDescriptor.TERM_HASH_OUTPUT_BITS, first.outputBits());
        assertEquals(first.compatibilityFingerprint(), second.compatibilityFingerprint());
        assertEquals(64, first.compatibilityFingerprint().length());
        assertFalse(first.compatibilityFingerprint().contains("fnv1a-default"));
    }

    @Test
    void externalDescriptorRequiresContextFingerprint() {
        assertThrows(NullPointerException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", null));
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", ""));
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", "   "));
    }

    @Test
    void fingerprintChangesWhenCompatibilityInputsChange() {
        final TermHashCompatibilityDescriptor baseline =
                TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", "context-a");

        assertNotEquals(
                baseline.compatibilityFingerprint(),
                TermHashCompatibilityDescriptor.external("external-hash-other", 1, "config-a", "context-a")
                        .compatibilityFingerprint());
        assertNotEquals(
                baseline.compatibilityFingerprint(),
                TermHashCompatibilityDescriptor.external("external-hash", 2, "config-a", "context-a")
                        .compatibilityFingerprint());
        assertNotEquals(
                baseline.compatibilityFingerprint(),
                TermHashCompatibilityDescriptor.external("external-hash", 1, "config-b", "context-a")
                        .compatibilityFingerprint());
        assertNotEquals(
                baseline.compatibilityFingerprint(),
                TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", "context-b")
                        .compatibilityFingerprint());
    }

    @Test
    void rejectsUnsafeOrProductLikeCompatibilityTokens() {
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", "kms/path"));
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external hash", 1, "config-a", "context-a"));
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", 1, "config-a", "context\na"));
        assertThrows(IllegalArgumentException.class,
                () -> TermHashCompatibilityDescriptor.external("external-hash", -1, "config-a", "context-a"));
        assertThrows(IllegalArgumentException.class,
                () -> new TermHashCompatibilityDescriptor(
                        TermHashFunctionKind.EXTERNAL,
                        "external-hash",
                        1,
                        "config-a",
                        "context-a",
                        64));
    }

    @Test
    void builtInDescriptorRejectsExternalContext() {
        assertThrows(IllegalArgumentException.class,
                () -> new TermHashCompatibilityDescriptor(
                        TermHashFunctionKind.BUILT_IN,
                        "fnv1a-128",
                        0,
                        "fnv1a-default",
                        "context-a",
                        TermHashCompatibilityDescriptor.TERM_HASH_OUTPUT_BITS));
    }
}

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.file.Path;
import org.egothor.documentstore.internal.kappa.KappaDocumentServerIndexFromSourceRuntimeBridge;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Direct boundary tests for bridge construction and fail-closed invalid inputs. */
final class KappaDocumentServerIndexFromSourceRuntimeBridgeTest {

    @TempDir
    private Path temporaryDirectory;

    @Test
    void sourceRegistryConstructionIsBoundedAndRootScoped() {
        assertNotNull(KappaDocumentServerIndexFromSourceRuntimeBridge.createSourceRegistry(
                1, temporaryDirectory, "kds-bridge"));
        assertNotNull(KappaDocumentServerIndexFromSourceRuntimeBridge.createSourceRegistry(
                2, temporaryDirectory, "kds-bridge"));
        assertThrows(IllegalArgumentException.class,
                () -> KappaDocumentServerIndexFromSourceRuntimeBridge.createSourceRegistry(
                        0, temporaryDirectory, "kds-bridge"));
    }

    @Test
    void materializationTokenIsDeterministicAndRejectsInvalidSourceKey() {
        final String first = KappaDocumentServerIndexFromSourceRuntimeBridge.materializationToken(
                "kds-bridge", "repo-doc:one", "fle-bridge-one");
        assertEquals(first, KappaDocumentServerIndexFromSourceRuntimeBridge.materializationToken(
                "kds-bridge", "repo-doc:one", "fle-bridge-one"));
        assertEquals(64, first.length());
        org.junit.jupiter.api.Assertions.assertNotEquals(first,
                KappaDocumentServerIndexFromSourceRuntimeBridge.materializationToken(
                        "kds-bridge", "repo-doc:one", "fle-bridge-two"));
        assertThrows(IllegalArgumentException.class,
                () -> KappaDocumentServerIndexFromSourceRuntimeBridge.materializationToken(
                        "kds-bridge", "", "fle-bridge-one"));
    }

    @Test
    void operationBridgeFailsClosedForMissingReadinessAndRejectsMissingRequest() {
        assertEquals("FAILED", KappaDocumentServerIndexFromSourceRuntimeBridge.indexCurrent(
                null, null, null, null, null, "req-bridge", "corr-bridge", null, null).status());
        assertEquals("DENIED", KappaDocumentServerIndexFromSourceRuntimeBridge.materialize(
                null, null, null, null, null, "req-bridge", "corr-bridge", null).status());
        assertThrows(NullPointerException.class,
                () -> KappaDocumentServerIndexFromSourceRuntimeBridge.materializeToken(
                        null, null, null, null, null, "req-bridge", "corr-bridge", null));
    }
}

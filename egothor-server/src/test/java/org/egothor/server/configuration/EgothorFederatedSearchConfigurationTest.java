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

package org.egothor.server.configuration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class EgothorFederatedSearchConfigurationTest {

    @Test
    void defaultsExposeApprovedWorkerShape() {
        final EgothorFederatedSearchConfiguration limits =
                EgothorFederatedSearchConfiguration.defaults();
        assertEquals(16, limits.globalActiveBranches());
        assertEquals(64, limits.globalQueuedBranches());
        assertEquals(4, limits.perRequestBranches());
    }

    @Test
    void permitsBoundedMinimumAndMaximumShapes() {
        assertEquals(1, new EgothorFederatedSearchConfiguration(1, 1, 1).globalQueuedBranches());
        assertEquals(16, new EgothorFederatedSearchConfiguration(16, 64, 4)
                .globalActiveBranches());
    }

    @Test
    void rejectsUnboundedAndUnrunnableShapes() {
        assertThrows(IllegalArgumentException.class,
                () -> new EgothorFederatedSearchConfiguration(0, 64, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new EgothorFederatedSearchConfiguration(2, 64, 4));
        assertThrows(IllegalArgumentException.class,
                () -> new EgothorFederatedSearchConfiguration(16, 4097, 4));
        assertThrows(IllegalArgumentException.class,
                () -> new EgothorFederatedSearchConfiguration(16, 0, 4));
        assertThrows(IllegalArgumentException.class,
                () -> new EgothorFederatedSearchConfiguration(17, 64, 4));
    }
}

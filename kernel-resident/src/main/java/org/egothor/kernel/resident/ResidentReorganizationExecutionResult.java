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

package org.egothor.kernel.resident;

import java.util.Objects;

/**
 * Bounded internal result for single-generation G10c reorganization execution.
 */
record ResidentReorganizationExecutionResult(
        ResidentReorganizationExecutionStatus status,
        long generation,
        long nextBarrelId,
        int targetGroupCount,
        int sourceCount,
        int retainedCount,
        int writtenTargetCount,
        long liveDocumentsEmitted,
        long publishedManifestGeneration,
        ResidentReorganizationExecutionLockingMode lockingMode,
        boolean crossProcessWriterLockingDeferred,
        long[] replacementBarrelIds) {

    ResidentReorganizationExecutionResult {
        status = Objects.requireNonNull(status, "status");
        if (generation < 0L || nextBarrelId < 0L) {
            throw new IllegalArgumentException("Generation and nextBarrelId must be non-negative.");
        }
        if (targetGroupCount < 0 || sourceCount < 0 || retainedCount < 0 || writtenTargetCount < 0) {
            throw new IllegalArgumentException("Execution counts must be non-negative.");
        }
        if (liveDocumentsEmitted < 0L || publishedManifestGeneration < -1L) {
            throw new IllegalArgumentException("Execution generation and live-document values are invalid.");
        }
        lockingMode = Objects.requireNonNull(lockingMode, "lockingMode");
        replacementBarrelIds = Objects.requireNonNull(replacementBarrelIds, "replacementBarrelIds").clone();
        if (replacementBarrelIds.length != writtenTargetCount) {
            throw new IllegalArgumentException("replacementBarrelIds must match writtenTargetCount.");
        }
    }

    @Override
    public long[] replacementBarrelIds() {
        return this.replacementBarrelIds.clone();
    }
}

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

/**
 * Durable bounded accounting summary selected by a Kappa catalog generation.
 *
 * @param currentItemCount active current item count
 * @param retainedItemVersionCount retained item-version count
 * @param retainedFileVersionCount retained file-version count
 * @param sourceSegmentArtifactCount retained source segment artifact count
 * @param currentPayloadBytes bytes selected by current item versions
 * @param retainedPayloadBytes bytes retained by all version records
 * @param catalogArtifactBytes catalog root/page bytes selected by the generation
 * @param currentFileCount total current file-version count
 * @param sourcePayloadRecordCount retained source payload record count
 */
record KappaCatalogAccounting(
        long currentItemCount,
        long retainedItemVersionCount,
        long retainedFileVersionCount,
        long sourceSegmentArtifactCount,
        long currentPayloadBytes,
        long retainedPayloadBytes,
        long catalogArtifactBytes,
        long currentFileCount,
        long sourcePayloadRecordCount) {

    KappaCatalogAccounting {
        currentItemCount = KappaValidation.validateNonNegativeLong(currentItemCount, "currentItemCount");
        retainedItemVersionCount = KappaValidation.validateNonNegativeLong(
                retainedItemVersionCount,
                "retainedItemVersionCount");
        retainedFileVersionCount = KappaValidation.validateNonNegativeLong(
                retainedFileVersionCount,
                "retainedFileVersionCount");
        sourceSegmentArtifactCount = KappaValidation.validateNonNegativeLong(
                sourceSegmentArtifactCount,
                "sourceSegmentArtifactCount");
        currentPayloadBytes = KappaValidation.validateNonNegativeLong(currentPayloadBytes, "currentPayloadBytes");
        retainedPayloadBytes = KappaValidation.validateNonNegativeLong(retainedPayloadBytes, "retainedPayloadBytes");
        catalogArtifactBytes = KappaValidation.validateNonNegativeLong(catalogArtifactBytes, "catalogArtifactBytes");
        currentFileCount = KappaValidation.validateNonNegativeLong(currentFileCount, "currentFileCount");
        sourcePayloadRecordCount = KappaValidation.validateNonNegativeLong(
                sourcePayloadRecordCount,
                "sourcePayloadRecordCount");
    }

    static KappaCatalogAccounting empty() {
        return new KappaCatalogAccounting(0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L, 0L);
    }
}

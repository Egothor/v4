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

package org.egothor.kernel.analysis.document;

import java.util.Objects;

/**
 * Immutable caller-supplied descriptor for one logical document source.
 *
 * <p>The descriptor is safe provenance and policy evidence. It intentionally carries a logical
 * source identifier rather than a local filesystem path, URL, credential, token, or routing key.
 * The declared format is validated against source bytes by extractors before parsing.</p>
 *
 * @param sourceKind safe source-origin classification
 * @param declaredFormat caller-declared source format
 * @param logicalSourceId safe logical source identifier
 * @param contentLength source byte length known at admission time
 * @param policyId safe extraction policy identifier
 */
public record DocumentSourceDescriptor(
        DocumentSourceKind sourceKind,
        DocumentSourceFormat declaredFormat,
        String logicalSourceId,
        long contentLength,
        String policyId) {

    /**
     * Creates a source descriptor.
     *
     * @param sourceKind safe source-origin classification
     * @param declaredFormat caller-declared source format
     * @param logicalSourceId safe logical source identifier
     * @param contentLength source byte length
     * @param policyId safe extraction policy identifier
     * @throws NullPointerException if a required argument is {@code null}
     * @throws IllegalArgumentException if a text value is blank or unsafe, or the content length is
     *         negative
     */
    public DocumentSourceDescriptor {
        sourceKind = Objects.requireNonNull(sourceKind, "sourceKind");
        declaredFormat = Objects.requireNonNull(declaredFormat, "declaredFormat");
        logicalSourceId = DocumentText.requireStableText(logicalSourceId, "logicalSourceId");
        policyId = DocumentText.requireStableText(policyId, "policyId");
        if (contentLength < 0L) {
            throw new IllegalArgumentException("contentLength must not be negative.");
        }
    }
}

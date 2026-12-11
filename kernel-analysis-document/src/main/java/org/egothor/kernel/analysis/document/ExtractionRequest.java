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
 * Immutable request for one document-source extraction operation.
 *
 * <p>The request combines safe source provenance, a bounded byte source, resource limits, and a
 * cooperative cancellation handle. It does not contain passwords, credentials, external resource
 * fetch instructions, local filesystem paths, analyzer identities, term-hash settings, or server
 * routing information.</p>
 *
 * @param sourceDescriptor safe logical source descriptor
 * @param byteSource immutable byte source
 * @param resourceLimits resource limits for this operation
 * @param cancellation cooperative cancellation handle
 */
public record ExtractionRequest(
        DocumentSourceDescriptor sourceDescriptor,
        DocumentByteSource byteSource,
        ExtractionResourceLimits resourceLimits,
        ExtractionCancellation cancellation) {

    /**
     * Creates an extraction request.
     *
     * @param sourceDescriptor safe logical source descriptor
     * @param byteSource immutable byte source
     * @param resourceLimits resource limits
     * @param cancellation cancellation handle
     * @throws NullPointerException if an argument is {@code null}
     * @throws IllegalArgumentException if the descriptor content length does not match the byte
     *         source length
     */
    public ExtractionRequest {
        sourceDescriptor = Objects.requireNonNull(sourceDescriptor, "sourceDescriptor");
        byteSource = Objects.requireNonNull(byteSource, "byteSource");
        resourceLimits = Objects.requireNonNull(resourceLimits, "resourceLimits");
        cancellation = Objects.requireNonNull(cancellation, "cancellation");
        if (sourceDescriptor.contentLength() != byteSource.byteLength()) {
            throw new IllegalArgumentException("descriptor contentLength must match byte source length.");
        }
    }
}

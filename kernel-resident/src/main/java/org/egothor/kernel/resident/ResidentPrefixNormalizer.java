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

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Objects;
import org.egothor.kernel.analysis.AnalyzerWorkspace;
import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
import org.egothor.kernel.api.analysis.AnalyzedTermKind;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.TokenZoneKind;
import org.egothor.kernel.api.analysis.WeightedTokenSink;
import org.egothor.kernel.query.execution.PrefixNormalizationRequest;
import org.egothor.kernel.query.execution.PrefixNormalizationResult;
import org.egothor.kernel.query.execution.PrefixNormalizationStatus;
import org.egothor.kernel.query.execution.PrefixNormalizer;

/**
 * Resident adapter from the G7 prefix normalization port to the Gamma analyzer runtime.
 *
 * <p>The adapter performs query-time normalization only. It does not parse ASTs, resolve fields,
 * compute term hashes, inspect lexicons, expand prefixes, open posting cursors, or interpret
 * Boolean clauses. Query execution owns those decisions. One serial query binding owns the analyzer plans and workspaces.</p>
 */
final class ResidentPrefixNormalizer implements PrefixNormalizer {

    private final ResidentQueryAnalyzers analyzers;

    ResidentPrefixNormalizer(final ResidentQueryAnalyzers analyzers) {
        this.analyzers = Objects.requireNonNull(analyzers, "analyzers");
    }

    @Override
    public PrefixNormalizationResult normalizePrefix(final PrefixNormalizationRequest request) {
        Objects.requireNonNull(request, "request");
        final AnalyzerId targetAnalyzerId = request.indexAnalyzer().analyzerId();
        final ResidentQueryAnalyzers.Binding binding;
        try {
            binding = this.analyzers.forDescriptor(request.indexAnalyzer());
        } catch (IllegalArgumentException exception) {
            return PrefixNormalizationResult.failure(
                    PrefixNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        final CompiledAnalyzerPlan plan = binding.plan();
        if (!plan.analyzerId().equals(targetAnalyzerId)) {
            return PrefixNormalizationResult.failure(
                    PrefixNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        final byte[] input = request.prefix().getBytes(StandardCharsets.UTF_8);
        final PrefixSink sink = new PrefixSink(targetAnalyzerId);
        final AnalyzerWorkspace workspace = binding.workspace();
        try {
            plan.analyzeToSink(
                    request.fieldId(),
                    input,
                    0,
                    input.length,
                    TokenZoneKind.DEFAULT,
                    1.0F,
                    workspace,
                    sink);
        } catch (IllegalArgumentException exception) {
            return PrefixNormalizationResult.failure(
                    PrefixNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        if (sink.analyzerMismatch()) {
            return PrefixNormalizationResult.failure(
                    PrefixNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        if (sink.unsupportedShape()) {
            return PrefixNormalizationResult.failure(
                    PrefixNormalizationStatus.UNSUPPORTED_PREFIX_NORMALIZATION,
                    targetAnalyzerId);
        }
        if (sink.count() == 0) {
            return PrefixNormalizationResult.failure(PrefixNormalizationStatus.ZERO_TERMS, targetAnalyzerId);
        }
        if (sink.count() > 1) {
            return PrefixNormalizationResult.failure(PrefixNormalizationStatus.MULTIPLE_TERMS, targetAnalyzerId);
        }
        return PrefixNormalizationResult.success(targetAnalyzerId, sink.canonicalPrefixBytes());
    }

    private static final class PrefixSink implements WeightedTokenSink {

        private final AnalyzerId expectedAnalyzerId;
        private int count;
        private byte[] canonicalPrefixBytes;
        private boolean analyzerMismatch;
        private boolean unsupportedShape;

        private PrefixSink(final AnalyzerId expectedAnalyzerId) {
            this.expectedAnalyzerId = Objects.requireNonNull(expectedAnalyzerId, "expectedAnalyzerId");
            this.canonicalPrefixBytes = new byte[0];
        }

        @Override
        public void emit(
                final int fieldId,
                final AnalyzerId analyzerId,
                final int position,
                final int positionLength,
                final byte[] canonicalNormalizedTermBytes,
                final int offset,
                final int length,
                final AnalyzedTermKind termKind,
                final TokenZoneKind zoneKind,
                final float effectiveWeight,
                final int sourceTokenOrdinal,
                final int alternativeIndex,
                final int alternativeCount) {
            Objects.requireNonNull(analyzerId, "analyzerId");
            Objects.requireNonNull(canonicalNormalizedTermBytes, "canonicalNormalizedTermBytes");
            Objects.requireNonNull(termKind, "termKind");
            Objects.requireNonNull(zoneKind, "zoneKind");
            if (!this.expectedAnalyzerId.equals(analyzerId)) {
                this.analyzerMismatch = true;
                this.count++;
                return;
            }
            if (positionLength != 1) {
                this.unsupportedShape = true;
                this.count++;
                return;
            }
            if (alternativeCount != 1 || alternativeIndex != 0) {
                this.count++;
                return;
            }
            if (offset < 0 || length <= 0 || offset > canonicalNormalizedTermBytes.length - length) {
                throw new IndexOutOfBoundsException("Analyzer canonical byte slice is outside the supplied array.");
            }
            this.count++;
            if (this.count == 1) {
                this.canonicalPrefixBytes = Arrays.copyOfRange(
                        canonicalNormalizedTermBytes,
                        offset,
                        offset + length);
            }
        }

        private int count() {
            return this.count;
        }

        private boolean analyzerMismatch() {
            return this.analyzerMismatch;
        }

        private boolean unsupportedShape() {
            return this.unsupportedShape;
        }

        private byte[] canonicalPrefixBytes() {
            return Arrays.copyOf(this.canonicalPrefixBytes, this.canonicalPrefixBytes.length);
        }
    }
}

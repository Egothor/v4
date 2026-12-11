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
import org.egothor.kernel.query.execution.ExactTermNormalizationRequest;
import org.egothor.kernel.query.execution.ExactTermNormalizationResult;
import org.egothor.kernel.query.execution.ExactTermNormalizationStatus;
import org.egothor.kernel.query.execution.ExactTermNormalizer;

/**
 * Resident adapter from the G7 exact normalization port to the Gamma analyzer runtime.
 *
 * <p>The adapter performs query-time normalization only. It does not parse ASTs, resolve fields,
 * compute term hashes, inspect lexicons, open posting cursors, or interpret Boolean clauses. Query
 * execution owns those decisions. One serial query binding owns the analyzer plans and workspaces.</p>
 */
final class ResidentExactTermNormalizer implements ExactTermNormalizer {

    private final ResidentQueryAnalyzers analyzers;

    ResidentExactTermNormalizer(final ResidentQueryAnalyzers analyzers) {
        this.analyzers = Objects.requireNonNull(analyzers, "analyzers");
    }

    @Override
    public ExactTermNormalizationResult normalizeExactTerm(final ExactTermNormalizationRequest request) {
        Objects.requireNonNull(request, "request");
        final ResidentQueryAnalyzers.Binding binding;
        try {
            binding = this.analyzers.forDescriptor(request.indexAnalyzer());
        } catch (IllegalArgumentException exception) {
            return ExactTermNormalizationResult.failure(
                    ExactTermNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE);
        }
        final CompiledAnalyzerPlan plan = binding.plan();
        if (!plan.analyzerId().equals(request.indexAnalyzer().analyzerId())) {
            return ExactTermNormalizationResult.failure(
                    ExactTermNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE);
        }
        final byte[] input = request.term().getBytes(StandardCharsets.UTF_8);
        final ExactTermSink sink = new ExactTermSink(request.indexAnalyzer().analyzerId());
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
            return ExactTermNormalizationResult.failure(
                    ExactTermNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE);
        }
        if (sink.count() == 0) {
            return ExactTermNormalizationResult.failure(ExactTermNormalizationStatus.ZERO_TERMS);
        }
        if (sink.count() > 1) {
            return ExactTermNormalizationResult.failure(ExactTermNormalizationStatus.MULTIPLE_TERMS);
        }
        return ExactTermNormalizationResult.success(sink.canonicalTermBytes());
    }

    private static final class ExactTermSink implements WeightedTokenSink {

        private final AnalyzerId expectedAnalyzerId;
        private int count;
        private byte[] canonicalTermBytes;
        private boolean analyzerMismatch;

        private ExactTermSink(final AnalyzerId expectedAnalyzerId) {
            this.expectedAnalyzerId = Objects.requireNonNull(expectedAnalyzerId, "expectedAnalyzerId");
            this.canonicalTermBytes = new byte[0];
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
            if (offset < 0 || length <= 0 || offset > canonicalNormalizedTermBytes.length - length) {
                throw new IndexOutOfBoundsException("Analyzer canonical byte slice is outside the supplied array.");
            }
            this.count++;
            if (this.count == 1) {
                this.canonicalTermBytes = Arrays.copyOfRange(
                        canonicalNormalizedTermBytes,
                        offset,
                        offset + length);
            }
        }

        private int count() {
            if (this.analyzerMismatch) {
                return 2;
            }
            return this.count;
        }

        private byte[] canonicalTermBytes() {
            return Arrays.copyOf(this.canonicalTermBytes, this.canonicalTermBytes.length);
        }
    }
}

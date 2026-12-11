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
import org.egothor.kernel.query.execution.PhraseProximityNormalizationMode;
import org.egothor.kernel.query.execution.PhraseProximityNormalizationRequest;
import org.egothor.kernel.query.execution.PhraseProximityNormalizationResult;
import org.egothor.kernel.query.execution.PhraseProximityNormalizationStatus;
import org.egothor.kernel.query.execution.PhraseProximityNormalizer;

/**
 * Resident adapter from the G8 phrase/proximity normalization port to the Gamma analyzer runtime.
 *
 * <p>The adapter performs query-time normalization only. It does not parse query-string ASTs,
 * resolve fields, compute term hashes, inspect lexicons, open posting or position cursors, verify
 * phrase/proximity relations, or interpret Boolean clauses. Query execution owns those decisions.
 * One serial query binding owns the analyzer plans and workspaces.</p>
 */
final class ResidentPhraseProximityNormalizer implements PhraseProximityNormalizer {

    private final ResidentQueryAnalyzers analyzers;

    ResidentPhraseProximityNormalizer(final ResidentQueryAnalyzers analyzers) {
        this.analyzers = Objects.requireNonNull(analyzers, "analyzers");
    }

    @Override
    public PhraseProximityNormalizationResult normalizePhraseProximity(
            final PhraseProximityNormalizationRequest request) {
        Objects.requireNonNull(request, "request");
        final AnalyzerId targetAnalyzerId = request.indexAnalyzer().analyzerId();
        if (request.mode() == PhraseProximityNormalizationMode.PHRASE
                && isSingleLiteralToken(request.text())) {
            return exactLiteralResult(targetAnalyzerId, request.text());
        }
        final ResidentQueryAnalyzers.Binding binding;
        try {
            binding = this.analyzers.forDescriptor(request.indexAnalyzer());
        } catch (IllegalArgumentException exception) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        final CompiledAnalyzerPlan plan = binding.plan();
        if (!plan.analyzerId().equals(targetAnalyzerId)) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        final byte[] input = request.text().getBytes(StandardCharsets.UTF_8);
        final PhraseProximitySink sink = new PhraseProximitySink(
                targetAnalyzerId,
                request.options().maxRetainedTermsPerPhrase());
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
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        if (sink.analyzerMismatch()) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.ANALYZER_COMPATIBILITY_FAILURE,
                    targetAnalyzerId);
        }
        if (sink.positionLengthUnsupported()) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.POSITION_LENGTH_UNSUPPORTED,
                    targetAnalyzerId);
        }
        if (sink.multipleAlternatives()) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.MULTIPLE_ALTERNATIVES,
                    targetAnalyzerId);
        }
        if (sink.tooManyTerms()) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.TOO_MANY_RETAINED_TERMS,
                    targetAnalyzerId);
        }
        if (sink.count() == 0) {
            return PhraseProximityNormalizationResult.failure(
                    PhraseProximityNormalizationStatus.NO_RETAINED_TERMS,
                    targetAnalyzerId);
        }
        return new PhraseProximityNormalizationResult(
                PhraseProximityNormalizationStatus.SUCCESS,
                targetAnalyzerId,
                sink.canonicalTermBytes(),
                sink.termOffsets(),
                sink.termLengths(),
                false,
                Arrays.copyOf(sink.relativePositions, sink.count));
    }

    private static PhraseProximityNormalizationResult exactLiteralResult(
            final AnalyzerId analyzerId,
            final String text) {
        final byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return PhraseProximityNormalizationResult.success(
                analyzerId,
                bytes,
                new int[] {0},
                new int[] {bytes.length},
                true);
    }

    private static boolean isSingleLiteralToken(final String text) {
        if (text.isEmpty()) {
            return false;
        }
        int offset = 0;
        while (offset < text.length()) {
            final int codePoint = text.codePointAt(offset);
            if (Character.isWhitespace(codePoint)) {
                return false;
            }
            offset += Character.charCount(codePoint);
        }
        return true;
    }

    private static final class PhraseProximitySink implements WeightedTokenSink {

        private static final int INITIAL_TERM_CAPACITY = 4;
        private static final int INITIAL_BYTE_CAPACITY = 64;

        private final AnalyzerId expectedAnalyzerId;
        private final int maxRetainedTerms;
        private byte[] canonicalTermBytes = new byte[INITIAL_BYTE_CAPACITY];
        private int[] termOffsets = new int[INITIAL_TERM_CAPACITY];
        private int[] termLengths = new int[INITIAL_TERM_CAPACITY];
        private int[] relativePositions = new int[INITIAL_TERM_CAPACITY];
        private int firstPosition;
        private int byteCount;
        private int count;
        private boolean analyzerMismatch;
        private boolean positionLengthUnsupported;
        private boolean multipleAlternatives;
        private boolean tooManyTerms;

        private PhraseProximitySink(
                final AnalyzerId expectedAnalyzerId,
                final int maxRetainedTerms) {
            this.expectedAnalyzerId = Objects.requireNonNull(expectedAnalyzerId, "expectedAnalyzerId");
            if (maxRetainedTerms <= 0) {
                throw new IllegalArgumentException("maxRetainedTerms must be positive: " + maxRetainedTerms);
            }
            this.maxRetainedTerms = maxRetainedTerms;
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
                return;
            }
            if (positionLength != 1) {
                this.positionLengthUnsupported = true;
                return;
            }
            if (alternativeCount != 1 || alternativeIndex != 0) {
                this.multipleAlternatives = true;
                return;
            }
            if (offset < 0 || length <= 0 || offset > canonicalNormalizedTermBytes.length - length) {
                throw new IndexOutOfBoundsException("Analyzer canonical byte slice is outside the supplied array.");
            }
            if (this.count >= this.maxRetainedTerms) {
                this.tooManyTerms = true;
                return;
            }
            ensureTermCapacity(this.count + 1);
            ensureByteCapacity(this.byteCount + length);
            if (this.count == 0) {
                this.firstPosition = position;
            }
            this.relativePositions[this.count] = position - this.firstPosition;
            this.termOffsets[this.count] = this.byteCount;
            this.termLengths[this.count] = length;
            System.arraycopy(canonicalNormalizedTermBytes, offset, this.canonicalTermBytes, this.byteCount, length);
            this.byteCount += length;
            this.count++;
        }

        private void ensureTermCapacity(final int required) {
            if (required <= this.termOffsets.length) {
                return;
            }
            int capacity = this.termOffsets.length;
            while (capacity < required) {
                capacity <<= 1;
            }
            this.relativePositions = Arrays.copyOf(this.relativePositions, capacity);
            this.termOffsets = Arrays.copyOf(this.termOffsets, capacity);
            this.termLengths = Arrays.copyOf(this.termLengths, capacity);
        }

        private void ensureByteCapacity(final int required) {
            if (required <= this.canonicalTermBytes.length) {
                return;
            }
            int capacity = this.canonicalTermBytes.length;
            while (capacity < required) {
                capacity <<= 1;
            }
            this.canonicalTermBytes = Arrays.copyOf(this.canonicalTermBytes, capacity);
        }

        private boolean analyzerMismatch() {
            return this.analyzerMismatch;
        }

        private boolean positionLengthUnsupported() {
            return this.positionLengthUnsupported;
        }

        private boolean multipleAlternatives() {
            return this.multipleAlternatives;
        }

        private boolean tooManyTerms() {
            return this.tooManyTerms;
        }

        private int count() {
            return this.count;
        }

        private byte[] canonicalTermBytes() {
            return Arrays.copyOf(this.canonicalTermBytes, this.byteCount);
        }

        private int[] termOffsets() {
            return Arrays.copyOf(this.termOffsets, this.count);
        }

        private int[] termLengths() {
            return Arrays.copyOf(this.termLengths, this.count);
        }
    }
}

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

package org.egothor.kernel.query.execution;

import java.util.Objects;
import org.egothor.kernel.api.scoring.ScoringModel;
import org.egothor.kernel.api.scoring.ScoringOptions;

final class PreparedVirtualScorer {

    private final ScoringModel model;
    private final double inverseDocumentFrequency;
    private final double bm25NumeratorFactor;
    private final double bm25DenominatorBase;
    private final double bm25LengthFactor;

    private PreparedVirtualScorer(
            final ScoringModel model,
            final double inverseDocumentFrequency,
            final double bm25NumeratorFactor,
            final double bm25DenominatorBase,
            final double bm25LengthFactor) {
        this.model = Objects.requireNonNull(model, "model");
        this.inverseDocumentFrequency = inverseDocumentFrequency;
        this.bm25NumeratorFactor = bm25NumeratorFactor;
        this.bm25DenominatorBase = bm25DenominatorBase;
        this.bm25LengthFactor = bm25LengthFactor;
    }

    static PreparedVirtualScorer prepare(
            final ScoringSnapshotContext fieldContext,
            final double documentFrequency) {
        Objects.requireNonNull(fieldContext, "fieldContext");
        if (!fieldContext.prepared()) {
            return null;
        }
        final long fieldDocumentCount = fieldContext.fieldContext().fieldDocumentCount();
        if (fieldDocumentCount <= 0L
                || !Double.isFinite(documentFrequency)
                || documentFrequency < 1.0D
                || documentFrequency > (double) fieldDocumentCount) {
            return null;
        }
        final ScoringOptions options = fieldContext.options();
        final double inverseDocumentFrequency = inverseDocumentFrequency(
                options.model(),
                fieldDocumentCount,
                documentFrequency);
        if (!Double.isFinite(inverseDocumentFrequency)) {
            return null;
        }
        if (options.model() == ScoringModel.BM25) {
            final double k1 = options.bm25K1();
            final double b = options.bm25B();
            return new PreparedVirtualScorer(
                    options.model(),
                    inverseDocumentFrequency,
                    k1 + 1.0D,
                    k1 * (1.0D - b),
                    k1 * b / fieldContext.fieldContext().averageFieldLength());
        }
        if (options.model() == ScoringModel.TF_IDF) {
            return new PreparedVirtualScorer(options.model(), inverseDocumentFrequency, 0.0D, 0.0D, 0.0D);
        }
        return null;
    }

    private static double inverseDocumentFrequency(
            final ScoringModel model,
            final long fieldDocumentCount,
            final double documentFrequency) {
        return switch (model) {
            case BM25 -> Math.log(
                    ((double) fieldDocumentCount - documentFrequency + 0.5D)
                            / (documentFrequency + 0.5D));
            case TF_IDF -> Math.log((double) fieldDocumentCount / documentFrequency);
            case BOOLEAN_FILTER -> Double.NaN;
        };
    }

    double score(final int termFrequency, final int documentFieldLength) {
        if (termFrequency <= 0) {
            throw new IllegalArgumentException("termFrequency must be positive: " + termFrequency);
        }
        if (this.model == ScoringModel.BM25) {
            if (documentFieldLength <= 0) {
                throw new IllegalArgumentException(
                        "documentFieldLength must be positive for BM25: " + documentFieldLength);
            }
            final double denominator = (double) termFrequency
                    + this.bm25DenominatorBase
                    + this.bm25LengthFactor * (double) documentFieldLength;
            final double score = this.inverseDocumentFrequency
                    * (((double) termFrequency * this.bm25NumeratorFactor) / denominator);
            if (ScalarScoreStatus.classify(score) == ScalarScoreStatus.NAN) {
                throw new ArithmeticException("BM25 virtual-term score evaluated to NaN.");
            }
            return score;
        }
        final double score = (1.0D + Math.log((double) termFrequency)) * this.inverseDocumentFrequency;
        if (ScalarScoreStatus.classify(score) == ScalarScoreStatus.NAN) {
            throw new ArithmeticException("TF-IDF virtual-term score evaluated to NaN.");
        }
        return score;
    }
}

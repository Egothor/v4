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

package org.egothor.server.internal.document;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.query.BooleanClause;
import org.egothor.kernel.api.query.BooleanQuery;
import org.egothor.kernel.api.query.ConjunctionQuery;
import org.egothor.kernel.api.query.DisjunctionQuery;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.MatchAllQuery;
import org.egothor.kernel.api.query.Query;

/**
 * Bounded validator for public kernel {@link Query} DTOs accepted by T11 delete-by-query.
 */
final class DocumentMutationQueryBounds {

    private DocumentMutationQueryBounds() {
    }

    static DocumentMutationFailureReason validate(final Query query, final DocumentMutationLimits limits) {
        Objects.requireNonNull(query, "query");
        Objects.requireNonNull(limits, "limits");
        final QueryMetrics metrics;
        try {
            metrics = inspect(query, 1, limits);
        } catch (final ArithmeticException exception) {
            return DocumentMutationFailureReason.PAYLOAD_TOO_LARGE;
        }
        if (!metrics.supported()) {
            return DocumentMutationFailureReason.VALIDATION_FAILED;
        }
        if (metrics.nodeCount() > limits.maxQueryNodeCount()
                || metrics.depth() > limits.maxQueryDepth()
                || metrics.shapeBytes() > limits.maxQueryShapeBytes()) {
            return DocumentMutationFailureReason.PAYLOAD_TOO_LARGE;
        }
        return null;
    }

    private static QueryMetrics inspect(
            final Query query,
            final int depth,
            final DocumentMutationLimits limits) {
        if (depth > limits.maxQueryDepth()) {
            return new QueryMetrics(true, 1, depth, 0);
        }
        if (query instanceof ExactTermQuery || query instanceof MatchAllQuery) {
            return new QueryMetrics(true, 1, depth, 32);
        }
        if (query instanceof ConjunctionQuery conjunction) {
            return inspectChildren(conjunction.children(), depth, limits);
        }
        if (query instanceof DisjunctionQuery disjunction) {
            return inspectChildren(disjunction.children(), depth, limits);
        }
        if (query instanceof BooleanQuery booleanQuery) {
            return inspectBoolean(booleanQuery.clauses(), depth, limits);
        }
        return new QueryMetrics(false, 1, depth, 0);
    }

    private static QueryMetrics inspectChildren(
            final List<Query> children,
            final int depth,
            final DocumentMutationLimits limits) {
        long nodes = 1L;
        long shapeBytes = 16L;
        int maxDepth = depth;
        boolean supported = true;
        for (final Query child : children) {
            final QueryMetrics childMetrics = inspect(child, depth + 1, limits);
            nodes = Math.addExact(nodes, childMetrics.nodeCount());
            shapeBytes = Math.addExact(shapeBytes, childMetrics.shapeBytes());
            maxDepth = Math.max(maxDepth, childMetrics.depth());
            supported &= childMetrics.supported();
        }
        return new QueryMetrics(supported, nodes, maxDepth, shapeBytes);
    }

    private static QueryMetrics inspectBoolean(
            final List<BooleanClause> clauses,
            final int depth,
            final DocumentMutationLimits limits) {
        long nodes = 1L;
        long shapeBytes = 16L;
        int maxDepth = depth;
        boolean supported = true;
        for (final BooleanClause clause : clauses) {
            final QueryMetrics childMetrics = inspect(clause.query(), depth + 1, limits);
            nodes = Math.addExact(nodes, childMetrics.nodeCount());
            shapeBytes = Math.addExact(shapeBytes, childMetrics.shapeBytes() + 4L);
            maxDepth = Math.max(maxDepth, childMetrics.depth());
            supported &= childMetrics.supported();
        }
        return new QueryMetrics(supported, nodes, maxDepth, shapeBytes);
    }

    private record QueryMetrics(boolean supported, long nodeCount, int depth, long shapeBytes) {
    }
}

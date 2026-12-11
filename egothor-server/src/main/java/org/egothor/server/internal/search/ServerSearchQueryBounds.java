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

package org.egothor.server.internal.search;

import org.egothor.kernel.api.query.BooleanClause;
import org.egothor.kernel.api.query.BooleanQuery;
import org.egothor.kernel.api.query.ConjunctionQuery;
import org.egothor.kernel.api.query.DisjunctionQuery;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.MatchAllQuery;
import org.egothor.kernel.api.query.PrefixQuery;
import org.egothor.kernel.api.query.Query;
import org.egothor.kernel.api.query.TermRangeQuery;
import org.egothor.kernel.api.query.WildcardQuery;

/**
 * Bounds inspector over public kernel {@link Query} DTOs.
 */
final class ServerSearchQueryBounds {

    private ServerSearchQueryBounds() {
        throw new AssertionError("No instances of ServerSearchQueryBounds are allowed.");
    }

    static ServerSearchFailureReason validate(final Query query, final ServerSearchLimits limits) {
        final QueryShape shape = inspect(query, limits, 1);
        if (shape.failureReason() != null) {
            return shape.failureReason();
        }
        if (shape.nodeCount() > limits.maxQueryNodeCount()
                || shape.binaryBytes() > limits.maxQueryBinaryBytes()) {
            return ServerSearchFailureReason.QUERY_TOO_LARGE;
        }
        return null;
    }

    static ServerSearchFailureReason validateSupportedForSearch(final Query query) {
        if (query instanceof TermRangeQuery || query instanceof MatchAllQuery) {
            return ServerSearchFailureReason.QUERY_UNSUPPORTED;
        }
        if (query instanceof BooleanQuery booleanQuery) {
            for (final BooleanClause clause : booleanQuery.clauses()) {
                final ServerSearchFailureReason failure = validateSupportedForSearch(clause.query());
                if (failure != null) {
                    return failure;
                }
            }
        } else if (query instanceof ConjunctionQuery conjunctionQuery) {
            for (final Query child : conjunctionQuery.children()) {
                final ServerSearchFailureReason failure = validateSupportedForSearch(child);
                if (failure != null) {
                    return failure;
                }
            }
        } else if (query instanceof DisjunctionQuery disjunctionQuery) {
            for (final Query child : disjunctionQuery.children()) {
                final ServerSearchFailureReason failure = validateSupportedForSearch(child);
                if (failure != null) {
                    return failure;
                }
            }
        }
        return null;
    }

    private static QueryShape inspect(
            final Query query,
            final ServerSearchLimits limits,
            final int depth) {
        if (depth > limits.maxQueryDepth()) {
            return QueryShape.failed(ServerSearchFailureReason.QUERY_TOO_LARGE);
        }
        if (query instanceof ExactTermQuery) {
            return new QueryShape(1, 0, null);
        }
        if (query instanceof PrefixQuery prefixQuery) {
            return new QueryShape(1, prefixQuery.normalizedPrefix().length, null);
        }
        if (query instanceof WildcardQuery wildcardQuery) {
            return new QueryShape(1, wildcardQuery.normalizedPattern().length, null);
        }
        if (query instanceof TermRangeQuery rangeQuery) {
            return new QueryShape(
                    1,
                    rangeQuery.lowerInclusive().length + rangeQuery.upperExclusive().length,
                    null);
        }
        if (query instanceof MatchAllQuery) {
            return new QueryShape(1, 0, null);
        }
        if (query instanceof BooleanQuery booleanQuery) {
            QueryShape aggregate = new QueryShape(1, 0, null);
            for (final BooleanClause clause : booleanQuery.clauses()) {
                aggregate = aggregate.plus(inspect(clause.query(), limits, depth + 1));
                if (aggregate.failureReason() != null) {
                    return aggregate;
                }
            }
            return aggregate;
        }
        if (query instanceof ConjunctionQuery conjunctionQuery) {
            return inspectChildren(conjunctionQuery.children(), limits, depth);
        }
        if (query instanceof DisjunctionQuery disjunctionQuery) {
            return inspectChildren(disjunctionQuery.children(), limits, depth);
        }
        return QueryShape.failed(ServerSearchFailureReason.QUERY_UNSUPPORTED);
    }

    private static QueryShape inspectChildren(
            final java.util.List<Query> children,
            final ServerSearchLimits limits,
            final int depth) {
        QueryShape aggregate = new QueryShape(1, 0, null);
        for (final Query child : children) {
            aggregate = aggregate.plus(inspect(child, limits, depth + 1));
            if (aggregate.failureReason() != null) {
                return aggregate;
            }
        }
        return aggregate;
    }

    private record QueryShape(
            long nodeCount,
            long binaryBytes,
            ServerSearchFailureReason failureReason) {

        static QueryShape failed(final ServerSearchFailureReason reason) {
            return new QueryShape(0, 0, reason);
        }

        QueryShape plus(final QueryShape other) {
            if (failureReason != null) {
                return this;
            }
            if (other.failureReason != null) {
                return other;
            }
            return new QueryShape(
                    nodeCount + other.nodeCount,
                    binaryBytes + other.binaryBytes,
                    null);
        }
    }
}

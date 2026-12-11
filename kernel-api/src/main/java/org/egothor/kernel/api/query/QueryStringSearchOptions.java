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

package org.egothor.kernel.api.query;

import java.util.Objects;

/**
 * Immutable options for public query-string search.
 *
 * <p>These options apply only to public query-string entry points such as
 * {@code search(String, int, SearchOptions)}. They do not alter pre-bound
 * {@link ExactTermQuery}, direct {@link PrefixQuery}, or supported wildcard search requests.
 * Instances are immutable, thread-safe, resource-free, and may be reused across requests.</p>
 *
 * <p>The default field name is explicit configuration. The empty default field name means that no
 * default query field is configured; an unscoped query-string term must then fail closed with
 * diagnostics instead of silently selecting a field. Recovering parse execution is disabled by
 * default. Enabling it permits the query execution layer to use the parser's deterministic
 * recovering mode, but it does not make unsupported AST shapes executable.</p>
 *
 * @param defaultFieldName explicit default field name for unscoped terms, or the empty string when
 *        no default field is configured
 * @param recoveredParseExecutionEnabled whether query-string execution may use recovering parser
 *        mode
 */
public record QueryStringSearchOptions(
        String defaultFieldName,
        boolean recoveredParseExecutionEnabled) {

    private static final QueryStringSearchOptions DEFAULTS = new QueryStringSearchOptions("", false);

    /**
     * Creates validated query-string search options.
     *
     * @param defaultFieldName explicit default field name, or the empty string for no configured
     *        default field
     * @param recoveredParseExecutionEnabled whether recovering parse execution is enabled
     * @throws NullPointerException if {@code defaultFieldName} is {@code null}
     * @throws IllegalArgumentException if {@code defaultFieldName} is blank but not empty
     */
    public QueryStringSearchOptions {
        defaultFieldName = Objects.requireNonNull(defaultFieldName, "defaultFieldName");
        if (!defaultFieldName.isEmpty() && defaultFieldName.isBlank()) {
            throw new IllegalArgumentException("defaultFieldName must be empty or non-blank.");
        }
    }

    /**
     * Returns default strict query-string options with no default field configured.
     *
     * @return immutable default query-string search options
     */
    public static QueryStringSearchOptions defaults() {
        return DEFAULTS;
    }

    /**
     * Returns strict query-string options for the supplied default field.
     *
     * @param defaultFieldName explicit default field name; must be non-empty and non-blank
     * @return immutable strict options
     * @throws NullPointerException if {@code defaultFieldName} is {@code null}
     * @throws IllegalArgumentException if {@code defaultFieldName} is empty or blank
     */
    public static QueryStringSearchOptions strictDefaultField(final String defaultFieldName) {
        return new QueryStringSearchOptions(requireConfiguredField(defaultFieldName), false);
    }

    /**
     * Returns recovering query-string options for the supplied default field.
     *
     * @param defaultFieldName explicit default field name; must be non-empty and non-blank
     * @return immutable recovering options
     * @throws NullPointerException if {@code defaultFieldName} is {@code null}
     * @throws IllegalArgumentException if {@code defaultFieldName} is empty or blank
     */
    public static QueryStringSearchOptions recoveringDefaultField(final String defaultFieldName) {
        return new QueryStringSearchOptions(requireConfiguredField(defaultFieldName), true);
    }

    /**
     * Returns whether a default query field is configured.
     *
     * @return {@code true} when {@link #defaultFieldName()} is non-empty
     */
    public boolean hasDefaultFieldName() {
        return !this.defaultFieldName.isEmpty();
    }

    /**
     * Returns a copy with the supplied default query field.
     *
     * @param newDefaultFieldName explicit default field name; must be non-empty and non-blank
     * @return immutable copy with the supplied default field
     * @throws NullPointerException if {@code newDefaultFieldName} is {@code null}
     * @throws IllegalArgumentException if {@code newDefaultFieldName} is empty or blank
     */
    public QueryStringSearchOptions withDefaultFieldName(final String newDefaultFieldName) {
        return new QueryStringSearchOptions(
                requireConfiguredField(newDefaultFieldName),
                this.recoveredParseExecutionEnabled);
    }

    /**
     * Returns a copy with recovering parse execution enabled or disabled.
     *
     * @param enabled whether recovering parse execution is enabled
     * @return immutable copy with the supplied recovery policy
     */
    public QueryStringSearchOptions withRecoveredParseExecutionEnabled(final boolean enabled) {
        return new QueryStringSearchOptions(this.defaultFieldName, enabled);
    }

    private static String requireConfiguredField(final String fieldName) {
        final String value = Objects.requireNonNull(fieldName, "fieldName");
        if (value.isEmpty() || value.isBlank()) {
            throw new IllegalArgumentException("fieldName must be non-empty and non-blank.");
        }
        return value;
    }
}

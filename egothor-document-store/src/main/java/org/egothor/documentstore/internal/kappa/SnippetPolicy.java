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
 * Bounded policy for deterministic snippet and description selection.
 *
 * @param maxSnippetsPerRequest maximum snippets returned for one request
 * @param maxSnippetsPerField maximum snippets returned for one projection field
 * @param maxSnippetCharacters maximum characters in one snippet window
 * @param contextCharactersBefore preferred context before a token match
 * @param contextCharactersAfter preferred context after a token match
 * @param maxSelectedTokens maximum selected tokens accepted by one request
 * @param maxInputFields maximum projection fields inspected by one request
 * @param maxFieldTextCharacters maximum characters considered from one projection field
 * @param maxTotalInspectedCharacters maximum characters inspected across all fields
 * @param maxDescriptionCharacters maximum characters in a generated description
 * @param mergeNearbyMatches whether overlapping windows are suppressed as merged
 * @param suppressDuplicateSnippets whether duplicate snippet text is suppressed
 * @param allowDescriptionWithoutTokens whether a request without selected tokens may produce a description
 * @param allowDescriptionFallbackOnNoMatch whether a no-match request may produce a description
 * @param matchMode selected-token matching mode
 */
record SnippetPolicy(
        int maxSnippetsPerRequest,
        int maxSnippetsPerField,
        int maxSnippetCharacters,
        int contextCharactersBefore,
        int contextCharactersAfter,
        int maxSelectedTokens,
        int maxInputFields,
        int maxFieldTextCharacters,
        int maxTotalInspectedCharacters,
        int maxDescriptionCharacters,
        boolean mergeNearbyMatches,
        boolean suppressDuplicateSnippets,
        boolean allowDescriptionWithoutTokens,
        boolean allowDescriptionFallbackOnNoMatch,
        SnippetMatchMode matchMode) {

    static final int DEFAULT_MAX_SNIPPETS_PER_REQUEST = 5;
    static final int DEFAULT_MAX_SNIPPETS_PER_FIELD = 2;
    static final int DEFAULT_MAX_SNIPPET_CHARACTERS = 160;
    static final int DEFAULT_CONTEXT_BEFORE = 48;
    static final int DEFAULT_CONTEXT_AFTER = 64;
    static final int DEFAULT_MAX_SELECTED_TOKENS = 8;
    static final int DEFAULT_MAX_INPUT_FIELDS = 16;
    static final int DEFAULT_MAX_FIELD_TEXT_CHARACTERS = 16_384;
    static final int DEFAULT_MAX_TOTAL_INSPECTED_CHARACTERS = 65_536;
    static final int DEFAULT_MAX_DESCRIPTION_CHARACTERS = 240;

    SnippetPolicy {
        maxSnippetsPerRequest = requirePositive(maxSnippetsPerRequest, "maxSnippetsPerRequest");
        maxSnippetsPerField = requirePositive(maxSnippetsPerField, "maxSnippetsPerField");
        maxSnippetCharacters = requirePositive(maxSnippetCharacters, "maxSnippetCharacters");
        contextCharactersBefore = requireNonNegative(contextCharactersBefore, "contextCharactersBefore");
        contextCharactersAfter = requireNonNegative(contextCharactersAfter, "contextCharactersAfter");
        maxSelectedTokens = requirePositive(maxSelectedTokens, "maxSelectedTokens");
        maxInputFields = requirePositive(maxInputFields, "maxInputFields");
        maxFieldTextCharacters = requirePositive(maxFieldTextCharacters, "maxFieldTextCharacters");
        maxTotalInspectedCharacters = requirePositive(maxTotalInspectedCharacters, "maxTotalInspectedCharacters");
        maxDescriptionCharacters = requirePositive(maxDescriptionCharacters, "maxDescriptionCharacters");
        matchMode = java.util.Objects.requireNonNull(matchMode, "matchMode");
    }

    static SnippetPolicy defaults() {
        return new SnippetPolicy(
                DEFAULT_MAX_SNIPPETS_PER_REQUEST,
                DEFAULT_MAX_SNIPPETS_PER_FIELD,
                DEFAULT_MAX_SNIPPET_CHARACTERS,
                DEFAULT_CONTEXT_BEFORE,
                DEFAULT_CONTEXT_AFTER,
                DEFAULT_MAX_SELECTED_TOKENS,
                DEFAULT_MAX_INPUT_FIELDS,
                DEFAULT_MAX_FIELD_TEXT_CHARACTERS,
                DEFAULT_MAX_TOTAL_INSPECTED_CHARACTERS,
                DEFAULT_MAX_DESCRIPTION_CHARACTERS,
                true,
                true,
                true,
                true,
                SnippetMatchMode.EXACT_CASE_INSENSITIVE);
    }

    private static int requirePositive(final int value, final String fieldName) {
        if (value <= 0) {
            throw new IllegalArgumentException(fieldName + " must be positive.");
        }
        return value;
    }

    private static int requireNonNegative(final int value, final String fieldName) {
        if (value < 0) {
            throw new IllegalArgumentException(fieldName + " must be non-negative.");
        }
        return value;
    }
}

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

package org.egothor.kernel.analysis.markup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.Test;

final class MarkupExtractionContractsTest {

    private static final MarkupResourceLimits SMALL_LIMITS = new MarkupResourceLimits(
            64L,
            64,
            4,
            32,
            8,
            16,
            2,
            1,
            8);

    @Test
    void resourceLimitsAcceptDefaultsAndRejectUnsafeValues() {
        final MarkupResourceLimits defaults = MarkupResourceLimits.defaults();

        assertTrue(defaults.maxInputBytes() > 0L);
        assertTrue(defaults.maxExtractedChars() > 0);
        assertTrue(defaults.maxFieldValueCount() > 0);
        assertTrue(defaults.maxDiagnostics() > 0);

        assertThrows(IllegalArgumentException.class, () -> new MarkupResourceLimits(
                0L, 1, 1, 1, 1, 1, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new MarkupResourceLimits(
                1L, -1, 1, 1, 1, 1, 1, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> new MarkupResourceLimits(
                1L, 1, 1, 1, 1, 1, 1, -1, 1));

        final MarkupResourceLimits explicit = new MarkupResourceLimits(
                128L, 128, 8, 64, 16, 32, 4, 0, 1);
        assertEquals(128L, explicit.maxInputBytes());
        assertEquals(0, explicit.maxMalformedRecoveryEvents());
    }

    @Test
    void malformedPolicyHasFailClosedDefaultAndExplicitDegradedMode() {
        final MarkupExtractionProfile profile = MarkupExtractionProfile.strictDefaults(
                "literal-fixture",
                "1");

        assertEquals(MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED, profile.malformedInputPolicy());
        assertEquals(MarkupMalformedInputPolicy.BOUNDED_DEGRADED,
                MarkupMalformedInputPolicy.valueOf("BOUNDED_DEGRADED"));
    }

    @Test
    void extractionResultDefensivelyCopiesCallerOwnedLists() {
        final List<ExtractedMarkupValue> values = new ArrayList<>();
        values.add(value("title", "One", MarkupZoneKind.HEADING));
        final List<MarkupDiagnostic> diagnostics = new ArrayList<>();
        diagnostics.add(diagnostic("first"));

        final ExtractedMarkupDocument document = ExtractedMarkupDocument.bounded(
                values,
                MarkupDiagnostics.bounded(diagnostics, SMALL_LIMITS),
                SMALL_LIMITS);

        values.add(value("body", "Two", MarkupZoneKind.BODY));
        diagnostics.add(diagnostic("second"));

        assertEquals(1, document.values().size());
        assertEquals(1, document.diagnostics().size());
        assertThrows(UnsupportedOperationException.class,
                () -> document.values().add(value("body", "Three", MarkupZoneKind.BODY)));
        assertThrows(UnsupportedOperationException.class,
                () -> document.diagnostics().all().add(diagnostic("third")));
    }

    @Test
    void diagnosticsAreBoundedAndSafe() {
        final List<MarkupDiagnostic> diagnostics = List.of(
                diagnostic("first"),
                diagnostic("second"),
                diagnostic("third"));

        final MarkupDiagnostics bounded = MarkupDiagnostics.bounded(diagnostics, SMALL_LIMITS);

        assertEquals(2, bounded.size());
        assertEquals(1, bounded.discardedDiagnosticCount());
        assertEquals("first", bounded.all().get(0).message());
        assertThrows(IllegalArgumentException.class, () -> new MarkupDiagnostic(
                MarkupDiagnosticCode.MALFORMED_INPUT,
                MarkupDiagnosticSeverity.ERROR,
                "raw\nsource",
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET));
    }

    @Test
    void diagnosticsAreCopiedOnlyUpToRetainedLimit() {
        final MarkupDiagnostics bounded = MarkupDiagnostics.bounded(new GuardedDiagnosticList(), SMALL_LIMITS);

        assertEquals(2, bounded.size());
        assertEquals(3, bounded.discardedDiagnosticCount());
        assertEquals("first", bounded.all().get(0).message());
        assertEquals("second", bounded.all().get(1).message());
    }

    @Test
    void extractedDocumentsAreLimitsAware() {
        final List<ExtractedMarkupValue> tooManyValues = List.of(
                value("one", "1", MarkupZoneKind.BODY),
                value("two", "2", MarkupZoneKind.BODY),
                value("three", "3", MarkupZoneKind.BODY),
                value("four", "4", MarkupZoneKind.BODY),
                value("five", "5", MarkupZoneKind.BODY));
        assertThrows(IllegalArgumentException.class, () -> ExtractedMarkupDocument.bounded(
                tooManyValues,
                MarkupDiagnostics.empty(),
                SMALL_LIMITS));

        final ExtractedMarkupValue tooLong = value("body", "a".repeat(33), MarkupZoneKind.BODY);
        assertThrows(IllegalArgumentException.class, () -> ExtractedMarkupDocument.bounded(
                List.of(tooLong),
                MarkupDiagnostics.empty(),
                SMALL_LIMITS));
    }

    @Test
    void literalFixturePreservesDeterministicFieldValueOrdering() {
        final LiteralMarkupExtractor extractor = new LiteralMarkupExtractor(List.of(
                value("title", "Heading", MarkupZoneKind.HEADING),
                value("body", "Body", MarkupZoneKind.BODY)));

        final ExtractedMarkupDocument document = extractor.extract(
                new MarkupExtractionInput("fixture", "<h1>Not parsed</h1>"),
                MarkupExtractionProfile.strictDefaults("literal-fixture", "1"));

        assertEquals("title", document.values().get(0).fieldName());
        assertEquals("body", document.values().get(1).fieldName());
        assertEquals("Heading", document.values().get(0).text());
        assertEquals("Body", document.values().get(1).text());
        assertTrue(document.diagnostics().isEmpty());
    }

    @Test
    void literalFixtureObeysResourceLimitsWithoutPretendingToParseMarkup() {
        final LiteralMarkupExtractor extractor = new LiteralMarkupExtractor(List.of(
                value("body", "literal output", MarkupZoneKind.BODY)));
        final MarkupExtractionProfile profile = new MarkupExtractionProfile(
                "literal-fixture",
                "1",
                SMALL_LIMITS,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                false,
                true,
                Map.of());

        final ExtractedMarkupDocument document = extractor.extract(
                new MarkupExtractionInput("fixture", "<h1>Title</h1>"),
                profile);

        assertEquals("literal output", document.values().get(0).text());
        assertFalse(document.values().get(0).text().contains("Title"));
        assertThrows(IllegalArgumentException.class, () -> extractor.extract(
                new MarkupExtractionInput("fixture", "a".repeat(65)),
                profile));
    }

    @Test
    void inputUtf8LengthDoesNotRequireAsciiOnlySource() {
        assertEquals(3L, new MarkupExtractionInput("fixture", "abc").sourceUtf8ByteLength());
        assertEquals(2L, new MarkupExtractionInput("fixture", "ě").sourceUtf8ByteLength());
        assertEquals(4L, new MarkupExtractionInput("fixture", "\uD83D\uDE00").sourceUtf8ByteLength());
    }

    @Test
    void profileIdentityFingerprintIsDeterministicAndOptionSensitive() {
        final MarkupExtractionProfile left = new MarkupExtractionProfile(
                "baseline-markup",
                "1",
                SMALL_LIMITS,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                true,
                true,
                Map.of("zone-policy", "coarse", "entity-policy", "decode-safe"));
        final MarkupExtractionProfile right = new MarkupExtractionProfile(
                "baseline-markup",
                "1",
                SMALL_LIMITS,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                true,
                true,
                Map.of("entity-policy", "decode-safe", "zone-policy", "coarse"));
        final MarkupExtractionProfile changed = new MarkupExtractionProfile(
                "baseline-markup",
                "1",
                SMALL_LIMITS,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                true,
                true,
                Map.of("zone-policy", "fine", "entity-policy", "decode-safe"));

        assertEquals(left.identityFingerprint(), right.identityFingerprint());
        assertNotEquals(left.identityFingerprint(), changed.identityFingerprint());
        assertTrue(left.identityFingerprint().startsWith("sha256:"));
    }

    @Test
    void profileOptionsAreCountBounded() {
        final Map<String, String> options = new ConcurrentHashMap<>();
        for (int index = 0; index < 65; index++) {
            options.put("option-" + index, "value");
        }

        assertThrows(IllegalArgumentException.class, () -> new MarkupExtractionProfile(
                "baseline-markup",
                "1",
                SMALL_LIMITS,
                MarkupMalformedInputPolicy.STRICT_FAIL_CLOSED,
                true,
                true,
                options));
    }

    private static ExtractedMarkupValue value(
            final String fieldName,
            final String text,
            final MarkupZoneKind zoneKind) {
        return new ExtractedMarkupValue(
                fieldName,
                text,
                zoneKind,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
    }

    private static MarkupDiagnostic diagnostic(final String message) {
        return new MarkupDiagnostic(
                MarkupDiagnosticCode.GENERIC,
                MarkupDiagnosticSeverity.INFO,
                message,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET,
                ExtractedMarkupValue.UNKNOWN_SOURCE_OFFSET);
    }

    private static final class LiteralMarkupExtractor implements DocumentMarkupExtractor {

        private final List<ExtractedMarkupValue> values;

        LiteralMarkupExtractor(final List<ExtractedMarkupValue> values) {
            this.values = List.copyOf(values);
        }

        @Override
        public ExtractedMarkupDocument extract(
                final MarkupExtractionInput input,
                final MarkupExtractionProfile profile) {
            if (input.sourceUtf8ByteLength() > profile.resourceLimits().maxInputBytes()) {
                throw new IllegalArgumentException("source input exceeds maxInputBytes.");
            }
            if (this.values.size() > profile.resourceLimits().maxFieldValueCount()) {
                throw new IllegalArgumentException("extracted value count exceeds maxFieldValueCount.");
            }
            int totalChars = 0;
            for (ExtractedMarkupValue value : this.values) {
                if (value.text().length() > profile.resourceLimits().maxFieldValueChars()) {
                    throw new IllegalArgumentException("extracted value exceeds maxFieldValueChars.");
                }
                totalChars += value.text().length();
                if (totalChars > profile.resourceLimits().maxExtractedChars()) {
                    throw new IllegalArgumentException("extracted text exceeds maxExtractedChars.");
                }
            }
            return ExtractedMarkupDocument.bounded(this.values, MarkupDiagnostics.empty(), profile.resourceLimits());
        }
    }

    private static final class GuardedDiagnosticList extends AbstractList<MarkupDiagnostic> {

        @Override
        public MarkupDiagnostic get(final int index) {
            if (index == 0) {
                return diagnostic("first");
            }
            if (index == 1) {
                return diagnostic("second");
            }
            throw new AssertionError("diagnostic beyond retained limit was read");
        }

        @Override
        public int size() {
            return 5;
        }
    }
}

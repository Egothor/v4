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

package org.egothor.server.internal.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for the T9 pipeline registry store and codec.
 */
final class PipelineRegistryStoreTest {

    private static final Instant NOW = Instant.parse("2026-06-04T12:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @TempDir
    private Path temporaryDirectory;

    @Test
    void initializeIfAbsentCreatesBuiltInsAndRoundTrips() {
        final PipelineRegistryStore store = new PipelineRegistryStore(temporaryDirectory, CLOCK);
        final PipelineComponentRegistry components = PipelineComponentRegistry.defaults();

        final PipelineRegistrySnapshot snapshot = store.initializeIfAbsent(components);
        final PipelineRegistrySnapshot loaded = store.load(components);

        assertTrue(Files.isRegularFile(store.registryFile()));
        assertEquals(snapshot, loaded);
        assertEquals(0L, loaded.sequence());
        assertEquals(List.of("lowercase-text", "plain-text-default"),
                loaded.templates().stream().map(PipelineTemplateRecord::pipelineId).toList());
        for (final PipelineTemplateRecord template : loaded.templates()) {
            assertEquals(PipelineTemplateState.ACTIVE, template.version(1).state());
            assertEquals(template.version(1).descriptor().fingerprint(), template.version(1).descriptorFingerprint());
        }
    }

    @Test
    void deterministicSerializationAndChecksumValidationWork() {
        final PipelineRegistryCodec codec = new PipelineRegistryCodec();
        final PipelineRegistrySnapshot first = new PipelineRegistrySnapshot(
                "preg-11111111-1111-1111-1111-111111111111",
                7L,
                List.of(template("zeta-pipe"), template("alpha-pipe")));
        final PipelineRegistrySnapshot second = new PipelineRegistrySnapshot(
                "preg-11111111-1111-1111-1111-111111111111",
                7L,
                List.of(template("alpha-pipe"), template("zeta-pipe")));

        final String encoded = codec.encode(first);

        assertEquals(encoded, codec.encode(second));
        assertEquals(second, codec.decode(encoded));
        assertTrue(encoded.contains("\"checksum\":\"sha256:"));
        assertThrows(PipelineRegistryFormatException.class, () -> codec.decode(encoded.replace("alpha-pipe", "omega-pipe")));
    }

    @Test
    void unsupportedVersionUnknownFieldMalformedJsonAndUnicodeFailClosed() throws IOException {
        final PipelineRegistryStore store = new PipelineRegistryStore(temporaryDirectory, CLOCK);
        final PipelineComponentRegistry components = PipelineComponentRegistry.defaults();
        store.initializeIfAbsent(components);
        final String content = Files.readString(store.registryFile(), StandardCharsets.UTF_8);

        Files.writeString(store.registryFile(), content.replace("\"version\":1", "\"version\":0"), StandardCharsets.UTF_8);
        assertThrows(PipelineRegistryFormatException.class, () -> store.load(components));

        Files.writeString(store.registryFile(), "{not-json}", StandardCharsets.UTF_8);
        assertThrows(PipelineRegistryFormatException.class, () -> store.load(components));

        assertThrows(PipelineRegistryFormatException.class, () -> new PipelineRegistryCodec().decode(
                content.replace("\"payload\":{", "\"unexpected\":\"value\",\"payload\":{")));
        assertThrows(PipelineRegistryFormatException.class, () -> PipelineDescriptor.create(
                "bad-\uD800",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of()));
    }

    @Test
    void temporaryRegistryFilesAreIgnoredAsActiveState() throws IOException {
        final PipelineRegistryStore store = new PipelineRegistryStore(temporaryDirectory, CLOCK);
        final PipelineComponentRegistry components = PipelineComponentRegistry.defaults();
        final PipelineRegistrySnapshot active = store.initializeIfAbsent(components);
        final Path temporaryRegistry = temporaryDirectory.resolve("pipelines/pipeline-registry-ignored.tmp");

        Files.writeString(temporaryRegistry, "{not-active}", StandardCharsets.UTF_8);

        assertEquals(active, store.load(components));
    }

    @Test
    void staleSequenceDuplicateVersionsAndInvalidDescriptorFailClosed() {
        final PipelineRegistryStore store = new PipelineRegistryStore(temporaryDirectory, CLOCK);
        final PipelineComponentRegistry components = PipelineComponentRegistry.defaults();
        final PipelineRegistrySnapshot initial = store.initializeIfAbsent(components);
        final PipelineRegistrySnapshot stored = store.store(initial.withTemplate(template("custom-pipe")), components);

        assertThrows(PipelineRegistryFormatException.class,
                () -> store.store(initial.withTemplate(template("second-pipe")), components));
        assertEquals(stored, store.load(components));
        assertThrows(PipelineRegistryFormatException.class, () -> new PipelineTemplateRecord(
                "duplicate-pipe",
                "Duplicate",
                "",
                List.of(PipelineTemplateVersion.draft(1, plainDescriptor(), NOW),
                        PipelineTemplateVersion.draft(1, lowercaseDescriptor("duplicate"), NOW))));
        assertThrows(PipelineRegistryFormatException.class, () -> components.validateDescriptor(PipelineDescriptor.create(
                "unknown component",
                "plain-text",
                List.of(),
                List.of("missing-filter"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of())));
        assertThrows(PipelineRegistryFormatException.class, () -> components.validateDescriptor(PipelineDescriptor.create(
                "unknown option",
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of("lowercase.unsafe-class", "example.Evil"))));
    }

    @Test
    void descriptorFingerprintChangesForSemanticFields() {
        final PipelineDescriptor base = plainDescriptor();
        final PipelineDescriptor renamed = PipelineDescriptor.create(
                "plain-text-renamed",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        final PipelineDescriptor lower = lowercaseDescriptor("lowercase-field-change");

        assertNotEquals(base.fingerprint(), renamed.fingerprint());
        assertNotEquals(base.fingerprint(), lower.fingerprint());
        assertFalse(base.toString().contains("password"));
    }

    @Test
    void descriptorSizeAndOptionBoundsFailClosed() {
        final LinkedHashMap<String, String> tooManyOptions = new LinkedHashMap<>();
        for (int index = 0; index <= PipelineValidation.MAX_OPTION_COUNT; index++) {
            tooManyOptions.put("plain-text.opt" + index, "value");
        }
        assertThrows(PipelineRegistryFormatException.class, () -> descriptorWithOptions(tooManyOptions));

        assertThrows(PipelineRegistryFormatException.class, () -> descriptorWithOptions(Map.of(
                "plain-text.opt", "a".repeat(PipelineValidation.MAX_STRING_UTF8_BYTES + 1))));

        final LinkedHashMap<String, String> oversizedCanonicalOptions = new LinkedHashMap<>();
        for (int index = 0; index < PipelineValidation.MAX_OPTION_COUNT; index++) {
            oversizedCanonicalOptions.put("plain-text.opt" + index, "a".repeat(PipelineValidation.MAX_STRING_UTF8_BYTES));
        }
        assertThrows(PipelineRegistryFormatException.class, () -> descriptorWithOptions(
                oversizedCanonicalOptions).fingerprint());
    }

    @Test
    void resourceReferencesAreBoundedAndLogicalOnly() {
        assertThrows(PipelineRegistryFormatException.class, () -> PipelineDescriptor.create(
                "unsafe-ref",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "https://example.invalid/stopwords",
                "",
                "",
                Map.of()));
        assertThrows(PipelineRegistryFormatException.class, () -> PipelineDescriptor.create(
                "oversized-ref",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "a".repeat(PipelineValidation.MAX_REFERENCE_UTF8_BYTES + 1),
                "",
                "",
                Map.of()));
    }

    @Test
    void diagnosticsDoNotExposeUserControlledNames() {
        final PipelineDescriptor descriptor = PipelineDescriptor.create(
                "sensitive analyzer label",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
        final PipelineTemplateRecord template = new PipelineTemplateRecord(
                "safe-pipeline",
                "Sensitive display label",
                "Sensitive description",
                List.of(PipelineTemplateVersion.draft(1, descriptor, NOW)));
        final PipelineRegistrySnapshot snapshot = new PipelineRegistrySnapshot(
                "preg-11111111-1111-1111-1111-111111111111",
                1L,
                List.of(template));

        assertFalse(descriptor.toString().contains("sensitive analyzer label"));
        assertFalse(template.toString().contains("Sensitive display label"));
        assertFalse(template.toString().contains("Sensitive description"));
        assertFalse(snapshot.toString().contains("Sensitive display label"));
        assertFalse(snapshot.toString().contains("sensitive analyzer label"));
    }

    static PipelineTemplateRecord template(final String pipelineId) {
        return new PipelineTemplateRecord(
                pipelineId,
                "Template " + pipelineId,
                "",
                List.of(PipelineTemplateVersion.draft(1, plainDescriptor(), NOW)));
    }

    static PipelineDescriptor plainDescriptor() {
        return PipelineDescriptor.create(
                "plain-text-custom",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }

    static PipelineDescriptor lowercaseDescriptor(final String name) {
        return PipelineDescriptor.create(
                name,
                "plain-text",
                List.of(),
                List.of("lowercase"),
                List.of(),
                "und",
                "LOWERCASE",
                "NONE",
                "",
                "",
                "",
                Map.of());
    }

    private static PipelineDescriptor descriptorWithOptions(final Map<String, String> options) {
        return PipelineDescriptor.create(
                "option-bound-test",
                "plain-text",
                List.of(),
                List.of(),
                List.of(),
                "und",
                "NONE",
                "NONE",
                "",
                "",
                "",
                options);
    }
}

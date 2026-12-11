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
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.FieldStatisticsScope;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHashCompatibilityDescriptor;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;

/**
 * Stable compatibility descriptor for resident persistent indexes.
 *
 * <p>Persistent resident storage records compatibility fingerprints so a later
 * {@link ResidentTankerKernel#openPersistent(java.nio.file.Path, ResidentPersistentOpenOptions)}
 * call can verify that the caller supplied the same schema, analyzer semantics, term hashing, field
 * projection, ingestion, and barrel layout configuration expected by the stored index. The
 * fingerprints are compatibility checks, not a security boundary; they are not used for adversarial
 * tamper resistance.</p>
 *
 * <p>Callers must provide stable semantic identifiers or fingerprints. Values must be
 * deterministic across JVM runs and must not be derived from Java implementation class names,
 * object identity, {@link Object#toString()}, wall-clock time, random values, local filesystem
 * paths, or process-specific state. Internal persistent file names and binary format details are
 * intentionally not part of this public API. Each string component is limited to 256 UTF-8 bytes
 * so compatibility metadata remains bounded in manifest records.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param schemaFingerprint stable fingerprint of schema fields, field groups, and analyzer profile
 *        descriptors relevant to query and indexing semantics
 * @param analyzerProfileFingerprint stable fingerprint of analyzer and normalization semantics
 * @param termHashFunctionId stable term hash algorithm or plugin identifier
 * @param termHashFunctionVersion non-negative term hash algorithm or plugin compatibility version
 * @param termHashFunctionConfigFingerprint stable fingerprint of term hash configuration
 * @param fieldProjectionFingerprint stable fingerprint of source-to-target field projection rules
 * @param ingestProfileFingerprint stable fingerprint of ingestion semantics that affect emitted
 *        posting evidence
 * @param residentBarrelConfigFingerprint stable fingerprint of resident barrel configuration that
 *        affects future persistent mutation publication
 */
public record ResidentPersistentCompatibilityMetadata(
        String schemaFingerprint,
        String analyzerProfileFingerprint,
        String termHashFunctionId,
        int termHashFunctionVersion,
        String termHashFunctionConfigFingerprint,
        String fieldProjectionFingerprint,
        String ingestProfileFingerprint,
        String residentBarrelConfigFingerprint) {

    private static final int MAX_FINGERPRINT_UTF8_BYTES = 256;
    private static final String DERIVED_FINGERPRINT_DOMAIN = "gdbs-resident-compat-derived-v1";
    private static final char[] LOWER_HEX_DIGITS = "0123456789abcdef".toCharArray();

    /**
     * Creates a validated compatibility metadata descriptor.
     *
     * @throws NullPointerException if any string component is {@code null}
     * @throws IllegalArgumentException if a string component is blank, exceeds the supported UTF-8
     *         byte length, or if {@code termHashFunctionVersion} is negative
     */
    public ResidentPersistentCompatibilityMetadata {
        schemaFingerprint = validateToken("schemaFingerprint", schemaFingerprint);
        analyzerProfileFingerprint = validateToken("analyzerProfileFingerprint", analyzerProfileFingerprint);
        termHashFunctionId = validateToken("termHashFunctionId", termHashFunctionId);
        if (termHashFunctionVersion < 0) {
            throw new IllegalArgumentException(
                    "termHashFunctionVersion must be non-negative: " + termHashFunctionVersion);
        }
        termHashFunctionConfigFingerprint =
                validateToken("termHashFunctionConfigFingerprint", termHashFunctionConfigFingerprint);
        fieldProjectionFingerprint = validateToken("fieldProjectionFingerprint", fieldProjectionFingerprint);
        ingestProfileFingerprint = validateToken("ingestProfileFingerprint", ingestProfileFingerprint);
        residentBarrelConfigFingerprint =
                validateToken("residentBarrelConfigFingerprint", residentBarrelConfigFingerprint);
    }

    /**
     * Creates a compatibility metadata descriptor from explicit semantic fingerprints.
     *
     * @param schemaFingerprint stable schema fingerprint
     * @param analyzerProfileFingerprint stable analyzer profile fingerprint
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash function configuration fingerprint
     * @param fieldProjectionFingerprint stable field projection fingerprint
     * @param ingestProfileFingerprint stable ingest profile fingerprint
     * @param residentBarrelConfigFingerprint stable resident barrel configuration fingerprint
     * @return validated compatibility metadata
     * @throws NullPointerException if any string argument is {@code null}
     * @throws IllegalArgumentException if a string argument is blank, exceeds the supported UTF-8
     *         byte length, or if {@code termHashFunctionVersion} is negative
     */
    public static ResidentPersistentCompatibilityMetadata of(
            final String schemaFingerprint,
            final String analyzerProfileFingerprint,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint,
            final String ingestProfileFingerprint,
            final String residentBarrelConfigFingerprint) {
        return new ResidentPersistentCompatibilityMetadata(
                schemaFingerprint,
                analyzerProfileFingerprint,
                termHashFunctionId,
                termHashFunctionVersion,
                termHashFunctionConfigFingerprint,
                fieldProjectionFingerprint,
                ingestProfileFingerprint,
                residentBarrelConfigFingerprint);
    }

    /**
     * Derives compatibility metadata from stable public semantic descriptors and explicit caller
     * fingerprints for behavioral components.
     *
     * <p>This method maps into the same public compatibility record used by
     * {@link #of(String, String, String, int, String, String, String, String)}. It does not change
     * the persistent manifest compatibility layout, does not write persistent data, and does not
     * inspect runtime implementation classes. The schema, analyzer, ingestion profile, and resident
     * barrel capacity fingerprints are derived from public immutable value objects using a
     * versioned, domain-separated, UTF-8 canonical encoding. The term-hash and field-projection
     * values remain explicit caller-supplied semantic tokens because the corresponding runtime
     * objects can be behavioral interfaces without a stable enumerable descriptor.</p>
     *
     * <p>The {@code fieldProjectionFingerprint} must describe all projection behavior that can
     * affect emitted posting evidence, including source-to-target routing, analyzer assignment,
     * field-boundary gaps, token admission policy, lexical variant production, and any custom
     * normalization behavior owned by the caller. The {@code termHashFunctionId},
     * {@code termHashFunctionVersion}, and {@code termHashFunctionConfigFingerprint} must describe
     * the exact deterministic hash algorithm and configuration used by the supplied
     * {@code TermHashFunction} instance in persistent open options.</p>
     *
     * @param schemaSnapshot schema snapshot to fingerprint
     * @param termHashFunctionId stable term hash function identifier
     * @param termHashFunctionVersion non-negative term hash function version
     * @param termHashFunctionConfigFingerprint stable term hash function configuration fingerprint
     * @param fieldProjectionFingerprint stable field projection and analyzer-routing fingerprint
     * @param ingestProfile ingestion profile to fingerprint
     * @param residentBarrelConfig resident barrel capacity configuration to fingerprint
     * @return derived compatibility metadata using the existing persistent compatibility model
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit token is blank, too long, or if
     *         {@code termHashFunctionVersion} is negative
     * @apiNote Derivation intentionally does not use implementation class names, reflection,
     *         {@link Object#toString()}, object identity, probing behavior, local paths, wall-clock
     *         time, random values, or environment-specific state.
     */
    public static ResidentPersistentCompatibilityMetadata derive(
            final SchemaSnapshot schemaSnapshot,
            final String termHashFunctionId,
            final int termHashFunctionVersion,
            final String termHashFunctionConfigFingerprint,
            final String fieldProjectionFingerprint,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig residentBarrelConfig) {
        return new ResidentPersistentCompatibilityMetadata(
                schemaFingerprint(schemaSnapshot),
                analyzerProfileFingerprint(schemaSnapshot),
                termHashFunctionId,
                termHashFunctionVersion,
                termHashFunctionConfigFingerprint,
                fieldProjectionFingerprint,
                ingestProfileFingerprint(ingestProfile),
                residentBarrelConfigFingerprint(residentBarrelConfig));
    }

    /**
     * Derives compatibility metadata from public semantic descriptors and a typed term-hash
     * compatibility contract.
     *
     * <p>The supplied {@link TermHashCompatibilityDescriptor} is mapped into the existing resident
     * manifest compatibility fields. Its {@link TermHashCompatibilityDescriptor#functionId()} and
     * {@link TermHashCompatibilityDescriptor#functionVersion()} values become the term-hash
     * function id and version, and its
     * {@link TermHashCompatibilityDescriptor#compatibilityFingerprint()} becomes the stored
     * term-hash configuration fingerprint. This reuses the existing persistent compatibility
     * layout and does not add key references, product profile names, authorization metadata, or
     * secret material to resident manifests.</p>
     *
     * @param schemaSnapshot schema snapshot to fingerprint
     * @param termHashCompatibility typed term-hash compatibility descriptor
     * @param fieldProjectionFingerprint stable field projection and analyzer-routing fingerprint
     * @param ingestProfile ingestion profile to fingerprint
     * @param residentBarrelConfig resident barrel capacity configuration to fingerprint
     * @return derived compatibility metadata using the existing persistent compatibility model
     * @throws NullPointerException if a required reference or token is {@code null}
     * @throws IllegalArgumentException if an explicit token is invalid
     */
    public static ResidentPersistentCompatibilityMetadata derive(
            final SchemaSnapshot schemaSnapshot,
            final TermHashCompatibilityDescriptor termHashCompatibility,
            final String fieldProjectionFingerprint,
            final IngestProfile ingestProfile,
            final ResidentBarrelConfig residentBarrelConfig) {
        final TermHashCompatibilityDescriptor compatibility =
                Objects.requireNonNull(termHashCompatibility, "termHashCompatibility");
        return derive(
                schemaSnapshot,
                compatibility.functionId(),
                compatibility.functionVersion(),
                compatibility.compatibilityFingerprint(),
                fieldProjectionFingerprint,
                ingestProfile,
                residentBarrelConfig);
    }

    /**
     * Derives a stable schema fingerprint from public schema metadata.
     *
     * <p>The fingerprint is a lowercase hexadecimal SHA-256 digest over a versioned,
     * domain-separated canonical encoding. Field, field-group, and analyzer lists are encoded in
     * their declared order. Field capability sets are sorted by enum name before encoding, and
     * analyzer attribute maps are sorted by key before encoding so the result does not depend on set
     * or descriptor option iteration order.</p>
     *
     * @param schemaSnapshot schema snapshot to fingerprint
     * @return stable schema fingerprint token
     * @throws NullPointerException if {@code schemaSnapshot} is {@code null}
     */
    public static String schemaFingerprint(final SchemaSnapshot schemaSnapshot) {
        final SchemaSnapshot schema = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        final MessageDigest digest = newDigest("schema");
        final ArrayList<FieldCapability> capabilities = new ArrayList<>();
        updateLong(digest, schema.schemaVersion());
        updateInt(digest, schema.fields().size());
        for (final FieldDefinition field : schema.fields()) {
            updateInt(digest, field.fieldId().value());
            updateString(digest, field.name());
            updateAnalyzerId(digest, field.analyzerId());
            updateStatisticsProfile(digest, field.statisticsProfile());
            updateInt(digest, field.capabilities().size());
            capabilities.clear();
            capabilities.addAll(field.capabilities());
            capabilities.sort((left, right) -> left.name().compareTo(right.name()));
            for (final FieldCapability capability : capabilities) {
                updateString(digest, capability.name());
            }
        }
        updateInt(digest, schema.fieldGroups().size());
        for (final FieldGroup group : schema.fieldGroups()) {
            updateString(digest, group.name());
            updateInt(digest, group.fields().size());
            for (final FieldId fieldId : group.fields()) {
                updateInt(digest, fieldId.value());
            }
        }
        encodeAnalyzers(digest, schema);
        return lowerHex(digest.digest());
    }

    /**
     * Derives a stable analyzer-profile fingerprint from public schema analyzer profile
     * descriptors.
     *
     * <p>The fingerprint is based on the Gamma analyzer profile descriptor canonical encodings
     * carried by the supplied schema snapshot. It cannot inspect analyzer implementations or token
     * streams and does not load analyzer runtime resources.</p>
     *
     * @param schemaSnapshot schema snapshot containing analyzer descriptors
     * @return stable analyzer-profile fingerprint token
     * @throws NullPointerException if {@code schemaSnapshot} is {@code null}
     */
    public static String analyzerProfileFingerprint(final SchemaSnapshot schemaSnapshot) {
        final SchemaSnapshot schema = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        final MessageDigest digest = newDigest("analyzer-profile");
        encodeAnalyzers(digest, schema);
        return lowerHex(digest.digest());
    }

    /**
     * Derives a stable ingestion-profile fingerprint from public ingestion configuration values.
     *
     * @param ingestProfile ingestion profile to fingerprint
     * @return stable ingestion-profile fingerprint token
     * @throws NullPointerException if {@code ingestProfile} is {@code null}
     */
    public static String ingestProfileFingerprint(final IngestProfile ingestProfile) {
        final IngestProfile profile = Objects.requireNonNull(ingestProfile, "ingestProfile");
        final MessageDigest digest = newDigest("ingest-profile");
        updateInt(digest, profile.initialTokenCapacity());
        updateInt(digest, profile.initialByteCapacity());
        updateInt(digest, profile.initialFieldCapacity());
        updateInt(digest, profile.maxEvidenceWeight());
        updateString(digest, profile.droppedTokenPolicy().name());
        updateString(digest, profile.fieldLengthPolicy().name());
        return lowerHex(digest.digest());
    }

    /**
     * Derives a stable resident barrel configuration fingerprint from public capacity values.
     *
     * @param residentBarrelConfig resident barrel configuration to fingerprint
     * @return stable resident barrel configuration fingerprint token
     * @throws NullPointerException if {@code residentBarrelConfig} is {@code null}
     */
    public static String residentBarrelConfigFingerprint(final ResidentBarrelConfig residentBarrelConfig) {
        final ResidentBarrelConfig config = Objects.requireNonNull(residentBarrelConfig, "residentBarrelConfig");
        final MessageDigest digest = newDigest("resident-barrel-config");
        updateInt(digest, config.maxDocuments());
        updateLong(digest, config.maxOccurrences());
        updateInt(digest, config.maxUniqueTerms());
        return lowerHex(digest.digest());
    }

    private static String validateToken(final String name, final String value) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        final int byteLength = value.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > MAX_FINGERPRINT_UTF8_BYTES) {
            throw new IllegalArgumentException(name + " exceeds the supported UTF-8 byte length: " + byteLength);
        }
        return value;
    }

    private static MessageDigest newDigest(final String domain) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, DERIVED_FINGERPRINT_DOMAIN);
            updateString(digest, domain);
            return digest;
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is required by the Java platform.", exception);
        }
    }

    private static void encodeAnalyzers(final MessageDigest digest, final SchemaSnapshot schema) {
        updateInt(digest, schema.analyzers().size());
        for (final AnalyzerProfileDescriptor analyzer : schema.analyzers()) {
            updateAnalyzerId(digest, analyzer.analyzerId());
            updateBytes(digest, analyzer.copyCanonicalDescriptorBytes());
        }
    }

    private static void updateAnalyzerId(final MessageDigest digest, final AnalyzerId analyzerId) {
        updateBytes(digest, analyzerId.copyBytes());
    }

    private static void updateStatisticsProfile(
            final MessageDigest digest,
            final FieldStatisticsProfile profile) {
        for (final FieldStatisticsScope scope : profile.scopes()) {
            updateString(digest, scope.name());
        }
        updateString(digest, profile.profileId().name());
        updateString(digest, profile.producerId().name());
        updateString(digest, profile.storageTargetId().name());
        for (final org.egothor.kernel.api.schema.FieldStatisticsViewId viewId : profile.supportedViewIds()) {
            updateString(digest, viewId.name());
        }
        updateInt(digest, profile.documentFieldRecordSizeBytes());
        for (final org.egothor.kernel.api.schema.FieldStatisticsProfileParameter parameter
                : profile.configuredParameters()) {
            updateString(digest, parameter.name());
            updateString(digest, parameter.value());
        }
        for (final org.egothor.kernel.api.schema.FieldStatisticsAggregateId aggregateId : profile.aggregateIds()) {
            updateString(digest, aggregateId.name());
        }
        updateString(digest, profile.unavailablePolicy().name());
        updateString(digest, profile.postingValueNormalizerId().name());
        updateString(digest, profile.postingValueNormalizerOptions());
    }

    private static void updateInt(final MessageDigest digest, final int value) {
        updateString(digest, Integer.toString(value));
    }

    private static void updateLong(final MessageDigest digest, final long value) {
        updateString(digest, Long.toString(value));
    }

    private static void updateString(final MessageDigest digest, final String value) {
        final byte[] bytes = Objects.requireNonNull(value, "value").getBytes(StandardCharsets.UTF_8);
        updateBytes(digest, bytes);
    }

    private static void updateBytes(final MessageDigest digest, final byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        digest.update((byte) ((bytes.length >>> 24) & 0xff));
        digest.update((byte) ((bytes.length >>> 16) & 0xff));
        digest.update((byte) ((bytes.length >>> 8) & 0xff));
        digest.update((byte) (bytes.length & 0xff));
        digest.update(bytes);
    }

    private static String lowerHex(final byte[] bytes) {
        final char[] result = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xff;
            result[index * 2] = LOWER_HEX_DIGITS[value >>> 4];
            result[index * 2 + 1] = LOWER_HEX_DIGITS[value & 0x0f];
        }
        return new String(result);
    }
}

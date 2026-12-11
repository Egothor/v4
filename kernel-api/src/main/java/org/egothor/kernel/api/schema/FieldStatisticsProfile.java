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

package org.egothor.kernel.api.schema;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable semantic profile describing barrel-local statistics produced for one field.
 *
 * <p>The profile is schema-level control-plane metadata. It identifies the statistic scopes,
 * profile/layout contract, producer contract, semantic storage target, supported decoder views,
 * fixed record width, configured parameters, aggregate definitions, missing-evidence policy, and
 * posting-value normalizer identity. It deliberately does not expose resident file names, offsets,
 * regions, checksums, or mutable storage buffers.</p>
 *
 * <p>Gamma G9b1 defines two built-in field-length profiles. The measured profile stores one
 * fixed-width {@code int32} document-field record per local document and supports the
 * {@link FieldStatisticsViewId#FIELD_LENGTH} view. The constant profile has
 * {@code recordSizeBytes == 0}, writes no per-local-document records, and carries its positive
 * constant length as an opaque configured parameter. Field-scope document counts remain separate
 * from document-field records: a zero-width profile does not imply that every document contains the
 * field.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 *
 * @param profileId semantic profile identity
 * @param scopes statistic scopes contributed or required by the profile
 * @param producerId semantic producer identity
 * @param storageTargetId semantic storage target identity
 * @param supportedViewIds immutable supported decoder/view identities
 * @param documentFieldRecordSizeBytes fixed document-field record width in bytes; zero means no
 *        per-local-document record artifact
 * @param configuredParameters immutable configured semantic parameters
 * @param aggregateIds immutable field-scope aggregate definitions
 * @param unavailablePolicy missing or malformed required-evidence policy
 * @param postingValueNormalizerId posting-value normalizer identity
 * @param postingValueNormalizerOptions stable normalizer options string, or empty when unused
 */
public record FieldStatisticsProfile(
        FieldStatisticsProfileId profileId,
        Set<FieldStatisticsScope> scopes,
        FieldStatisticsProducerId producerId,
        FieldStatisticsStorageTargetId storageTargetId,
        Set<FieldStatisticsViewId> supportedViewIds,
        int documentFieldRecordSizeBytes,
        List<FieldStatisticsProfileParameter> configuredParameters,
        Set<FieldStatisticsAggregateId> aggregateIds,
        FieldStatisticsUnavailablePolicy unavailablePolicy,
        PostingValueNormalizerId postingValueNormalizerId,
        String postingValueNormalizerOptions) {

    /** Configured parameter name for the built-in constant-length profile. */
    public static final String PARAMETER_CONSTANT_LENGTH = "constantLength";

    /**
     * Creates a validated field statistics profile.
     *
     * @param profileId semantic profile identity
     * @param scopes statistic scopes contributed or required by the profile
     * @param producerId semantic producer identity
     * @param storageTargetId semantic storage target identity
     * @param supportedViewIds supported decoder/view identities
     * @param documentFieldRecordSizeBytes fixed document-field record width in bytes
     * @param configuredParameters configured semantic parameters
     * @param aggregateIds field-scope aggregate definitions
     * @param unavailablePolicy missing-evidence policy
     * @param postingValueNormalizerId posting-value normalizer identity
     * @param postingValueNormalizerOptions stable normalizer options string, or empty when unused
     * @throws NullPointerException if a required value is {@code null}
     * @throws IllegalArgumentException if profile identities and semantic values are inconsistent
     */
    public FieldStatisticsProfile {
        profileId = Objects.requireNonNull(profileId, "profileId");
        scopes = immutableEnumSet(scopes, FieldStatisticsScope.class, "scopes");
        producerId = Objects.requireNonNull(producerId, "producerId");
        storageTargetId = Objects.requireNonNull(storageTargetId, "storageTargetId");
        supportedViewIds = immutableEnumSet(supportedViewIds, FieldStatisticsViewId.class, "supportedViewIds");
        if (documentFieldRecordSizeBytes < 0) {
            throw new IllegalArgumentException(
                    "documentFieldRecordSizeBytes must be non-negative: " + documentFieldRecordSizeBytes);
        }
        configuredParameters = immutableSortedParameters(configuredParameters);
        aggregateIds = immutableEnumSet(aggregateIds, FieldStatisticsAggregateId.class, "aggregateIds");
        unavailablePolicy = Objects.requireNonNull(unavailablePolicy, "unavailablePolicy");
        postingValueNormalizerId = Objects.requireNonNull(postingValueNormalizerId, "postingValueNormalizerId");
        postingValueNormalizerOptions = Objects.requireNonNull(
                postingValueNormalizerOptions,
                "postingValueNormalizerOptions");
        validateBuiltInProfile(
                profileId,
                scopes,
                producerId,
                storageTargetId,
                supportedViewIds,
                documentFieldRecordSizeBytes,
                configuredParameters,
                aggregateIds,
                unavailablePolicy,
                postingValueNormalizerId,
                postingValueNormalizerOptions);
    }

    /**
     * Returns the default measured {@code int32} field-length statistics profile.
     *
     * @return measured fixed-cell field-length statistics profile
     */
    public static FieldStatisticsProfile measuredInt32FieldLength() {
        return new FieldStatisticsProfile(
                FieldStatisticsProfileId.MEASURED_INT32_FIELD_LENGTH,
                EnumSet.of(FieldStatisticsScope.BARREL, FieldStatisticsScope.FIELD, FieldStatisticsScope.DOCUMENT_FIELD),
                FieldStatisticsProducerId.MEASURED_FIELD_LENGTH,
                FieldStatisticsStorageTargetId.FIXED_DOCUMENT_FIELD_RECORDS,
                EnumSet.of(FieldStatisticsViewId.FIELD_LENGTH),
                Integer.BYTES,
                List.of(),
                EnumSet.of(
                        FieldStatisticsAggregateId.FIELD_DOCUMENT_COUNT,
                        FieldStatisticsAggregateId.FIELD_LENGTH_SUM),
                FieldStatisticsUnavailablePolicy.FAIL_CLOSED,
                PostingValueNormalizerId.NONE,
                "");
    }

    /**
     * Returns a zero-byte document-field profile with a configured positive field length.
     *
     * @param constantLength positive configured length exposed by supported field-length views
     * @return constant-length statistics profile
     * @throws IllegalArgumentException if {@code constantLength} is not positive
     */
    public static FieldStatisticsProfile constantLength(final int constantLength) {
        if (constantLength <= 0) {
            throw new IllegalArgumentException("constantLength must be positive: " + constantLength);
        }
        return new FieldStatisticsProfile(
                FieldStatisticsProfileId.CONSTANT_LENGTH,
                EnumSet.of(FieldStatisticsScope.BARREL, FieldStatisticsScope.FIELD, FieldStatisticsScope.DOCUMENT_FIELD),
                FieldStatisticsProducerId.FIELD_POSTING_POPULATION,
                FieldStatisticsStorageTargetId.NONE,
                EnumSet.of(FieldStatisticsViewId.FIELD_LENGTH),
                0,
                List.of(new FieldStatisticsProfileParameter(
                        PARAMETER_CONSTANT_LENGTH,
                        Integer.toString(constantLength))),
                EnumSet.of(
                        FieldStatisticsAggregateId.FIELD_DOCUMENT_COUNT,
                        FieldStatisticsAggregateId.FIELD_LENGTH_SUM),
                FieldStatisticsUnavailablePolicy.FAIL_CLOSED,
                PostingValueNormalizerId.NONE,
                "");
    }

    /**
     * Returns whether this profile contributes fixed-width document-field records.
     *
     * @return {@code true} when {@link #documentFieldRecordSizeBytes()} is greater than zero
     */
    public boolean hasDocumentFieldCells() {
        return this.documentFieldRecordSizeBytes > 0;
    }

    /**
     * Returns the configured integer value for a profile parameter.
     *
     * @param parameterName stable parameter name
     * @return configured integer value
     * @throws NullPointerException if {@code parameterName} is {@code null}
     * @throws IllegalArgumentException if the parameter is absent or is not a base-10 integer
     */
    public int configuredInt(final String parameterName) {
        Objects.requireNonNull(parameterName, "parameterName");
        for (final FieldStatisticsProfileParameter parameter : this.configuredParameters) {
            if (parameter.name().equals(parameterName)) {
                try {
                    return Integer.parseInt(parameter.value());
                } catch (final NumberFormatException exception) {
                    throw new IllegalArgumentException(
                            "Profile parameter is not a valid integer: " + parameterName,
                            exception);
                }
            }
        }
        throw new IllegalArgumentException("Profile parameter is not configured: " + parameterName);
    }

    /**
     * Returns whether the profile supports a semantic decoder/view.
     *
     * @param viewId view identity to test
     * @return {@code true} when supported
     * @throws NullPointerException if {@code viewId} is {@code null}
     */
    public boolean supportsView(final FieldStatisticsViewId viewId) {
        return this.supportedViewIds.contains(Objects.requireNonNull(viewId, "viewId"));
    }

    private static <E extends Enum<E>> Set<E> immutableEnumSet(
            final Set<E> values,
            final Class<E> enumClass,
            final String name) {
        Objects.requireNonNull(enumClass, "enumClass");
        Objects.requireNonNull(values, name);
        final EnumSet<E> copy = EnumSet.noneOf(enumClass);
        for (final E value : values) {
            copy.add(Objects.requireNonNull(value, name + " element"));
        }
        if (copy.isEmpty()) {
            throw new IllegalArgumentException(name + " must not be empty.");
        }
        return Collections.unmodifiableSet(copy);
    }

    private static List<FieldStatisticsProfileParameter> immutableSortedParameters(
            final List<FieldStatisticsProfileParameter> parameters) {
        Objects.requireNonNull(parameters, "configuredParameters");
        final ArrayList<FieldStatisticsProfileParameter> copy = new ArrayList<>(parameters.size());
        for (int index = 0; index < parameters.size(); index++) {
            copy.add(Objects.requireNonNull(parameters.get(index), "configuredParameters[" + index + "]"));
        }
        Collections.sort(copy);
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1).name().equals(copy.get(index).name())) {
                throw new IllegalArgumentException("Profile parameters must not contain duplicate names.");
            }
        }
        return List.copyOf(copy);
    }

    private static void validateBuiltInProfile(
            final FieldStatisticsProfileId profileId,
            final Set<FieldStatisticsScope> scopes,
            final FieldStatisticsProducerId producerId,
            final FieldStatisticsStorageTargetId storageTargetId,
            final Set<FieldStatisticsViewId> supportedViewIds,
            final int recordSizeBytes,
            final List<FieldStatisticsProfileParameter> configuredParameters,
            final Set<FieldStatisticsAggregateId> aggregateIds,
            final FieldStatisticsUnavailablePolicy unavailablePolicy,
            final PostingValueNormalizerId normalizerId,
            final String normalizerOptions) {
        if (profileId == FieldStatisticsProfileId.MEASURED_INT32_FIELD_LENGTH) {
            requireBuiltInCommon(scopes, supportedViewIds, aggregateIds, unavailablePolicy, normalizerId, normalizerOptions);
            validateMeasuredProfile(producerId, storageTargetId, recordSizeBytes, configuredParameters);
            return;
        }
        if (profileId == FieldStatisticsProfileId.CONSTANT_LENGTH) {
            requireBuiltInCommon(scopes, supportedViewIds, aggregateIds, unavailablePolicy, normalizerId, normalizerOptions);
            validateConstantProfile(producerId, storageTargetId, recordSizeBytes, configuredParameters);
        }
    }

    private static void requireBuiltInCommon(
            final Set<FieldStatisticsScope> scopes,
            final Set<FieldStatisticsViewId> supportedViewIds,
            final Set<FieldStatisticsAggregateId> aggregateIds,
            final FieldStatisticsUnavailablePolicy unavailablePolicy,
            final PostingValueNormalizerId normalizerId,
            final String normalizerOptions) {
        requireStandardScopes(scopes);
        requireStandardAggregates(aggregateIds);
        if (unavailablePolicy != FieldStatisticsUnavailablePolicy.FAIL_CLOSED) {
            throw new IllegalArgumentException("Built-in statistics profiles must fail closed.");
        }
        if (normalizerId != PostingValueNormalizerId.NONE || !normalizerOptions.isEmpty()) {
            throw new IllegalArgumentException("Built-in G9b1 profiles do not declare posting-value normalization.");
        }
        if (!supportedViewIds.contains(FieldStatisticsViewId.FIELD_LENGTH)) {
            throw new IllegalArgumentException("Built-in G9b1 profiles must support the field-length view.");
        }
    }

    private static void requireStandardScopes(final Set<FieldStatisticsScope> scopes) {
        if (!scopes.contains(FieldStatisticsScope.BARREL)
                || !scopes.contains(FieldStatisticsScope.FIELD)
                || !scopes.contains(FieldStatisticsScope.DOCUMENT_FIELD)) {
            throw new IllegalArgumentException("Field statistics profiles must declare BARREL, FIELD, and DOCUMENT_FIELD scopes.");
        }
    }

    private static void requireStandardAggregates(final Set<FieldStatisticsAggregateId> aggregateIds) {
        if (!aggregateIds.contains(FieldStatisticsAggregateId.FIELD_DOCUMENT_COUNT)
                || !aggregateIds.contains(FieldStatisticsAggregateId.FIELD_LENGTH_SUM)) {
            throw new IllegalArgumentException(
                    "Built-in G9b1 profiles must declare field document count and field length sum aggregates.");
        }
    }

    private static void validateMeasuredProfile(
            final FieldStatisticsProducerId producerId,
            final FieldStatisticsStorageTargetId storageTargetId,
            final int recordSizeBytes,
            final List<FieldStatisticsProfileParameter> configuredParameters) {
        if (producerId != FieldStatisticsProducerId.MEASURED_FIELD_LENGTH) {
            throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH requires MEASURED_FIELD_LENGTH producer.");
        }
        if (storageTargetId != FieldStatisticsStorageTargetId.FIXED_DOCUMENT_FIELD_RECORDS) {
            throw new IllegalArgumentException(
                    "MEASURED_INT32_FIELD_LENGTH requires FIXED_DOCUMENT_FIELD_RECORDS storage.");
        }
        if (recordSizeBytes != Integer.BYTES) {
            throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH requires recordSizeBytes 4.");
        }
        if (!configuredParameters.isEmpty()) {
            throw new IllegalArgumentException("MEASURED_INT32_FIELD_LENGTH must not carry configured parameters.");
        }
    }

    private static void validateConstantProfile(
            final FieldStatisticsProducerId producerId,
            final FieldStatisticsStorageTargetId storageTargetId,
            final int recordSizeBytes,
            final List<FieldStatisticsProfileParameter> configuredParameters) {
        if (producerId != FieldStatisticsProducerId.FIELD_POSTING_POPULATION) {
            throw new IllegalArgumentException("CONSTANT_LENGTH requires FIELD_POSTING_POPULATION producer.");
        }
        if (storageTargetId != FieldStatisticsStorageTargetId.NONE) {
            throw new IllegalArgumentException("CONSTANT_LENGTH requires NONE storage target.");
        }
        if (recordSizeBytes != 0) {
            throw new IllegalArgumentException("CONSTANT_LENGTH requires recordSizeBytes 0.");
        }
        if (configuredParameters.size() != 1
                || !PARAMETER_CONSTANT_LENGTH.equals(configuredParameters.getFirst().name())) {
            throw new IllegalArgumentException("CONSTANT_LENGTH requires a constantLength configured parameter.");
        }
        final int constantLength;
        try {
            constantLength = Integer.parseInt(configuredParameters.getFirst().value());
        } catch (final NumberFormatException exception) {
            throw new IllegalArgumentException("CONSTANT_LENGTH constantLength must be a base-10 integer.", exception);
        }
        if (constantLength <= 0) {
            throw new IllegalArgumentException("CONSTANT_LENGTH requires a positive constantLength: " + constantLength);
        }
    }
}

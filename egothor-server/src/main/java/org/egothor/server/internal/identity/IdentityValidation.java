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

package org.egothor.server.internal.identity;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Validation helpers for the T6a identity repository model.
 */
final class IdentityValidation {

    static final long MAX_REPOSITORY_FILE_BYTES = 1_048_576L;
    static final int MAX_RECORDS_PER_SECTION = 2_000;
    static final int MAX_JSON_ARRAY_VALUES = MAX_RECORDS_PER_SECTION;
    static final int MAX_JSON_OBJECT_FIELDS = 128;
    static final int MAX_JSON_NESTING_DEPTH = 64;
    static final int MAX_LIST_VALUES = 256;
    static final int MAX_EXTENSION_ATTRIBUTES = 128;

    private static final int MAX_IDENTIFIER_LENGTH = 128;
    private static final int MAX_DISPLAY_NAME_LENGTH = 256;
    private static final int MAX_EXTERNAL_SUBJECT_LENGTH = 512;

    private IdentityValidation() {
        throw new AssertionError("No instances of IdentityValidation are allowed.");
    }

    static String newRepositoryId() {
        return "idr-" + UUID.randomUUID();
    }

    static String validateRepositoryId(final String value) {
        return validateUuidPrefixed(value, "repositoryId", "idr-");
    }

    static String validateSubjectId(final String value) {
        return validateUuidPrefixed(value, "subjectId", "sub-");
    }

    static String validateUuidPrefixed(final String value, final String fieldName, final String prefix) {
        final String text = requireBoundedText(value, fieldName, MAX_IDENTIFIER_LENGTH);
        if (!text.startsWith(prefix)) {
            throw new IdentityRepositoryFormatException(fieldName + " must use the expected UUID prefix.");
        }
        try {
            UUID.fromString(text.substring(prefix.length()));
        } catch (final IllegalArgumentException exception) {
            throw new IdentityRepositoryFormatException(fieldName + " must contain a canonical UUID.", exception);
        }
        return text;
    }

    static String validateMachineId(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, 64);
        if (text.length() < 3) {
            throw new IdentityRepositoryFormatException(fieldName + " must contain at least three characters.");
        }
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new IdentityRepositoryFormatException(fieldName + " must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-') {
                throw new IdentityRepositoryFormatException(
                        fieldName + " may contain only lowercase letters, digits, and hyphen.");
            }
        }
        rejectSensitiveText(text, fieldName);
        return text;
    }

    static String validateDisplayName(final String value, final String fieldName) {
        return requireSafeText(value, fieldName, MAX_DISPLAY_NAME_LENGTH);
    }

    static String validateReference(final String value, final String fieldName) {
        return requireSafeText(value, fieldName, MAX_IDENTIFIER_LENGTH);
    }

    static String validateExternalSubjectId(final String value) {
        return requireSafeText(value, "stableExternalSubjectId", MAX_EXTERNAL_SUBJECT_LENGTH);
    }

    static String validateProviderKindId(final String value) {
        return requireSafeText(value, "providerKindId", MAX_IDENTIFIER_LENGTH);
    }

    static String validateOptionalText(final String value, final String fieldName, final int maxLength) {
        if (value == null) {
            return null;
        }
        return requireSafeText(value, fieldName, maxLength);
    }

    static int validateNonNegativeInt(final int value, final String fieldName) {
        if (value < 0) {
            throw new IdentityRepositoryFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static int validatePositiveInt(final int value, final String fieldName) {
        if (value <= 0) {
            throw new IdentityRepositoryFormatException(fieldName + " must be positive.");
        }
        return value;
    }

    static long validateNonNegativeLong(final long value, final String fieldName) {
        if (value < 0L) {
            throw new IdentityRepositoryFormatException(fieldName + " must be non-negative.");
        }
        return value;
    }

    static List<String> validateSortedReferenceSet(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        validateCollectionSize(values.size(), fieldName, MAX_LIST_VALUES);
        if (!allowEmpty && values.isEmpty()) {
            throw new IdentityRepositoryFormatException(fieldName + " must not be empty.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateReference(value, fieldName));
        }
        copy.sort(String::compareTo);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<String> validateSortedMachineIdSet(
            final List<String> values,
            final String fieldName,
            final boolean allowEmpty) {
        Objects.requireNonNull(values, fieldName);
        validateCollectionSize(values.size(), fieldName, MAX_LIST_VALUES);
        if (!allowEmpty && values.isEmpty()) {
            throw new IdentityRepositoryFormatException(fieldName + " must not be empty.");
        }
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(validateMachineId(value, fieldName));
        }
        copy.sort(String::compareTo);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<String> validateSortedAliasSet(final List<String> values, final String fieldName) {
        Objects.requireNonNull(values, fieldName);
        validateCollectionSize(values.size(), fieldName, MAX_LIST_VALUES);
        final ArrayList<String> copy = new ArrayList<>(values.size());
        for (final String value : values) {
            copy.add(requireSafeText(value, fieldName, 256));
        }
        copy.sort(String::compareTo);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<String> addSortedReference(
            final List<String> values,
            final String value,
            final String fieldName) {
        final ArrayList<String> copy = new ArrayList<>(values);
        copy.add(validateReference(value, fieldName));
        validateCollectionSize(copy.size(), fieldName, MAX_LIST_VALUES);
        copy.sort(String::compareTo);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<String> addSortedMachineId(
            final List<String> values,
            final String value,
            final String fieldName) {
        final ArrayList<String> copy = new ArrayList<>(values);
        copy.add(validateMachineId(value, fieldName));
        validateCollectionSize(copy.size(), fieldName, MAX_LIST_VALUES);
        copy.sort(String::compareTo);
        rejectSortedDuplicate(copy, fieldName);
        return List.copyOf(copy);
    }

    static List<IdentityPermission> validateSortedPermissions(final List<IdentityPermission> values) {
        Objects.requireNonNull(values, "permissions");
        validateCollectionSize(values.size(), "permissions", IdentityPermission.values().length);
        if (values.isEmpty()) {
            throw new IdentityRepositoryFormatException("permissions must not be empty.");
        }
        final ArrayList<IdentityPermission> copy = new ArrayList<>(values);
        copy.sort(Comparator.comparing(Enum::name));
        for (int index = 1; index < copy.size(); index++) {
            if (copy.get(index - 1) == copy.get(index)) {
                throw new IdentityRepositoryFormatException("permissions contains a duplicate value.");
            }
        }
        return List.copyOf(copy);
    }

    static Map<String, String> validateExtensionAttributes(final Map<String, String> attributes) {
        Objects.requireNonNull(attributes, "extensionAttributes");
        validateCollectionSize(attributes.size(), "extensionAttributes", MAX_EXTENSION_ATTRIBUTES);
        final TreeMap<String, String> sorted = new TreeMap<>();
        for (final Map.Entry<String, String> entry : attributes.entrySet()) {
            final String key = validateExtensionAttributeKey(entry.getKey());
            final String value = requireSafeText(entry.getValue(), "extension attribute value", 512);
            if (isReservedExtensionAttribute(key)) {
                throw new IdentityRepositoryFormatException(
                        "extensionAttributes must not override security-critical fields.");
            }
            sorted.put(key, value);
        }
        return Map.copyOf(sorted);
    }

    static void validateCollectionSize(final int size, final String fieldName, final int maximumSize) {
        if (size > maximumSize) {
            throw new IdentityRepositoryFormatException(fieldName + " exceeds the maximum supported count.");
        }
    }

    static void validateUnicodeScalarValues(final String value, final String fieldName) {
        int index = 0;
        while (index < value.length()) {
            final char character = value.charAt(index);
            if (Character.isISOControl(character)) {
                throw new IdentityRepositoryFormatException(fieldName + " must not contain control characters.");
            }
            if (Character.isHighSurrogate(character)) {
                if (index + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(index + 1))) {
                    throw new IdentityRepositoryFormatException(
                            fieldName + " must not contain invalid Unicode scalar values.");
                }
                index++;
            } else if (Character.isLowSurrogate(character)) {
                throw new IdentityRepositoryFormatException(
                        fieldName + " must not contain invalid Unicode scalar values.");
            }
            index++;
        }
    }

    static String validateApiKeyVerificationAlgorithm(final String value) {
        final String text = validateReference(value, "verificationAlgorithm");
        if (!"HMAC_SHA256_FULL".equals(text)) {
            throw new IdentityRepositoryFormatException("verificationAlgorithm contains an unsupported value.");
        }
        return text;
    }

    static String validateApiKeyVerificationSecretRef(final String value) {
        final String text = validateMachineId(value, "verificationSecretRef");
        if (!text.startsWith("api-key-")) {
            throw new IdentityRepositoryFormatException(
                    "verificationSecretRef must identify an API-key verification secret.");
        }
        if (text.contains("term") || text.contains("catalog") || text.contains("audit")) {
            throw new IdentityRepositoryFormatException(
                    "verificationSecretRef must not reuse an unrelated secret purpose.");
        }
        return text;
    }

    static String validateLocalUsername(final String value) {
        final String text = requireSafeText(value, "username", 128).toLowerCase(java.util.Locale.ROOT);
        final char first = text.charAt(0);
        if ((first < 'a' || first > 'z') && (first < '0' || first > '9')) {
            throw new IdentityRepositoryFormatException("username must start with a letter or digit.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-' && character != '_' && character != '.' && character != '@') {
                throw new IdentityRepositoryFormatException(
                        "username contains an unsupported character.");
            }
        }
        return text;
    }

    static String validatePasswordAlgorithm(final String value) {
        final String text = validateReference(value, "passwordAlgorithm");
        if (!"PBKDF2WithHmacSHA256".equals(text)) {
            throw new IdentityRepositoryFormatException("passwordAlgorithm contains an unsupported value.");
        }
        return text;
    }

    static String validateMfaKind(final String value) {
        final String text = validateReference(value, "mfaKind");
        if (!"TOTP".equals(text)) {
            throw new IdentityRepositoryFormatException("mfaKind contains an unsupported value.");
        }
        return text;
    }

    static String validateMfaSecretRef(final String value) {
        final String text = validateMachineId(value, "mfaSecretRef");
        if (!text.startsWith("mfa-totp-")) {
            throw new IdentityRepositoryFormatException("mfaSecretRef must identify a TOTP MFA secret.");
        }
        if (text.contains("term") || text.contains("catalog") || text.contains("audit")) {
            throw new IdentityRepositoryFormatException("mfaSecretRef must not reuse an unrelated secret purpose.");
        }
        return text;
    }

    static String validateOptionalMfaSecretSource(final String value) {
        if (value == null) {
            return null;
        }
        final String text = requireBoundedText(value, "mfaSecretSource", 512);
        if (text.contains("://") || text.contains("/") || text.contains("\\") || text.contains("..")) {
            throw new IdentityRepositoryFormatException("mfaSecretSource must not expose filesystem or network paths.");
        }
        return text;
    }

    static String validateMfaRecoveryState(final String value) {
        final String text = validateReference(value, "mfaRecoveryState");
        if (!"ACTIVE".equals(text) && !"PENDING_REBIND".equals(text)) {
            throw new IdentityRepositoryFormatException("mfaRecoveryState contains an unsupported value.");
        }
        return text;
    }

    static String validateOptionalContact(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        final String text = requireSafeText(value, fieldName, 254);
        if (text.indexOf('@') <= 0 || text.endsWith("@")) {
            throw new IdentityRepositoryFormatException(fieldName + " must be a bounded contact address.");
        }
        return text;
    }

    static String validateTotpAlgorithm(final String value) {
        final String text = validateReference(value, "mfaAlgorithm");
        if (!"HmacSHA1".equals(text) && !"HmacSHA256".equals(text) && !"HmacSHA512".equals(text)) {
            throw new IdentityRepositoryFormatException("mfaAlgorithm contains an unsupported value.");
        }
        return text;
    }

    static String validateLowerHex(
            final String value,
            final String fieldName,
            final int minLength,
            final int maxLength) {
        final String text = requireBoundedText(value, fieldName, maxLength);
        if (text.length() < minLength || (text.length() & 1) != 0) {
            throw new IdentityRepositoryFormatException(fieldName + " must contain even-length lower-case hex.");
        }
        for (int index = 0; index < text.length(); index++) {
            if (!isLowerHex(text.charAt(index))) {
                throw new IdentityRepositoryFormatException(fieldName + " must contain lower-case hex.");
            }
        }
        return text;
    }

    static String validateSha256Fingerprint(final String value, final String fieldName) {
        final String text = requireBoundedText(value, fieldName, 71);
        if (!text.startsWith("sha256:")) {
            throw new IdentityRepositoryFormatException(fieldName + " must use sha256 encoding.");
        }
        validateLowerHex(text.substring(7), fieldName, 64, 64);
        return text;
    }

    static String validateOptionalSha256Fingerprint(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return validateSha256Fingerprint(value, fieldName);
    }

    static String validateRequiredInstant(final String value, final String fieldName) {
        return validateInstant(requireSafeText(value, fieldName, 64), fieldName);
    }

    static String validateOptionalInstant(final String value, final String fieldName) {
        if (value == null) {
            return null;
        }
        return validateInstant(requireSafeText(value, fieldName, 64), fieldName);
    }

    static void validateInstantNotBefore(
            final String earlier,
            final String later,
            final String earlierFieldName,
            final String laterFieldName) {
        if (earlier == null || later == null) {
            return;
        }
        final Instant earlierInstant = Instant.parse(earlier);
        final Instant laterInstant = Instant.parse(later);
        if (laterInstant.isBefore(earlierInstant)) {
            throw new IdentityRepositoryFormatException(
                    laterFieldName + " must not be before " + earlierFieldName + ".");
        }
    }

    private static String validateInstant(final String value, final String fieldName) {
        try {
            return Instant.parse(value).toString();
        } catch (final DateTimeParseException exception) {
            throw new IdentityRepositoryFormatException(fieldName + " must be an ISO-8601 instant.", exception);
        }
    }

    private static String validateExtensionAttributeKey(final String value) {
        final String text = requireBoundedText(value, "extension attribute key", 64);
        final char first = text.charAt(0);
        if (first < 'a' || first > 'z') {
            throw new IdentityRepositoryFormatException("extension attribute key must start with a lowercase letter.");
        }
        for (int index = 1; index < text.length(); index++) {
            final char character = text.charAt(index);
            final boolean lower = character >= 'a' && character <= 'z';
            final boolean digit = character >= '0' && character <= '9';
            if (!lower && !digit && character != '-' && character != '.') {
                throw new IdentityRepositoryFormatException(
                        "extension attribute key may contain only lowercase letters, digits, hyphen, and dot.");
            }
        }
        return text;
    }

    private static boolean isReservedExtensionAttribute(final String key) {
        return switch (key) {
            case "subjectid",
                    "enabled",
                    "roleids",
                    "groupids",
                    "maxclearancelabel",
                    "maxclearancerank",
                    "integritylabel",
                    "integrityrank",
                    "securitydomainid",
                    "credentialid",
                    "providerid",
                    "mappingid" -> true;
            default -> false;
        };
    }

    private static String requireSafeText(final String value, final String fieldName, final int maxLength) {
        final String text = requireBoundedText(value, fieldName, maxLength);
        rejectSensitiveText(text, fieldName);
        return text;
    }

    private static String requireBoundedText(final String value, final String fieldName, final int maxLength) {
        Objects.requireNonNull(value, fieldName);
        final String text = value.trim();
        if (text.isEmpty()) {
            throw new IdentityRepositoryFormatException(fieldName + " must not be blank.");
        }
        if (text.length() > maxLength) {
            throw new IdentityRepositoryFormatException(fieldName + " exceeds the maximum length.");
        }
        validateUnicodeScalarValues(text, fieldName);
        return text;
    }

    private static void rejectSensitiveText(final String value, final String fieldName) {
        final String lower = value.toLowerCase(java.util.Locale.ROOT);
        if (lower.startsWith("secret:")
                || lower.startsWith("literal:")
                || lower.startsWith("raw:")
                || lower.startsWith("bearer ")
                || lower.startsWith("jwt:")
                || lower.contains("password")
                || lower.contains("access_token")
                || lower.contains("id_token")
                || lower.contains("private key")
                || lower.contains("-----begin")
                || lower.contains("<saml")
                || lower.contains("certificate chain")) {
            throw new IdentityRepositoryFormatException(fieldName + " must not contain raw security material.");
        }
    }

    private static void rejectSortedDuplicate(final List<String> values, final String fieldName) {
        for (int index = 1; index < values.size(); index++) {
            if (values.get(index - 1).equals(values.get(index))) {
                throw new IdentityRepositoryFormatException(fieldName + " contains a duplicate value.");
            }
        }
    }

    private static boolean isLowerHex(final char character) {
        return character >= '0' && character <= '9' || character >= 'a' && character <= 'f';
    }
}

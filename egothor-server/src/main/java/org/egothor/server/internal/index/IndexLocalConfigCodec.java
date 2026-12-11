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

package org.egothor.server.internal.index;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.egothor.server.internal.catalog.CatalogIndexState;
import org.egothor.server.internal.catalog.CatalogOfflineReason;
import org.egothor.server.internal.pipeline.PipelineDescriptor;

/**
 * Narrow canonical JSON codec for {@link IndexLocalConfig}.
 */
final class IndexLocalConfigCodec {

    private static final String CHECKSUM_ABSENT = "";

    String encode(final IndexLocalConfig config) {
        final String content = encodeEnvelope(config, CHECKSUM_ABSENT);
        final String checksum = IndexHashes.sha256Hex(content, "index config checksum content");
        return encodeEnvelope(config, checksum);
    }

    IndexLocalConfig decode(final String content) {
        final Object parsed = new Parser(content).parse();
        final Map<String, Object> root = asObject(parsed, "root");
        requireFields(root, "format", "version", "indexId", "sequence", "payload", "checksum");
        final String checksum = string(root, "checksum");
        final LinkedHashMap<String, Object> withoutChecksum = new LinkedHashMap<>();
        withoutChecksum.put("format", root.get("format"));
        withoutChecksum.put("version", root.get("version"));
        withoutChecksum.put("indexId", root.get("indexId"));
        withoutChecksum.put("sequence", root.get("sequence"));
        withoutChecksum.put("payload", root.get("payload"));
        withoutChecksum.put("checksum", CHECKSUM_ABSENT);
        final String canonicalWithoutChecksum = writeObject(withoutChecksum);
        final String expected = IndexHashes.sha256Hex(canonicalWithoutChecksum, "index config checksum content");
        if (!expected.equals(checksum)) {
            throw new IndexLifecycleException("Index config checksum mismatch.");
        }
        if (!IndexLocalConfig.FORMAT.equals(string(root, "format"))) {
            throw new IndexLifecycleException("Unsupported index config format.");
        }
        if (number(root, "version") != IndexLocalConfig.VERSION) {
            throw new IndexLifecycleException("Unsupported index config version.");
        }
        final IndexLocalConfig config = new IndexLocalConfig(
                string(root, "indexId"),
                number(root, "sequence"),
                payload(asObject(root.get("payload"), "payload")));
        verifyPayloadFingerprint(config.payload());
        final String reencoded = encode(config);
        if (!reencoded.equals(content)) {
            throw new IndexLifecycleException("Index config is not canonical.");
        }
        return config;
    }

    String canonicalPayload(final IndexLocalConfigPayload payload) {
        return writeObject(payloadMap(payload));
    }

    String payloadFingerprint(final IndexLocalConfigPayload payload) {
        final IndexLocalConfigPayload placeholder =
                payload.withConfigFingerprint(IndexLocalConfigPayload.CONFIG_FINGERPRINT_PLACEHOLDER);
        return IndexHashes.sha256Hex(canonicalPayload(placeholder), "index config payload fingerprint");
    }

    private void verifyPayloadFingerprint(final IndexLocalConfigPayload payload) {
        final String expected = payloadFingerprint(payload);
        if (!expected.equals(payload.configFingerprint())) {
            throw new IndexLifecycleException("Index config payload fingerprint mismatch.");
        }
    }

    private static String encodeEnvelope(final IndexLocalConfig config, final String checksum) {
        final LinkedHashMap<String, Object> root = new LinkedHashMap<>();
        root.put("format", IndexLocalConfig.FORMAT);
        root.put("version", Long.valueOf(IndexLocalConfig.VERSION));
        root.put("indexId", config.indexId());
        root.put("sequence", Long.valueOf(config.sequence()));
        root.put("payload", payloadMap(config.payload()));
        root.put("checksum", checksum);
        return writeObject(root);
    }

    private static LinkedHashMap<String, Object> payloadMap(final IndexLocalConfigPayload payload) {
        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("state", payload.state().name());
        map.put("offlineReason", payload.offlineReason() == null ? null : payload.offlineReason().name());
        map.put("ownerSubjectId", payload.ownerSubjectId());
        map.put("productProfile", payload.productProfile().name());
        map.put("retentionProfile", payload.retentionProfile().name());
        map.put("dynamizationProfile", payload.dynamizationProfile().name());
        map.put("termHashBinding", termHashMap(payload.termHashBinding()));
        map.put("kernelFeatures", kernelFeatureMap(payload.kernelFeatures()));
        map.put("auditPolicy", auditPolicyMap(payload.auditPolicy()));
        map.put("capabilities", enumSet(payload.capabilities()));
        map.put("pipelineSnapshots", snapshotList(payload.pipelineSnapshots()));
        map.put("fields", fieldList(payload.fields()));
        map.put("createOffline", Boolean.valueOf(payload.createOffline()));
        map.put("riskAccepted", Boolean.valueOf(payload.riskAccepted()));
        map.put("idleOpenHandleHardTimeoutMillis", Long.valueOf(payload.idleOpenHandleHardTimeoutMillis()));
        map.put("autoStart", Boolean.valueOf(payload.autoStart()));
        map.put("configFingerprint", payload.configFingerprint());
        return map;
    }

    private static LinkedHashMap<String, Object> termHashMap(final IndexTermHashBinding binding) {
        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("functionKind", binding.functionKind());
        map.put("functionId", binding.functionId());
        map.put("functionVersion", Long.valueOf(binding.functionVersion()));
        map.put("configFingerprint", binding.configFingerprint());
        map.put("externalContextFingerprint", binding.externalContextFingerprint());
        map.put("outputBits", Long.valueOf(binding.outputBits()));
        map.put("compatibilityFingerprint", binding.compatibilityFingerprint());
        return map;
    }

    private static LinkedHashMap<String, Object> kernelFeatureMap(final IndexKernelFeatureSummary features) {
        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("emptyPersistentOpenSupported", Boolean.valueOf(features.emptyPersistentOpenSupported()));
        map.put("deleteByDocumentKeySupported", Boolean.valueOf(features.deleteByDocumentKeySupported()));
        map.put("deleteByQuerySupported", Boolean.valueOf(features.deleteByQuerySupported()));
        map.put("prefixQuerySupported", Boolean.valueOf(features.prefixQuerySupported()));
        map.put("canonicalTermEvidenceModeSupported", Boolean.valueOf(features.canonicalTermEvidenceModeSupported()));
        map.put("publicPersistentLexiconApiAvailable", Boolean.valueOf(features.publicPersistentLexiconApiAvailable()));
        map.put("publicDynamizationControlApiAvailable", Boolean.valueOf(features.publicDynamizationControlApiAvailable()));
        return map;
    }

    private static LinkedHashMap<String, Object> auditPolicyMap(final IndexAuditPolicy policy) {
        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("auditLifecycle", Boolean.valueOf(policy.auditLifecycle()));
        map.put("auditQueries", Boolean.valueOf(policy.auditQueries()));
        map.put("auditDocumentAdds", Boolean.valueOf(policy.auditDocumentAdds()));
        map.put("auditDocumentUpdates", Boolean.valueOf(policy.auditDocumentUpdates()));
        map.put("auditDocumentDeletes", Boolean.valueOf(policy.auditDocumentDeletes()));
        map.put("auditIndexingDetails", Boolean.valueOf(policy.auditIndexingDetails()));
        return map;
    }

    private static List<Object> enumSet(final Set<IndexCapability> capabilities) {
        final ArrayList<Object> result = new ArrayList<>(capabilities.size());
        final ArrayList<IndexCapability> sorted = new ArrayList<>(capabilities);
        sorted.sort(Enum::compareTo);
        for (final IndexCapability capability : sorted) {
            result.add(capability.name());
        }
        return result;
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private static List<Object> snapshotList(final List<IndexPipelineSnapshotRecord> snapshots) {
        final ArrayList<Object> result = new ArrayList<>(snapshots.size());
        for (final IndexPipelineSnapshotRecord snapshot : snapshots) {
            final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
            map.put("snapshotId", snapshot.snapshotId());
            map.put("sourceTemplateId", snapshot.sourceTemplateId());
            map.put("sourceTemplateVersion", Long.valueOf(snapshot.sourceTemplateVersion()));
            map.put("sourceTemplateFingerprint", snapshot.sourceTemplateFingerprint());
            map.put("snapshotFingerprint", snapshot.snapshotFingerprint());
            map.put("analyzerId", snapshot.analyzerId());
            map.put("descriptor", descriptorMap(snapshot.descriptor()));
            map.put("createdAt", snapshot.createdAt().toString());
            map.put("modifiedFromTemplate", Boolean.valueOf(snapshot.modifiedFromTemplate()));
            result.add(map);
        }
        return result;
    }

    private static LinkedHashMap<String, Object> descriptorMap(final PipelineDescriptor descriptor) {
        final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put("analyzerName", descriptor.analyzerName());
        map.put("tokenizerComponentId", descriptor.tokenizerComponentId());
        map.put("charFilterComponentIds", stringList(descriptor.charFilterComponentIds()));
        map.put("tokenFilterComponentIds", stringList(descriptor.tokenFilterComponentIds()));
        map.put("normalizerComponentIds", stringList(descriptor.normalizerComponentIds()));
        map.put("languageTag", descriptor.languageTag());
        map.put("caseFolding", descriptor.caseFolding());
        map.put("stemming", descriptor.stemming());
        map.put("stopwordsRef", descriptor.stopwordsRef());
        map.put("synonymsRef", descriptor.synonymsRef());
        map.put("charMapRef", descriptor.charMapRef());
        map.put("componentOptions", stringMap(descriptor.componentOptions()));
        map.put("analyzerId", descriptor.analyzerId());
        return map;
    }

    private static List<Object> stringList(final List<String> values) {
        return List.copyOf(values);
    }

    private static LinkedHashMap<String, Object> stringMap(final Map<String, String> values) {
        final ArrayList<String> keys = new ArrayList<>(values.keySet());
        Collections.sort(keys);
        final LinkedHashMap<String, Object> result = new LinkedHashMap<>();
        for (final String key : keys) {
            result.put(key, values.get(key));
        }
        return result;
    }

    @SuppressWarnings("PMD.AvoidInstantiatingObjectsInLoops")
    private static List<Object> fieldList(final List<IndexFieldDescriptor> fields) {
        final ArrayList<Object> result = new ArrayList<>(fields.size());
        for (final IndexFieldDescriptor field : fields) {
            final LinkedHashMap<String, Object> map = new LinkedHashMap<>();
            map.put("fieldName", field.fieldName());
            map.put("fieldId", Long.valueOf(field.fieldId()));
            map.put("fieldType", field.fieldType().name());
            map.put("searchable", Boolean.valueOf(field.searchable()));
            map.put("stored", Boolean.valueOf(field.stored()));
            map.put("multiValue", Boolean.valueOf(field.multiValue()));
            map.put("required", Boolean.valueOf(field.required()));
            map.put("pipelineSnapshotRef", field.pipelineSnapshotRef());
            map.put("capabilities", enumSet(field.capabilities()));
            result.add(map);
        }
        return result;
    }

    private static IndexLocalConfigPayload payload(final Map<String, Object> map) {
        requireFields(
                map,
                "state",
                "offlineReason",
                "ownerSubjectId",
                "productProfile",
                "retentionProfile",
                "dynamizationProfile",
                "termHashBinding",
                "kernelFeatures",
                "auditPolicy",
                "capabilities",
                "pipelineSnapshots",
                "fields",
                "createOffline",
                "riskAccepted",
                "idleOpenHandleHardTimeoutMillis",
                "autoStart",
                "configFingerprint");
        return new IndexLocalConfigPayload(
                CatalogIndexState.valueOf(string(map, "state")),
                nullableEnum(CatalogOfflineReason.class, map.get("offlineReason")),
                string(map, "ownerSubjectId"),
                IndexProductProfile.valueOf(string(map, "productProfile")),
                IndexRetentionProfile.valueOf(string(map, "retentionProfile")),
                IndexDynamizationProfile.valueOf(string(map, "dynamizationProfile")),
                termHash(asObject(map.get("termHashBinding"), "termHashBinding")),
                kernelFeatures(asObject(map.get("kernelFeatures"), "kernelFeatures")),
                auditPolicy(asObject(map.get("auditPolicy"), "auditPolicy")),
                capabilities(array(map, "capabilities")),
                snapshots(array(map, "pipelineSnapshots")),
                fields(array(map, "fields")),
                bool(map, "createOffline"),
                bool(map, "riskAccepted"),
                number(map, "idleOpenHandleHardTimeoutMillis"),
                bool(map, "autoStart"),
                string(map, "configFingerprint"));
    }

    private static IndexTermHashBinding termHash(final Map<String, Object> map) {
        requireFields(
                map,
                "functionKind",
                "functionId",
                "functionVersion",
                "configFingerprint",
                "externalContextFingerprint",
                "outputBits",
                "compatibilityFingerprint");
        return new IndexTermHashBinding(
                string(map, "functionKind"),
                string(map, "functionId"),
                intNumber(map, "functionVersion", 0, Integer.MAX_VALUE),
                string(map, "configFingerprint"),
                string(map, "externalContextFingerprint"),
                intNumber(map, "outputBits", 1, Integer.MAX_VALUE),
                string(map, "compatibilityFingerprint"));
    }

    private static IndexKernelFeatureSummary kernelFeatures(final Map<String, Object> map) {
        requireFields(
                map,
                "emptyPersistentOpenSupported",
                "deleteByDocumentKeySupported",
                "deleteByQuerySupported",
                "prefixQuerySupported",
                "canonicalTermEvidenceModeSupported",
                "publicPersistentLexiconApiAvailable",
                "publicDynamizationControlApiAvailable");
        return new IndexKernelFeatureSummary(
                bool(map, "emptyPersistentOpenSupported"),
                bool(map, "deleteByDocumentKeySupported"),
                bool(map, "deleteByQuerySupported"),
                bool(map, "prefixQuerySupported"),
                bool(map, "canonicalTermEvidenceModeSupported"),
                bool(map, "publicPersistentLexiconApiAvailable"),
                bool(map, "publicDynamizationControlApiAvailable"));
    }

    private static IndexAuditPolicy auditPolicy(final Map<String, Object> map) {
        requireFields(
                map,
                "auditLifecycle",
                "auditQueries",
                "auditDocumentAdds",
                "auditDocumentUpdates",
                "auditDocumentDeletes",
                "auditIndexingDetails");
        return new IndexAuditPolicy(
                bool(map, "auditLifecycle"),
                bool(map, "auditQueries"),
                bool(map, "auditDocumentAdds"),
                bool(map, "auditDocumentUpdates"),
                bool(map, "auditDocumentDeletes"),
                bool(map, "auditIndexingDetails"));
    }

    private static Set<IndexCapability> capabilities(final List<Object> values) {
        final EnumSet<IndexCapability> set = EnumSet.noneOf(IndexCapability.class);
        for (final Object value : values) {
            set.add(IndexCapability.valueOf(asString(value, "capability")));
        }
        return Set.copyOf(set);
    }

    private static List<IndexPipelineSnapshotRecord> snapshots(final List<Object> values) {
        final ArrayList<IndexPipelineSnapshotRecord> result = new ArrayList<>(values.size());
        for (final Object value : values) {
            final Map<String, Object> map = asObject(value, "pipelineSnapshot");
            requireFields(
                    map,
                    "snapshotId",
                    "sourceTemplateId",
                    "sourceTemplateVersion",
                    "sourceTemplateFingerprint",
                    "snapshotFingerprint",
                    "analyzerId",
                    "descriptor",
                    "createdAt",
                    "modifiedFromTemplate");
            result.add(new IndexPipelineSnapshotRecord(
                    string(map, "snapshotId"),
                    string(map, "sourceTemplateId"),
                    intNumber(map, "sourceTemplateVersion", 1, Integer.MAX_VALUE),
                    string(map, "sourceTemplateFingerprint"),
                    string(map, "snapshotFingerprint"),
                    string(map, "analyzerId"),
                    descriptor(asObject(map.get("descriptor"), "descriptor")),
                    java.time.Instant.parse(string(map, "createdAt")),
                    bool(map, "modifiedFromTemplate")));
        }
        return List.copyOf(result);
    }

    private static PipelineDescriptor descriptor(final Map<String, Object> map) {
        requireFields(
                map,
                "analyzerName",
                "tokenizerComponentId",
                "charFilterComponentIds",
                "tokenFilterComponentIds",
                "normalizerComponentIds",
                "languageTag",
                "caseFolding",
                "stemming",
                "stopwordsRef",
                "synonymsRef",
                "charMapRef",
                "componentOptions",
                "analyzerId");
        return new PipelineDescriptor(
                string(map, "analyzerName"),
                string(map, "tokenizerComponentId"),
                stringArray(array(map, "charFilterComponentIds"), "charFilterComponentIds"),
                stringArray(array(map, "tokenFilterComponentIds"), "tokenFilterComponentIds"),
                stringArray(array(map, "normalizerComponentIds"), "normalizerComponentIds"),
                string(map, "languageTag"),
                string(map, "caseFolding"),
                string(map, "stemming"),
                string(map, "stopwordsRef"),
                string(map, "synonymsRef"),
                string(map, "charMapRef"),
                decodedStringMap(asObject(map.get("componentOptions"), "componentOptions")),
                string(map, "analyzerId"));
    }

    private static List<String> stringArray(final List<Object> values, final String fieldName) {
        final ArrayList<String> result = new ArrayList<>(values.size());
        for (final Object value : values) {
            result.add(asString(value, fieldName));
        }
        return List.copyOf(result);
    }

    private static Map<String, String> decodedStringMap(final Map<String, Object> map) {
        final LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (final Map.Entry<String, Object> entry : map.entrySet()) {
            result.put(entry.getKey(), asString(entry.getValue(), "componentOptions"));
        }
        return Map.copyOf(result);
    }

    private static List<IndexFieldDescriptor> fields(final List<Object> values) {
        final ArrayList<IndexFieldDescriptor> result = new ArrayList<>(values.size());
        for (final Object value : values) {
            final Map<String, Object> map = asObject(value, "field");
            requireFields(
                    map,
                    "fieldName",
                    "fieldId",
                    "fieldType",
                    "searchable",
                    "stored",
                    "multiValue",
                    "required",
                    "pipelineSnapshotRef",
                    "capabilities");
            result.add(new IndexFieldDescriptor(
                    string(map, "fieldName"),
                    intNumber(map, "fieldId", 0, Integer.MAX_VALUE),
                    IndexFieldType.valueOf(string(map, "fieldType")),
                    bool(map, "searchable"),
                    bool(map, "stored"),
                    bool(map, "multiValue"),
                    bool(map, "required"),
                    string(map, "pipelineSnapshotRef"),
                    capabilities(array(map, "capabilities"))));
        }
        return List.copyOf(result);
    }

    private static <T extends Enum<T>> T nullableEnum(final Class<T> type, final Object value) {
        if (value == null) {
            return null;
        }
        return Enum.valueOf(type, asString(value, "enum"));
    }

    private static void requireFields(final Map<String, Object> map, final String... names) {
        if (map.size() != names.length) {
            throw new IndexLifecycleException("JSON object contains an unknown or missing field.");
        }
        for (final String name : names) {
            if (!map.containsKey(name)) {
                throw new IndexLifecycleException("JSON object is missing a required field.");
            }
        }
    }

    private static String string(final Map<String, Object> map, final String field) {
        return asString(map.get(field), field);
    }

    private static String asString(final Object value, final String field) {
        if (!(value instanceof String text)) {
            throw new IndexLifecycleException(field + " must be a string.");
        }
        return text;
    }

    private static long number(final Map<String, Object> map, final String field) {
        final Object value = map.get(field);
        if (!(value instanceof Long number)) {
            throw new IndexLifecycleException(field + " must be a number.");
        }
        return number.longValue();
    }

    private static int intNumber(
            final Map<String, Object> map,
            final String field,
            final int minimum,
            final int maximum) {
        final long value = number(map, field);
        if (value < minimum || value > maximum) {
            throw new IndexLifecycleException(field + " is outside supported integer bounds.");
        }
        return (int) value;
    }

    private static boolean bool(final Map<String, Object> map, final String field) {
        final Object value = map.get(field);
        if (!(value instanceof Boolean bool)) {
            throw new IndexLifecycleException(field + " must be a boolean.");
        }
        return bool.booleanValue();
    }

    private static List<Object> array(final Map<String, Object> map, final String field) {
        final Object value = map.get(field);
        if (!(value instanceof List<?> list)) {
            throw new IndexLifecycleException(field + " must be an array.");
        }
        return List.copyOf(list);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asObject(final Object value, final String field) {
        if (!(value instanceof Map<?, ?> map)) {
            throw new IndexLifecycleException(field + " must be an object.");
        }
        return (Map<String, Object>) map;
    }

    private static String writeObject(final Map<String, Object> map) {
        final StringBuilder builder = new StringBuilder(4096);
        writeValue(builder, map);
        return builder.toString();
    }

    private static void writeValue(final StringBuilder builder, final Object value) {
        if (value == null) {
            builder.append("null");
        } else if (value instanceof String text) {
            writeString(builder, text);
        } else if (value instanceof Long || value instanceof Boolean) {
            builder.append(value);
        } else if (value instanceof Map<?, ?> map) {
            builder.append('{');
            boolean first = true;
            for (final Map.Entry<?, ?> entry : map.entrySet()) {
                if (!first) {
                    builder.append(',');
                }
                first = false;
                writeString(builder, entry.getKey().toString());
                builder.append(':');
                writeValue(builder, entry.getValue());
            }
            builder.append('}');
        } else if (value instanceof List<?> list) {
            builder.append('[');
            for (int index = 0; index < list.size(); index++) {
                if (index > 0) {
                    builder.append(',');
                }
                writeValue(builder, list.get(index));
            }
            builder.append(']');
        } else {
            throw new IndexLifecycleException("Unsupported JSON value type.");
        }
    }

    private static void writeString(final StringBuilder builder, final String value) {
        IndexValidation.validateText(value, "jsonString", IndexValidation.MAX_INDEX_CONFIG_BYTES, true);
        builder.append('"');
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '"' || character == '\\') {
                builder.append('\\').append(character);
            } else {
                builder.append(character);
            }
        }
        builder.append('"');
    }

    private static final class Parser {
        private final String text;
        private int index;

        Parser(final String text) {
            this.text = Objects.requireNonNull(text, "text");
            if (text.length() > IndexValidation.MAX_INDEX_CONFIG_BYTES) {
                throw new IndexLifecycleException("Index config JSON exceeds the maximum supported size.");
            }
        }

        Object parse() {
            final Object value = parseValue();
            if (index != text.length()) {
                throw new IndexLifecycleException("Trailing JSON content is not allowed.");
            }
            return value;
        }

        private Object parseValue() {
            if (index >= text.length()) {
                throw new IndexLifecycleException("Unexpected end of JSON.");
            }
            final char current = text.charAt(index);
            return switch (current) {
                case '{' -> parseObject();
                case '[' -> parseArray();
                case '"' -> parseString();
                case 't' -> literal("true", Boolean.TRUE);
                case 'f' -> literal("false", Boolean.FALSE);
                case 'n' -> literal("null", null);
                default -> {
                    if (current >= '0' && current <= '9') {
                        yield parseNumber();
                    }
                    throw new IndexLifecycleException("Unexpected JSON token.");
                }
            };
        }

        private Map<String, Object> parseObject() {
            index++;
            final LinkedHashMap<String, Object> result = new LinkedHashMap<>();
            if (consume('}')) {
                return result;
            }
            while (true) {
                final String key = parseString();
                expect(':');
                if (result.put(key, parseValue()) != null) {
                    throw new IndexLifecycleException("Duplicate JSON object field is not allowed.");
                }
                if (consume('}')) {
                    return result;
                }
                expect(',');
            }
        }

        private List<Object> parseArray() {
            index++;
            final ArrayList<Object> result = new ArrayList<>();
            if (consume(']')) {
                return List.copyOf(result);
            }
            while (true) {
                result.add(parseValue());
                if (consume(']')) {
                    return List.copyOf(result);
                }
                expect(',');
            }
        }

        private String parseString() {
            expect('"');
            final StringBuilder builder = new StringBuilder();
            while (index < text.length()) {
                final char current = text.charAt(index);
                index++;
                if (current == '"') {
                    return IndexValidation.validateText(
                            builder.toString(),
                            "jsonString",
                            IndexValidation.MAX_INDEX_CONFIG_BYTES,
                            true);
                }
                if (current == '\\') {
                    if (index >= text.length()) {
                        throw new IndexLifecycleException("Invalid JSON escape.");
                    }
                    final char escaped = text.charAt(index);
                    index++;
                    if (escaped != '"' && escaped != '\\') {
                        throw new IndexLifecycleException("Non-canonical JSON escape is not allowed.");
                    }
                    builder.append(escaped);
                } else {
                    builder.append(current);
                }
            }
            throw new IndexLifecycleException("Unterminated JSON string.");
        }

        private Long parseNumber() {
            long value = 0L;
            while (index < text.length()) {
                final char current = text.charAt(index);
                if (current < '0' || current > '9') {
                    break;
                }
                value = Math.addExact(Math.multiplyExact(value, 10L), current - '0');
                index++;
            }
            return Long.valueOf(value);
        }

        private Object literal(final String literal, final Object value) {
            if (!text.startsWith(literal, index)) {
                throw new IndexLifecycleException("Invalid JSON literal.");
            }
            index += literal.length();
            return value;
        }

        private void expect(final char expected) {
            if (!consume(expected)) {
                throw new IndexLifecycleException("Expected JSON character is missing.");
            }
        }

        private boolean consume(final char expected) {
            if (index < text.length() && text.charAt(index) == expected) {
                index++;
                return true;
            }
            return false;
        }
    }
}

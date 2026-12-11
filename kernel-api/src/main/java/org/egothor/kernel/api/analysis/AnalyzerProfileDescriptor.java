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

package org.egothor.kernel.api.analysis;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable descriptor for an analyzer pipeline and its deterministic identity.
 *
 * <p>The analyzer model is a format tokenizer followed by zero or more token filters:</p>
 *
 * <pre>{@code
 * FormatTokenizer -> TokenFilter* -> weighted positional token stream
 * }</pre>
 *
 * <p>The descriptor is a control-plane object. It is suitable for schema configuration,
 * compatibility checks, diagnostics, and deterministic identity derivation. Runtime analyzer
 * execution must resolve the descriptor into reusable execution state before token processing and
 * must not traverse descriptor objects, perform SPI lookup, use reflection, or perform registry
 * lookup for each emitted token.</p>
 *
 * <p>Analyzer identity is derived from a canonical byte encoding. The encoding includes tokenizer
 * kind, extension kind, version, and options; filter kind, extension kind, version, language,
 * fingerprint, options, and chain order; Unicode policy; and weight policy. The diagnostic
 * analyzer name is intentionally excluded from identity, so equal names are not sufficient for
 * query-time equivalence and different names may still be equivalent when the canonical descriptor
 * bytes are equal. Query-time binding may also use separate query analyzer descriptors for
 * validation and diagnostics. Such descriptors do not automatically replace the indexed
 * {@link AnalyzerId} used in term-hash preimages; query binding must explicitly select the target
 * index analyzer id before hashing query-produced canonical bytes.</p>
 * <p>Instances are immutable and thread-safe. The constructor defensively copies the filter chain,
 * and descriptor byte accessors return defensive copies. The descriptor owns no tokenizer, filter,
 * model, file, memory mapping, or other runtime resource; implementations that resolve a descriptor
 * into executable analyzer state own and document those resources separately. Memory use is
 * proportional to the number of filters, option entries, and canonical descriptor bytes.</p>
 *
 * <p>Example:</p>
 *
 * <pre>{@code
 * AnalyzerProfileDescriptor descriptor = new AnalyzerProfileDescriptor(
 *         "english-default",
 *         FormatTokenizerDescriptor.plainText("1", Map.of()),
 *         List.of(
 *                 TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.ENGLISH),
 *                 TokenFilterDescriptor.stoplist(
 *                         "1",
 *                         AnalyzerLanguage.ENGLISH,
 *                         "sha256:...",
 *                         "org/example/stoplists/en.txt")),
 *         AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
 *         AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
 * descriptor.validateForGammaG1();
 * }</pre>
 *
 * @apiNote The canonical descriptor encoding is the Gamma G1 identity contract for this API
 *          version. Future compatibility changes must introduce a new canonical encoding version
 *          instead of silently reinterpreting existing canonical bytes.
 */
public final class AnalyzerProfileDescriptor {

    private static final int CANONICAL_ENCODING_VERSION = 1;
    private static final byte[] MAGIC = "GDBS-ANALYZER-PROFILE".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_FILTER_COUNT = 32;
    private static final int MAX_CANONICAL_DESCRIPTOR_BYTES = 65_536;

    private final String name;
    private final FormatTokenizerDescriptor tokenizer;
    private final List<TokenFilterDescriptor> filters;
    private final AnalyzerUnicodePolicy unicodePolicy;
    private final AnalyzerWeightPolicy weightPolicy;
    private final byte[] canonicalDescriptorBytes;
    private final AnalyzerCompatibilityFingerprint compatibilityFingerprint;
    private final AnalyzerId analyzerId;

    /**
     * Creates a validated analyzer profile descriptor.
     *
     * @param name diagnostic analyzer name; not part of analyzer identity
     * @param tokenizer tokenizer descriptor for the first pipeline stage
     * @param filters ordered filter chain; order is part of analyzer identity, and the supplied
     *        list is defensively copied
     * @param unicodePolicy Unicode policy that contributes to identity
     * @param weightPolicy weight distribution policy that contributes to identity
     * @throws NullPointerException if any required parameter or filter element is {@code null}
     * @throws IllegalArgumentException if {@code name} is blank
     */
    public AnalyzerProfileDescriptor(
            final String name,
            final FormatTokenizerDescriptor tokenizer,
            final List<TokenFilterDescriptor> filters,
            final AnalyzerUnicodePolicy unicodePolicy,
            final AnalyzerWeightPolicy weightPolicy) {
        this.name = FormatTokenizerDescriptor.requireNonBlank(name, "name");
        this.tokenizer = Objects.requireNonNull(tokenizer, "tokenizer");
        Objects.requireNonNull(filters, "filters");
        if (filters.size() > MAX_FILTER_COUNT) {
            throw new IllegalArgumentException("filters must contain at most "
                    + MAX_FILTER_COUNT + " entries: " + filters.size());
        }
        for (int index = 0; index < filters.size(); index++) {
            Objects.requireNonNull(filters.get(index), "filters[" + index + "]");
        }
        this.filters = List.copyOf(filters);
        this.unicodePolicy = Objects.requireNonNull(unicodePolicy, "unicodePolicy");
        this.weightPolicy = Objects.requireNonNull(weightPolicy, "weightPolicy");
        this.canonicalDescriptorBytes = encodeCanonicalDescriptor();
        if (canonicalDescriptorBytes.length > MAX_CANONICAL_DESCRIPTOR_BYTES) {
            throw new IllegalArgumentException("canonical analyzer descriptor must be at most "
                    + MAX_CANONICAL_DESCRIPTOR_BYTES + " bytes: " + canonicalDescriptorBytes.length);
        }
        final byte[] digest = sha256(canonicalDescriptorBytes);
        this.analyzerId = AnalyzerId.fromDigest(digest);
        this.compatibilityFingerprint = new AnalyzerCompatibilityFingerprint(this.analyzerId);
    }

    /**
     * Returns the diagnostic analyzer name.
     *
     * @return analyzer name supplied by configuration; not part of identity
     */
    public String name() {
        return name;
    }

    /**
     * Returns the tokenizer descriptor.
     *
     * @return tokenizer descriptor; the descriptor is immutable
     */
    public FormatTokenizerDescriptor tokenizer() {
        return tokenizer;
    }

    /**
     * Returns the ordered filter chain.
     *
     * @return immutable ordered filter descriptors; the returned list is unmodifiable
     */
    public List<TokenFilterDescriptor> filters() {
        return filters;
    }

    /**
     * Returns the Unicode policy that contributes to analyzer identity.
     *
     * @return Unicode policy
     */
    public AnalyzerUnicodePolicy unicodePolicy() {
        return unicodePolicy;
    }

    /**
     * Returns the weight distribution policy that contributes to analyzer identity.
     *
     * @return analyzer weight policy
     */
    public AnalyzerWeightPolicy weightPolicy() {
        return weightPolicy;
    }

    /**
     * Returns the full deterministic analyzer id derived from canonical descriptor bytes.
     *
     * <p>The id is the SHA-256 digest of this descriptor's canonical encoding and is suitable for
     * use in term-hash preimages. It is not a compact local ordinal, registry handle, display id,
     * or process-local object identity.</p>
     *
     * @return full deterministic analyzer id
     */
    public AnalyzerId analyzerId() {
        return analyzerId;
    }

    /**
     * Returns the compatibility identity backed by the full analyzer id.
     *
     * @return compatibility identity for query-time analyzer equivalence checks
     */
    public AnalyzerCompatibilityFingerprint compatibilityFingerprint() {
        return compatibilityFingerprint;
    }

    /**
     * Returns the length of the canonical descriptor encoding.
     *
     * @return canonical descriptor byte length
     */
    public int canonicalDescriptorByteLength() {
        return canonicalDescriptorBytes.length;
    }

    /**
     * Returns a defensive copy of the canonical descriptor encoding.
     *
     * <p>The returned array is owned by the caller and may be modified. Calling this method
     * allocates one array whose length is {@link #canonicalDescriptorByteLength()}.</p>
     *
     * @return canonical descriptor bytes
     */
    public byte[] copyCanonicalDescriptorBytes() {
        return canonicalDescriptorBytes.clone();
    }

    /**
     * Returns whether this descriptor has the same descriptor identity as another descriptor.
     *
     * <p>Equivalence compares the precomputed compatibility fingerprints backed by the full
     * deterministic analyzer id. Analyzer names are not considered. This method is an exact
     * descriptor-identity helper; it is not a substitute for future explicit query-analyzer to
     * index-analyzer compatibility binding where the query analyzer descriptor may intentionally
     * differ from the indexed analyzer descriptor.</p>
     *
     * @param other descriptor to compare with this descriptor
     * @return {@code true} when compatibility fingerprints are equal; otherwise {@code false}
     */
    public boolean isEquivalentTo(final AnalyzerProfileDescriptor other) {
        return other != null && compatibilityFingerprint.equivalentTo(other.compatibilityFingerprint);
    }

    /**
     * Validates this descriptor against the built-in Gamma G1 analyzer surface.
     *
     * <p>Gamma G1 accepts the {@link FormatTokenizerKind#PLAIN_TEXT} tokenizer and the executable
     * built-in {@link TokenFilterKind#LOWERCASE}, {@link TokenFilterKind#STOPLIST}, and
     * {@link TokenFilterKind#RADIXOR_STEM} filters. {@link TokenFilterKind#REMOVE_DIACRITICS} is
     * currently descriptor-visible compatibility vocabulary only and is rejected here until a
     * runtime implementation is explicitly added. Extension tokenizers and filters are descriptor
     * boundaries only and are rejected by this validation method. The weight policy must be
     * {@link AnalyzerWeightPolicy#PRESERVE_DECLARED_WEIGHTS}. Runtime implementations should call
     * this or an equivalent validation method at configuration or open time.</p>
     *
     * <p>The method performs deterministic in-memory validation only. It does not load analyzer
     * implementations, open files, inspect stoplist or model resources, perform SPI lookup, or
     * allocate runtime analyzer workspaces.</p>
     *
     * @throws IllegalArgumentException if this descriptor uses an unsupported tokenizer, filter, or
     *         weight policy for the Gamma G1 built-in surface
     */
    public void validateForGammaG1() {
        if (tokenizer.kind() != FormatTokenizerKind.PLAIN_TEXT) {
            throw new IllegalArgumentException("Gamma G1 supports only the PLAIN_TEXT tokenizer kind.");
        }
        if (weightPolicy != AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS) {
            throw new IllegalArgumentException("Gamma G1 supports only PRESERVE_DECLARED_WEIGHTS.");
        }
        for (int index = 0; index < filters.size(); index++) {
            final TokenFilterKind kind = filters.get(index).kind();
            if (kind != TokenFilterKind.LOWERCASE
                    && kind != TokenFilterKind.STOPLIST
                    && kind != TokenFilterKind.RADIXOR_STEM) {
                throw new IllegalArgumentException("Gamma G1 does not support filter kind at index "
                        + index + ": " + kind);
            }
        }
    }

    private byte[] encodeCanonicalDescriptor() {
        try {
            final ByteArrayOutputStream byteOutput = new ByteArrayOutputStream(256);
            final DataOutputStream output = new DataOutputStream(byteOutput);
            writeBytes(output, MAGIC);
            output.writeInt(CANONICAL_ENCODING_VERSION);
            writeTokenizer(output, tokenizer);
            output.writeInt(filters.size());
            for (TokenFilterDescriptor filter : filters) {
                writeFilter(output, filter);
            }
            writeString(output, unicodePolicy.name());
            writeString(output, weightPolicy.name());
            output.flush();
            return byteOutput.toByteArray();
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to encode analyzer descriptor.", exception);
        }
    }

    private static void writeTokenizer(
            final DataOutputStream output,
            final FormatTokenizerDescriptor descriptor) throws IOException {
        writeString(output, descriptor.kind().name());
        writeString(output, descriptor.extensionKind());
        writeString(output, descriptor.version());
        writeOptions(output, descriptor.options());
    }

    private static void writeFilter(
            final DataOutputStream output,
            final TokenFilterDescriptor descriptor) throws IOException {
        writeString(output, descriptor.kind().name());
        writeString(output, descriptor.extensionKind());
        writeString(output, descriptor.version());
        writeString(output, descriptor.language().tag());
        writeString(output, descriptor.fingerprint());
        writeOptions(output, descriptor.options());
    }

    private static void writeOptions(
            final DataOutputStream output,
            final Map<String, String> options) throws IOException {
        final ArrayList<String> keys = new ArrayList<>(options.keySet());
        Collections.sort(keys);
        output.writeInt(keys.size());
        for (String key : keys) {
            writeString(output, key);
            writeString(output, options.get(key));
        }
    }

    private static void writeString(final DataOutputStream output, final String value)
            throws IOException {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        writeBytes(output, bytes);
    }

    private static void writeBytes(final DataOutputStream output, final byte[] bytes)
            throws IOException {
        output.writeInt(bytes.length);
        output.write(bytes);
    }

    private static byte[] sha256(final byte[] bytes) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(bytes);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

}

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

package org.egothor.kernel.analysis.internal;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;

/**
 * Loads UTF-8 stoplist resources during analyzer plan compilation.
 *
 * <p>The deterministic resource policy is: one stopword per line; leading and trailing Unicode
 * whitespace is ignored; empty lines are ignored; a line whose first non-whitespace character is
 * {@code '#'} is ignored as a comment; inline {@code '#'} characters are part of the stopword.
 * Parsed stopwords are encoded as UTF-8, sorted by unsigned byte order, deduplicated, and
 * fingerprinted through a canonical SHA-256 encoding. Resource loading, decoding, sorting,
 * deduplication, and fingerprinting occur outside token loops.</p>
 */
public final class StoplistResourceLoader {

    /**
     * Stoplist filter option naming the classpath resource to load.
     */
    public static final String OPTION_RESOURCE = "resource";

    private static final int MAX_RESOURCE_BYTES = 1_048_576;
    private static final int MAX_STOPWORD_COUNT = 65_536;
    private static final int MAX_STOPWORD_UTF8_BYTES = 256;
    private static final int READ_BUFFER_BYTES = 8192;
    private static final Comparator<byte[]> UNSIGNED_BYTES = StoplistResourceLoader::compareUnsigned;
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private StoplistResourceLoader() {
        // Utility class.
    }

    /**
     * Loads, validates, and fingerprints one classpath stoplist resource using this runtime class
     * as the resource owner.
     *
     * @param resourceName stable classpath resource name
     * @return loaded stoplist resource
     * @throws IllegalArgumentException if the resource name is invalid, the resource is missing,
     *         the UTF-8 content is invalid, or the parsed stoplist violates resource limits
     */
    public static StoplistResource load(final String resourceName) {
        return load(resourceName, StoplistResourceLoader.class);
    }

    /**
     * Loads, validates, and fingerprints one classpath stoplist resource using an explicit owning
     * class.
     *
     * <p>Analyzer plans pass a class from the owning runtime module explicitly so resource
     * resolution does not depend on the thread context class loader.</p>
     *
     * @param resourceName stable classpath resource name
     * @param resourceOwner class whose module and class path own the stoplist resource
     * @return loaded stoplist resource
     * @throws IllegalArgumentException if the resource name is invalid, the resource is missing,
     *         the UTF-8 content is invalid, or the parsed stoplist violates resource limits
     */
    public static StoplistResource load(final String resourceName, final Class<?> resourceOwner) {
        Objects.requireNonNull(resourceOwner, "resourceOwner");
        final String validatedName = validateResourceName(resourceName);
        final byte[] bytes = readResource(validatedName, resourceOwner);
        final String text = decodeUtf8(bytes, validatedName);
        final byte[][] entries = parseEntries(text);
        final String fingerprint = fingerprint(entries);
        return new StoplistResource(new StoplistTable(entries), fingerprint);
    }

    /**
     * Computes the canonical fingerprint for a classpath stoplist resource.
     *
     * <p>This method uses the same loading and canonicalization policy as {@link #load(String)} and
     * is intended for tests and benchmark fixtures that need to create descriptors with matching
     * content identity.</p>
     *
     * @param resourceName stable classpath resource name
     * @return canonical {@code sha256:<64 hex>} fingerprint
     */
    public static String fingerprintResource(final String resourceName) {
        return load(resourceName).fingerprint();
    }

    private static String validateResourceName(final String resourceName) {
        Objects.requireNonNull(resourceName, "resourceName");
        if (resourceName.isBlank()) {
            throw new IllegalArgumentException("Stoplist resource name must not be blank.");
        }
        if (resourceName.startsWith("/") || resourceName.contains("..") || resourceName.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("Stoplist resource name must be a relative classpath resource.");
        }
        for (int index = 0; index < resourceName.length(); index++) {
            if (Character.isISOControl(resourceName.charAt(index))) {
                throw new IllegalArgumentException("Stoplist resource name must not contain control characters.");
            }
        }
        return resourceName;
    }

    private static byte[] readResource(final String resourceName, final Class<?> resourceOwner) {
        try (InputStream input = resourceOwner.getResourceAsStream("/" + resourceName)) {
            if (input == null) {
                throw new IllegalArgumentException("Stoplist resource is missing: " + resourceName);
            }
            final ByteArrayOutputStream output = new ByteArrayOutputStream(READ_BUFFER_BYTES);
            final byte[] buffer = new byte[READ_BUFFER_BYTES];
            int total = 0;
            while (true) {
                final int read = input.read(buffer);
                if (read < 0) {
                    return output.toByteArray();
                }
                total = Math.addExact(total, read);
                if (total > MAX_RESOURCE_BYTES) {
                    throw new IllegalArgumentException("Stoplist resource exceeds maximum UTF-8 byte length.");
                }
                output.write(buffer, 0, read);
            }
        } catch (IOException exception) {
            throw new IllegalArgumentException("Unable to read stoplist resource: " + resourceName, exception);
        }
    }

    private static String decodeUtf8(final byte[] bytes, final String resourceName) {
        try {
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException exception) {
            throw new IllegalArgumentException("Stoplist resource is not valid UTF-8: " + resourceName, exception);
        }
    }

    private static byte[][] parseEntries(final String text) {
        final ArrayList<byte[]> entries = new ArrayList<>();
        int lineStart = 0;
        while (lineStart <= text.length()) {
            int lineEnd = lineStart;
            while (lineEnd < text.length() && text.charAt(lineEnd) != '\n' && text.charAt(lineEnd) != '\r') {
                lineEnd++;
            }
            addLine(text, lineStart, lineEnd, entries);
            if (lineEnd >= text.length()) {
                break;
            }
            lineStart = lineEnd + 1;
            if (text.charAt(lineEnd) == '\r' && lineStart < text.length() && text.charAt(lineStart) == '\n') {
                lineStart++;
            }
        }
        entries.sort(UNSIGNED_BYTES);
        return deduplicate(entries);
    }

    private static void addLine(
            final String text,
            final int lineStart,
            final int lineEnd,
            final ArrayList<byte[]> entries) {
        int start = lineStart;
        int end = lineEnd;
        while (start < end && Character.isWhitespace(text.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(text.charAt(end - 1))) {
            end--;
        }
        if (start == end || text.charAt(start) == '#') {
            return;
        }
        final String entry = text.substring(start, end);
        for (int index = 0; index < entry.length(); index++) {
            if (Character.isISOControl(entry.charAt(index))) {
                throw new IllegalArgumentException("Stoplist entries must not contain control characters.");
            }
        }
        final byte[] bytes = entry.getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_STOPWORD_UTF8_BYTES) {
            throw new IllegalArgumentException("Stoplist entry exceeds maximum UTF-8 byte length.");
        }
        if (entries.size() >= MAX_STOPWORD_COUNT) {
            throw new IllegalArgumentException("Stoplist contains too many entries.");
        }
        entries.add(bytes);
    }

    private static byte[][] deduplicate(final ArrayList<byte[]> entries) {
        if (entries.isEmpty()) {
            return new byte[0][];
        }
        final ArrayList<byte[]> unique = new ArrayList<>(entries.size());
        byte[] previous = entries.get(0);
        unique.add(previous);
        for (int index = 1; index < entries.size(); index++) {
            final byte[] current = entries.get(index);
            if (compareUnsigned(previous, current) != 0) {
                unique.add(current);
                previous = current;
            }
        }
        final byte[][] result = new byte[unique.size()][];
        for (int index = 0; index < unique.size(); index++) {
            result[index] = unique.get(index);
        }
        return result;
    }

    private static String fingerprint(final byte[][] entries) {
        final MessageDigest digest = sha256();
        updateInt(digest, entries.length);
        for (byte[] entry : entries) {
            updateInt(digest, entry.length);
            digest.update(entry);
        }
        final byte[] bytes = digest.digest();
        final StringBuilder builder = new StringBuilder("sha256:".length() + bytes.length * 2);
        builder.append("sha256:");
        for (byte value : bytes) {
            final int unsigned = value & 0xff;
            builder.append(HEX[unsigned >>> 4]).append(HEX[unsigned & 0x0f]);
        }
        return builder.toString();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private static void updateInt(final MessageDigest digest, final int value) {
        digest.update((byte) (value >>> 24));
        digest.update((byte) (value >>> 16));
        digest.update((byte) (value >>> 8));
        digest.update((byte) value);
    }

    private static int compareUnsigned(final byte[] left, final byte[] right) {
        final int limit = Math.min(left.length, right.length);
        for (int index = 0; index < limit; index++) {
            final int leftByte = left[index] & 0xff;
            final int rightByte = right[index] & 0xff;
            if (leftByte != rightByte) {
                return Integer.compare(leftByte, rightByte);
            }
        }
        return Integer.compare(left.length, right.length);
    }
}

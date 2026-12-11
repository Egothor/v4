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

package org.egothor.kernel.resident.internal.persistence;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.resident.internal.lexicon.ResidentLocalLexiconCursor;

/**
 * Descriptor-backed cursor over a validated {@code .gdblx} local lexicon sidecar.
 */
final class ResidentPersistentLocalLexiconCursor implements ResidentLocalLexiconCursor {

    private static final int BUFFER_BYTES = 4096;

    private final ResidentPersistentLocalLexicon.Descriptor descriptor;
    private final FileChannel channel;
    private final ByteBuffer buffer;
    private int currentIndex;
    private int activeFieldId;
    private int activeAnalyzerOrdinal;

    static ResidentPersistentLocalLexiconCursor open(
            final ResidentPersistentLocalLexicon.Descriptor descriptor) throws IOException {
        Objects.requireNonNull(descriptor, "descriptor");
        return new ResidentPersistentLocalLexiconCursor(descriptor, descriptor.openValidatedChannel());
    }

    private ResidentPersistentLocalLexiconCursor(
            final ResidentPersistentLocalLexicon.Descriptor descriptor,
            final FileChannel channel) {
        this.descriptor = descriptor;
        this.channel = channel;
        this.buffer = ByteBuffer.allocate(BUFFER_BYTES);
        this.currentIndex = -1;
        this.activeFieldId = -1;
        this.activeAnalyzerOrdinal = -1;
    }

    @Override
    public boolean seekCeiling(
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] prefix,
            final int offset,
            final int length) throws IOException {
        validateScope(fieldId, analyzerId);
        checkByteSlice(prefix, offset, length, "prefix");
        this.activeFieldId = fieldId;
        this.activeAnalyzerOrdinal = -1;
        this.currentIndex = -1;
        int low = 0;
        int high = this.descriptor.termCount() - 1;
        int candidate = -1;
        while (low <= high) {
            final int middle = (low + high) >>> 1;
            final int comparison = compareEntryToSeek(middle, fieldId, analyzerId, prefix, offset, length);
            if (comparison < 0) {
                low = middle + 1;
            } else {
                candidate = middle;
                high = middle - 1;
            }
        }
        if (candidate >= 0
                && this.descriptor.fieldIdAt(candidate) == fieldId
                && this.descriptor.analyzerIdAt(candidate).equals(analyzerId)) {
            this.activeAnalyzerOrdinal = this.descriptor.analyzerOrdinalAt(candidate);
            this.currentIndex = candidate;
            return true;
        }
        return false;
    }

    @Override
    public boolean next() {
        ensureValid();
        final int nextIndex = this.currentIndex + 1;
        if (nextIndex >= this.descriptor.termCount()
                || this.descriptor.fieldIdAt(nextIndex) != this.activeFieldId
                || this.descriptor.analyzerOrdinalAt(nextIndex) != this.activeAnalyzerOrdinal) {
            this.currentIndex = -1;
            return false;
        }
        this.currentIndex = nextIndex;
        return true;
    }

    @Override
    public boolean isValid() {
        return this.currentIndex >= 0;
    }

    @Override
    public int currentFieldId() {
        ensureValid();
        return this.descriptor.fieldIdAt(this.currentIndex);
    }

    @Override
    public AnalyzerId currentAnalyzerId() {
        ensureValid();
        return this.descriptor.analyzerIdAt(this.currentIndex);
    }

    @Override
    public long currentTermHashHigh() {
        ensureValid();
        return this.descriptor.hashHighAt(this.currentIndex);
    }

    @Override
    public long currentTermHashLow() {
        ensureValid();
        return this.descriptor.hashLowAt(this.currentIndex);
    }

    @Override
    public int currentPostingCount() {
        ensureValid();
        return this.descriptor.postingCountAt(this.currentIndex);
    }

    @Override
    public int currentTermByteLength() {
        ensureValid();
        return this.descriptor.byteLengthAt(this.currentIndex);
    }

    @Override
    public int copyCurrentTermBytes(final byte[] destination, final int offset) throws IOException {
        ensureValid();
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || offset > destination.length) {
            throw new IndexOutOfBoundsException("offset is outside the destination byte array.");
        }
        final int length = this.descriptor.byteLengthAt(this.currentIndex);
        if (length > destination.length - offset) {
            throw new IndexOutOfBoundsException("Destination byte array does not have enough remaining capacity.");
        }
        int copied = 0;
        while (copied < length) {
            final int chunk = Math.min(this.buffer.capacity(), length - copied);
            readCurrentChunk(this.currentIndex, copied, chunk);
            this.buffer.get(destination, offset + copied, chunk);
            copied += chunk;
        }
        return length;
    }

    @Override
    public int compareCurrentTermBytes(final byte[] bytes, final int offset, final int length) throws IOException {
        ensureValid();
        checkByteSlice(bytes, offset, length, "bytes");
        return compareEntryBytesToSlice(this.currentIndex, bytes, offset, length);
    }

    @Override
    public boolean currentTermHasPrefix(final byte[] prefix, final int offset, final int length) throws IOException {
        ensureValid();
        checkByteSlice(prefix, offset, length, "prefix");
        if (length > this.descriptor.byteLengthAt(this.currentIndex)) {
            return false;
        }
        return compareEntryPrefixToSlice(this.currentIndex, prefix, offset, length) == 0;
    }

    @Override
    public void close() throws IOException {
        this.currentIndex = -1;
        this.channel.close();
    }

    private int compareEntryToSeek(
            final int index,
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] prefix,
            final int offset,
            final int length) throws IOException {
        final int entryFieldId = this.descriptor.fieldIdAt(index);
        if (entryFieldId != fieldId) {
            return Integer.compare(entryFieldId, fieldId);
        }
        final AnalyzerId entryAnalyzerId = this.descriptor.analyzerIdAt(index);
        final int analyzerComparison = entryAnalyzerId.compareTo(analyzerId);
        if (analyzerComparison != 0) {
            return analyzerComparison;
        }
        return compareEntryBytesToSlice(index, prefix, offset, length);
    }

    private int compareEntryBytesToSlice(
            final int index,
            final byte[] bytes,
            final int offset,
            final int length) throws IOException {
        final int termLength = this.descriptor.byteLengthAt(index);
        final int shared = Math.min(termLength, length);
        final int prefixComparison = compareEntryPrefixToSlice(index, bytes, offset, shared);
        if (prefixComparison != 0) {
            return prefixComparison;
        }
        return Integer.compare(termLength, length);
    }

    private int compareEntryPrefixToSlice(
            final int index,
            final byte[] bytes,
            final int offset,
            final int length) throws IOException {
        int compared = 0;
        while (compared < length) {
            final int chunk = Math.min(this.buffer.capacity(), length - compared);
            readCurrentChunk(index, compared, chunk);
            for (int byteIndex = 0; byteIndex < chunk; byteIndex++) {
                final int left = this.buffer.get(byteIndex) & 0xff;
                final int right = bytes[offset + compared + byteIndex] & 0xff;
                if (left != right) {
                    return left < right ? -1 : 1;
                }
            }
            compared += chunk;
        }
        return 0;
    }

    private void readCurrentChunk(final int index, final int relativeOffset, final int length) throws IOException {
        this.buffer.clear();
        this.buffer.limit(length);
        final long position = this.descriptor.arenaOffset() + this.descriptor.byteOffsetAt(index) + relativeOffset;
        ResidentPersistentLocalLexicon.readFully(
                this.channel,
                this.buffer,
                position,
                "Persistent local lexicon file is truncated during cursor read.");
    }

    private void ensureValid() {
        if (this.currentIndex < 0) {
            throw new IllegalStateException("Local lexicon cursor is not positioned at a term.");
        }
    }

    private static void validateScope(final int fieldId, final AnalyzerId analyzerId) {
        if (fieldId < 0) {
            throw new IllegalArgumentException("fieldId must be non-negative: " + fieldId);
        }
        Objects.requireNonNull(analyzerId, "analyzerId");
    }

    private static void checkByteSlice(
            final byte[] bytes,
            final int offset,
            final int length,
            final String name) {
        Objects.requireNonNull(bytes, name);
        if (offset < 0 || length < 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException(name + " byte slice is outside the supplied array.");
        }
    }
}

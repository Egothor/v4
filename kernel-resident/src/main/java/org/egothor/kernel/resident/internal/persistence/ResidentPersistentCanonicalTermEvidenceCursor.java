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
import org.egothor.kernel.resident.internal.posting.ResidentEncodedPostingIndex;

/**
 * Descriptor-backed local lexicon cursor for reopened persistent canonical term evidence.
 *
 * <p>The cursor validates the owner `.gdbb` file length and checksum once when the read session is
 * opened, then uses one cursor-owned heap buffer for byte comparison and copying. It does not
 * materialize all canonical term bytes into heap and does not open or checksum the file per term.
 * Instances are package-private because B8b4 only provides an internal foundation for later lazy
 * `.gdblx` rebuild and prefix expansion work.</p>
 *
 * <p><strong>Thread safety:</strong> instances are mutable and not thread-safe. Callers must close
 * the cursor to release the underlying file channel.</p>
 */
final class ResidentPersistentCanonicalTermEvidenceCursor implements ResidentLocalLexiconCursor {

    private static final int BUFFER_BYTES = 4096;

    private final ResidentEncodedPostingIndex postingIndex;
    private final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence;
    private final FileChannel channel;
    private final ByteBuffer buffer;
    private int currentIndex;
    private int activeFieldId;
    private int activeAnalyzerOrdinal;

    static ResidentPersistentCanonicalTermEvidenceCursor open(final ResidentPersistentEncodedBarrel barrel)
            throws IOException {
        Objects.requireNonNull(barrel, "barrel");
        return open(barrel.postingIndex(), barrel.canonicalTermEvidence());
    }

    static ResidentPersistentCanonicalTermEvidenceCursor open(final ResidentPersistentFacadeBarrel barrel)
            throws IOException {
        Objects.requireNonNull(barrel, "barrel");
        return open(barrel.postingIndex(), barrel.canonicalTermEvidence());
    }

    private static ResidentPersistentCanonicalTermEvidenceCursor open(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence)
            throws IOException {
        Objects.requireNonNull(postingIndex, "postingIndex");
        Objects.requireNonNull(evidence, "evidence");
        final FileChannel channel = evidence.present() ? evidence.openValidatedChannel() : null;
        return new ResidentPersistentCanonicalTermEvidenceCursor(postingIndex, evidence, channel);
    }

    private ResidentPersistentCanonicalTermEvidenceCursor(
            final ResidentEncodedPostingIndex postingIndex,
            final ResidentPersistentCanonicalTermEvidence.ResidentPersistentCanonicalTermEvidenceDescriptor evidence,
            final FileChannel channel) {
        this.postingIndex = postingIndex;
        this.evidence = evidence;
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
        int high = this.evidence.entryCount() - 1;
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
                && this.evidence.fieldIdAt(candidate) == fieldId
                && this.evidence.analyzerIdAt(candidate).equals(analyzerId)) {
            this.activeAnalyzerOrdinal = this.evidence.analyzerOrdinalAt(candidate);
            this.currentIndex = candidate;
            return true;
        }
        return false;
    }

    @Override
    public boolean next() {
        ensureValid();
        final int nextIndex = this.currentIndex + 1;
        if (nextIndex >= this.evidence.entryCount()
                || this.evidence.fieldIdAt(nextIndex) != this.activeFieldId
                || this.evidence.analyzerOrdinalAt(nextIndex) != this.activeAnalyzerOrdinal) {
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
        return this.evidence.fieldIdAt(this.currentIndex);
    }

    @Override
    public AnalyzerId currentAnalyzerId() {
        ensureValid();
        return this.evidence.analyzerIdAt(this.currentIndex);
    }

    @Override
    public long currentTermHashHigh() {
        ensureValid();
        return this.evidence.hashHighAt(this.currentIndex);
    }

    @Override
    public long currentTermHashLow() {
        ensureValid();
        return this.evidence.hashLowAt(this.currentIndex);
    }

    @Override
    public int currentPostingCount() {
        ensureValid();
        final int postingCount = this.postingIndex.postingCountForFieldTermKey(
                this.evidence.fieldIdAt(this.currentIndex),
                this.evidence.hashHighAt(this.currentIndex),
                this.evidence.hashLowAt(this.currentIndex));
        if (postingCount < 0) {
            throw new IllegalStateException("Canonical term evidence is not present in the posting dictionary.");
        }
        return postingCount;
    }

    @Override
    public int currentTermByteLength() {
        ensureValid();
        return this.evidence.byteLengthAt(this.currentIndex);
    }

    @Override
    public int copyCurrentTermBytes(final byte[] destination, final int offset) throws IOException {
        ensureValid();
        Objects.requireNonNull(destination, "destination");
        if (offset < 0 || offset > destination.length) {
            throw new IndexOutOfBoundsException("offset is outside the destination byte array.");
        }
        final int length = this.evidence.byteLengthAt(this.currentIndex);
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
        if (length > this.evidence.byteLengthAt(this.currentIndex)) {
            return false;
        }
        return compareEntryPrefixToSlice(this.currentIndex, prefix, offset, length) == 0;
    }

    @Override
    public void close() throws IOException {
        this.currentIndex = -1;
        if (this.channel != null) {
            this.channel.close();
        }
    }

    private int compareEntryToSeek(
            final int index,
            final int fieldId,
            final AnalyzerId analyzerId,
            final byte[] prefix,
            final int offset,
            final int length) throws IOException {
        final int entryFieldId = this.evidence.fieldIdAt(index);
        if (entryFieldId != fieldId) {
            return Integer.compare(entryFieldId, fieldId);
        }
        final AnalyzerId entryAnalyzerId = this.evidence.analyzerIdAt(index);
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
        final int termLength = this.evidence.byteLengthAt(index);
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
        final long position = this.evidence.arenaOffset() + this.evidence.byteOffsetAt(index) + relativeOffset;
        readFully(this.channel, this.buffer, position);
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

    private static void readFully(final FileChannel channel, final ByteBuffer buffer, final long position)
            throws IOException {
        int bytesRead = 0;
        while (buffer.hasRemaining()) {
            final int read = channel.read(buffer, position + bytesRead);
            if (read < 0) {
                throw new org.egothor.kernel.api.exception.CorruptBarrelException(
                        "Persistent canonical term evidence file is truncated during cursor read.");
            }
            bytesRead += read;
        }
        buffer.flip();
    }
}

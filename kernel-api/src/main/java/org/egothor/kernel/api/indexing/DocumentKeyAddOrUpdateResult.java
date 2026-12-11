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

package org.egothor.kernel.api.indexing;

import org.egothor.kernel.api.identity.DocumentKey;
import org.egothor.kernel.api.tanker.TankerKernel;

/**
 * Immutable summary of one barrel-oriented document-key add-or-update publication.
 *
 * <p>The result is returned by
 * {@link TankerKernel#addOrUpdateDocumentsByDocumentKey(Iterable)} after an operation that
 * publishes input documents as update/add barrel evidence. Keyed input documents carrying a
 * {@link DocumentKey} replace old live documents with the same key when such documents exist.
 * Unkeyed input documents are add-only. When no old live document exists for a keyed input, the
 * input is still counted as added and no old document is counted as deleted for that key. B3
 * rejects duplicate input keys before publication.</p>
 *
 * <p>The result contains logical publication counts only. It does not expose barrel identifiers,
 * local document identifiers, physical resolver candidates, {@code .gdbdk} lookup metadata, or
 * any other physical document location. Barrel/local-document candidates are not public stable
 * identities, and {@code .gdbdk} is a derived lookup accelerator rather than authoritative
 * document identity.</p>
 *
 * <p>The corresponding operation publishes one manifest generation. Implementations may retain
 * changed old barrels with new live-document state, consume old barrels into a replacement or merge
 * target, adopt newly added evidence as a separate barrel, or emit a replacement/merge barrel that
 * combines old live evidence with added input evidence. Reader snapshots acquired before that
 * publication remain stable and continue to observe their pinned generation. This record owns no
 * resources and does not imply a cleanup lifecycle for obsolete files or barrels.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe. The record owns no
 * external resources, retains no caller-owned mutable buffers, performs no I/O, and has constant
 * memory footprint independent of the number of documents processed by the operation.</p>
 *
 * @param inputDocumentCount number of input documents accepted by the operation
 * @param keyedInputDocumentCount number of input documents carrying a document key
 * @param unkeyedInputDocumentCount number of input documents without a document key
 * @param replacedKeyCount number of distinct keyed inputs that matched at least one old live
 *        document
 * @param deletedDocuments number of old live documents marked deleted
 * @param addedDocuments number of input documents added as new immutable evidence
 * @param affectedOldBarrels number of previously active barrels whose live-document state changed
 *        or that were consumed into a replacement/merge target
 * @param newBarrelCount number of new manifest barrels adopted or emitted for the operation; a
 *        replacement/merge target may contain both retained old live evidence and added input
 *        evidence
 * @param affectedBarrels number of old changed or consumed barrels plus new adopted or emitted
 *        barrels
 */
public record DocumentKeyAddOrUpdateResult(
        long inputDocumentCount,
        long keyedInputDocumentCount,
        long unkeyedInputDocumentCount,
        long replacedKeyCount,
        long deletedDocuments,
        long addedDocuments,
        int affectedOldBarrels,
        int newBarrelCount,
        int affectedBarrels) {

    /**
     * Creates a validated result.
     *
     * @param inputDocumentCount number of input documents accepted by the operation
     * @param keyedInputDocumentCount number of input documents carrying a document key
     * @param unkeyedInputDocumentCount number of input documents without a document key
     * @param replacedKeyCount number of distinct keyed inputs that matched at least one old live
     *        document
     * @param deletedDocuments number of old live documents marked deleted
     * @param addedDocuments number of input documents added as new immutable evidence
     * @param affectedOldBarrels number of previously active barrels whose live-document state
     *        changed or that were consumed into a replacement/merge target
     * @param newBarrelCount number of new manifest barrels adopted or emitted for the operation
     * @param affectedBarrels number of old changed or consumed barrels plus new adopted or emitted
     *        barrels
     * @throws IllegalArgumentException if any count is negative or if the keyed and unkeyed input
     *         counts do not add up to the input document count
     */
    public DocumentKeyAddOrUpdateResult {
        requireNonNegative("inputDocumentCount", inputDocumentCount);
        requireNonNegative("keyedInputDocumentCount", keyedInputDocumentCount);
        requireNonNegative("unkeyedInputDocumentCount", unkeyedInputDocumentCount);
        requireNonNegative("replacedKeyCount", replacedKeyCount);
        requireNonNegative("deletedDocuments", deletedDocuments);
        requireNonNegative("addedDocuments", addedDocuments);
        requireNonNegative("affectedOldBarrels", affectedOldBarrels);
        requireNonNegative("newBarrelCount", newBarrelCount);
        requireNonNegative("affectedBarrels", affectedBarrels);
        requireEqualSum(
                "keyedInputDocumentCount plus unkeyedInputDocumentCount",
                keyedInputDocumentCount,
                unkeyedInputDocumentCount,
                inputDocumentCount);
        if (addedDocuments != inputDocumentCount) {
            throw new IllegalArgumentException(
                    "addedDocuments must equal inputDocumentCount for an add-or-update publication.");
        }
        if (replacedKeyCount > keyedInputDocumentCount) {
            throw new IllegalArgumentException(
                    "replacedKeyCount must not exceed keyedInputDocumentCount.");
        }
        requireEqualSum(
                "affectedOldBarrels plus newBarrelCount",
                affectedOldBarrels,
                newBarrelCount,
                affectedBarrels);
    }

    private static void requireNonNegative(final String name, final long value) {
        if (value < 0L) {
            throw new IllegalArgumentException(name + " must be non-negative: " + value);
        }
    }

    private static void requireEqualSum(
            final String expression,
            final long left,
            final long right,
            final long expected) {
        final long actual;
        try {
            actual = Math.addExact(left, right);
        } catch (final ArithmeticException exception) {
            throw new IllegalArgumentException(expression + " overflows a long value.", exception);
        }
        if (actual != expected) {
            throw new IllegalArgumentException(expression + " must equal the corresponding total.");
        }
    }
}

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

package org.egothor.kernel.analysis.document;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

final class ZipSupport {

    private static final int BUFFER_SIZE = 8_192;

    private ZipSupport() {
    }

    static List<ZipEntryBytes> readSelectedEntries(
            final byte[] bytes,
            final ExtractionResourceLimits limits,
            final ExtractionDeadline deadline,
            final String[] selectedNames,
            final boolean collectRelationships,
            final String[] rejectedPrefixes,
            final String[] rejectedSuffixes) throws IOException {
        final ExtractionResourceLimits checkedLimits = Objects.requireNonNull(limits, "limits");
        final ExtractionDeadline checkedDeadline = Objects.requireNonNull(deadline, "deadline");
        final ArrayList<ZipEntryBytes> entries = new ArrayList<>();
        long uncompressedTotal = 0L;
        int entryCount = 0;
        try (ZipInputStream input = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry = input.getNextEntry();
            while (entry != null) {
                checkedDeadline.check();
                entryCount++;
                if (entryCount > checkedLimits.maxContainerEntries()) {
                    throw new ExtractionRejectedException(
                            ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                            ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
                }
                final String name = DocumentSourceClassifier.safeEntryName(entry.getName());
                rejectActiveEntryName(name, rejectedPrefixes, rejectedSuffixes);
                final boolean selected = isSelected(name, selectedNames, collectRelationships);
                final EntryReadResult readResult;
                if (selected) {
                    readResult = readEntryBytes(input, checkedLimits, bytes.length, checkedDeadline);
                } else {
                    readResult = drainEntry(input, checkedLimits, bytes.length, checkedDeadline);
                }
                uncompressedTotal = addAndCheckExpansion(uncompressedTotal, readResult.uncompressedBytes(), bytes.length, checkedLimits);
                if (selected) {
                    entries.add(new ZipEntryBytes(name, readResult.bytes()));
                }
                checkedDeadline.check();
                input.closeEntry();
                entry = input.getNextEntry();
            }
        }
        return entries;
    }

    static byte[] findRequired(
            final List<ZipEntryBytes> entries,
            final String name) {
        for (ZipEntryBytes entry : entries) {
            if (entry.name().equals(name)) {
                return entry.bytes();
            }
        }
        throw new ExtractionRejectedException(
                ExtractionStatus.REJECTED_MALFORMED_INPUT,
                ExtractionDiagnosticCode.MALFORMED_INPUT);
    }

    static boolean hasEntry(
            final List<ZipEntryBytes> entries,
            final String name) {
        for (ZipEntryBytes entry : entries) {
            if (entry.name().equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static EntryReadResult readEntryBytes(
            final ZipInputStream input,
            final ExtractionResourceLimits limits,
            final int compressedBytes,
            final ExtractionDeadline deadline) throws IOException {
        final ByteArrayOutputStream output = new ByteArrayOutputStream();
        final byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0L;
        int read = input.read(buffer);
        while (read >= 0) {
            deadline.check();
            total += read;
            if (total > selectedEntryLimit(limits, compressedBytes)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                        ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
            }
            output.write(buffer, 0, read);
            read = input.read(buffer);
        }
        return new EntryReadResult(output.toByteArray(), total);
    }

    private static EntryReadResult drainEntry(
            final ZipInputStream input,
            final ExtractionResourceLimits limits,
            final int compressedBytes,
            final ExtractionDeadline deadline) throws IOException {
        final byte[] buffer = new byte[BUFFER_SIZE];
        long total = 0L;
        int read = input.read(buffer);
        while (read >= 0) {
            deadline.check();
            total += read;
            if (total > expansionLimit(limits, compressedBytes)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                        ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
            }
            read = input.read(buffer);
        }
        return new EntryReadResult(new byte[0], total);
    }

    private static long addAndCheckExpansion(
            final long currentTotal,
            final long entryBytes,
            final int compressedBytes,
            final ExtractionResourceLimits limits) {
        final long next = currentTotal + entryBytes;
        if (next < currentTotal || next > expansionLimit(limits, compressedBytes)) {
            throw new ExtractionRejectedException(
                    ExtractionStatus.REJECTED_RESOURCE_LIMIT,
                    ExtractionDiagnosticCode.RESOURCE_LIMIT_EXCEEDED);
        }
        return next;
    }

    private static boolean isSelected(
            final String name,
            final String[] selectedNames,
            final boolean collectRelationships) {
        if (collectRelationships && name.endsWith(".rels")) {
            return true;
        }
        for (String selectedName : selectedNames) {
            if (selectedName.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private static void rejectActiveEntryName(
            final String name,
            final String[] rejectedPrefixes,
            final String[] rejectedSuffixes) {
        for (String prefix : rejectedPrefixes) {
            if (name.startsWith(prefix)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_ACTIVE_CONTENT,
                        ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
            }
        }
        for (String suffix : rejectedSuffixes) {
            if (name.endsWith(suffix)) {
                throw new ExtractionRejectedException(
                        ExtractionStatus.REJECTED_ACTIVE_CONTENT,
                        ExtractionDiagnosticCode.ACTIVE_CONTENT_REJECTED);
            }
        }
    }

    private static long selectedEntryLimit(
            final ExtractionResourceLimits limits,
            final int compressedBytes) {
        final long outputScaled = Math.max(
                8_192L,
                ((long) limits.maxExtractedCharacters() * 8L) + 65_536L);
        return Math.min(expansionLimit(limits, compressedBytes), outputScaled);
    }

    private static long expansionLimit(
            final ExtractionResourceLimits limits,
            final int compressedBytes) {
        final double ratioLimit = compressedBytes * limits.maxExpansionRatio();
        if (ratioLimit >= Long.MAX_VALUE) {
            return Long.MAX_VALUE;
        }
        return Math.max(1L, (long) ratioLimit);
    }

    private record EntryReadResult(byte[] bytes, long uncompressedBytes) {
    }
}

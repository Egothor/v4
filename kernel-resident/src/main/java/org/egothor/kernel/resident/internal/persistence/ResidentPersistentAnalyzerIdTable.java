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

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.internal.posting.ResidentCanonicalTermEvidence;

/**
 * Fixed-width analyzer identity table support for persistent term evidence formats.
 */
final class ResidentPersistentAnalyzerIdTable {

    private ResidentPersistentAnalyzerIdTable() {
    }

    static AnalyzerId[] uniqueFrom(final ResidentCanonicalTermEvidence evidence) {
        Objects.requireNonNull(evidence, "evidence");
        final ArrayList<AnalyzerId> values = new ArrayList<>();
        for (int index = 0; index < evidence.count(); index++) {
            final AnalyzerId analyzerId = evidence.analyzerIdAt(index);
            if (!contains(values, analyzerId)) {
                values.add(analyzerId);
            }
        }
        return values.toArray(new AnalyzerId[0]);
    }

    static int ordinalOf(final AnalyzerId[] table, final AnalyzerId analyzerId) {
        Objects.requireNonNull(table, "table");
        Objects.requireNonNull(analyzerId, "analyzerId");
        for (int index = 0; index < table.length; index++) {
            if (analyzerId.equals(table[index])) {
                return index;
            }
        }
        throw new IllegalArgumentException("Analyzer identity is absent from the persistent analyzer table.");
    }

    static void writeTable(final ByteBuffer buffer, final AnalyzerId[] table) {
        Objects.requireNonNull(buffer, "buffer");
        Objects.requireNonNull(table, "table");
        for (int index = 0; index < table.length; index++) {
            final AnalyzerId analyzerId = Objects.requireNonNull(table[index], "table[" + index + "]");
            buffer.putLong(analyzerId.highHigh());
            buffer.putLong(analyzerId.highLow());
            buffer.putLong(analyzerId.lowHigh());
            buffer.putLong(analyzerId.lowLow());
        }
    }

    static AnalyzerId[] readTable(final ByteBuffer buffer, final int count, final String name) {
        Objects.requireNonNull(buffer, "buffer");
        if (count < 0) {
            throw new CorruptBarrelException("Persistent " + name + " analyzer count is negative.");
        }
        final AnalyzerId[] table = new AnalyzerId[count];
        for (int index = 0; index < count; index++) {
            table[index] = new AnalyzerId(buffer.getLong(), buffer.getLong(), buffer.getLong(), buffer.getLong());
            for (int previous = 0; previous < index; previous++) {
                if (table[previous].equals(table[index])) {
                    throw new CorruptBarrelException("Persistent " + name + " analyzer table contains duplicates.");
                }
            }
        }
        return table;
    }

    private static boolean contains(final List<AnalyzerId> values, final AnalyzerId analyzerId) {
        for (AnalyzerId value : values) {
            if (value.equals(analyzerId)) {
                return true;
            }
        }
        return false;
    }
}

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

package org.egothor.kernel.resident.internal.posting;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable primitive skip-directory levels for one G5 resident posting index.
 *
 * <p>The directory is a rebuildable performance helper. Level {@code 0} entries point directly to
 * concrete G5 logical pages in the owning {@code .gdbb} descriptor. Higher-level entries carry
 * relative lower-level advance counts and are interpreted only through the lower level. No entry is
 * authoritative posting evidence.</p>
 */
public final class ResidentPostingSkipDirectory {

    /**
     * Shared disabled directory.
     */
    public static final ResidentPostingSkipDirectory DISABLED = new ResidentPostingSkipDirectory(new Level[0]);

    private final Level[] levels;

    /**
     * Creates an immutable directory from validated levels.
     *
     * @param levels skip levels in ascending order
     */
    public ResidentPostingSkipDirectory(final Level[] levels) {
        Objects.requireNonNull(levels, "levels");
        this.levels = Arrays.copyOf(levels, levels.length);
        for (int index = 0; index < this.levels.length; index++) {
            if (this.levels[index] == null) {
                throw new NullPointerException("levels[" + index + "]");
            }
            if (this.levels[index].levelIndex() != index) {
                throw new IllegalArgumentException("Skip level index does not match its array position.");
            }
        }
    }

    /**
     * Returns whether at least one trusted skip level is available.
     *
     * @return {@code true} when level zero is present
     */
    public boolean enabled() {
        return this.levels.length > 0;
    }

    /**
     * Returns the trusted skip level count.
     *
     * @return non-negative level count
     */
    public int levelCount() {
        return this.levels.length;
    }

    /**
     * Returns one skip level.
     *
     * @param levelIndex zero-based skip level
     * @return immutable level
     */
    public Level level(final int levelIndex) {
        return this.levels[levelIndex];
    }

    /**
     * Immutable primitive arrays for one skip level.
     */
    public static final class Level {

        private final int levelIndex;
        private final int relativeStride;
        private final int[] termEntryStarts;
        private final int[] termEntryCounts;
        private final int[] firstLocalDocIds;
        private final int[] targets;

        /**
         * Creates a validated immutable level.
         *
         * @param levelIndex zero-based skip level
         * @param relativeStride configured relative stride
         * @param termEntryStarts start offset per term plus terminal sentinel
         * @param termEntryCounts entry count per term
         * @param firstLocalDocIds first local document id per skip entry
         * @param targets level-zero target G5 logical-page indexes, or higher-level lower-entry
         *        advance counts
         */
        public Level(
                final int levelIndex,
                final int relativeStride,
                final int[] termEntryStarts,
                final int[] termEntryCounts,
                final int[] firstLocalDocIds,
                final int[] targets) {
            if (levelIndex < 0) {
                throw new IllegalArgumentException("levelIndex must be non-negative: " + levelIndex);
            }
            if (relativeStride < 2) {
                throw new IllegalArgumentException("relativeStride must be at least 2: " + relativeStride);
            }
            this.levelIndex = levelIndex;
            this.relativeStride = relativeStride;
            this.termEntryStarts = copy("termEntryStarts", termEntryStarts);
            this.termEntryCounts = copy("termEntryCounts", termEntryCounts);
            this.firstLocalDocIds = copy("firstLocalDocIds", firstLocalDocIds);
            this.targets = copy("targets", targets);
            if (this.termEntryStarts.length != this.termEntryCounts.length + 1) {
                throw new IllegalArgumentException("termEntryStarts must contain one terminal sentinel.");
            }
            if (this.firstLocalDocIds.length != this.targets.length) {
                throw new IllegalArgumentException("Skip entry arrays must have identical lengths.");
            }
            for (int termIndex = 0; termIndex < this.termEntryCounts.length; termIndex++) {
                if (this.termEntryStarts[termIndex] < 0 || this.termEntryCounts[termIndex] < 0) {
                    throw new IllegalArgumentException("Skip term entry ranges must be non-negative.");
                }
                if (this.termEntryStarts[termIndex + 1]
                        != this.termEntryStarts[termIndex] + this.termEntryCounts[termIndex]) {
                    throw new IllegalArgumentException("Skip term entry starts must be contiguous.");
                }
            }
            if (this.termEntryStarts[this.termEntryCounts.length] != this.firstLocalDocIds.length) {
                throw new IllegalArgumentException("Skip term sentinel must equal the entry count.");
            }
        }

        /**
         * Returns the zero-based skip level.
         *
         * @return non-negative level index
         */
        public int levelIndex() {
            return this.levelIndex;
        }

        /**
         * Returns the configured relative stride for this level.
         *
         * @return stride of at least {@code 2}
         */
        public int relativeStride() {
            return this.relativeStride;
        }

        /**
         * Returns the number of term rows represented by this level.
         *
         * @return non-negative term count
         */
        public int termCount() {
            return this.termEntryCounts.length;
        }

        /**
         * Returns the total number of entries in this level.
         *
         * @return non-negative entry count
         */
        public int totalEntryCount() {
            return this.firstLocalDocIds.length;
        }

        /**
         * Returns the first entry offset for a term.
         *
         * @param termIndex term-table row
         * @return entry start offset
         */
        public int entryStart(final int termIndex) {
            return this.termEntryStarts[termIndex];
        }

        /**
         * Returns the entry count for a term.
         *
         * @param termIndex term-table row
         * @return non-negative entry count
         */
        public int entryCount(final int termIndex) {
            return this.termEntryCounts[termIndex];
        }

        /**
         * Returns the first local document id covered by an entry.
         *
         * @param entryIndex level-wide entry index
         * @return non-negative local document id
         */
        public int firstLocalDocId(final int entryIndex) {
            return this.firstLocalDocIds[entryIndex];
        }

        /**
         * Returns the entry target.
         *
         * <p>For level zero this is an absolute G5 logical-page index in the owning barrel. For
         * higher levels this is a relative lower-level entry advance count.</p>
         *
         * @param entryIndex level-wide entry index
         * @return non-negative target value
         */
        public int target(final int entryIndex) {
            return this.targets[entryIndex];
        }

        private static int[] copy(final String name, final int[] values) {
            if (values == null) {
                throw new NullPointerException(name);
            }
            return Arrays.copyOf(values, values.length);
        }
    }
}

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
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Objects;

/**
 * Internal facade publication fault injector for deterministic resident persistence tests.
 *
 * <p>The default injector is a no-op. This type is deliberately located in a non-exported internal
 * package and is not part of the resident public API. It carries only per-kernel test hooks into
 * mutation publication paths and has no persistent representation.</p>
 */
public final class ResidentPersistentFacadeFaultInjector {

    private static final ResidentPersistentFacadeFaultInjector NO_OP =
            new ResidentPersistentFacadeFaultInjector(ResidentPersistentPublicationFaultHook.NO_OP);

    private final ResidentPersistentPublicationFaultHook hook;

    /**
     * Creates a facade fault injector around a publication hook.
     *
     * @param hook publication fault hook used to inject deterministic failures
     */
    private ResidentPersistentFacadeFaultInjector(final ResidentPersistentPublicationFaultHook hook) {
        this.hook = Objects.requireNonNull(hook, "hook");
    }

    /**
     * Returns the production no-op injector.
     *
     * @return no-op fault injector
     */
    public static ResidentPersistentFacadeFaultInjector noOp() {
        return NO_OP;
    }

    /**
     * Returns an injector that fails immediately before post-{@code CURRENT} reopen validation.
     *
     * @return deterministic post-{@code CURRENT} failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failBeforePostCurrentReopenValidation() {
        return new ResidentPersistentFacadeFaultInjector(new FailingPostCurrentReopenValidationHook());
    }

    /**
     * Returns an injector that fails after a final barrel artifact has been moved into place and
     * before the manifest is written.
     *
     * @return deterministic final-barrel-move failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterFinalBarrelMove() {
        return failAt(ResidentPersistentPublicationFaultPoint.AFTER_FINAL_BARREL_MOVE);
    }

    /**
     * Returns an injector that fails after the selected final barrel artifact occurrence has been
     * moved into place and before the manifest is written.
     *
     * @param occurrence one-based occurrence of the final barrel move fault point
     * @return deterministic final-barrel-move occurrence failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterFinalBarrelMoveOccurrence(final int occurrence) {
        if (occurrence <= 0) {
            throw new IllegalArgumentException("occurrence must be positive: " + occurrence);
        }
        return new ResidentPersistentFacadeFaultInjector(new FailingPointOccurrenceHook(
                ResidentPersistentPublicationFaultPoint.AFTER_FINAL_BARREL_MOVE,
                occurrence));
    }

    /**
     * Returns an injector that fails after a final liveDocs artifact has been moved into place and
     * before the manifest is written.
     *
     * @return deterministic final-liveDocs-move failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterFinalLiveDocsMove() {
        return failAt(ResidentPersistentPublicationFaultPoint.AFTER_FINAL_LIVE_DOCS_MOVE);
    }

    /**
     * Returns an injector that fails after the manifest temporary file is written and validated,
     * but before it is moved to its final generation-owned name.
     *
     * @return deterministic manifest-temporary-write failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterManifestTempWriteBeforeFinalMove() {
        return failAt(ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_TEMP_WRITE_BEFORE_FINAL_MOVE);
    }

    /**
     * Returns an injector that fails after the manifest is moved to its final generation-owned
     * name, but before {@code CURRENT.tmp} is written.
     *
     * @return deterministic manifest-final-move failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterManifestFinalMoveBeforeCurrentTempWrite() {
        return failAt(ResidentPersistentPublicationFaultPoint.AFTER_MANIFEST_FINAL_MOVE_BEFORE_CURRENT_TEMP_WRITE);
    }

    /**
     * Returns an injector that fails after {@code CURRENT.tmp} is written and validated, but before
     * {@code CURRENT} is replaced.
     *
     * @return deterministic {@code CURRENT.tmp} failure injector
     */
    public static ResidentPersistentFacadeFaultInjector failAfterCurrentTempWriteBeforeFinalMove() {
        return failAt(ResidentPersistentPublicationFaultPoint.AFTER_CURRENT_TEMP_WRITE_BEFORE_FINAL_MOVE);
    }

    /**
     * Returns an injector that corrupts one file after {@code CURRENT} points to the new generation
     * and before post-publication reopen validation starts.
     *
     * @param fileName storage-root relative file name to corrupt
     * @return deterministic post-{@code CURRENT} corruption injector
     */
    public static ResidentPersistentFacadeFaultInjector corruptFileBeforePostCurrentReopenValidation(
            final String fileName) {
        return new ResidentPersistentFacadeFaultInjector(new CorruptingPostCurrentReopenValidationHook(fileName));
    }

    ResidentPersistentPublicationFaultHook hook() {
        return this.hook;
    }

    private static ResidentPersistentFacadeFaultInjector failAt(final ResidentPersistentPublicationFaultPoint point) {
        return new ResidentPersistentFacadeFaultInjector(new FailingSinglePointHook(point));
    }

    private static final class FailingSinglePointHook extends ResidentPersistentPublicationFaultHook {

        private final ResidentPersistentPublicationFaultPoint failPoint;

        private FailingSinglePointHook(final ResidentPersistentPublicationFaultPoint failPoint) {
            this.failPoint = Objects.requireNonNull(failPoint, "failPoint");
        }

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            if (point == this.failPoint) {
                throw new IOException("Injected persistent facade publication fault at " + this.failPoint + '.');
            }
        }
    }

    private static final class FailingPointOccurrenceHook extends ResidentPersistentPublicationFaultHook {

        private final ResidentPersistentPublicationFaultPoint failPoint;
        private final int failOccurrence;
        private int seenOccurrences;

        private FailingPointOccurrenceHook(
                final ResidentPersistentPublicationFaultPoint failPoint,
                final int failOccurrence) {
            this.failPoint = Objects.requireNonNull(failPoint, "failPoint");
            this.failOccurrence = failOccurrence;
        }

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            if (point == this.failPoint) {
                this.seenOccurrences++;
                if (this.seenOccurrences == this.failOccurrence) {
                    throw new IOException("Injected persistent facade publication fault at "
                            + this.failPoint + " occurrence " + this.failOccurrence + '.');
                }
            }
        }
    }

    private static final class FailingPostCurrentReopenValidationHook extends ResidentPersistentPublicationFaultHook {

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            if (point == ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION) {
                throw new IOException("Injected persistent facade publication fault after CURRENT replacement.");
            }
        }
    }

    private static final class CorruptingPostCurrentReopenValidationHook extends ResidentPersistentPublicationFaultHook {

        private final Path fileName;

        /**
         * Creates a deterministic file-corruption hook for post-CURRENT reopen validation.
         *
         * @param fileName single relative filename to corrupt under the target publication directory
         */
        private CorruptingPostCurrentReopenValidationHook(final String fileName) {
            final Path path = Path.of(Objects.requireNonNull(fileName, "fileName")).normalize();
            if (path.isAbsolute() || path.getNameCount() != 1) {
                throw new IllegalArgumentException("fileName must be a single relative file name.");
            }
            this.fileName = path;
        }

        @Override
        void onFaultPoint(
                final ResidentPersistentPublicationFaultPoint point,
                final Path firstPath,
                final Path secondPath,
                final long manifestGeneration) throws IOException {
            if (point == ResidentPersistentPublicationFaultPoint.BEFORE_POST_CURRENT_REOPEN_VALIDATION) {
                corruptFirstByte(Objects.requireNonNull(firstPath, "firstPath").resolve(this.fileName));
            }
        }

        private static void corruptFirstByte(final Path file) throws IOException {
            final ByteBuffer buffer = ByteBuffer.allocate(1);
            try (FileChannel channel = FileChannel.open(file, StandardOpenOption.READ, StandardOpenOption.WRITE)) {
                if (channel.read(buffer, 0L) != 1) {
                    throw new IOException("Cannot corrupt empty persistent test file.");
                }
                buffer.flip();
                final byte value = buffer.get();
                buffer.clear();
                buffer.put((byte) (value ^ 0x01));
                buffer.flip();
                channel.write(buffer, 0L);
            }
        }
    }
}

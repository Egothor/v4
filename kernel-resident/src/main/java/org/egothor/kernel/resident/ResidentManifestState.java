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

package org.egothor.kernel.resident;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.egothor.kernel.api.barrel.BarrelReader;
import org.egothor.kernel.api.manifest.BarrelDescriptor;
import org.egothor.kernel.api.manifest.ManifestGeneration;
import org.egothor.kernel.api.manifest.ManifestSnapshot;
import org.egothor.kernel.api.schema.SchemaSnapshot;

/**
 * Immutable manifest snapshot state retained for a reader epoch.
 *
 * <p>The object owns immutable barrel metadata and derives its public manifest snapshot once at
 * construction. Snapshot pinning and release are managed separately through
 * {@link #tryAcquireSnapshot()} and {@link #releaseSnapshot()} calls from snapshot holders.</p>
 */
final class ResidentManifestState {

    private static final Logger LOGGER = Logger.getLogger(ResidentManifestState.class.getName());

    /**
     * Manifest generation currently represented by this state.
     */
    private final ManifestGeneration generation;
    /**
     * Schema snapshot in effect at generation time.
     */
    private final SchemaSnapshot schemaSnapshot;
    /**
     * Active barrels ordered by increasing barrel id.
     */
    private final List<ResidentPublishedBarrel> barrels;
    /**
     * Readers derived from active barrels, memoized for consistent reader fan-out.
     */
    private final List<BarrelReader> readers;
    /**
     * Cached public manifest snapshot descriptor.
     */
    private final ManifestSnapshot manifestSnapshot;
    /**
     * Next barrel identifier for future publications.
     */
    private final long nextBarrelId;
    /**
     * Number of currently pinned snapshots.
     */
    private final AtomicInteger pins;
    /**
     * Whether this state has been superseded or the owning kernel has closed.
     */
    private final AtomicBoolean retired;
    /**
     * Idempotent close guard for resources owned by this state.
     */
    private final AtomicBoolean resourcesClosed;

    /**
     * Creates an immutable manifest state snapshot for publication and reader fan-out.
     *
     * <p>Inputs are copied into deterministic immutable lists and descriptor metadata is derived once at
     * construction to preserve publication ordering guarantees.</p>
     *
     * @param generation manifest generation pinned by this state
     * @param schemaSnapshot schema snapshot tied to this state
     * @param barrels ordered barrel publication list
     * @param nextBarrelId next barrel id for subsequent publication attempts
     */
    ResidentManifestState(
            final ManifestGeneration generation,
            final SchemaSnapshot schemaSnapshot,
            final List<ResidentPublishedBarrel> barrels,
            final long nextBarrelId) {
        this.generation = Objects.requireNonNull(generation, "generation");
        this.schemaSnapshot = Objects.requireNonNull(schemaSnapshot, "schemaSnapshot");
        Objects.requireNonNull(barrels, "barrels");
        if (nextBarrelId < 0L) {
            throw new IllegalArgumentException("nextBarrelId must be non-negative: " + nextBarrelId);
        }
        final ArrayList<ResidentPublishedBarrel> barrelCopy = new ArrayList<>(barrels.size());
        final ArrayList<BarrelReader> readerCopy = new ArrayList<>(barrels.size());
        final ArrayList<BarrelDescriptor> descriptors = new ArrayList<>(barrels.size());
        long previousBarrelId = -1L;
        for (int index = 0; index < barrels.size(); index++) {
            final ResidentPublishedBarrel barrel = Objects.requireNonNull(barrels.get(index), "barrels[" + index + "]");
            final long barrelId = barrel.indexedBarrel().barrelId();
            if (barrelId <= previousBarrelId) {
                throw new IllegalArgumentException("Resident barrels must be ordered by strictly increasing id.");
            }
            previousBarrelId = barrelId;
            barrelCopy.add(barrel);
            readerCopy.add(barrel.reader());
            descriptors.add(barrel.descriptor());
        }
        final List<ResidentPublishedBarrel> retainedBarrels = List.copyOf(barrelCopy);
        retainBarrelResources(retainedBarrels);
        this.barrels = retainedBarrels;
        this.readers = List.copyOf(readerCopy);
        this.manifestSnapshot = new ManifestSnapshot(this.generation, this.schemaSnapshot, descriptors);
        this.nextBarrelId = nextBarrelId;
        this.pins = new AtomicInteger();
        this.retired = new AtomicBoolean();
        this.resourcesClosed = new AtomicBoolean();
    }

    /**
     * Current manifest generation.
     *
     * @return manifest generation
     */
    ManifestGeneration generation() {
        return this.generation;
    }

    /**
     * Returns manifest snapshot metadata for this state.
     *
     * @return manifest snapshot
     */
    ManifestSnapshot manifestSnapshot() {
        return this.manifestSnapshot;
    }

    SchemaSnapshot schemaSnapshot() {
        return this.schemaSnapshot;
    }

    /**
     * Active barrels retained in this manifest state, ordered by id.
     *
     * @return immutable list of active barrels
     */
    List<ResidentPublishedBarrel> barrels() {
        return this.barrels;
    }

    /**
     * Barrel reader views retained in this manifest state.
     *
     * @return immutable list of readers
     */
    List<BarrelReader> readers() {
        return this.readers;
    }

    /**
     * Next barrel id to allocate for subsequent publications.
     *
     * @return next barrel id
     */
    long nextBarrelId() {
        return this.nextBarrelId;
    }

    /**
     * Attempts to acquire a reader snapshot and increment the pin count.
     *
     * <p>The operation fails if this state has already been retired. Callers that read the current
     * state from an atomic publication slot must retry against the new current state when this
     * method returns {@code null}.</p>
     *
     * @return snapshot handle with close semantics, or {@code null} when this state is retired
     */
    ResidentReaderSnapshot tryAcquireSnapshot() {
        while (true) {
            if (this.retired.get()) {
                return null;
            }
            final int count = this.pins.get();
            if (count == Integer.MAX_VALUE) {
                throw new IllegalStateException("Resident reader snapshot pin count overflow.");
            }
            if (this.pins.compareAndSet(count, count + 1)) {
                if (this.retired.get()) {
                    releaseSnapshot();
                    return null;
                }
                return new ResidentReaderSnapshot(this);
            }
        }
    }

    /**
     * Acquires a snapshot from this concrete state.
     *
     * <p>This convenience path is intended for tests and package-internal callers that already own
     * a concrete state reference. Current-state readers must use the retrying kernel acquisition
     * path so they cannot pin a state after retirement.</p>
     *
     * @return snapshot handle with close semantics
     * @throws IllegalStateException if this state is already retired
     */
    ResidentReaderSnapshot acquireSnapshot() {
        final ResidentReaderSnapshot snapshot = tryAcquireSnapshot();
        if (snapshot == null) {
            throw new IllegalStateException("Resident manifest state is retired.");
        }
        return snapshot;
    }

    /**
     * Number of live reader snapshots currently pinned to this state.
     *
     * @return pin count
     */
    int pinnedSnapshotCount() {
        return this.pins.get();
    }

    /**
     * Releases one snapshot pin and validates non-negative pin accounting.
     */
    void releaseSnapshot() {
        final int count = this.pins.decrementAndGet();
        if (count < 0) {
            this.pins.incrementAndGet();
            throw new IllegalStateException("Resident reader snapshot pin count became negative.");
        }
        if (count == 0 && this.retired.get()) {
            logCloseFailure(closeOwnedResources());
        }
    }

    /**
     * Marks this manifest state as no longer current and closes owned resources once no snapshot
     * pins remain.
     */
    void retire() {
        this.retired.set(true);
        if (this.pins.get() == 0) {
            logCloseFailure(closeOwnedResources());
        }
    }

    void retireSuppressingCloseFailures(final Throwable primaryFailure) {
        Objects.requireNonNull(primaryFailure, "primaryFailure");
        this.retired.set(true);
        if (this.pins.get() == 0) {
            final IllegalStateException closeFailure = closeOwnedResources();
            if (closeFailure != null) {
                primaryFailure.addSuppressed(closeFailure);
            }
        }
    }

    private IllegalStateException closeOwnedResources() {
        if (!this.resourcesClosed.compareAndSet(false, true)) {
            return null;
        }
        IllegalStateException failure = null;
        for (final ResidentPublishedBarrel barrel : this.barrels) {
            try {
                barrel.closeOwnedResources();
            } catch (final IllegalStateException exception) {
                failure = mergeFailure(failure, exception);
            }
        }
        return failure;
    }

    private static void logCloseFailure(final IllegalStateException failure) {
        if (failure != null) {
            LOGGER.log(Level.FINE, "Resident manifest state resource close failed.", failure);
        }
    }

    private static IllegalStateException mergeFailure(
            final IllegalStateException existing,
            final IllegalStateException addition) {
        if (existing == null) {
            return addition;
        }
        existing.addSuppressed(addition);
        return existing;
    }

    private static void retainBarrelResources(final List<ResidentPublishedBarrel> barrels) {
        int retainedCount = 0;
        try {
            for (final ResidentPublishedBarrel barrel : barrels) {
                barrel.retainOwnedResources();
                retainedCount++;
            }
        } catch (final IllegalStateException exception) {
            IllegalStateException failure = exception;
            for (int index = retainedCount - 1; index >= 0; index--) {
                try {
                    barrels.get(index).closeOwnedResources();
                } catch (final IllegalStateException closeException) {
                    failure.addSuppressed(closeException);
                }
            }
            throw failure;
        }
    }
}

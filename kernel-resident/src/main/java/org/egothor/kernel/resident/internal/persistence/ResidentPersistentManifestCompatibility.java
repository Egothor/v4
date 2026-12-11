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
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;

/**
 * Persistent compatibility payload written to manifests to protect against incompatible readers.
 * <p>
 * The record stores aggregate and schema fingerprints plus a stable encoded token set. Validation
 * compares canonicalized fingerprints and fails fast on malformed or unexpected bytes before mutation
 * or reopen proceeds.
 * </p>
 *
 * @param present whether compatibility metadata is present in this manifest
 * @param aggregateFingerprintHigh high 64 bits of the aggregate fingerprint
 * @param aggregateFingerprintLow low 64 bits of the aggregate fingerprint
 * @param schemaFingerprintHigh high 64 bits of the schema fingerprint
 * @param schemaFingerprintLow low 64 bits of the schema fingerprint
 * @param profileHash hashed canonical compatibility profile name
 * @param profileNameBytes compatibility profile name bytes
 */
record ResidentPersistentManifestCompatibility(
        boolean present,
        long aggregateFingerprintHigh,
        long aggregateFingerprintLow,
        long schemaFingerprintHigh,
        long schemaFingerprintLow,
        long analyzerFingerprintHigh,
        long analyzerFingerprintLow,
        long termHashFingerprintHigh,
        long termHashFingerprintLow,
        long projectionFingerprintHigh,
        long projectionFingerprintLow,
        long ingestFingerprintHigh,
        long ingestFingerprintLow,
        long barrelConfigFingerprintHigh,
        long barrelConfigFingerprintLow) {

    static final int MAGIC = 0x4744434D;
    static final int VERSION = 1;
    static final int FLAGS = 0;
    static final int RECORD_BYTES = 144;

    private static final ResidentPersistentManifestCompatibility ABSENT =
            new ResidentPersistentManifestCompatibility(
                    false,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L,
                    0L);

    ResidentPersistentManifestCompatibility {
        if (!present) {
            if (aggregateFingerprintHigh != 0L
                    || aggregateFingerprintLow != 0L
                    || schemaFingerprintHigh != 0L
                    || schemaFingerprintLow != 0L
                    || analyzerFingerprintHigh != 0L
                    || analyzerFingerprintLow != 0L
                    || termHashFingerprintHigh != 0L
                    || termHashFingerprintLow != 0L
                    || projectionFingerprintHigh != 0L
                    || projectionFingerprintLow != 0L
                    || ingestFingerprintHigh != 0L
                    || ingestFingerprintLow != 0L
                    || barrelConfigFingerprintHigh != 0L
                    || barrelConfigFingerprintLow != 0L) {
                throw new IllegalArgumentException("Absent compatibility metadata must contain zero fingerprints.");
            }
        }
    }

    static ResidentPersistentManifestCompatibility absent() {
        return ABSENT;
    }

    static ResidentPersistentManifestCompatibility fromPublic(
            final ResidentPersistentCompatibilityMetadata metadata) {
        Objects.requireNonNull(metadata, "metadata");
        final Fingerprint schema = fingerprint("schema", metadata.schemaFingerprint());
        final Fingerprint analyzer = fingerprint("analyzer", metadata.analyzerProfileFingerprint());
        final Fingerprint termHash = fingerprint(
                "term-hash",
                metadata.termHashFunctionId(),
                Integer.toString(metadata.termHashFunctionVersion()),
                metadata.termHashFunctionConfigFingerprint());
        final Fingerprint projection = fingerprint("projection", metadata.fieldProjectionFingerprint());
        final Fingerprint ingest = fingerprint("ingest", metadata.ingestProfileFingerprint());
        final Fingerprint barrelConfig = fingerprint("barrel-config", metadata.residentBarrelConfigFingerprint());
        final Fingerprint aggregate = fingerprint(
                "aggregate",
                Long.toUnsignedString(schema.high()),
                Long.toUnsignedString(schema.low()),
                Long.toUnsignedString(analyzer.high()),
                Long.toUnsignedString(analyzer.low()),
                Long.toUnsignedString(termHash.high()),
                Long.toUnsignedString(termHash.low()),
                Long.toUnsignedString(projection.high()),
                Long.toUnsignedString(projection.low()),
                Long.toUnsignedString(ingest.high()),
                Long.toUnsignedString(ingest.low()),
                Long.toUnsignedString(barrelConfig.high()),
                Long.toUnsignedString(barrelConfig.low()));
        return new ResidentPersistentManifestCompatibility(
                true,
                aggregate.high(),
                aggregate.low(),
                schema.high(),
                schema.low(),
                analyzer.high(),
                analyzer.low(),
                termHash.high(),
                termHash.low(),
                projection.high(),
                projection.low(),
                ingest.high(),
                ingest.low(),
                barrelConfig.high(),
                barrelConfig.low());
    }

    byte[] toRecordBytes() {
        if (!this.present) {
            return new byte[0];
        }
        final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(RECORD_BYTES);
        buffer.putInt(MAGIC);
        buffer.putInt(VERSION);
        buffer.putInt(FLAGS);
        buffer.putInt(RECORD_BYTES);
        buffer.putLong(this.aggregateFingerprintHigh);
        buffer.putLong(this.aggregateFingerprintLow);
        buffer.putLong(this.schemaFingerprintHigh);
        buffer.putLong(this.schemaFingerprintLow);
        buffer.putLong(this.analyzerFingerprintHigh);
        buffer.putLong(this.analyzerFingerprintLow);
        buffer.putLong(this.termHashFingerprintHigh);
        buffer.putLong(this.termHashFingerprintLow);
        buffer.putLong(this.projectionFingerprintHigh);
        buffer.putLong(this.projectionFingerprintLow);
        buffer.putLong(this.ingestFingerprintHigh);
        buffer.putLong(this.ingestFingerprintLow);
        buffer.putLong(this.barrelConfigFingerprintHigh);
        buffer.putLong(this.barrelConfigFingerprintLow);
        return buffer.array();
    }

    static ResidentPersistentManifestCompatibility fromRecordBytes(final ByteBuffer buffer) {
        Objects.requireNonNull(buffer, "buffer");
        if (buffer.remaining() != RECORD_BYTES) {
            throw new CorruptBarrelException("Persistent manifest compatibility metadata length is invalid.");
        }
        if (buffer.getInt() != MAGIC) {
            throw new CorruptBarrelException("Persistent manifest compatibility metadata has an invalid magic value.");
        }
        if (buffer.getInt() != VERSION) {
            throw new CorruptBarrelException("Persistent manifest compatibility metadata version is not supported.");
        }
        if (buffer.getInt() != FLAGS) {
            throw new CorruptBarrelException("Persistent manifest compatibility metadata flags are not supported.");
        }
        if (buffer.getInt() != RECORD_BYTES) {
            throw new CorruptBarrelException("Persistent manifest compatibility record length is invalid.");
        }
        return new ResidentPersistentManifestCompatibility(
                true,
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong(),
                buffer.getLong());
    }

    void validateMatches(final ResidentPersistentCompatibilityMetadata expected) {
        if (!this.present) {
            return;
        }
        if (!equals(fromPublic(expected))) {
            throw new CorruptBarrelException("Persistent manifest compatibility metadata does not match open options.");
        }
    }

    private static Fingerprint fingerprint(final String domain, final String... values) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            updateString(digest, "gdbs-resident-compat-v1");
            updateString(digest, domain);
            for (final String value : values) {
                updateString(digest, value);
            }
            final ByteBuffer buffer = ByteBuffer.wrap(digest.digest()).order(ByteOrder.BIG_ENDIAN);
            return new Fingerprint(buffer.getLong(), buffer.getLong());
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is required by the Java platform.", exception);
        }
    }

    private static void updateString(final MessageDigest digest, final String value) {
        final byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update((byte) ((bytes.length >>> 24) & 0xff));
        digest.update((byte) ((bytes.length >>> 16) & 0xff));
        digest.update((byte) ((bytes.length >>> 8) & 0xff));
        digest.update((byte) (bytes.length & 0xff));
        digest.update(bytes);
    }

    /**
     * SHA-256 truncated 128-bit fingerprint for compatibility metadata domains.
     *
     * <p>Used to detect incompatible schema/format drift across reopen and publication operations.</p>
     */
    private record Fingerprint(long high, long low) {
    }
}

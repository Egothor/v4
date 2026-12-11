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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class ResidentDeltaPack7CodecV0Test {

    @Test
    void encodesAndDecodesBoundaryValuesInCanonicalForm() {
        final int[] values = {
                0,
                1,
                2,
                126,
                127,
                128,
                129,
                16_383,
                16_384,
                Integer.MAX_VALUE
        };
        final byte[] encoded = new byte[ResidentDeltaPack7CodecV0.encodedLength(Integer.MAX_VALUE)];

        for (final int value : values) {
            final int end = ResidentDeltaPack7CodecV0.writeUnsignedInt(value, encoded, 0, encoded.length);
            final long decoded = ResidentDeltaPack7CodecV0.readUnsignedInt(encoded, 0, end);

            assertEquals(ResidentDeltaPack7CodecV0.encodedLength(value), end);
            assertEquals(value, ResidentDeltaPack7CodecV0.decodedValue(decoded));
            assertEquals(end, ResidentDeltaPack7CodecV0.nextOffset(decoded));
        }
    }

    @Test
    void validatesDocDeltaAndFrequencyRoundTrip() {
        final int[] localDocIds = {0, 2, 129, 16_384};
        final int[] frequencies = {1, 3, 127, 128};
        final EncodedSlice encoded = encodeSlice(localDocIds, frequencies);

        ResidentDeltaPack7CodecV0.validateSlice(
                encoded.payload,
                0,
                encoded.payload.length,
                encoded.docPayloadLength,
                localDocIds.length,
                20_000,
                localDocIds[0],
                localDocIds[localDocIds.length - 1]);

        final int[] decodedLocalDocIds = new int[localDocIds.length];
        final int[] decodedFrequencies = new int[frequencies.length];
        int docPosition = 0;
        int frequencyPosition = encoded.docPayloadLength;
        int previousLocalDocId = -1;
        for (int index = 0; index < localDocIds.length; index++) {
            final long decodedDoc = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    encoded.payload,
                    docPosition,
                    encoded.docPayloadLength);
            final int encodedDocValue = ResidentDeltaPack7CodecV0.decodedValue(decodedDoc);
            docPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedDoc);
            if (index == 0) {
                decodedLocalDocIds[index] = encodedDocValue;
            } else {
                decodedLocalDocIds[index] = previousLocalDocId + encodedDocValue;
            }
            previousLocalDocId = decodedLocalDocIds[index];

            final long decodedFrequency = ResidentDeltaPack7CodecV0.readUnsignedInt(
                    encoded.payload,
                    frequencyPosition,
                    encoded.payload.length);
            decodedFrequencies[index] = ResidentDeltaPack7CodecV0.decodedValue(decodedFrequency);
            frequencyPosition = ResidentDeltaPack7CodecV0.nextOffset(decodedFrequency);
        }

        assertArrayEquals(localDocIds, decodedLocalDocIds);
        assertArrayEquals(frequencies, decodedFrequencies);
    }

    @Test
    void rejectsMalformedPack7Values() {
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.readUnsignedInt(new byte[] {(byte) 0x80}, 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.readUnsignedInt(
                        new byte[] {(byte) 0x80, 0x00},
                        0,
                        2));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.readUnsignedInt(
                        new byte[] {(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0x08},
                        0,
                        5));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.readUnsignedInt(
                        new byte[] {(byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80},
                        0,
                        5));
    }

    @Test
    void rejectsMalformedDocAndFrequencyPayloads() {
        final EncodedSlice nonPositiveFrequency = encodeRawSlice(new int[] {0}, new int[] {0});
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        nonPositiveFrequency.payload,
                        0,
                        nonPositiveFrequency.payload.length,
                        nonPositiveFrequency.docPayloadLength,
                        1,
                        2,
                        0,
                        0));

        final EncodedSlice nonPositiveDelta = encodeRawSlice(new int[] {1, 0}, new int[] {1, 1});
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        nonPositiveDelta.payload,
                        0,
                        nonPositiveDelta.payload.length,
                        nonPositiveDelta.docPayloadLength,
                        2,
                        4,
                        1,
                        1));

        final EncodedSlice valid = encodeRawSlice(new int[] {0}, new int[] {1});
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        valid.payload,
                        0,
                        valid.payload.length,
                        valid.docPayloadLength,
                        1,
                        0,
                        0,
                        0));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        valid.payload,
                        0,
                        valid.payload.length,
                        valid.docPayloadLength,
                        1,
                        1,
                        -1,
                        0));
        assertThrows(IllegalArgumentException.class,
                () -> ResidentDeltaPack7CodecV0.validateSlice(
                        valid.payload,
                        0,
                        valid.payload.length,
                        valid.docPayloadLength,
                        1,
                        1,
                        0,
                        1));
    }

    private static EncodedSlice encodeSlice(final int[] localDocIds, final int[] frequencies) {
        final int[] docValues = new int[localDocIds.length];
        for (int index = 0; index < localDocIds.length; index++) {
            docValues[index] = index == 0 ? localDocIds[index] : localDocIds[index] - localDocIds[index - 1];
        }
        return encodeRawSlice(docValues, frequencies);
    }

    private static EncodedSlice encodeRawSlice(final int[] docValues, final int[] frequencies) {
        int docBytes = 0;
        int frequencyBytes = 0;
        for (int index = 0; index < docValues.length; index++) {
            docBytes += ResidentDeltaPack7CodecV0.encodedLength(docValues[index]);
            frequencyBytes += ResidentDeltaPack7CodecV0.encodedLength(frequencies[index]);
        }
        final byte[] payload = new byte[docBytes + frequencyBytes];
        int docPosition = 0;
        int frequencyPosition = docBytes;
        for (int index = 0; index < docValues.length; index++) {
            docPosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(docValues[index], payload, docPosition, docBytes);
            frequencyPosition = ResidentDeltaPack7CodecV0.writeUnsignedInt(
                    frequencies[index],
                    payload,
                    frequencyPosition,
                    payload.length);
        }
        return new EncodedSlice(payload, docBytes);
    }

    private record EncodedSlice(byte[] payload, int docPayloadLength) {
    }
}

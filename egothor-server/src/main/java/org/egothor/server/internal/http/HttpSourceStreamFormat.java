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

package org.egothor.server.internal.http;

import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

final class HttpSourceStreamFormat {

    static final String MEDIA_TYPE = "application/vnd.egothor.document-source-stream.v1";
    private static final byte[] MAGIC = new byte[] {'E', 'G', 'D', 'S', 1, '\n'};
    private static final int HEADER_BYTES = Integer.BYTES + Long.BYTES;
    private static final int MAX_DESCRIPTOR_BYTES = 16_384;

    private HttpSourceStreamFormat() {
    }

    static void readMagic(final InputStream input) throws IOException {
        final byte[] buffer = input.readNBytes(MAGIC.length);
        if (buffer.length != MAGIC.length) {
            throw new EOFException("Source stream magic is truncated.");
        }
        for (int index = 0; index < MAGIC.length; index++) {
            if (buffer[index] != MAGIC[index]) {
                throw new IllegalArgumentException("Source stream magic or version is unsupported.");
            }
        }
    }

    static FrameHeader readFrameHeader(final InputStream input) throws IOException {
        final byte[] buffer = input.readNBytes(HEADER_BYTES);
        if (buffer.length == 0) {
            return null;
        }
        if (buffer.length != HEADER_BYTES) {
            throw new EOFException("Source stream frame header is truncated.");
        }
        final ByteBuffer byteBuffer = ByteBuffer.wrap(buffer).order(ByteOrder.BIG_ENDIAN);
        final int descriptorLength = byteBuffer.getInt();
        final long payloadLength = byteBuffer.getLong();
        if (descriptorLength <= 0 || descriptorLength > MAX_DESCRIPTOR_BYTES || payloadLength < 0L) {
            throw new IllegalArgumentException("Source stream frame length is invalid.");
        }
        return new FrameHeader(descriptorLength, payloadLength);
    }

    static byte[] readExactBytes(
            final InputStream input,
            final long length,
            final int maximumLength,
            final String name) throws IOException {
        if (length < 0L || length > maximumLength || length > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(name + " length is outside supported bounds.");
        }
        final byte[] bytes = input.readNBytes((int) length);
        if (bytes.length != (int) length) {
            throw new EOFException(name + " is truncated.");
        }
        return bytes;
    }

    record FrameHeader(int descriptorLength, long payloadLength) {
    }
}

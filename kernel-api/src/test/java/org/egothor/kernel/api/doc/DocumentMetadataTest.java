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

package org.egothor.kernel.api.doc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

final class DocumentMetadataTest {

    @Test
    void copiesPayloadOnConstructionAndAccess() {
        final byte[] source = new byte[] {1, 2, 3};
        final DocumentMetadata metadata = DocumentMetadata.binary(source);
        source[0] = 99;

        final byte[] firstCopy = metadata.payload();
        firstCopy[1] = 88;

        assertArrayEquals(new byte[] {1, 2, 3}, metadata.payload());
        assertEquals(DocumentMetadata.FORMAT_BINARY, metadata.formatId());
        assertEquals(3, metadata.payloadLength());
        assertFalse(metadata.toString().contains("1, 2, 3"));
    }

    @Test
    void validatesFormatIdRange() {
        assertThrows(IllegalArgumentException.class, () -> DocumentMetadata.of(-1, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> DocumentMetadata.of(256, new byte[0]));
        assertEquals(255, DocumentMetadata.of(255, new byte[0]).formatId());
    }

    @Test
    void acceptsBinaryAndOpaqueNonUtf8Payloads() {
        final byte[] malformedUtf8 = new byte[] {(byte) 0xC3, 0x28};

        assertArrayEquals(malformedUtf8, DocumentMetadata.binary(malformedUtf8).payload());
        assertArrayEquals(malformedUtf8, DocumentMetadata.of(200, malformedUtf8).payload());
    }

    @Test
    void validatesUtf8Format() {
        final DocumentMetadata text = DocumentMetadata.utf8("Příliš");

        assertEquals(DocumentMetadata.FORMAT_UTF8, text.formatId());
        assertEquals("Příliš", text.utf8Text());
        assertArrayEquals("Příliš".getBytes(StandardCharsets.UTF_8), text.payload());
        assertThrows(IllegalArgumentException.class,
                () -> DocumentMetadata.utf8(new byte[] {(byte) 0xC3, 0x28}));
    }

    @Test
    void copiesPayloadIntoCallerDestination() {
        final DocumentMetadata metadata = DocumentMetadata.binary(new byte[] {4, 5});
        final byte[] destination = new byte[] {0, 0, 0, 0};

        assertEquals(2, metadata.copyPayloadTo(destination, 1));
        assertArrayEquals(new byte[] {0, 4, 5, 0}, destination);
        assertThrows(IndexOutOfBoundsException.class, () -> metadata.copyPayloadTo(destination, 3));
    }

    @Test
    void utf8TextRejectsOpaqueFormats() {
        assertEquals(0, DocumentMetadata.binary(new byte[0]).payload().length);
        assertThrows(IllegalStateException.class, () -> DocumentMetadata.binary(new byte[0]).utf8Text());
    }
}

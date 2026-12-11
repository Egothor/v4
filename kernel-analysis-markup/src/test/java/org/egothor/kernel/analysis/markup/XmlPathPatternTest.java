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

package org.egothor.kernel.analysis.markup;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class XmlPathPatternTest {

    @Test
    void parsesExactSingleWildcardAndDescendantPatterns() {
        assertTrue(XmlPathPattern.parse("root.article.title").matches(path("root", "article", "title"), 3));
        assertFalse(XmlPathPattern.parse("root.article.title").matches(path("root", "article", "body"), 3));

        assertTrue(XmlPathPattern.parse("root.article.*").matches(path("root", "article", "title"), 3));
        assertFalse(XmlPathPattern.parse("root.article.*").matches(path("root", "article", "body", "p"), 4));

        assertTrue(XmlPathPattern.parse("root.article.**").matches(path("root", "article"), 2));
        assertTrue(XmlPathPattern.parse("root.article.**").matches(path("root", "article", "body", "p"), 4));
    }

    @Test
    void parsesEscapedReservedCharacters() {
        assertEquals("root.article\\.title", XmlPathPattern.parse("root.article\\.title").canonical());
        assertTrue(XmlPathPattern.parse("root.article\\.title").matches(path("root", "article.title"), 2));
        assertTrue(XmlPathPattern.parse("root.\\*").matches(path("root", "*"), 2));
        assertTrue(XmlPathPattern.parse("root.name\\\\part").matches(path("root", "name\\part"), 2));
        assertTrue(XmlPathPattern.parse("root.ns\\:name").matches(path("root", "ns:name"), 2));
    }

    @Test
    void rejectsInvalidPatterns() {
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse(""));
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse("root..title"));
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse("root.title\\"));
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse("root.title\\q"));
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse("root.a**"));
        assertThrows(IllegalArgumentException.class, () -> XmlPathPattern.parse("root.**.middle.**"));
    }

    private static String[] path(final String... segments) {
        return segments;
    }
}

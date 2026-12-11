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

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Immutable root-anchored XML element path pattern.
 *
 * <p>Patterns are dot-separated element path segments. A plain segment matches exactly one local
 * element name. The segment {@code *} matches exactly one element segment. The segment {@code **}
 * matches zero or more descendant element segments. Full XPath, predicates, functions, namespace
 * axes, attribute axes, parent/sibling axes, and descendant syntax such as {@code //} are not
 * supported.</p>
 *
 * <p>Backslash escapes the next reserved character inside a segment. Supported escapes are
 * {@code \\.} for a literal dot, {@code \\*} for a literal asterisk, {@code \\\\} for a literal
 * backslash, and {@code \\:} for a literal colon. Unescaped dot separates segments. Unescaped
 * asterisk is valid only when the complete segment is exactly {@code *} or {@code **}. Malformed
 * escapes and empty segments fail fast during construction.</p>
 *
 * <p>Instances are immutable and thread-safe. Matching is deterministic and uses local element
 * names supplied by the hardened StAX parser under {@link XmlNamespacePolicy#IGNORE_NAMESPACES}.</p>
 */
public final class XmlPathPattern {

    private static final int MAX_SEGMENT_COUNT = 64;

    private enum SegmentKind {
        LITERAL,
        SINGLE_WILDCARD,
        DESCENDANT_WILDCARD
    }

    private final String source;
    private final String canonical;
    private final String[] literals;
    private final SegmentKind[] kinds;
    private final int descendantWildcardIndex;

    private XmlPathPattern(
            final String source,
            final String canonical,
            final String[] literals,
            final SegmentKind[] kinds,
            final int descendantWildcardIndex) {
        this.source = source;
        this.canonical = canonical;
        this.literals = literals.clone();
        this.kinds = kinds.clone();
        this.descendantWildcardIndex = descendantWildcardIndex;
    }

    /**
     * Parses one XML path pattern.
     *
     * @param pattern pattern text
     * @return parsed immutable path pattern
     * @throws NullPointerException if {@code pattern} is {@code null}
     * @throws IllegalArgumentException if the pattern is empty, contains an empty segment, contains
     *         a malformed escape, or contains an invalid wildcard segment
     */
    public static XmlPathPattern parse(final String pattern) {
        final String source = Objects.requireNonNull(pattern, "pattern");
        if (source.isEmpty()) {
            throw new IllegalArgumentException("XML path pattern must not be empty.");
        }
        final ArrayList<ParsedSegment> segments = new ArrayList<>();
        final StringBuilder current = new StringBuilder();
        boolean escapedInSegment = false;
        boolean escaping = false;
        for (int index = 0; index < source.length(); index++) {
            final char ch = source.charAt(index);
            if (escaping) {
                if (ch != '.' && ch != '*' && ch != '\\' && ch != ':') {
                    throw new IllegalArgumentException("XML path pattern contains an invalid escape sequence.");
                }
                current.append(ch);
                escapedInSegment = true;
                escaping = false;
            } else if (ch == '\\') {
                escaping = true;
            } else if (ch == '.') {
                addSegment(segments, current, escapedInSegment);
                current.setLength(0);
                escapedInSegment = false;
            } else {
                current.append(ch);
            }
        }
        if (escaping) {
            throw new IllegalArgumentException("XML path pattern must not end with an escape character.");
        }
        addSegment(segments, current, escapedInSegment);
        return fromSegments(source, segments);
    }

    /**
     * Returns the canonical escaped pattern representation.
     *
     * @return canonical pattern text
     */
    public String canonical() {
        return this.canonical;
    }

    /**
     * Returns the source pattern supplied at construction time.
     *
     * @return original pattern text
     */
    public String source() {
        return this.source;
    }

    /**
     * Returns whether this pattern matches a root-anchored element path.
     *
     * @param elementStack current element stack, root at index {@code 0}
     * @param depth number of valid stack entries
     * @return {@code true} when the pattern matches the path
     * @throws NullPointerException if {@code elementStack} is {@code null}
     */
    public boolean matches(final String[] elementStack, final int depth) {
        Objects.requireNonNull(elementStack, "elementStack");
        if (depth < 0 || depth > elementStack.length) {
            throw new IllegalArgumentException("depth is outside the element stack bounds.");
        }
        return matchesPath(elementStack, depth);
    }

    @Override
    public String toString() {
        return this.canonical;
    }

    private static void addSegment(
            final List<ParsedSegment> segments,
            final StringBuilder current,
            final boolean escapedInSegment) {
        if (current.length() == 0) {
            throw new IllegalArgumentException("XML path pattern contains an empty segment.");
        }
        final String segment = current.toString();
        if (!escapedInSegment && segment.indexOf('*') >= 0 && !"*".equals(segment) && !"**".equals(segment)) {
            throw new IllegalArgumentException("XML path wildcard must be the complete segment.");
        }
        segments.add(new ParsedSegment(segment, escapedInSegment));
    }

    private static XmlPathPattern fromSegments(
            final String source,
            final List<ParsedSegment> segments) {
        if (segments.size() > MAX_SEGMENT_COUNT) {
            throw new IllegalArgumentException("XML path pattern contains too many segments.");
        }
        final String[] literals = new String[segments.size()];
        final SegmentKind[] kinds = new SegmentKind[segments.size()];
        final StringBuilder canonicalBuilder = new StringBuilder(source.length() + 8);
        int descendantWildcardIndex = -1;
        for (int index = 0; index < segments.size(); index++) {
            final ParsedSegment parsedSegment = segments.get(index);
            final String segment = parsedSegment.text();
            if (index > 0) {
                canonicalBuilder.append('.');
            }
            if (!parsedSegment.escaped() && "*".equals(segment)) {
                kinds[index] = SegmentKind.SINGLE_WILDCARD;
                canonicalBuilder.append('*');
            } else if (!parsedSegment.escaped() && "**".equals(segment)) {
                if (descendantWildcardIndex >= 0) {
                    throw new IllegalArgumentException("XML path pattern may contain at most one descendant wildcard.");
                }
                descendantWildcardIndex = index;
                kinds[index] = SegmentKind.DESCENDANT_WILDCARD;
                canonicalBuilder.append("**");
            } else {
                kinds[index] = SegmentKind.LITERAL;
                literals[index] = segment;
                appendEscaped(canonicalBuilder, segment);
            }
        }
        return new XmlPathPattern(source, canonicalBuilder.toString(), literals, kinds, descendantWildcardIndex);
    }

    private static void appendEscaped(final StringBuilder builder, final String segment) {
        for (int index = 0; index < segment.length(); index++) {
            final char ch = segment.charAt(index);
            if (ch == '.' || ch == '*' || ch == '\\' || ch == ':') {
                builder.append('\\');
            }
            builder.append(ch);
        }
    }

    private boolean matchesPath(final String[] elementStack, final int depth) {
        if (this.descendantWildcardIndex < 0) {
            if (this.kinds.length != depth) {
                return false;
            }
            for (int index = 0; index < this.kinds.length; index++) {
                if (!segmentMatches(index, elementStack[index])) {
                    return false;
                }
            }
            return true;
        }
        final int prefixLength = this.descendantWildcardIndex;
        final int suffixLength = this.kinds.length - this.descendantWildcardIndex - 1;
        if (depth < prefixLength + suffixLength) {
            return false;
        }
        for (int index = 0; index < prefixLength; index++) {
            if (!segmentMatches(index, elementStack[index])) {
                return false;
            }
        }
        for (int suffixIndex = 0; suffixIndex < suffixLength; suffixIndex++) {
            final int patternSuffixIndex = this.descendantWildcardIndex + 1 + suffixIndex;
            final int pathSuffixIndex = depth - suffixLength + suffixIndex;
            if (!segmentMatches(patternSuffixIndex, elementStack[pathSuffixIndex])) {
                return false;
            }
        }
        return true;
    }

    private boolean segmentMatches(final int patternIndex, final String pathSegment) {
        final SegmentKind kind = this.kinds[patternIndex];
        if (kind == SegmentKind.SINGLE_WILDCARD) {
            return true;
        }
        return this.literals[patternIndex].equals(pathSegment);
    }

    private record ParsedSegment(String text, boolean escaped) {
    }
}

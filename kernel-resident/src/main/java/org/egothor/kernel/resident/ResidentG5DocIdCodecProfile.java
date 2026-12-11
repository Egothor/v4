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

import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * Persistent G5 document-id codec selection profile.
 *
 * <p>The profile bounds which authoritative document-id lane codecs may be selected for newly
 * published G5 logical pages. The planner still chooses a codec per page using deterministic encoded
 * size and cost tie-breaks. Reopened barrels validate the codec id stored in each page and fail
 * closed if required posting evidence is malformed or unsupported.</p>
 *
 * <p>This is a build-time control-plane option for persistent resident publication. It does not add a
 * global term lexicon, a document routing map, a query feature, or a correctness dependency outside
 * the owning immutable barrel.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
 */
public final class ResidentG5DocIdCodecProfile {

    private static final ResidentG5DocIdCodecProfile DEFAULT =
            new ResidentG5DocIdCodecProfile(EnumSet.allOf(ResidentG5DocIdPageCodec.class));
    private static final ResidentG5DocIdCodecProfile DELTA_ONLY =
            new ResidentG5DocIdCodecProfile(EnumSet.of(ResidentG5DocIdPageCodec.DOCID_DELTA_PACK7));

    private final EnumSet<ResidentG5DocIdPageCodec> enabledCodecs;

    private ResidentG5DocIdCodecProfile(final Set<ResidentG5DocIdPageCodec> enabledCodecs) {
        this.enabledCodecs = validate(enabledCodecs);
    }

    /**
     * Returns the default profile for persistent resident publication.
     *
     * <p>The default enables all stable Epsilon E1b codecs and lets the page planner select the most
     * compact supported representation for each logical page.</p>
     *
     * @return default all-stable codec profile
     */
    public static ResidentG5DocIdCodecProfile defaults() {
        return DEFAULT;
    }

    /**
     * Returns a profile that preserves the historical delta-only G5 doc-id lane behavior.
     *
     * @return delta-only codec profile
     */
    public static ResidentG5DocIdCodecProfile deltaOnly() {
        return DELTA_ONLY;
    }

    /**
     * Creates a profile from an explicit codec set.
     *
     * <p>The supplied set is defensively copied. Empty sets are rejected because every non-empty
     * posting page must have one authoritative doc-id encoding.</p>
     *
     * @param enabledCodecs enabled codecs for new G5 logical pages
     * @return validated codec profile
     * @throws NullPointerException if {@code enabledCodecs} or a codec value is {@code null}
     * @throws IllegalArgumentException if the set is empty
     */
    public static ResidentG5DocIdCodecProfile of(final Set<ResidentG5DocIdPageCodec> enabledCodecs) {
        return new ResidentG5DocIdCodecProfile(enabledCodecs);
    }

    /**
     * Creates a profile from explicit codec values.
     *
     * @param first first enabled codec
     * @param rest remaining enabled codecs
     * @return validated codec profile
     * @throws NullPointerException if any codec value is {@code null}
     */
    public static ResidentG5DocIdCodecProfile of(
            final ResidentG5DocIdPageCodec first,
            final ResidentG5DocIdPageCodec... rest) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(rest, "rest");
        final EnumSet<ResidentG5DocIdPageCodec> codecs = EnumSet.of(first);
        for (int index = 0; index < rest.length; index++) {
            codecs.add(Objects.requireNonNull(rest[index], "rest[" + index + "]"));
        }
        return new ResidentG5DocIdCodecProfile(codecs);
    }

    /**
     * Returns whether a codec may be selected for a newly planned G5 logical page.
     *
     * @param codec codec to test
     * @return {@code true} when the codec is enabled
     * @throws NullPointerException if {@code codec} is {@code null}
     */
    public boolean enables(final ResidentG5DocIdPageCodec codec) {
        return this.enabledCodecs.contains(Objects.requireNonNull(codec, "codec"));
    }

    /**
     * Returns a defensive copy of the enabled codec set.
     *
     * @return enabled codec copy
     */
    public Set<ResidentG5DocIdPageCodec> enabledCodecs() {
        return EnumSet.copyOf(this.enabledCodecs);
    }

    private static EnumSet<ResidentG5DocIdPageCodec> validate(final Set<ResidentG5DocIdPageCodec> codecs) {
        Objects.requireNonNull(codecs, "enabledCodecs");
        if (codecs.isEmpty()) {
            throw new IllegalArgumentException("enabledCodecs must not be empty.");
        }
        final EnumSet<ResidentG5DocIdPageCodec> copy = EnumSet.noneOf(ResidentG5DocIdPageCodec.class);
        for (final ResidentG5DocIdPageCodec codec : codecs) {
            copy.add(Objects.requireNonNull(codec, "enabledCodecs element"));
        }
        return copy;
    }
}

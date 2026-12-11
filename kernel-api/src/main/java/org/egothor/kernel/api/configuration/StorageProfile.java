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

package org.egothor.kernel.api.configuration;

import java.util.Objects;

/**
 * Storage layout assumptions used by barrel writers, readers, and posting layout planners.
 *
 * <p>The profile is immutable and thread-safe. It does not require a particular storage backend;
 * it describes the layout goals that a compatible backend should honor or explicitly reject.
 *
 * @param targetPostingPageBytes target byte size for posting payload pages
 * @param directoryPageBytes target byte size for directory-oriented metadata pages
 * @param mmapEnabled whether memory-mapped access is permitted by configuration
 * @param alignmentBytes requested physical alignment in bytes
 * @param checksumPolicy requested checksum coverage policy
 */
public record StorageProfile(int targetPostingPageBytes, int directoryPageBytes, boolean mmapEnabled,
                             int alignmentBytes, ChecksumPolicy checksumPolicy) {

    /**
     * Creates a validated storage profile.
     */
    public StorageProfile {
        if (targetPostingPageBytes <= 0) {
            throw new IllegalArgumentException("targetPostingPageBytes must be positive: " + targetPostingPageBytes);
        }
        if (directoryPageBytes <= 0) {
            throw new IllegalArgumentException("directoryPageBytes must be positive: " + directoryPageBytes);
        }
        if (alignmentBytes <= 0) {
            throw new IllegalArgumentException("alignmentBytes must be positive: " + alignmentBytes);
        }
        checksumPolicy = Objects.requireNonNull(checksumPolicy, "checksumPolicy");
    }
}

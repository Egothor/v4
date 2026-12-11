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

package org.egothor.kernel.api.barrel;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Describes the durable artifacts produced by building one immutable barrel generation.
 *
 * <p>Instances are immutable and thread-safe. The supplied file list is defensively copied and
 * does not retain caller-owned mutable collection state. Paths are represented with
 * {@link Path}; the API deliberately avoids {@code java.io.File} so implementations can use
 * modern NIO/NIO.2 file handling consistently.
 *
 * @param barrelId unique non-negative barrel identifier assigned before publication
 * @param liveDocumentCount number of live documents encoded in the newly built barrel
 * @param files immutable list of barrel files that must be fsynced and validated before manifest
 *        publication
 */
public record BarrelBuildResult(long barrelId, int liveDocumentCount, List<Path> files) {

    /**
     * Creates a validated immutable build result.
     */
    public BarrelBuildResult {
        if (barrelId < 0L) {
            throw new IllegalArgumentException("barrelId must be non-negative: " + barrelId);
        }
        if (liveDocumentCount < 0) {
            throw new IllegalArgumentException("liveDocumentCount must be non-negative: " + liveDocumentCount);
        }
        Objects.requireNonNull(files, "files");
        for (int index = 0; index < files.size(); index++) {
            Objects.requireNonNull(files.get(index), "files[" + index + "]");
        }
        files = List.copyOf(files);
    }
}

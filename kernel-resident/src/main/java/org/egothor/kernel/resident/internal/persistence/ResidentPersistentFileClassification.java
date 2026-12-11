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

/**
 * Resident persistent storage lifecycle classification used by internal B9 accounting.
 */
enum ResidentPersistentFileClassification {

    /** File referenced by the active manifest generation. */
    ACTIVE_MANIFEST_REFERENCED,
    /** File referenced by a retained previous manifest generation. */
    RETAINED_MANIFEST_REFERENCED,
    /** Owner-bound auxiliary file whose owner barrel is active. */
    AUXILIARY_ACTIVE_OWNER,
    /** Owner-bound auxiliary file whose owner barrel is retained by a previous manifest. */
    AUXILIARY_RETAINED_OWNER,
    /** Known resident file that is not referenced by active or retained state. */
    OBSOLETE_KNOWN,
    /** Temporary publication artifact. */
    TEMPORARY_PUBLICATION,
    /** Staging directory or staging artifact. */
    STAGING_ARTIFACT,
    /** Control file that is not accounted as index evidence. */
    CONTROL,
    /** Ordinary unknown file preserved by accounting. */
    UNKNOWN,
    /** Kernel-like unknown file preserved and surfaced separately. */
    SUSPICIOUS_UNKNOWN,
    /** Entry whose filesystem metadata could not be read safely. */
    UNREADABLE
}

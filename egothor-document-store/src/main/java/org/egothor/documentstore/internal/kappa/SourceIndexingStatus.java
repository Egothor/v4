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

package org.egothor.documentstore.internal.kappa;

/**
 * Closed source-local externally reported indexing marker status.
 */
enum SourceIndexingStatus {
    /**
     * No externally reported indexing state is known.
     */
    UNKNOWN,

    /**
     * External evidence reports that the source has not been indexed.
     */
    NOT_INDEXED,

    /**
     * External evidence reports that indexing was requested outside Kappa.
     */
    INDEXING_REQUESTED,

    /**
     * External evidence reports that source material was handed to an external owner.
     */
    HANDOFF_REPORTED,

    /**
     * External evidence reports that indexing completed outside Kappa.
     */
    INDEXED_REPORTED,

    /**
     * External evidence reports that indexing failed outside Kappa.
     */
    INDEXING_FAILED_REPORTED,

    /**
     * The marker is stale because Kappa-owned source or projection evidence changed.
     */
    STALE_AFTER_SOURCE_CHANGE,

    /**
     * The marker was superseded by newer source-local evidence.
     */
    SUPERSEDED,

    /**
     * The external indexing request or report was cancelled.
     */
    CANCELLED
}

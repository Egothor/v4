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
 * Closed source-local reason for an indexing marker state.
 */
enum SourceIndexingReason {
    /**
     * Initial state when no external indexing report is known.
     */
    INITIAL_UNKNOWN,

    /**
     * External evidence reports that the source is not indexed.
     */
    EXTERNAL_NOT_INDEXED_REPORTED,

    /**
     * External evidence reports that indexing was requested.
     */
    EXTERNAL_INDEXING_REQUESTED,

    /**
     * External evidence reports that source material was handed off outside Kappa.
     */
    EXTERNAL_HANDOFF_REPORTED,

    /**
     * External evidence reports that indexing completed outside Kappa.
     */
    EXTERNAL_INDEXED_REPORTED,

    /**
     * External evidence reports that indexing failed outside Kappa.
     */
    EXTERNAL_FAILURE_REPORTED,

    /**
     * A required source content fingerprint is missing.
     */
    MISSING_SOURCE_CONTENT_FINGERPRINT,

    /**
     * A required stored payload fingerprint is missing.
     */
    MISSING_STORED_PAYLOAD_FINGERPRINT,

    /**
     * A required projection fingerprint is missing.
     */
    MISSING_PROJECTION_FINGERPRINT,

    /**
     * A required projection descriptor fingerprint is missing.
     */
    MISSING_PROJECTION_DESCRIPTOR_FINGERPRINT,

    /**
     * The source content fingerprint changed after the marker was reported.
     */
    SOURCE_CONTENT_FINGERPRINT_CHANGED,

    /**
     * The stored payload fingerprint changed after the marker was reported.
     */
    STORED_PAYLOAD_FINGERPRINT_CHANGED,

    /**
     * The projection fingerprint changed after the marker was reported.
     */
    PROJECTION_FINGERPRINT_CHANGED,

    /**
     * The projection descriptor fingerprint changed after the marker was reported.
     */
    PROJECTION_DESCRIPTOR_FINGERPRINT_CHANGED,

    /**
     * The marker was superseded by newer source-local evidence.
     */
    SUPERSEDED_BY_NEWER_SOURCE_EVIDENCE,

    /**
     * The marker was cancelled by externally supplied evidence.
     */
    EXTERNALLY_CANCELLED
}

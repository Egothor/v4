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

package org.egothor.kernel.api.analysis;

/**
 * Identifies token filter descriptor kinds known to the analyzer contract.
 *
 * <p>The enum declares built-in Gamma filter identities and an extension boundary. It does not
 * implement lowercase, stoplist, stemming, synonym, shingle, or other token transformation
 * behavior.</p>
 *
 * <p>Enum constants are immutable, thread-safe, resource-free, and perform no I/O. Runtime
 * implementations should validate and resolve accepted kinds during analyzer setup, not while
 * emitting each token.</p>
 */
public enum TokenFilterKind {

    /**
     * Lowercase filter descriptor.
     */
    LOWERCASE,

    /**
     * Descriptor-visible diacritic removal filter.
     *
     * <p>This kind is staged compatibility vocabulary for analyzer descriptors and catalog
     * decisions. The current Gamma G2 runtime does not execute this filter.</p>
     */
    REMOVE_DIACRITICS,

    /**
     * Stoplist filter descriptor. Removed tokens consume positions even when they emit no term.
     */
    STOPLIST,

    /**
     * Radixor stemming filter descriptor. The descriptor records model identity only; it does not
     * introduce a Radixor runtime dependency.
     */
    RADIXOR_STEM,

    /**
     * Extension boundary for future filter descriptors.
     */
    EXTERNAL
}

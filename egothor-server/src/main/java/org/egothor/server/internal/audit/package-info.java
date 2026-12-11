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

/**
 * Internal T8 tamper-evident audit subsystem.
 *
 * <p>The package provides canonical JSON Lines audit events, local segment storage under
 * {@code <serverRoot>/audit/segments/}, SHA-256 hash-chain verification, canonical-line
 * verification, a chain-state tail checkpoint for detecting active-tail truncation, size/time
 * segment rotation, redaction profiles, failure policies, and flush policies. The
 * {@code FORCE_EACH_SEGMENT_OR_BATCH} flush policy forces completed segment files when rotation
 * commits a segment boundary; it is not a stronger per-event durability mode. The package also
 * provides factory paths for currently implemented T3 through T7 service areas. It is intentionally
 * internal and is not a public audit API.</p>
 *
 * <p>The implementation is tamper-evident local storage only. It is not WORM storage, SIEM
 * integration, external attestation, external signing, compliance certification, an audit HTTP API,
 * endpoint enforcement, search/document/index execution, kernel index opening, protected term hash
 * derivation, or leakage obfuscation. The chain-state file is a local tail checkpoint, not an
 * external trust anchor and not protection against a coherent rewrite by an actor able to rewrite all
 * audit files. Reserved and future audit event descriptors exist only as catalog entries and are not
 * counted as implemented evidence until a producer path is added.</p>
 */
package org.egothor.server.internal.audit;

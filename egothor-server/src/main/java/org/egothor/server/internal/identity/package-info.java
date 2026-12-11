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
 * Internal identity repository, authentication, and session substrate for the EGOTHOR server.
 *
 * <p>This package contains the T6a small-volume identity metadata store and the T6b authentication
 * layer used for local and development deployments. The repository is intentionally internal,
 * file-backed, fail-closed, and replaceable through the repository abstraction. It persists subjects,
 * groups, configurable roles, fixed permissions, API-key verifier records, local password verifier
 * records, external provider descriptors, external identity mappings, and binding evidence
 * summaries.</p>
 *
 * <p>T6b adds internal authentication provider contracts, explicit provider registration, API-key
 * issue/verify/disable support, local username/password/TOTP MFA verification, development-only
 * trusted-name login, normalized external-evidence authentication, explicit external binding
 * operations, identity-operation authorization, and immutable non-persistent subject sessions.
 * External evidence is normalized by higher transport or protocol layers before it enters this
 * package and is validated here against provider policy. Ordinary authentication must never
 * auto-create or update external identity mappings.</p>
 *
 * <p>This package does not implement T7 index authorization, per-index ACL evaluation, MLS, Biba,
 * Chinese Wall policy evaluation, HTTP endpoints, OpenAPI, full OAuth/OIDC/SAML/mTLS protocol flows,
 * TLS certificate-chain validation, reverse-proxy header extraction, a persistent audit store, or
 * search/document/index APIs.</p>
 *
 * <p>The local JSON file is readable for operator review, but manual edits must still satisfy the
 * checksum and strict validation rules. Unsafe manual edits fail closed.</p>
 */
package org.egothor.server.internal.identity;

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
 * Public document-server verification-material readiness facade.
 *
 * <p>This package exposes the minimal K10c runtime contract needed by the physical
 * {@code egothor-document-server} daemon: immutable configuration records, bounded wait policy,
 * safe readiness reports, an explicit readiness owner for public verification material, a narrow
 * K11i source-key runtime facade, and a K11k index-from-source facade. The source-key runtime
 * facade accepts transport-owned DTOs, delegates to package-internal K11e operations after K10c
 * token validation, and returns only bounded safe metadata/result-card field statuses and values
 * already approved by Kappa disclosure logic. The index-from-source facade delegates source
 * disclosure to the K11g/K11e/K11d strict-audit path and accepts only caller-owned target writers;
 * it does not own target-index authorization, target mutation audit, target lifecycle, or
 * target-index membership storage. The maintenance runtime facade exposes K11z2 manual cleanup as
 * a dry-run-first, explicitly confirmed, super-admin-only operation over package-internal
 * metadata-derived cleanup classification. The package does not expose Kappa storage internals,
 * token parser internals, kernel physical locators, private signing material, identity
 * repositories, permission repositories, backend authorization administration state, broad
 * discovery, search, scheduler behavior, quotas, cleanup permission administration, or route-backed
 * target-index orchestration.</p>
 */
package org.egothor.documentstore.kappa;

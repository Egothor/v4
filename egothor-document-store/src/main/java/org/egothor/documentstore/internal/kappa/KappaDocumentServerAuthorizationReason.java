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
 * Closed, redacted K11d document-server operation authorization reason.
 */
enum KappaDocumentServerAuthorizationReason {
    /**
     * The operation is authorized by the evaluated foundation.
     */
    ALLOWED,
    /**
     * No accepted token, session, or authority evidence was supplied.
     */
    MISSING_AUTHORITY_EVIDENCE,
    /**
     * Supplied token, session, or authority evidence was malformed.
     */
    MALFORMED_AUTHORITY_EVIDENCE,
    /**
     * Supplied token or session evidence is no longer valid.
     */
    EXPIRED_AUTHORITY_EVIDENCE,
    /**
     * Supplied authority evidence is incompatible with the selected operation context.
     */
    INCOMPATIBLE_AUTHORITY_EVIDENCE,
    /**
     * The accepted authority evidence does not grant the requested operation family.
     */
    INSUFFICIENT_OPERATION_PERMISSION,
    /**
     * Required durable Kappa stored-label evidence is absent.
     */
    MISSING_STORED_LABEL,
    /**
     * Required durable Kappa stored-label evidence failed validation before evaluation.
     */
    MALFORMED_STORED_LABEL,
    /**
     * The selected internal operation policy does not support the requested decision.
     */
    UNSUPPORTED_POLICY,
    /**
     * Bell-LaPadula confidentiality read semantics denied disclosure.
     */
    BELL_LAPADULA_READ_DENIED,
    /**
     * Bell-LaPadula compartment semantics denied disclosure or mutation.
     */
    BELL_LAPADULA_COMPARTMENT_DENIED,
    /**
     * Bell-LaPadula confidentiality write semantics denied mutation.
     */
    BELL_LAPADULA_WRITE_DENIED,
    /**
     * Biba integrity read semantics denied disclosure.
     */
    BIBA_READ_DENIED,
    /**
     * Biba integrity write semantics denied mutation.
     */
    BIBA_WRITE_DENIED,
    /**
     * Governance-sensitive operation handling is not explicitly enabled for this context.
     */
    GOVERNANCE_OPERATION_DENIED
}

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

package org.egothor.server.internal.security;

/**
 * Safe reason codes returned by the internal T14 security-administration service.
 */
public enum SecurityAdministrationReason {
    /**
     * The operation completed successfully.
     */
    SUCCESS,
    /**
     * No exceptional reason applies.
     */
    NONE,
    /**
     * The caller lacks security-administration authority.
     */
    SECURITY_ADMIN_REQUIRED,
    /**
     * The caller lacks full server administration authority.
     */
    SERVER_ADMIN_REQUIRED,
    /**
     * The caller is not authorized for the requested operation.
     */
    UNAUTHORIZED,
    /**
     * A hidden or unavailable target was not found.
     */
    NOT_FOUND,
    /**
     * The caller lacks audit-read authority.
     */
    AUDITOR_REQUIRED,
    /**
     * The requested subject is missing or disabled.
     */
    SUBJECT_UNAVAILABLE,
    /**
     * The requested role is missing or disabled.
     */
    ROLE_UNAVAILABLE,
    /**
     * The requested group is missing or disabled.
     */
    GROUP_UNAVAILABLE,
    /**
     * The external binding is missing, disabled, or hidden.
     */
    EXTERNAL_BINDING_UNAVAILABLE,
    /**
     * The configured external provider is missing, disabled, or incompatible with the evidence.
     */
    EXTERNAL_EVIDENCE_REJECTED,
    /**
     * The requested index is unavailable to the operation.
     */
    INDEX_UNAVAILABLE,
    /**
     * The request would violate the exactly-one-owner invariant.
     */
    OWNER_INVALID,
    /**
     * Owner transfer requires a safe T10 index-local owner mutation surface.
     */
    OWNER_TRANSFER_STORE_UNSUPPORTED,
    /**
     * The request attempted to elevate a session at runtime.
     */
    SESSION_ELEVATION_REJECTED,
    /**
     * The request attempted to add active session compartments.
     */
    SESSION_COMPARTMENT_ELEVATION_REJECTED,
    /**
     * The session downgrade completed by returning a reduced session value.
     */
    SESSION_DOWNGRADED,
    /**
     * The target local account has no bounded recovery contact value.
     */
    CONTACT_MISSING,
    /**
     * The target is not a recoverable local password account.
     */
    LOCAL_ACCOUNT_REQUIRED,
    /**
     * The recovery secret or recovery transaction is invalid, expired, or already consumed.
     */
    RECOVERY_SECRET_INVALID,
    /**
     * The requested recovery step is not valid for the current constrained recovery state.
     */
    RECOVERY_SEQUENCE_INVALID,
    /**
     * Local browser-session authentication failed without disclosing the account state.
     */
    LOCAL_AUTHENTICATION_FAILED,
    /**
     * A local browser session was created.
     */
    LOCAL_SESSION_CREATED,
    /**
     * An external-evidence browser session was created.
     */
    EXTERNAL_SESSION_CREATED,
    /**
     * A local browser session was revoked or cleared.
     */
    LOCAL_SESSION_REVOKED,
    /**
     * An external-evidence browser session was revoked or cleared.
     */
    EXTERNAL_SESSION_REVOKED,
    /**
     * A local browser session expired or could not be revalidated.
     */
    LOCAL_SESSION_INVALIDATED,
    /**
     * An external-evidence browser session expired or could not be revalidated.
     */
    EXTERNAL_SESSION_INVALIDATED,
    /**
     * The TOTP rebind provider is unsupported for recovery.
     */
    RECOVERY_TOTP_UNSUPPORTED,
    /**
     * Ordinary self-service recovery request delivery is not configured.
     */
    RECOVERY_DELIVERY_UNAVAILABLE,
    /**
     * The public recovery request was throttled without disclosing account state.
     */
    RECOVERY_REQUEST_THROTTLED,
    /**
     * The current provider contract has no safe generation operation.
     */
    PROVIDER_GENERATION_UNSUPPORTED,
    /**
     * The current provider contract has no safe import operation.
     */
    PROVIDER_IMPORT_UNSUPPORTED,
    /**
     * The provider rejected the lifecycle operation.
     */
    PROVIDER_LIFECYCLE_REJECTED,
    /**
     * The monitored import filename was rejected.
     */
    IMPORT_FILE_NAME_REJECTED,
    /**
     * A required monitored import platform safety check is unavailable.
     */
    IMPORT_FILE_PLATFORM_CHECK_UNSUPPORTED,
    /**
     * The monitored import file failed a safety check.
     */
    IMPORT_FILE_CONTROL_REJECTED,
    /**
     * The import file was read but could not be deleted before provider import.
     */
    IMPORT_FILE_DELETE_FAILED,
    /**
     * The key reference is missing, disabled, deleted, or hidden.
     */
    KEY_UNAVAILABLE,
    /**
     * The key reference already has an owner and ownership cannot be transferred.
     */
    KEY_OWNER_TRANSFER_REJECTED,
    /**
     * The key reference is still used by cataloged security metadata.
     */
    KEY_IN_USE,
    /**
     * Safe key usage could not be determined.
     */
    KEY_USAGE_UNKNOWN,
    /**
     * The API-key credential is missing, disabled, unavailable, or hidden.
     */
    API_KEY_UNAVAILABLE,
    /**
     * API-key lifecycle issuance is not configured for this route surface.
     */
    API_KEY_ISSUANCE_UNSUPPORTED,
    /**
     * The current key metadata model has no owner and usage lifecycle surface.
     */
    KEY_OWNERSHIP_MODEL_UNSUPPORTED,
    /**
     * The current audit store has no bounded redacted read surface.
     */
    AUDIT_READ_UNSUPPORTED,
    /**
     * The bounded redacted audit read completed.
     */
    AUDIT_READ_COMPLETED,
    /**
     * The durable store rejected the requested mutation.
     */
    STORE_REJECTED,
    /**
     * Browser-session metadata was listed through the bounded administration surface.
     */
    BROWSER_SESSION_INVENTORY_READ,
    /**
     * A browser session was invalidated through the bounded administration surface.
     */
    BROWSER_SESSION_INVALIDATED,
    /**
     * No matching browser session was visible to the bounded administration surface.
     */
    BROWSER_SESSION_NOT_FOUND,
    /**
     * A document-server authorization token was issued and safely audited.
     */
    DOCUMENT_SERVER_TOKEN_ISSUED,
    /**
     * The caller lacks dedicated document-server token issuance authority.
     */
    DOCUMENT_SERVER_TOKEN_DENIED,
    /**
     * The document-server token request shape or fixed audience was invalid.
     */
    DOCUMENT_SERVER_TOKEN_REQUEST_INVALID,
    /**
     * The requested document-server domain or permission scope exceeded current authority.
     */
    DOCUMENT_SERVER_TOKEN_SCOPE_DENIED,
    /**
     * The dedicated document-server token signing key is unavailable.
     */
    DOCUMENT_SERVER_TOKEN_SIGNING_KEY_UNAVAILABLE,
    /**
     * Document-server token signing failed without exposing key or token material.
     */
    DOCUMENT_SERVER_TOKEN_SIGNING_FAILED,
    /**
     * Safe durable audit failed before the token was disclosed to the caller.
     */
    DOCUMENT_SERVER_TOKEN_AUDIT_FAILED,
    /**
     * Document-server domain permission policy administration completed safely.
     */
    DOCUMENT_SERVER_PERMISSION_POLICY_UPDATED,
    /**
     * The requested document-server domain permission policy is missing, disabled, or hidden.
     */
    DOCUMENT_SERVER_PERMISSION_POLICY_UNAVAILABLE,
    /**
     * The document-server domain permission policy request shape was invalid.
     */
    DOCUMENT_SERVER_PERMISSION_POLICY_INVALID
}

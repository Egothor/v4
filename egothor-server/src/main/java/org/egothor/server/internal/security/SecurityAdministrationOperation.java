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
 * Internal operation names for redacted T14 security-administration audit summaries.
 */
public enum SecurityAdministrationOperation {
    /**
     * Creates a local subject.
     */
    CREATE_SUBJECT,
    /**
     * Lists safe local subject metadata.
     */
    LIST_SUBJECTS,
    /**
     * Disables a local subject.
     */
    DISABLE_SUBJECT,
    /**
     * Creates a local group.
     */
    CREATE_GROUP,
    /**
     * Lists safe local group metadata and membership.
     */
    LIST_GROUPS,
    /**
     * Disables a local group.
     */
    DISABLE_GROUP,
    /**
     * Adds a subject to a local group.
     */
    ADD_SUBJECT_TO_GROUP,
    /**
     * Removes a subject from a local group.
     */
    REMOVE_SUBJECT_FROM_GROUP,
    /**
     * Creates a role.
     */
    CREATE_ROLE,
    /**
     * Lists safe local role metadata.
     */
    LIST_ROLES,
    /**
     * Lists the closed identity-permission catalog.
     */
    LIST_PERMISSIONS,
    /**
     * Lists safe external identity binding metadata.
     */
    LIST_EXTERNAL_BINDINGS,
    /**
     * Lists safe index ownership and security policy metadata.
     */
    LIST_INDEX_SECURITY,
    /**
     * Creates an explicit external identity binding.
     */
    CREATE_EXTERNAL_BINDING,
    /**
     * Replaces an explicit external identity binding.
     */
    UPDATE_EXTERNAL_BINDING,
    /**
     * Disables an explicit external identity binding.
     */
    DISABLE_EXTERNAL_BINDING,
    /**
     * Replaces role permissions.
     */
    UPDATE_ROLE_PERMISSIONS,
    /**
     * Disables a role.
     */
    DISABLE_ROLE,
    /**
     * Assigns a role to a subject.
     */
    ASSIGN_ROLE,
    /**
     * Revokes a role from a subject.
     */
    REVOKE_ROLE,
    /**
     * Updates identity clearance metadata.
     */
    UPDATE_IDENTITY_CLEARANCE,
    /**
     * Grants an index ACL permission.
     */
    GRANT_INDEX_ACL,
    /**
     * Revokes an index ACL permission.
     */
    REVOKE_INDEX_ACL,
    /**
     * Transfers index ownership.
     */
    TRANSFER_INDEX_OWNER,
    /**
     * Updates confidentiality metadata.
     */
    UPDATE_CONFIDENTIALITY,
    /**
     * Updates integrity metadata.
     */
    UPDATE_INTEGRITY,
    /**
     * Replaces confidentiality and integrity level registries.
     */
    UPDATE_LEVEL_REGISTRIES,
    /**
     * Updates conflict-of-interest metadata.
     */
    UPDATE_CONFLICT,
    /**
     * Updates accepted-authentication policy.
     */
    UPDATE_ACCEPTED_AUTHENTICATION,
    /**
     * Downgrades the current session value.
     */
    DOWNGRADE_SESSION,
    /**
     * Updates a subject recovery contact value.
     */
    UPDATE_SUBJECT_CONTACT,
    /**
     * Issues a local-account recovery secret.
     */
    ISSUE_ACCOUNT_RECOVERY,
    /**
     * Requests ordinary-user self-service local-account recovery.
     */
    REQUEST_ACCOUNT_RECOVERY,
    /**
     * Invalidates active local-account recovery.
     */
    INVALIDATE_ACCOUNT_RECOVERY,
    /**
     * Reads safe local-account recovery state.
     */
    RECOVERY_STATE,
    /**
     * Confirms a local-account recovery secret.
     */
    CONFIRM_ACCOUNT_RECOVERY,
    /**
     * Authenticates a local username/password/TOTP browser session.
     */
    LOCAL_BROWSER_LOGIN,
    /**
     * Creates a browser session from normalized trusted external evidence.
     */
    EXTERNAL_BROWSER_LOGIN,
    /**
     * Ends a local browser session.
     */
    LOCAL_BROWSER_LOGOUT,
    /**
     * Ends an external-evidence browser session.
     */
    EXTERNAL_BROWSER_LOGOUT,
    /**
     * Observes a local browser-session expiration or invalidation.
     */
    LOCAL_BROWSER_SESSION_INVALIDATED,
    /**
     * Observes an external-evidence browser-session expiration or invalidation.
     */
    EXTERNAL_BROWSER_SESSION_INVALIDATED,
    /**
     * Completes local-account recovery password reset.
     */
    COMPLETE_RECOVERY_PASSWORD,
    /**
     * Completes local-account recovery TOTP rebind.
     */
    COMPLETE_RECOVERY_TOTP,
    /**
     * Generates a key through a provider-owned path.
     */
    KEY_GENERATE,
    /**
     * Lists safe key-provider lifecycle capabilities.
     */
    KEY_LIST_PROVIDERS,
    /**
     * Lists administrator-safe key metadata.
     */
    KEY_LIST_ADMIN,
    /**
     * Imports a key through a monitored file.
     */
    KEY_IMPORT,
    /**
     * Assigns a key reference to a subject.
     */
    KEY_ASSIGN,
    /**
     * Lists subject-owned keys.
     */
    KEY_LIST_OWN,
    /**
     * Disables a subject-owned key.
     */
    KEY_DISABLE_OWN,
    /**
     * Deletes a subject-owned key.
     */
    KEY_DELETE_OWN,
    /**
     * Lists subject-owned key usage.
     */
    KEY_USAGE_OWN,
    /**
     * Lists redacted API-key credential lifecycle metadata.
     */
    API_KEY_LIST,
    /**
     * Issues a one-time API-key credential.
     */
    API_KEY_ISSUE,
    /**
     * Disables an API-key credential.
     */
    API_KEY_DISABLE,
    /**
     * Updates session assurance policy.
     */
    UPDATE_SESSION_ASSURANCE_POLICY,
    /**
     * Reads bounded redacted audit summaries.
     */
    AUDIT_READ,
    /**
     * Lists external enrollment policies.
     */
    LIST_EXTERNAL_ENROLLMENT_POLICIES,
    /**
     * Creates an external enrollment policy.
     */
    CREATE_EXTERNAL_ENROLLMENT_POLICY,
    /**
     * Updates an external enrollment policy.
     */
    UPDATE_EXTERNAL_ENROLLMENT_POLICY,
    /**
     * Disables an external enrollment policy.
     */
    DISABLE_EXTERNAL_ENROLLMENT_POLICY,
    /**
     * Lists pending external enrollments.
     */
    LIST_EXTERNAL_ENROLLMENTS,
    /**
     * Approves a pending external enrollment.
     */
    APPROVE_EXTERNAL_ENROLLMENT,
    /**
     * Rejects a pending external enrollment.
     */
    REJECT_EXTERNAL_ENROLLMENT,
    /**
     * Expires a pending external enrollment.
     */
    EXPIRE_EXTERNAL_ENROLLMENT,
    /**
     * Simulates external enrollment policy matching.
     */
    SIMULATE_EXTERNAL_ENROLLMENT,
    /**
     * Records creation of a pending enrollment during external evidence authentication.
     */
    EXTERNAL_ENROLLMENT_PENDING_CREATED,
    /**
     * Records a duplicate pending enrollment observation during external evidence authentication.
     */
    EXTERNAL_ENROLLMENT_PENDING_UPDATED,
    /**
     * Records low/default subject auto-creation during external evidence authentication.
     */
    EXTERNAL_ENROLLMENT_AUTO_CREATED_LOW,
    /**
     * Records low/default subject auto-binding during external evidence authentication.
     */
    EXTERNAL_ENROLLMENT_AUTO_BOUND_LOW,
    /**
     * Records a denied external enrollment decision during authentication.
     */
    EXTERNAL_ENROLLMENT_DENIED,
    /**
     * Lists administrator-safe browser-session metadata.
     */
    LIST_BROWSER_SESSIONS,
    /**
     * Invalidates one browser session through server administration.
     */
    INVALIDATE_BROWSER_SESSION,
    /**
     * Invalidates all browser sessions for one subject through server administration.
     */
    INVALIDATE_SUBJECT_BROWSER_SESSIONS,
    /**
     * Issues a short-lived document-server authorization token through K10b.
     */
    DOCUMENT_SERVER_TOKEN_ISSUE,
    /**
     * Reads one document-server domain permission policy.
     */
    READ_DOCUMENT_SERVER_PERMISSION_POLICY,
    /**
     * Replaces one document-server domain permission policy.
     */
    UPDATE_DOCUMENT_SERVER_PERMISSION_POLICY,
    /** Creates an empty named metaindex definition. */
    CREATE_META_INDEX,
    /** Changes a metaindex's display name, description, or prefetch setting. */
    UPDATE_META_INDEX_DETAILS,
    /** Adds one physical-index membership to a metaindex. */
    ADD_META_INDEX_MEMBER,
    /** Changes one physical-index membership weight. */
    UPDATE_META_INDEX_MEMBER_WEIGHT,
    /** Removes one physical-index membership from a metaindex. */
    REMOVE_META_INDEX_MEMBER,
    /** Removes only a metaindex definition. */
    DELETE_META_INDEX
}

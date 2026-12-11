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

package org.egothor.server.internal.audit;

import java.util.ArrayList;
import java.util.List;

/**
 * Closed internal audit event catalog.
 */
enum AuditEventType {
    SERVER_LIFECYCLE(AuditServiceArea.SERVER_LIFECYCLE, AuditEventLifecycle.ACTIVE),
    CONFIGURATION_VALIDATION(AuditServiceArea.CONFIGURATION, AuditEventLifecycle.ACTIVE),
    CATALOG_CHANGE(AuditServiceArea.CATALOG, AuditEventLifecycle.ACTIVE),
    CATALOG_VALIDATION_FAILURE(AuditServiceArea.CATALOG, AuditEventLifecycle.ACTIVE),
    SECRET_PROVIDER_CHECK(AuditServiceArea.SECRETS, AuditEventLifecycle.ACTIVE),
    KEY_AVAILABILITY_CHECK(AuditServiceArea.SECRETS, AuditEventLifecycle.ACTIVE),
    IDENTITY_REPOSITORY_CHANGE(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    AUTHENTICATION_SUCCESS(AuditServiceArea.AUTHENTICATION, AuditEventLifecycle.ACTIVE),
    AUTHENTICATION_FAILURE(AuditServiceArea.AUTHENTICATION, AuditEventLifecycle.ACTIVE),
    PROVIDER_INVENTORY_RECORDED(AuditServiceArea.AUTHENTICATION, AuditEventLifecycle.ACTIVE),
    API_KEY_ISSUED(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    API_KEY_DISABLED(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    EXTERNAL_BINDING_CREATED(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    EXTERNAL_BINDING_UPDATED(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    EXTERNAL_BINDING_DISABLED(AuditServiceArea.IDENTITY, AuditEventLifecycle.ACTIVE),
    AUTHORIZATION_DECISION(AuditServiceArea.AUTHORIZATION, AuditEventLifecycle.ACTIVE),
    INDEX_LIFECYCLE(AuditServiceArea.INDEX_LIFECYCLE, AuditEventLifecycle.ACTIVE),
    PIPELINE_CHANGE(AuditServiceArea.PIPELINE, AuditEventLifecycle.ACTIVE),
    DOCUMENT_MUTATION(AuditServiceArea.DOCUMENT, AuditEventLifecycle.ACTIVE),
    SEARCH_REQUEST(AuditServiceArea.SEARCH, AuditEventLifecycle.ACTIVE),
    DELETE_BY_QUERY(AuditServiceArea.SEARCH, AuditEventLifecycle.ACTIVE),
    CLEANUP(AuditServiceArea.CLEANUP, AuditEventLifecycle.FUTURE),
    DIAGNOSTIC_ACCESS(AuditServiceArea.DIAGNOSTICS, AuditEventLifecycle.FUTURE),
    OPERATIONAL_ACTION(AuditServiceArea.DIAGNOSTICS, AuditEventLifecycle.ACTIVE),
    SECURITY_ADMIN_CHANGE(AuditServiceArea.SECURITY_ADMINISTRATION, AuditEventLifecycle.ACTIVE),
    SUPPORT_BUNDLE_CREATED(AuditServiceArea.SUPPORT_BUNDLE, AuditEventLifecycle.FUTURE),
    AUDIT_SEGMENT_VERIFIED(AuditServiceArea.AUDIT, AuditEventLifecycle.FUTURE);

    private final AuditServiceArea serviceArea;
    private final AuditEventLifecycle lifecycle;

    AuditEventType(final AuditServiceArea serviceArea, final AuditEventLifecycle lifecycle) {
        this.serviceArea = serviceArea;
        this.lifecycle = lifecycle;
    }

    AuditServiceArea serviceArea() {
        return serviceArea;
    }

    AuditEventLifecycle lifecycle() {
        return lifecycle;
    }

    static List<AuditEventType> activeTypes() {
        final ArrayList<AuditEventType> active = new ArrayList<>();
        for (final AuditEventType eventType : values()) {
            if (eventType.lifecycle == AuditEventLifecycle.ACTIVE) {
                active.add(eventType);
            }
        }
        return List.copyOf(active);
    }
}

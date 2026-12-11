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

package org.egothor.document.server;

import java.util.Objects;
import org.egothor.documentstore.kappa.DocumentServerSourceKeyRuntime;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;

/**
 * Package-internal redacted supportability summary for document-server diagnostics.
 *
 * <p>The summary is intended for local startup diagnostics and focused support triage. It records
 * only closed states and bounded numeric limits. It does not retain configured paths, token
 * material, bearer claims, source keys, raw URLs, document metadata, payloads, audit contents, or
 * storage internals.</p>
 */
record DocumentServerSupportabilitySummary(
        ListenerBindState listenerBindState,
        int listenerPort,
        DiagnosticState verificationMaterialPathState,
        DocumentServerVerificationMaterialSourceKind verificationMaterialSourceKind,
        DiagnosticState verificationWaitState,
        int verificationMaximumAttempts,
        DiagnosticState sourceKeyRouteState,
        DiagnosticState sourceKeyStorageRootState,
        DiagnosticState sourceKeyAuditSinkState,
        DiagnosticState sourceKeyRuntimeLimitState,
        int maxPayloadBytes,
        int maxVersionCount,
        int maxSnippetTokenCount,
        DiagnosticState cleanupMaintenanceRouteState,
        DiagnosticState supportBundleArchiveState) {

    DocumentServerSupportabilitySummary {
        listenerBindState = Objects.requireNonNull(listenerBindState, "listenerBindState");
        if (listenerPort < 1 || listenerPort > 65_535) {
            throw new IllegalArgumentException("listenerPort must be in the range 1..65535.");
        }
        verificationMaterialPathState = Objects.requireNonNull(
                verificationMaterialPathState,
                "verificationMaterialPathState");
        verificationMaterialSourceKind = Objects.requireNonNull(
                verificationMaterialSourceKind,
                "verificationMaterialSourceKind");
        verificationWaitState = Objects.requireNonNull(verificationWaitState, "verificationWaitState");
        if (verificationMaximumAttempts < 0) {
            throw new IllegalArgumentException("verificationMaximumAttempts must be non-negative.");
        }
        sourceKeyRouteState = Objects.requireNonNull(sourceKeyRouteState, "sourceKeyRouteState");
        sourceKeyStorageRootState = Objects.requireNonNull(sourceKeyStorageRootState, "sourceKeyStorageRootState");
        sourceKeyAuditSinkState = Objects.requireNonNull(sourceKeyAuditSinkState, "sourceKeyAuditSinkState");
        sourceKeyRuntimeLimitState = Objects.requireNonNull(
                sourceKeyRuntimeLimitState,
                "sourceKeyRuntimeLimitState");
        requireNonNegative(maxPayloadBytes, "maxPayloadBytes");
        requireNonNegative(maxVersionCount, "maxVersionCount");
        requireNonNegative(maxSnippetTokenCount, "maxSnippetTokenCount");
        cleanupMaintenanceRouteState = Objects.requireNonNull(
                cleanupMaintenanceRouteState,
                "cleanupMaintenanceRouteState");
        supportBundleArchiveState = Objects.requireNonNull(supportBundleArchiveState, "supportBundleArchiveState");
    }

    static DocumentServerSupportabilitySummary from(final EgothorDocumentServerConfiguration configuration) {
        final EgothorDocumentServerConfiguration checked = Objects.requireNonNull(configuration, "configuration");
        final EgothorDocumentServerSourceKeyRoutesConfiguration sourceKeyRoutes = checked.sourceKeyRoutes();
        if (!sourceKeyRoutes.enabled()) {
            return new DocumentServerSupportabilitySummary(
                    bindState(checked.bindHost()),
                    checked.port(),
                    DiagnosticState.CONFIGURED_REDACTED,
                    checked.verificationPolicy().sourceKind(),
                    state(checked.verificationPolicy().waitPolicy().enabled()),
                    checked.verificationPolicy().waitPolicy().maximumAttempts(),
                    DiagnosticState.DISABLED,
                    DiagnosticState.NOT_CONFIGURED,
                    DiagnosticState.NOT_CONFIGURED,
                    DiagnosticState.NOT_CONFIGURED,
                    0,
                    0,
                    0,
                    DiagnosticState.ROUTE_NOT_EXPOSED,
                    DiagnosticState.DEFERRED);
        }
        final DocumentServerSourceKeyRuntime.Configuration runtimeConfiguration =
                sourceKeyRoutes.runtimeConfiguration();
        return new DocumentServerSupportabilitySummary(
                bindState(checked.bindHost()),
                checked.port(),
                DiagnosticState.CONFIGURED_REDACTED,
                checked.verificationPolicy().sourceKind(),
                state(checked.verificationPolicy().waitPolicy().enabled()),
                checked.verificationPolicy().waitPolicy().maximumAttempts(),
                DiagnosticState.ENABLED,
                DiagnosticState.CONFIGURED_REDACTED,
                DiagnosticState.CONFIGURED_REDACTED,
                DiagnosticState.BOUNDED,
                runtimeConfiguration.maxPayloadBytes(),
                runtimeConfiguration.maxVersionCount(),
                runtimeConfiguration.maxSnippetTokenCount(),
                DiagnosticState.ROUTE_NOT_EXPOSED,
                DiagnosticState.DEFERRED);
    }

    String safeSummary() {
        return "supportability{"
                + "listenerBind=" + listenerBindState
                + ", listenerPort=" + listenerPort
                + ", verificationMaterialPath=" + verificationMaterialPathState
                + ", verificationMaterialSourceKind=" + verificationMaterialSourceKind
                + ", verificationWait=" + verificationWaitState
                + ", verificationMaximumAttempts=" + verificationMaximumAttempts
                + ", sourceKeyRoutes=" + sourceKeyRouteState
                + ", sourceKeyStorageRoot=" + sourceKeyStorageRootState
                + ", sourceKeyAuditSink=" + sourceKeyAuditSinkState
                + ", sourceKeyRuntimeLimits=" + sourceKeyRuntimeLimitState
                + ", maxPayloadBytes=" + maxPayloadBytes
                + ", maxVersionCount=" + maxVersionCount
                + ", maxSnippetTokenCount=" + maxSnippetTokenCount
                + ", cleanupMaintenanceRoute=" + cleanupMaintenanceRouteState
                + ", supportBundleArchive=" + supportBundleArchiveState
                + '}';
    }

    private static DiagnosticState state(final boolean enabled) {
        if (enabled) {
            return DiagnosticState.ENABLED;
        }
        return DiagnosticState.DISABLED;
    }

    private static ListenerBindState bindState(final String bindHost) {
        if (EgothorDocumentServerConfiguration.DEFAULT_BIND_HOST.equals(bindHost)
                || "localhost".equalsIgnoreCase(bindHost)
                || (":" + ":1").equals(bindHost)) {
            return ListenerBindState.LOOPBACK;
        }
        if (("0" + ".0.0.0").equals(bindHost) || "::".equals(bindHost) || "[::]".equals(bindHost)) {
            return ListenerBindState.WILDCARD;
        }
        return ListenerBindState.CONFIGURED_REDACTED;
    }

    private static void requireNonNegative(final int value, final String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must be non-negative.");
        }
    }

    enum DiagnosticState {
        CONFIGURED_REDACTED,
        NOT_CONFIGURED,
        ENABLED,
        DISABLED,
        BOUNDED,
        ROUTE_NOT_EXPOSED,
        DEFERRED
    }

    enum ListenerBindState {
        LOOPBACK,
        WILDCARD,
        CONFIGURED_REDACTED
    }
}

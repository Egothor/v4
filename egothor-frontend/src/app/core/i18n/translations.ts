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

import { UiLanguage, initialLanguage } from './language-preferences';

/** Identifies a supported, bounded user-interface message in both locale dictionaries. */
export type TranslationKey =
  | 'app.brandHome'
  | 'app.primaryNavigation'
  | 'app.search'
  | 'app.console'
  | 'app.consoleUnavailable'
  | 'app.loadingAdmin'
  | 'app.loadingAdminProgress'
  | 'app.adminLoadFailed'
  | 'app.reload'
  | 'app.skipToContent'
  | 'account.menuLabel'
  | 'account.currentSession'
  | 'account.authentication'
  | 'account.security'
  | 'account.securityUnavailable'
  | 'account.signInOnSearch'
  | 'language.label'
  | 'language.english'
  | 'language.czech'
  | 'search.eyebrow'
  | 'search.introductionLabel'
  | 'search.title'
  | 'search.summary'
  | 'session.title'
  | 'session.signInPrompt'
  | 'session.checkingOptions'
  | 'session.authUnavailable'
  | 'session.signedInAs'
  | 'session.adminConsole'
  | 'session.signOut'
  | 'session.signingOut'
  | 'session.signIn'
  | 'session.recoverAccess'
  | 'login.title'
  | 'login.cancel'
  | 'login.externalProviders'
  | 'login.microsoft'
  | 'login.google'
  | 'login.genericOidc'
  | 'login.saml'
  | 'login.available'
  | 'login.notConfigured'
  | 'login.localForm'
  | 'login.username'
  | 'login.password'
  | 'login.totp'
  | 'login.signingIn'
  | 'recovery.title'
  | 'recovery.requestTitle'
  | 'recovery.requestText'
  | 'recovery.requesting'
  | 'recovery.requestButton'
  | 'recovery.selfServiceUnavailable'
  | 'recovery.completeTitle'
  | 'recovery.confirmText'
  | 'recovery.code'
  | 'recovery.continue'
  | 'recovery.newPassword'
  | 'recovery.confirmPassword'
  | 'recovery.passwordText'
  | 'recovery.completingPassword'
  | 'recovery.completePassword'
  | 'recovery.totpText'
  | 'recovery.completingTotp'
  | 'recovery.completeTotp'
  | 'recovery.provisioningSecret'
  | 'recovery.reference'
  | 'recovery.continueToSignIn'
  | 'recovery.requestForm'
  | 'recovery.confirmForm'
  | 'recovery.passwordForm'
  | 'recovery.totpForm'
  | 'search.form'
  | 'search.query'
  | 'search.index'
  | 'search.loadingIndexes'
  | 'search.indexListUnavailable'
  | 'search.unavailable'
  | 'search.noAvailableIndex'
  | 'search.searching'
  | 'search.submit'
  | 'search.parameters'
  | 'search.parametersSummary'
  | 'search.parametersText'
  | 'search.availableIndexes'
  | 'search.indexStatuses'
  | 'search.loadingVisibleIndexes'
  | 'search.state'
  | 'search.searchable'
  | 'search.notSearchable'
  | 'search.noVisibleSearchable'
  | 'search.noIndexes'
  | 'search.accessWorkflowHint'
  | 'results.title'
  | 'results.loading'
  | 'results.notAvailable'
  | 'results.searchingSelected'
  | 'results.empty'
  | 'results.pages'
  | 'results.previous'
  | 'results.next'
  | 'results.rank'
  | 'results.score'
  | 'results.independentPagination'
  | 'results.restartSearch'
  | 'results.source'
  | 'results.modified'
  | 'results.type'
  | 'results.key'
  | 'results.display'
  | 'results.fallback'
  | 'search.contractNote'
  | 'sessionDisplay.checking'
  | 'sessionDisplay.anonymous'
  | 'sessionDisplay.localSignInAvailable'
  | 'sessionDisplay.unavailable'
  | 'sessionDisplay.statusUnavailable'
  | 'sessionDisplay.authenticatedTransport'
  | 'sessionDisplay.apiKey'
  | 'sessionDisplay.mtls'
  | 'sessionDisplay.localMfa'
  | 'sessionDisplay.externalOidc'
  | 'sessionDisplay.externalSaml'
  | 'sessionDisplay.developmentTrusted'
  | 'sessionDisplay.signedInLocalMfa'
  | 'sessionDisplay.expiresAt'
  | 'sessionDisplay.mtlsDetail'
  | 'sessionDisplay.externalDetail'
  | 'sessionDisplay.backendAuthoritative'
  | 'sessionDisplay.localMfaDetail'
  | 'sessionStatus.regionLabel'
  | 'sessionStatus.badgeLabel'
  | 'sessionStatus.displayPolicy'
  | 'admin.eyebrow'
  | 'admin.title'
  | 'admin.summary'
  | 'admin.returnToSearch'
  | 'admin.checkingAccessTitle'
  | 'admin.checkingAccessText'
  | 'admin.requiresAdminTitle'
  | 'admin.requiresAdminText'
  | 'admin.accessUnavailableTitle'
  | 'admin.accessUnavailableText'
  | 'admin.notAvailableTitle'
  | 'admin.limitedTitle'
  | 'admin.sessionStatus'
  | 'admin.visibilityHint'
  | 'admin.authStatusEyebrow'
  | 'admin.authStatusTitle'
  | 'admin.authStatusSummary'
  | 'admin.currentSession'
  | 'admin.subject'
  | 'admin.authenticatedTransport'
  | 'admin.trustedProxyBoundary'
  | 'admin.mtlsActive'
  | 'admin.mtlsInactive'
  | 'admin.noCertificateDetails'
  | 'admin.logoutBoundary'
  | 'admin.logoutBoundaryText'
  | 'admin.limitedForSession'
  | 'admin.consoleNavigation'
  | 'admin.currentSessionSummaryLabel'
  | 'admin.operationsEyebrow'
  | 'admin.operationsTitle'
  | 'admin.operationsSummary'
  | 'admin.operationsRefreshing'
  | 'admin.operationsRefresh'
  | 'admin.operationsReadyTitle'
  | 'admin.operationsReadyText'
  | 'admin.operationsLoadingTitle'
  | 'admin.operationsLoadingText'
  | 'admin.operationsUnavailableTitle'
  | 'admin.operationsUnavailableFrontendInstance'
  | 'admin.operationsSummariesLabel'
  | 'admin.operationsLiveness'
  | 'admin.operationsStatus'
  | 'admin.operationsReadiness'
  | 'admin.operationsLivenessSummary'
  | 'admin.operationsReadinessSummary'
  | 'admin.operationsServerDiagnostics'
  | 'admin.operationsDiagnosticsSummary'
  | 'admin.operationsDiagnosticsComponentsLabel'
  | 'admin.operationsDiagnosticsComponentsTitle'
  | 'admin.operationsDiagnosticsEmpty'
  | 'admin.operationsDiagnosticWarnings'
  | 'admin.operationsActiveRequestsLabel'
  | 'admin.operationsActiveRequestsTitle'
  | 'admin.operationsActiveRequestsSummary'
  | 'admin.operationsNoActiveRequestsTitle'
  | 'admin.operationsNoActiveRequestsText'
  | 'admin.operationsRequest'
  | 'admin.operationsMethod'
  | 'admin.operationsRoute'
  | 'admin.operationsFamily'
  | 'admin.operationsState'
  | 'admin.operationsElapsed'
  | 'admin.operationsDeadline'
  | 'admin.operationsActions'
  | 'admin.operationsHide'
  | 'admin.operationsView'
  | 'admin.operationsCancel'
  | 'admin.operationsSelectedRequestLabel'
  | 'admin.operationsSelectedRequestTitle'
  | 'admin.operationsStartedAt'
  | 'admin.operationsPrincipal'
  | 'admin.operationsAuthentication'
  | 'admin.operationsCancellationReviewLabel'
  | 'admin.operationsCancellationReviewTitle'
  | 'admin.operationsCancellationTransportText'
  | 'admin.operationsBack'
  | 'admin.operationsConfirmProbe'
  | 'admin.accountSecurityEyebrow'
  | 'admin.accountSecurityTitle'
  | 'admin.accountSecuritySummary'
  | 'admin.accountSecurityLocalTitle'
  | 'admin.accountSecurityLocalText'
  | 'admin.accountSecurityRecoveryTitle'
  | 'admin.accountSecurityRecoveryText'
  | 'admin.accountSecurityOpenRecovery'
  | 'admin.accountSecurityUnavailableTitle'
  | 'admin.accountSecurityUnavailableText'
  | 'admin.group.overview'
  | 'admin.group.operations'
  | 'admin.group.index'
  | 'admin.group.security'
  | 'admin.group.identity'
  | 'admin.group.access'
  | 'admin.group.pipelines'
  | 'admin.group.audit'
  | 'admin.nav.authenticationStatus'
  | 'admin.nav.operationsOverview'
  | 'admin.nav.healthReadiness'
  | 'admin.nav.activeRequests'
  | 'admin.nav.diagnosticsFsck'
  | 'admin.nav.operations'
  | 'admin.nav.indexes'
  | 'admin.nav.metaindexes'
  | 'admin.nav.createIndex'
  | 'admin.nav.autoStart'
  | 'admin.nav.indexLifecycle'
  | 'admin.nav.subjects'
  | 'admin.nav.groups'
  | 'admin.nav.rolesPermissions'
  | 'admin.nav.sessionAssurance'
  | 'admin.nav.sessions'
  | 'admin.nav.recovery'
  | 'admin.nav.indexSecurity'
  | 'admin.nav.indexAcls'
  | 'admin.nav.labelsIntegrity'
  | 'admin.nav.conflictPolicy'
  | 'admin.nav.documentServerPermissionPolicy'
  | 'admin.nav.apiKeys'
  | 'admin.nav.accountSecurity'
  | 'admin.nav.externalBindings'
  | 'admin.nav.externalIdentity'
  | 'admin.nav.pipelineTemplates'
  | 'admin.nav.indexTemplateBindings'
  | 'admin.nav.pipelines'
  | 'admin.nav.keys'
  | 'admin.nav.evidenceDiagnostics'
  | 'admin.nav.audit'
  | 'admin.nav.placeholder'
  | 'admin.index.state'
  | 'admin.index.search'
  | 'admin.index.details'
  | 'admin.index.view'
  | 'admin.index.hide'
  | 'admin.index.available'
  | 'admin.index.unavailable'
  | 'admin.index.selected'
  | 'admin.index.confirmSelected'
  | 'admin.summary.authenticationStatus'
  | 'admin.summary.operationsOverview'
  | 'admin.summary.healthReadiness'
  | 'admin.summary.activeRequests'
  | 'admin.summary.diagnosticsFsck'
  | 'admin.summary.operations'
  | 'admin.summary.indexes'
  | 'admin.summary.metaindexes'
  | 'admin.meta.title'
  | 'admin.meta.summary'
  | 'admin.meta.reload'
  | 'admin.meta.success'
  | 'admin.meta.stale'
  | 'admin.meta.invalid'
  | 'admin.meta.unavailable'
  | 'admin.meta.groups'
  | 'admin.meta.empty'
  | 'admin.meta.create'
  | 'admin.meta.id'
  | 'admin.meta.name'
  | 'admin.meta.description'
  | 'admin.meta.prefetch'
  | 'admin.meta.save'
  | 'admin.meta.members'
  | 'admin.meta.noMembers'
  | 'admin.meta.weight'
  | 'admin.meta.saveWeight'
  | 'admin.meta.removeMember'
  | 'admin.meta.addMember'
  | 'admin.meta.selectCandidate'
  | 'admin.meta.deleteWarning'
  | 'admin.meta.confirmDelete'
  | 'admin.meta.delete'
  | 'admin.summary.createIndex'
  | 'admin.summary.autoStart'
  | 'admin.summary.indexLifecycle'
  | 'admin.summary.subjects'
  | 'admin.summary.groups'
  | 'admin.summary.rolesPermissions'
  | 'admin.summary.sessionAssurance'
  | 'admin.summary.sessions'
  | 'admin.summary.recovery'
  | 'admin.summary.indexSecurity'
  | 'admin.summary.indexAcls'
  | 'admin.summary.labelsIntegrity'
  | 'admin.summary.conflictPolicy'
  | 'admin.summary.documentServerPermissionPolicy'
  | 'admin.summary.apiKeys'
  | 'admin.summary.accountSecurity'
  | 'admin.summary.externalBindings'
  | 'admin.summary.externalIdentity'
  | 'admin.summary.pipelineTemplates'
  | 'admin.summary.indexTemplateBindings'
  | 'admin.summary.pipelines'
  | 'admin.summary.keys'
  | 'admin.summary.audit'
  | 'admin.summary.evidenceDiagnostics'
  | 'admin.summary.placeholder'
  | 'privacy.noticeTitle'
  | 'deployment.current'
  | 'privacy.noticeText'
  | 'privacy.noticeStorage';

const english: Record<TranslationKey, string> = {
  'app.brandHome': 'EGOTHOR search home',
  'app.primaryNavigation': 'Primary navigation',
  'app.search': 'Search',
  'app.console': 'Console',
  'app.consoleUnavailable': 'Administrator features are available only to authorized administrators',
  'app.loadingAdmin': 'Loading administrator console...',
  'app.loadingAdminProgress': 'Administrator console loading',
  'app.adminLoadFailed': 'Administrator console could not be loaded.',
  'app.reload': 'Reload',
  'app.skipToContent': 'Skip to main content',
  'account.menuLabel': 'Account and session menu',
  'account.currentSession': 'Current session',
  'account.authentication': 'Authentication',
  'account.security': 'Account security',
  'account.securityUnavailable': 'Password reset uses administrator-issued recovery material for this session. No self-service password-change route is exposed.',
  'account.signInOnSearch': 'Use the sign-in action on the search page when your deployment has an account for you.',
  'language.label': 'Language',
  'language.english': 'English',
  'language.czech': 'Czech',
  'search.eyebrow': 'Controlled access',
  'search.introductionLabel': 'Search introduction',
  'search.title': 'Regulated search',
  'search.summary': 'Search returns the documents and metadata your current session is authorized to see. Access policy and backend authorization stay authoritative; this is controlled access, not censorship.',
  'session.title': 'Session',
  'session.signInPrompt': 'Sign in with a local account to refresh visible indexes.',
  'session.checkingOptions': 'Checking authentication options.',
  'session.authUnavailable': 'Authentication options are temporarily unavailable.',
  'session.signedInAs': 'Signed in as',
  'session.adminConsole': 'Admin console',
  'session.signOut': 'Sign out',
  'session.signingOut': 'Signing out',
  'session.signIn': 'Sign in',
  'session.recoverAccess': 'Recover account access',
  'login.title': 'Sign in',
  'login.cancel': 'Cancel',
  'login.externalProviders': 'External sign in providers',
  'login.microsoft': 'Microsoft Entra ID',
  'login.google': 'Google',
  'login.genericOidc': 'Generic OIDC',
  'login.saml': 'SAML 2.0',
  'login.available': 'Available',
  'login.notConfigured': 'Not configured',
  'login.localForm': 'Local sign in form',
  'login.username': 'Username',
  'login.password': 'Password',
  'login.totp': 'TOTP code',
  'login.signingIn': 'Signing in',
  'recovery.title': 'Account recovery',
  'recovery.requestTitle': 'Recover account access',
  'recovery.requestText': 'If recovery is available for this account, instructions will be sent through the configured recovery channel.',
  'recovery.requesting': 'Requesting recovery',
  'recovery.requestButton': 'Request recovery instructions',
  'recovery.selfServiceUnavailable': 'Self-service recovery is not available in this deployment.',
  'recovery.completeTitle': 'Complete account recovery',
  'recovery.confirmText': 'Use the recovery code provided for your account.',
  'recovery.code': 'Recovery code',
  'recovery.continue': 'Continue',
  'recovery.newPassword': 'New password',
  'recovery.confirmPassword': 'Confirm password',
  'recovery.passwordText': 'Set the password to use after recovery is complete.',
  'recovery.completingPassword': 'Completing password recovery',
  'recovery.completePassword': 'Complete password recovery',
  'recovery.totpText': 'Complete TOTP recovery before signing in with your updated credentials.',
  'recovery.completingTotp': 'Completing TOTP recovery',
  'recovery.completeTotp': 'Complete TOTP recovery',
  'recovery.provisioningSecret': 'TOTP provisioning secret',
  'recovery.reference': 'Reference',
  'recovery.continueToSignIn': 'Continue to sign in',
  'recovery.requestForm': 'Recover account access form',
  'recovery.confirmForm': 'Complete account recovery form',
  'recovery.passwordForm': 'Recovery password completion form',
  'recovery.totpForm': 'Recovery TOTP completion form',
  'search.form': 'Search form',
  'search.query': 'Search query',
  'search.index': 'Index',
  'search.loadingIndexes': 'Loading indexes',
  'search.indexListUnavailable': 'Index list unavailable',
  'search.unavailable': 'Unavailable',
  'search.noAvailableIndex': 'No available index',
  'search.searching': 'Searching',
  'search.submit': 'Search',
  'search.parameters': 'Basic parameters',
  'search.parametersSummary': 'Bounded result window',
  'search.parametersText': 'Search uses canonical `offset` and `limit` request fields with a default page size of 10. Legacy `maxHits` is not sent by this frontend.',
  'search.availableIndexes': 'Available indexes',
  'search.indexStatuses': 'Index statuses',
  'search.loadingVisibleIndexes': 'Loading visible indexes from the backend.',
  'search.state': 'State',
  'search.searchable': 'searchable',
  'search.notSearchable': 'not searchable',
  'search.noVisibleSearchable': 'No visible index is searchable at the current authentication or assurance level.',
  'search.noIndexes': 'No indexes are available at the current authentication or assurance level.',
  'search.accessWorkflowHint': 'Sign in with the action above when your deployment has an account for you. A local smoke-run can create and index the documentation demo from the repository helpers.',
  'results.title': 'Search results',
  'results.loading': 'Loading',
  'results.notAvailable': 'Not available',
  'results.searchingSelected': 'Searching the selected index.',
  'results.empty': 'No results were returned for this bounded result window.',
  'results.pages': 'Search result pages',
  'results.previous': 'Previous',
  'results.next': 'Next',
  'results.rank': 'Result rank',
  'results.score': 'Score',
  'results.independentPagination': 'Results may move between pages because this search is not cached.',
  'results.restartSearch': 'Search again from the first page',
  'results.source': 'Source',
  'results.modified': 'Modified',
  'results.type': 'Type',
  'results.key': 'Key',
  'results.display': 'Display',
  'results.fallback': 'Fallback representation',
  'search.contractNote': 'Enter a query, choose an available index, and run a bounded search. For a local smoke-run, create the documentation demo index and search for EGOTHOR after signing in.',
  'sessionDisplay.checking': 'Checking session',
  'sessionDisplay.anonymous': 'Anonymous',
  'sessionDisplay.localSignInAvailable': 'Local sign in is available',
  'sessionDisplay.unavailable': 'Session unavailable',
  'sessionDisplay.statusUnavailable': 'Status endpoint could not be reached',
  'sessionDisplay.authenticatedTransport': 'Authenticated transport session',
  'sessionDisplay.apiKey': 'Authenticated transport: API key',
  'sessionDisplay.mtls': 'Authenticated transport: trusted proxy mTLS',
  'sessionDisplay.localMfa': 'Authenticated transport: local password with MFA',
  'sessionDisplay.externalOidc': 'Authenticated transport: external OIDC',
  'sessionDisplay.externalSaml': 'Authenticated transport: external SAML',
  'sessionDisplay.developmentTrusted': 'Authenticated transport: development trusted identity',
  'sessionDisplay.signedInLocalMfa': 'Signed in with local password and MFA',
  'sessionDisplay.expiresAt': 'Session expires at {expiresAt}',
  'sessionDisplay.mtlsDetail': 'Trusted reverse proxy and backend own certificate validation; frontend shows only safe status.',
  'sessionDisplay.externalDetail': 'External identity evidence is normalized by the backend; raw claims are not shown.',
  'sessionDisplay.backendAuthoritative': 'Backend authentication remains authoritative for this transport.',
  'sessionDisplay.localMfaDetail': 'Browser login is available for local password and MFA accounts',
  'sessionStatus.regionLabel': 'Session status',
  'sessionStatus.badgeLabel': 'Current authentication state',
  'sessionStatus.displayPolicy': 'Session display policy',
  'admin.eyebrow': 'Administrator console',
  'admin.title': 'EGOTHOR Console',
  'admin.summary': 'Administrator features are available only to authorized administrators. This shell establishes navigation and layout; backend authorization remains authoritative.',
  'admin.returnToSearch': 'Return to search',
  'admin.checkingAccessTitle': 'Checking access state',
  'admin.checkingAccessText': 'Session status is being loaded before console navigation is shown.',
  'admin.requiresAdminTitle': 'Administrator features are available only to authorized administrators.',
  'admin.requiresAdminText': 'Sign in with an account authorized by deployment policy before using console pages.',
  'admin.accessUnavailableTitle': 'Administrator features cannot be evaluated right now.',
  'admin.accessUnavailableText': 'Session status is unavailable. No administrative data is shown.',
  'admin.notAvailableTitle': 'Administrator console is not available for this session.',
  'admin.limitedTitle': 'That console area is limited for the current session.',
  'admin.sessionStatus': 'Safe session status',
  'admin.visibilityHint': 'Console visibility is a user-interface affordance only.',
  'admin.authStatusEyebrow': 'Authentication status',
  'admin.authStatusTitle': 'mTLS / trusted proxy status',
  'admin.authStatusSummary': 'This panel displays only safe current-session status returned by the backend. Backend authentication and trusted reverse-proxy validation remain authoritative.',
  'admin.currentSession': 'Current session',
  'admin.subject': 'Subject',
  'admin.authenticatedTransport': 'Authenticated transport session.',
  'admin.trustedProxyBoundary': 'Trusted proxy boundary',
  'admin.mtlsActive': 'Trusted reverse-proxy mTLS is active for this session.',
  'admin.mtlsInactive': 'No trusted reverse-proxy mTLS session status is shown for this session.',
  'admin.noCertificateDetails': 'The frontend does not inspect, store, or display certificate details.',
  'admin.logoutBoundary': 'Logout boundary',
  'admin.logoutBoundaryText': 'Sign out clears EGOTHOR browser-session state only. Browser or proxy certificate presentation can continue outside that backend session lifecycle.',
  'admin.limitedForSession': 'Limited for this session',
  'admin.consoleNavigation': 'Administrator console navigation',
  'admin.currentSessionSummaryLabel': 'Current session authentication summary',
  'admin.operationsEyebrow': 'Operations administration',
  'admin.operationsTitle': 'Operational status',
  'admin.operationsSummary': 'Active requests, server diagnostics, and readiness summaries are loaded from committed backend routes. Backend authorization remains authoritative.',
  'admin.operationsRefreshing': 'Refreshing',
  'admin.operationsRefresh': 'Refresh',
  'admin.operationsReadyTitle': 'Operations status is ready to refresh.',
  'admin.operationsReadyText': 'Use Refresh to load the current bounded operations snapshot.',
  'admin.operationsLoadingTitle': 'Loading operations status',
  'admin.operationsLoadingText': 'Operational summaries are being refreshed.',
  'admin.operationsUnavailableTitle': 'Operations administration is unavailable.',
  'admin.operationsUnavailableFrontendInstance': 'Operations administration is unavailable in this frontend instance.',
  'admin.operationsSummariesLabel': 'Operations summaries',
  'admin.operationsLiveness': 'Liveness',
  'admin.operationsStatus': 'Status',
  'admin.operationsReadiness': 'Readiness',
  'admin.operationsLivenessSummary': 'Liveness summary is available.',
  'admin.operationsReadinessSummary': 'Readiness summary is available.',
  'admin.operationsServerDiagnostics': 'Server diagnostics',
  'admin.operationsDiagnosticsSummary': 'Server diagnostics summary is available.',
  'admin.operationsDiagnosticsComponentsLabel': 'Diagnostics components',
  'admin.operationsDiagnosticsComponentsTitle': 'Diagnostics components',
  'admin.operationsDiagnosticsEmpty': 'No diagnostic components were returned by the backend summary.',
  'admin.operationsDiagnosticWarnings': 'diagnostic warning(s) were returned.',
  'admin.operationsActiveRequestsLabel': 'Active HTTP requests',
  'admin.operationsActiveRequestsTitle': 'Active requests',
  'admin.operationsActiveRequestsSummary': 'Only sanitized transport summaries returned by the backend are shown.',
  'admin.operationsNoActiveRequestsTitle': 'No active requests',
  'admin.operationsNoActiveRequestsText': 'No active HTTP requests are visible in the current operations snapshot.',
  'admin.operationsRequest': 'Request',
  'admin.operationsMethod': 'Method',
  'admin.operationsRoute': 'Route',
  'admin.operationsFamily': 'Family',
  'admin.operationsState': 'State',
  'admin.operationsElapsed': 'Elapsed',
  'admin.operationsDeadline': 'Deadline',
  'admin.operationsActions': 'Actions',
  'admin.operationsHide': 'Hide',
  'admin.operationsView': 'View',
  'admin.operationsCancel': 'Cancel',
  'admin.operationsSelectedRequestLabel': 'Selected request details',
  'admin.operationsSelectedRequestTitle': 'Selected request',
  'admin.operationsStartedAt': 'started at',
  'admin.operationsPrincipal': 'Principal',
  'admin.operationsAuthentication': 'Authentication',
  'admin.operationsCancellationReviewLabel': 'Active request cancellation review',
  'admin.operationsCancellationReviewTitle': 'Review cancellation probe',
  'admin.operationsCancellationTransportText': 'The current transport reports non-cancellable durable handlers rather than interrupting them or implying rollback.',
  'admin.operationsBack': 'Back',
  'admin.operationsConfirmProbe': 'Confirm probe',
  'admin.accountSecurityEyebrow': 'Account security',
  'admin.accountSecurityTitle': 'Local password lifecycle',
  'admin.accountSecuritySummary': 'Local browser passwords are managed only through committed backend authentication and recovery routes. The frontend does not store password, TOTP, recovery, token, or cookie material.',
  'admin.accountSecurityLocalTitle': 'Current session',
  'admin.accountSecurityLocalText': 'If this session is local-password based, sign out and use the recovery flow when an administrator has issued recovery material. Ordinary current-password change is not exposed by the committed HTTP contract.',
  'admin.accountSecurityRecoveryTitle': 'Recovery-backed reset',
  'admin.accountSecurityRecoveryText': 'Use account recovery to complete a password reset with issued recovery material. Recovery values remain in component memory only and are not stored by this frontend.',
  'admin.accountSecurityOpenRecovery': 'Open sign-in and recovery',
  'admin.accountSecurityUnavailableTitle': 'Password change unavailable',
  'admin.accountSecurityUnavailableText': 'This session does not expose a self-service password-change route. Contact an administrator for recovery material when local password reset is required.',
  'admin.group.overview': 'Overview',
  'admin.group.operations': 'Operations',
  'admin.group.index': 'Index management',
  'admin.group.security': 'Security administration',
  'admin.group.identity': 'Identity and credentials',
  'admin.group.access': 'Security and access',
  'admin.group.pipelines': 'Pipelines and indexes',
  'admin.group.audit': 'Audit',
  'admin.nav.authenticationStatus': 'Authentication status',
  'admin.nav.operationsOverview': 'Operations overview',
  'admin.nav.healthReadiness': 'Health and readiness',
  'admin.nav.activeRequests': 'Active requests',
  'admin.nav.diagnosticsFsck': 'Server diagnostics',
  'admin.nav.operations': 'Operations overview',
  'admin.nav.indexes': 'Indexes',
  'admin.nav.metaindexes': 'Metaindexes',
  'admin.nav.createIndex': 'Create index',
  'admin.nav.autoStart': 'Auto-start',
  'admin.nav.indexLifecycle': 'Index lifecycle',
  'admin.nav.subjects': 'Subjects',
  'admin.nav.groups': 'Groups',
  'admin.nav.rolesPermissions': 'Roles and permissions',
  'admin.nav.sessionAssurance': 'Session assurance',
  'admin.nav.sessions': 'Browser sessions',
  'admin.nav.recovery': 'Recovery administration',
  'admin.nav.indexSecurity': 'Index security',
  'admin.nav.indexAcls': 'Index ACLs',
  'admin.nav.labelsIntegrity': 'Labels and integrity policy',
  'admin.nav.conflictPolicy': 'Conflict-of-interest policy',
  'admin.nav.documentServerPermissionPolicy': 'Document-server permission policy',
  'admin.nav.apiKeys': 'API keys',
  'admin.nav.accountSecurity': 'Account security',
  'admin.nav.externalBindings': 'External identity bindings',
  'admin.nav.externalIdentity': 'Enrollment/provisioning',
  'admin.index.state': 'State',
  'admin.index.search': 'Search',
  'admin.index.details': 'Details',
  'admin.index.view': 'View',
  'admin.index.hide': 'Hide',
  'admin.index.available': 'Available',
  'admin.index.unavailable': 'Unavailable',
  'admin.index.selected': 'Index',
  'admin.index.confirmSelected': 'Confirm selected index',
  'admin.nav.pipelineTemplates': 'Pipeline templates',
  'admin.nav.indexTemplateBindings': 'Index template bindings',
  'admin.nav.pipelines': 'Pipelines',
  'admin.nav.keys': 'Keys and providers',
  'admin.nav.evidenceDiagnostics': 'Evidence diagnostics',
  'admin.nav.audit': 'Audit summary',
  'admin.nav.placeholder': 'Reserved area',
  'admin.summary.authenticationStatus': 'Display safe current-session authentication state.',
  'admin.summary.operationsOverview': 'Inspect readiness, diagnostics, active requests, and session state.',
  'admin.summary.healthReadiness': 'Load bounded liveness and readiness summaries from committed routes.',
  'admin.summary.activeRequests': 'Review sanitized active request summaries and cancellation probes.',
  'admin.summary.diagnosticsFsck': 'Review the server diagnostics summary.',
  'admin.summary.operations': 'Inspect readiness, diagnostics, active requests, and session state.',
  'admin.summary.indexes': 'List visible indexes and supported lifecycle actions.',
  'admin.summary.metaindexes': 'Manage read-only search groups and visible physical memberships.',
  'admin.meta.title': 'Metaindexes',
  'admin.meta.summary': 'Manage read-only search groups. Physical indexes remain independent.',
  'admin.meta.reload': 'Reload',
  'admin.meta.success': 'Saved.',
  'admin.meta.stale': 'The definition changed. Reload before editing.',
  'admin.meta.invalid': 'Check the entered values.',
  'admin.meta.unavailable': 'This operation is unavailable.',
  'admin.meta.groups': 'Search groups',
  'admin.meta.empty': 'No visible groups.',
  'admin.meta.create': 'Create metaindex',
  'admin.meta.id': 'Identifier',
  'admin.meta.name': 'Name',
  'admin.meta.description': 'Description',
  'admin.meta.prefetch': 'Prefetch pages (1–10)',
  'admin.meta.save': 'Save details',
  'admin.meta.members': 'Physical members',
  'admin.meta.noMembers': 'No visible members.',
  'admin.meta.weight': 'Weight',
  'admin.meta.saveWeight': 'Save weight',
  'admin.meta.removeMember': 'Remove member',
  'admin.meta.addMember': 'Add member',
  'admin.meta.selectCandidate': 'Select an index',
  'admin.meta.deleteWarning': 'Deleting this definition does not delete its physical indexes.',
  'admin.meta.confirmDelete': 'Delete this definition only',
  'admin.meta.delete': 'Delete definition',
  'admin.summary.createIndex': 'Create the supported standard plain-text index shape.',
  'admin.summary.autoStart': 'Configure durable index-local auto-start.',
  'admin.summary.indexLifecycle': 'Create, open, close, diagnose, and delete visible indexes.',
  'admin.summary.subjects': 'Manage route-backed subject records.',
  'admin.summary.groups': 'Manage route-backed group membership.',
  'admin.summary.rolesPermissions': 'Manage roles, assignments, and permission catalog.',
  'admin.summary.sessionAssurance': 'Review and update session assurance policy.',
  'admin.summary.sessions': 'Inventory and invalidate browser sessions.',
  'admin.summary.recovery': 'Govern recovery contact state and one-time reset issuance.',
  'admin.summary.indexSecurity': 'Manage index ACL and classification policy routes.',
  'admin.summary.indexAcls': 'Manage index owners and ACL principals.',
  'admin.summary.labelsIntegrity': 'Review and update confidentiality, integrity, and label metadata.',
  'admin.summary.conflictPolicy': 'Review accepted-authentication and conflict-of-interest policy.',
  'admin.summary.documentServerPermissionPolicy': 'View and replace domain-scoped document-server permission policy through committed routes.',
  'admin.summary.apiKeys': 'Inventory, issue, and disable API keys.',
  'admin.summary.accountSecurity': 'Find the supported local password recovery and reset lifecycle.',
  'admin.summary.externalBindings': 'Manage normalized external identity bindings.',
  'admin.summary.externalIdentity': 'Review enrollment policies, pending decisions, and simulation.',
  'admin.summary.pipelineTemplates': 'Discover, inspect, activate, deprecate, disable, and simulate templates.',
  'admin.summary.indexTemplateBindings': 'Bind a safe template snapshot to an index.',
  'admin.summary.pipelines': 'Administer pipeline components, templates, binding, and simulation.',
  'admin.summary.keys': 'Administer key providers, inventory, assignment, import, generation, and retirement.',
  'admin.summary.audit': 'Explore bounded audit summaries.',
  'admin.summary.evidenceDiagnostics': 'Review operational and audit diagnostics without exposing raw evidence.',
  'admin.summary.placeholder': 'Reserved for a future route-backed area.',
  'privacy.noticeTitle': 'Privacy and storage',
  'deployment.current': 'Deployment:',
  'privacy.noticeText': 'This browser UI uses the backend-owned essential session cookie and an optional non-secret language preference only.',
  'privacy.noticeStorage': 'Credential material, API keys, recovery secrets, TOTP material, provider evidence, and tokens are not stored in browser storage.'
};

const czech: Record<TranslationKey, string> = {
  ...english,
  'app.brandHome': 'Domovská stránka vyhledávání EGOTHOR',
  'app.primaryNavigation': 'Hlavní navigace',
  'app.search': 'Hledání',
  'app.console': 'Konzole',
  'app.consoleUnavailable': 'Administrátorské funkce jsou dostupné pouze oprávněným administrátorům',
  'app.loadingAdmin': 'Načítání administrátorské konzole...',
  'app.loadingAdminProgress': 'Načítání administrátorské konzole',
  'app.adminLoadFailed': 'Administrátorskou konzoli se nepodařilo načíst.',
  'app.reload': 'Načíst znovu',
  'app.skipToContent': 'Přejít na hlavní obsah',
  'account.menuLabel': 'Menu účtu a relace',
  'account.currentSession': 'Aktuální relace',
  'account.authentication': 'Autentizace',
  'account.security': 'Zabezpečení účtu',
  'account.securityUnavailable': 'Reset hesla pro tuto relaci používá obnovovací materiál vydaný administrátorem. Samoobslužná routa změny hesla není vystavena.',
  'account.signInOnSearch': 'Použijte akci přihlášení na stránce hledání, pokud pro vás má nasazení účet.',
  'language.label': 'Jazyk',
  'language.english': 'Angličtina',
  'language.czech': 'Čeština',
  'search.eyebrow': 'Řízený přístup',
  'search.introductionLabel': 'Úvod k vyhledávání',
  'search.title': 'Regulované vyhledávání',
  'search.summary': 'Vyhledávání vrací dokumenty a metadata, která je aktuální relace oprávněna vidět. Přístupová politika a autorizace backendu zůstávají rozhodující; jde o řízený přístup, ne cenzuru.',
  'session.title': 'Relace',
  'session.signInPrompt': 'Přihlaste se lokálním účtem pro obnovení viditelných indexů.',
  'session.checkingOptions': 'Ověřují se možnosti přihlášení.',
  'session.authUnavailable': 'Možnosti přihlášení jsou dočasně nedostupné.',
  'session.signedInAs': 'Přihlášený uživatel',
  'session.adminConsole': 'Administrátorská konzole',
  'session.signOut': 'Odhlásit',
  'session.signingOut': 'Odhlašování',
  'session.signIn': 'Přihlásit',
  'session.recoverAccess': 'Obnovit přístup k účtu',
  'login.title': 'Přihlášení',
  'login.cancel': 'Zrušit',
  'login.externalProviders': 'Externí poskytovatelé přihlášení',
  'login.available': 'Dostupné',
  'login.notConfigured': 'Není nakonfigurováno',
  'login.localForm': 'Formulář lokálního přihlášení',
  'login.username': 'Uživatelské jméno',
  'login.password': 'Heslo',
  'login.totp': 'TOTP kód',
  'login.signingIn': 'Přihlašování',
  'recovery.title': 'Obnova účtu',
  'recovery.requestTitle': 'Obnovit přístup k účtu',
  'recovery.requestText': 'Pokud je obnova pro tento účet dostupná, pokyny budou odeslány přes nakonfigurovaný obnovovací kanál.',
  'recovery.requesting': 'Žádost o obnovu',
  'recovery.requestButton': 'Vyžádat pokyny k obnově',
  'recovery.selfServiceUnavailable': 'Samoobslužná obnova není v tomto nasazení dostupná.',
  'recovery.completeTitle': 'Dokončit obnovu účtu',
  'recovery.confirmText': 'Použijte obnovovací kód poskytnutý pro váš účet.',
  'recovery.code': 'Obnovovací kód',
  'recovery.continue': 'Pokračovat',
  'recovery.newPassword': 'Nové heslo',
  'recovery.confirmPassword': 'Potvrzení hesla',
  'recovery.passwordText': 'Nastavte heslo používané po dokončení obnovy.',
  'recovery.completingPassword': 'Dokončuje se obnova hesla',
  'recovery.completePassword': 'Dokončit obnovu hesla',
  'recovery.totpText': 'Před přihlášením s aktualizovanými údaji dokončete obnovu TOTP.',
  'recovery.completingTotp': 'Dokončuje se obnova TOTP',
  'recovery.completeTotp': 'Dokončit obnovu TOTP',
  'recovery.provisioningSecret': 'Provisioning tajemství TOTP',
  'recovery.reference': 'Reference',
  'recovery.continueToSignIn': 'Pokračovat k přihlášení',
  'recovery.requestForm': 'Formulář obnovy přístupu k účtu',
  'recovery.confirmForm': 'Formulář dokončení obnovy účtu',
  'recovery.passwordForm': 'Formulář dokončení obnovy hesla',
  'recovery.totpForm': 'Formulář dokončení obnovy TOTP',
  'search.form': 'Vyhledávací formulář',
  'search.query': 'Vyhledávací dotaz',
  'search.index': 'Index',
  'search.loadingIndexes': 'Načítání indexů',
  'search.indexListUnavailable': 'Seznam indexů není dostupný',
  'search.unavailable': 'Nedostupné',
  'search.noAvailableIndex': 'Žádný dostupný index',
  'search.searching': 'Vyhledávání',
  'search.submit': 'Hledat',
  'search.parameters': 'Základní parametry',
  'search.parametersSummary': 'Omezené okno výsledků',
  'search.parametersText': 'Vyhledávání používá kanonická pole požadavku `offset` a `limit` s výchozí velikostí stránky 10. Starší `maxHits` tento frontend neposílá.',
  'search.availableIndexes': 'Dostupné indexy',
  'search.indexStatuses': 'Stavy indexů',
  'search.loadingVisibleIndexes': 'Načítání viditelných indexů z backendu.',
  'search.state': 'Stav',
  'search.searchable': 'prohledávatelné',
  'search.notSearchable': 'nelze prohledávat',
  'search.noVisibleSearchable': 'Žádný viditelný index není pro aktuální úroveň přihlášení nebo assurance prohledávatelný.',
  'search.noIndexes': 'Pro aktuální úroveň přihlášení nebo assurance nejsou dostupné žádné indexy.',
  'search.accessWorkflowHint': 'Přihlaste se akcí výše, pokud pro vás má nasazení účet. Lokální smoke-run může vytvořit a zaindexovat dokumentační demo pomocí helperů v repozitáři.',
  'results.title': 'Výsledky hledání',
  'results.loading': 'Načítání',
  'results.notAvailable': 'Není dostupné',
  'results.searchingSelected': 'Vyhledává se ve vybraném indexu.',
  'results.empty': 'Pro toto omezené okno nebyly vráceny žádné výsledky.',
  'results.pages': 'Stránky výsledků hledání',
  'results.previous': 'Předchozí',
  'results.next': 'Další',
  'results.rank': 'Pořadí výsledku',
  'results.score': 'Skóre',
  'results.independentPagination': 'Výsledky se mohou mezi stránkami posunout, protože hledání není uloženo v mezipaměti.',
  'results.restartSearch': 'Hledat znovu od první stránky',
  'results.source': 'Zdroj',
  'results.modified': 'Změněno',
  'results.type': 'Typ',
  'results.key': 'Klíč',
  'results.display': 'Zobrazení',
  'results.fallback': 'Záložní reprezentace',
  'search.contractNote': 'Zadejte dotaz, vyberte dostupný index a spusťte omezené vyhledávání. Pro lokální smoke-run vytvořte dokumentační demo index a po přihlášení hledejte EGOTHOR.',
  'sessionDisplay.checking': 'Ověřování relace',
  'sessionDisplay.anonymous': 'Anonymní',
  'sessionDisplay.localSignInAvailable': 'Lokální přihlášení je dostupné',
  'sessionDisplay.unavailable': 'Relace není dostupná',
  'sessionDisplay.statusUnavailable': 'Stavový endpoint není dosažitelný',
  'sessionDisplay.authenticatedTransport': 'Autentizovaná transportní relace',
  'sessionDisplay.apiKey': 'Autentizovaný transport: API klíč',
  'sessionDisplay.mtls': 'Autentizovaný transport: mTLS přes důvěryhodnou proxy',
  'sessionDisplay.localMfa': 'Autentizovaný transport: lokální heslo s MFA',
  'sessionDisplay.externalOidc': 'Autentizovaný transport: externí OIDC',
  'sessionDisplay.externalSaml': 'Autentizovaný transport: externí SAML',
  'sessionDisplay.developmentTrusted': 'Autentizovaný transport: vývojová důvěryhodná identita',
  'sessionDisplay.signedInLocalMfa': 'Přihlášeno lokálním heslem a MFA',
  'sessionDisplay.expiresAt': 'Relace vyprší v {expiresAt}',
  'sessionDisplay.mtlsDetail': 'Důvěryhodná reverse proxy a backend vlastní ověření certifikátu; frontend zobrazuje pouze bezpečný stav.',
  'sessionDisplay.externalDetail': 'Externí identitní evidence je normalizována backendem; raw claims se nezobrazují.',
  'sessionDisplay.backendAuthoritative': 'Backend autentizace zůstává pro tento transport autoritativní.',
  'sessionDisplay.localMfaDetail': 'Přihlášení v prohlížeči je dostupné pro lokální účty s heslem a MFA',
  'sessionStatus.regionLabel': 'Stav relace',
  'sessionStatus.badgeLabel': 'Aktuální stav autentizace',
  'sessionStatus.displayPolicy': 'Politika zobrazení relace',
  'admin.eyebrow': 'Administrátorská konzole',
  'admin.title': 'Konzole EGOTHOR',
  'admin.summary': 'Administrátorské funkce jsou dostupné pouze oprávněným administrátorům. Tento shell poskytuje navigaci a rozložení; backend autorizace zůstává autoritativní.',
  'admin.returnToSearch': 'Zpět na hledání',
  'admin.checkingAccessTitle': 'Ověřování stavu přístupu',
  'admin.checkingAccessText': 'Stav relace se načítá před zobrazením navigace konzole.',
  'admin.requiresAdminTitle': 'Administrátorské funkce jsou dostupné pouze oprávněným administrátorům.',
  'admin.requiresAdminText': 'Před použitím konzole se přihlaste účtem autorizovaným politikou nasazení.',
  'admin.accessUnavailableTitle': 'Administrátorské funkce teď nelze vyhodnotit.',
  'admin.accessUnavailableText': 'Stav relace není dostupný. Administrativní data se nezobrazují.',
  'admin.notAvailableTitle': 'Administrátorská konzole není pro tuto relaci dostupná.',
  'admin.limitedTitle': 'Tato oblast konzole je pro aktuální relaci omezená.',
  'admin.sessionStatus': 'Bezpečný stav relace',
  'admin.visibilityHint': 'Viditelnost konzole je pouze uživatelské rozhraní.',
  'admin.authStatusEyebrow': 'Stav autentizace',
  'admin.authStatusTitle': 'mTLS / stav důvěryhodné proxy',
  'admin.authStatusSummary': 'Panel zobrazuje pouze bezpečný stav aktuální relace vrácený backendem. Backend autentizace a ověření důvěryhodné reverse proxy zůstávají autoritativní.',
  'admin.currentSession': 'Aktuální relace',
  'admin.subject': 'Subjekt',
  'admin.authenticatedTransport': 'Autentizovaná transportní relace.',
  'admin.trustedProxyBoundary': 'Hranice důvěryhodné proxy',
  'admin.mtlsActive': 'Důvěryhodná reverse-proxy mTLS je pro tuto relaci aktivní.',
  'admin.mtlsInactive': 'Pro tuto relaci se nezobrazuje žádný stav důvěryhodné reverse-proxy mTLS.',
  'admin.noCertificateDetails': 'Frontend nečte, neukládá ani nezobrazuje detaily certifikátu.',
  'admin.logoutBoundary': 'Hranice odhlášení',
  'admin.logoutBoundaryText': 'Odhlášení vyčistí pouze stav browser relace EGOTHOR. Certifikát prezentovaný prohlížečem nebo proxy může pokračovat mimo životní cyklus backend relace.',
  'admin.limitedForSession': 'Omezeno pro tuto relaci',
  'admin.consoleNavigation': 'Navigace administrátorské konzole',
  'admin.currentSessionSummaryLabel': 'Souhrn autentizace aktuální relace',
  'admin.operationsEyebrow': 'Administrace operací',
  'admin.operationsTitle': 'Operační stav',
  'admin.operationsSummary': 'Aktivní požadavky, serverová diagnostika a souhrny připravenosti se načítají z potvrzených backend rout. Backend autorizace zůstává autoritativní.',
  'admin.operationsRefreshing': 'Obnovuje se',
  'admin.operationsRefresh': 'Obnovit',
  'admin.operationsReadyTitle': 'Operační stav je připraven k obnovení.',
  'admin.operationsReadyText': 'Pomocí Obnovit načtěte aktuální omezený operační snapshot.',
  'admin.operationsLoadingTitle': 'Načítá se operační stav',
  'admin.operationsLoadingText': 'Operační souhrny se obnovují.',
  'admin.operationsUnavailableTitle': 'Administrace operací není dostupná.',
  'admin.operationsUnavailableFrontendInstance': 'Administrace operací není v této frontendové instanci dostupná.',
  'admin.operationsSummariesLabel': 'Operační souhrny',
  'admin.operationsLiveness': 'Liveness',
  'admin.operationsStatus': 'Stav',
  'admin.operationsReadiness': 'Připravenost',
  'admin.operationsLivenessSummary': 'Souhrn liveness je dostupný.',
  'admin.operationsReadinessSummary': 'Souhrn připravenosti je dostupný.',
  'admin.operationsServerDiagnostics': 'Serverová diagnostika',
  'admin.operationsDiagnosticsSummary': 'Souhrn serverové diagnostiky je dostupný.',
  'admin.operationsDiagnosticsComponentsLabel': 'Diagnostické komponenty',
  'admin.operationsDiagnosticsComponentsTitle': 'Diagnostické komponenty',
  'admin.operationsDiagnosticsEmpty': 'Backendový souhrn nevrátil žádné diagnostické komponenty.',
  'admin.operationsDiagnosticWarnings': 'diagnostické varování/varování bylo vráceno.',
  'admin.operationsActiveRequestsLabel': 'Aktivní HTTP požadavky',
  'admin.operationsActiveRequestsTitle': 'Aktivní požadavky',
  'admin.operationsActiveRequestsSummary': 'Zobrazují se pouze sanitizované transportní souhrny vrácené backendem.',
  'admin.operationsNoActiveRequestsTitle': 'Žádné aktivní požadavky',
  'admin.operationsNoActiveRequestsText': 'V aktuálním operačním snapshotu nejsou viditelné žádné aktivní HTTP požadavky.',
  'admin.operationsRequest': 'Požadavek',
  'admin.operationsMethod': 'Metoda',
  'admin.operationsRoute': 'Routa',
  'admin.operationsFamily': 'Rodina',
  'admin.operationsState': 'Stav',
  'admin.operationsElapsed': 'Uplynulo',
  'admin.operationsDeadline': 'Deadline',
  'admin.operationsActions': 'Akce',
  'admin.operationsHide': 'Skrýt',
  'admin.operationsView': 'Zobrazit',
  'admin.operationsCancel': 'Zrušit',
  'admin.operationsSelectedRequestLabel': 'Detaily vybraného požadavku',
  'admin.operationsSelectedRequestTitle': 'Vybraný požadavek',
  'admin.operationsStartedAt': 'začal v',
  'admin.operationsPrincipal': 'Principal',
  'admin.operationsAuthentication': 'Autentizace',
  'admin.operationsCancellationReviewLabel': 'Kontrola zrušení aktivního požadavku',
  'admin.operationsCancellationReviewTitle': 'Zkontrolovat sondu zrušení',
  'admin.operationsCancellationTransportText': 'Aktuální transport hlásí necancellable durable handlery místo jejich přerušení nebo naznačení rollbacku.',
  'admin.operationsBack': 'Zpět',
  'admin.operationsConfirmProbe': 'Potvrdit sondu',
  'admin.accountSecurityEyebrow': 'Zabezpečení účtu',
  'admin.accountSecurityTitle': 'Životní cyklus lokálního hesla',
  'admin.accountSecuritySummary': 'Lokální browser hesla se spravují pouze přes potvrzené backendové autentizační a obnovovací routy. Frontend neukládá hesla, TOTP, obnovovací materiál, tokeny ani cookies.',
  'admin.accountSecurityLocalTitle': 'Aktuální relace',
  'admin.accountSecurityLocalText': 'Pokud je tato relace založená na lokálním hesle, odhlaste se a použijte obnovovací tok, když administrátor vydal obnovovací materiál. Běžná změna aktuálního hesla není v potvrzeném HTTP kontraktu vystavena.',
  'admin.accountSecurityRecoveryTitle': 'Reset přes obnovu',
  'admin.accountSecurityRecoveryText': 'Pro dokončení resetu hesla použijte obnovu účtu s vydaným obnovovacím materiálem. Obnovovací hodnoty zůstávají pouze v paměti komponenty a tento frontend je neukládá.',
  'admin.accountSecurityOpenRecovery': 'Otevřít přihlášení a obnovu',
  'admin.accountSecurityUnavailableTitle': 'Změna hesla není dostupná',
  'admin.accountSecurityUnavailableText': 'Tato relace nevystavuje samoobslužnou routu změny hesla. Pokud je nutný reset lokálního hesla, požádejte administrátora o obnovovací materiál.',
  'admin.group.overview': 'Přehled',
  'admin.group.operations': 'Operace',
  'admin.group.index': 'Správa indexů',
  'admin.group.security': 'Administrace zabezpečení',
  'admin.group.identity': 'Identita a přihlašovací údaje',
  'admin.group.access': 'Zabezpečení a přístup',
  'admin.group.pipelines': 'Pipeline a indexy',
  'admin.group.audit': 'Audit',
  'admin.nav.authenticationStatus': 'Stav autentizace',
  'admin.nav.operationsOverview': 'Přehled operací',
  'admin.nav.healthReadiness': 'Zdraví a připravenost',
  'admin.nav.activeRequests': 'Aktivní požadavky',
  'admin.nav.diagnosticsFsck': 'Diagnostika serveru',
  'admin.nav.operations': 'Přehled operací',
  'admin.nav.indexes': 'Indexy',
  'admin.nav.metaindexes': 'Metaindexy',
  'admin.nav.createIndex': 'Vytvořit index',
  'admin.nav.autoStart': 'Auto-start',
  'admin.nav.indexLifecycle': 'Životní cyklus indexu',
  'admin.nav.subjects': 'Subjekty',
  'admin.nav.groups': 'Skupiny',
  'admin.nav.rolesPermissions': 'Role a oprávnění',
  'admin.nav.sessionAssurance': 'Assurance relace',
  'admin.nav.sessions': 'Browser relace',
  'admin.nav.recovery': 'Administrace obnovy',
  'admin.nav.indexSecurity': 'Zabezpečení indexu',
  'admin.nav.indexAcls': 'ACL indexů',
  'admin.nav.labelsIntegrity': 'Politika labelů a integrity',
  'admin.nav.conflictPolicy': 'Politika střetu zájmů',
  'admin.nav.documentServerPermissionPolicy': 'Politika oprávnění document-serveru',
  'admin.nav.apiKeys': 'API klíče',
  'admin.nav.accountSecurity': 'Zabezpečení účtu',
  'admin.nav.externalBindings': 'Vazby externí identity',
  'admin.nav.externalIdentity': 'Registrace a zřizování',
  'admin.index.state': 'Stav',
  'admin.index.search': 'Hledání',
  'admin.index.details': 'Detail',
  'admin.index.view': 'Zobrazit',
  'admin.index.hide': 'Skrýt',
  'admin.index.available': 'Dostupné',
  'admin.index.unavailable': 'Nedostupné',
  'admin.index.selected': 'Index',
  'admin.index.confirmSelected': 'Potvrdit vybraný index',
  'admin.nav.pipelineTemplates': 'Šablony pipeline',
  'admin.nav.indexTemplateBindings': 'Vazby šablon indexů',
  'admin.nav.pipelines': 'Pipeline',
  'admin.nav.keys': 'Klíče a poskytovatelé',
  'admin.nav.evidenceDiagnostics': 'Diagnostika evidence',
  'admin.nav.audit': 'Souhrn auditu',
  'admin.nav.placeholder': 'Rezervovaná oblast',
  'admin.summary.authenticationStatus': 'Zobrazit bezpečný stav autentizace aktuální relace.',
  'admin.summary.operationsOverview': 'Zkontrolovat připravenost, diagnostiku, aktivní požadavky a stav relace.',
  'admin.summary.healthReadiness': 'Načíst omezené souhrny liveness a připravenosti z potvrzených rout.',
  'admin.summary.activeRequests': 'Zkontrolovat sanitizované aktivní požadavky a sondy zrušení.',
  'admin.summary.diagnosticsFsck': 'Zkontrolovat souhrn diagnostiky serveru.',
  'admin.summary.operations': 'Zkontrolovat připravenost, diagnostiku, aktivní požadavky a stav relace.',
  'admin.summary.indexes': 'Vypsat viditelné indexy a podporované lifecycle akce.',
  'admin.summary.metaindexes': 'Spravovat vyhledávací skupiny a viditelná členství fyzických indexů.',
  'admin.meta.title': 'Metaindexy',
  'admin.meta.summary': 'Správa vyhledávacích skupin. Fyzické indexy zůstávají samostatné.',
  'admin.meta.reload': 'Načíst znovu',
  'admin.meta.success': 'Uloženo.',
  'admin.meta.stale': 'Definice se změnila. Před úpravou ji znovu načtěte.',
  'admin.meta.invalid': 'Zkontrolujte zadané hodnoty.',
  'admin.meta.unavailable': 'Operace není dostupná.',
  'admin.meta.groups': 'Vyhledávací skupiny',
  'admin.meta.empty': 'Žádné viditelné skupiny.',
  'admin.meta.create': 'Vytvořit metaindex',
  'admin.meta.id': 'Identifikátor',
  'admin.meta.name': 'Název',
  'admin.meta.description': 'Popis',
  'admin.meta.prefetch': 'Přednačtené stránky (1–10)',
  'admin.meta.save': 'Uložit údaje',
  'admin.meta.members': 'Fyzické členy',
  'admin.meta.noMembers': 'Žádní viditelní členové.',
  'admin.meta.weight': 'Váha',
  'admin.meta.saveWeight': 'Uložit váhu',
  'admin.meta.removeMember': 'Odebrat člena',
  'admin.meta.addMember': 'Přidat člena',
  'admin.meta.selectCandidate': 'Vyberte index',
  'admin.meta.deleteWarning': 'Smazání definice nesmaže její fyzické indexy.',
  'admin.meta.confirmDelete': 'Smazat pouze tuto definici',
  'admin.meta.delete': 'Smazat definici',
  'admin.summary.createIndex': 'Vytvořit podporovaný standardní plain-text index.',
  'admin.summary.autoStart': 'Nakonfigurovat durable index-local auto-start.',
  'admin.summary.indexLifecycle': 'Vytvářet, otevírat, zavírat, diagnostikovat a mazat viditelné indexy.',
  'admin.summary.subjects': 'Spravovat route-backed záznamy subjektů.',
  'admin.summary.groups': 'Spravovat route-backed členství ve skupinách.',
  'admin.summary.rolesPermissions': 'Spravovat role, přiřazení a katalog oprávnění.',
  'admin.summary.sessionAssurance': 'Zkontrolovat a aktualizovat politiku assurance relace.',
  'admin.summary.sessions': 'Inventarizovat a invalidovat browser relace.',
  'admin.summary.recovery': 'Spravovat stav obnovovacích kontaktů a vydávání jednorázových resetů.',
  'admin.summary.indexSecurity': 'Spravovat index ACL a klasifikační routy politik.',
  'admin.summary.indexAcls': 'Spravovat vlastníky indexů a ACL principaly.',
  'admin.summary.labelsIntegrity': 'Zkontrolovat a aktualizovat důvěrnost, integritu a metadata labelů.',
  'admin.summary.conflictPolicy': 'Zkontrolovat accepted-authentication a politiku střetu zájmů.',
  'admin.summary.documentServerPermissionPolicy': 'Zobrazit a nahradit domain-scoped politiku oprávnění document-serveru přes potvrzené routy.',
  'admin.summary.apiKeys': 'Inventarizovat, vydávat a deaktivovat API klíče.',
  'admin.summary.accountSecurity': 'Najít podporovaný lokální password recovery a reset lifecycle.',
  'admin.summary.externalBindings': 'Spravovat normalizované vazby externí identity.',
  'admin.summary.externalIdentity': 'Zkontrolovat registrační politiky, čekající rozhodnutí a simulaci.',
  'admin.summary.pipelineTemplates': 'Objevovat, kontrolovat, aktivovat, deprekovat, vypínat a simulovat šablony.',
  'admin.summary.indexTemplateBindings': 'Připojit bezpečný snapshot šablony k indexu.',
  'admin.summary.pipelines': 'Administrovat pipeline komponenty, šablony, binding a simulaci.',
  'admin.summary.keys': 'Administrovat key providery, inventář, přiřazení, import, generování a vyřazení.',
  'admin.summary.audit': 'Procházet omezené souhrny auditu.',
  'admin.summary.evidenceDiagnostics': 'Zkontrolovat operační a auditní diagnostiku bez zobrazení raw evidence.',
  'admin.summary.placeholder': 'Rezervováno pro budoucí route-backed oblast.',
  'privacy.noticeTitle': 'Soukromí a úložiště',
  'deployment.current': 'Nasazení:',
  'privacy.noticeText': 'Toto browser UI používá pouze nezbytnou session cookie vlastněnou backendem a volitelnou netajnou jazykovou preferenci.',
  'privacy.noticeStorage': 'Přihlašovací materiál, API klíče, obnovovací tajemství, TOTP materiál, evidence poskytovatelů a tokeny se neukládají do browser storage.'
};

/**
 * Resolves a UI message in the requested language with an English fallback.
 *
 * @param key The requested message identifier.
 * @param language The selected UI language, defaulting to the initial language.
 * @returns The translated message or the unknown key itself when no entry exists.
 */
export function translate(key: TranslationKey, language: UiLanguage = initialLanguage): string {
  const selected = language === 'cs' ? czech : english;
  return selected[key] ?? english[key] ?? key;
}

/**
 * Substitutes named placeholders in a translated UI message.
 *
 * @param key The requested message identifier.
 * @param params Literal placeholder names and replacement text; absent names remain unchanged.
 * @param language The selected UI language, defaulting to the initial language.
 * @returns The translated message with matching placeholders replaced.
 */
export function translateWithParams(
  key: TranslationKey,
  params: Readonly<Record<string, string>>,
  language: UiLanguage = initialLanguage
): string {
  let value = translate(key, language);
  for (const [name, replacement] of Object.entries(params)) {
    value = value.replaceAll(`{${name}}`, replacement);
  }
  return value;
}

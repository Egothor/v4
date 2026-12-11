# EGOTHOR Frontend

`egothor-frontend` is the Iota web frontend workspace. It is a Gradle-orchestrated Angular
application that builds static assets for deployment behind a trusted reverse proxy.

For local sign-in and browser sessions, see the [authentication guide](../docs/search-server/authentication-http-api.md).
For trusted proxies and provider-backed sign-in, see [external identity integration](../docs/integrations/identity-boundaries.md).

## Scope

This foundation provides the frontend shell, shared structure, theme baseline, English/Czech
runtime i18n,
redacted-error handling, safe session/status display, visible index selection, and real bounded
search execution through the typed backend search contract. It also provides a narrow local
username/password/TOTP sign-in and sign-out UI that relies on backend-owned browser sessions and is
gated by backend authentication capability discovery. It also provides a capability-gated
pre-login account recovery request UI for deployments where the backend reports ordinary
self-service recovery as enabled. The administrator console provides authenticated
capability-gated navigation hints, task-specific sections, a return-to-search path, and an index lifecycle
administration panel for supported backend index routes. It also provides security administration,
access-policy, operations, pipeline, bounded audit summary, key provider/key inventory, and API-key
lifecycle panels for committed or minimally extended safe backend routes. The frontend now has a
checked-in generated OpenAPI type layer for progressive DTO migration while preserving the
hand-authored same-origin request and redaction adapters.

It does not implement backend-owned external SSO/OIDC/SAML protocol flows, frontend mTLS certificate inspection
or direct TLS termination, API-key browser login, document ingest UI, operator indexing, generated
request execution, or unrelated backend routes.

## Route Loading

The public search, login, recovery, OIDC and SAML provider-button, current-session, and
capability-discovery shell stays in the initial Angular route tree. Public first-paint controls use
native HTML and local CSS rather than Angular Material form, button, card, chip, or select
components. Angular Material and Angular Forms remain available to the lazy administrator console
bundle. The `/console` administrator application is loaded as one coarse lazy route bundle only
when the browser navigates to `/console`; individual administrator panels are intentionally not
split into separate chunks in this slice.

The frontend API substrate is also split by delivery boundary. Public search/login/session code uses
the public-only backend API service, while administrator HTTP methods, administrator route literals,
administrator DTO aliases, and administrator response parsers live in the lazy administrator feature
bundle. Generated OpenAPI types are imported as type-only contracts and do not execute requests,
configure credentials, or replace the hand-authored redaction/display adapters. This split is a
delivery optimization only and does not change backend authorization or session semantics.

The October 2026 production build measured a 468.69 kB initial bundle against the 700.00 kB
budget, with a 619.22 kB lazy `admin-routes` chunk. Lazy loading and
the public-shell Material/Form diet are performance and delivery optimizations only; they are not
authorization controls.

## Administrator Navigation

`/console?section=<id>` identifies the selected administrator task. Navigation links update browser
history; direct links, reloads, and Back/Forward restore the selected task. Unknown or unavailable
sections resolve to the first section offered by the current session capability hints. The backend
still authorizes every privileged request. Section IDs never contain form data or one-time secrets.

The console separates index listing, creation, and auto-start; operational overview, health,
active requests, and server diagnostics; index ACLs, labels/integrity, and conflict policy;
external bindings and enrollment; and pipeline templates and index bindings. Index fsck remains in
the selected index detail. The mobile section switcher collapses the navigation and returns focus
to its toggle when closed. Index inventory actions remain visible on narrow screens, while wider
technical tables scroll inside their own container.

## Localization

The frontend includes a dependency-free runtime localization layer under `src/app/core/i18n`.
English (`en`) and Czech (`cs`) are supported. The default language follows the browser preference
when it is one of the supported languages and otherwise falls back to English. Users can choose a
language from the shell selector; the selector stores only the non-secret value
`egothor.ui.language` in `localStorage`.

Generated OpenAPI types and backend closed codes are not localized directly. Display mapping stays
in the frontend UI layer so backend authorization, redaction, and audit semantics remain unchanged.
New user-visible frontend strings should be added to the translation dictionary instead of being
introduced as ad hoc literals.

Lazy loading is a delivery optimization only. Direct `/console` navigation remains safe because the
administrator console continues to rely on current-session capability hints only for UX state and on
backend authorization for every privileged route. While the administrator chunk is loading, the app
shell shows an indeterminate "Loading administrator console..." status. If the chunk cannot be
loaded, the shell shows a bounded generic failure message with a reload action and does not expose
stack traces, chunk internals, backend details, credentials, tokens, claims, or evidence.

## Backend Endpoint Usage

The hand-authored frontend request adapters remain intentionally narrow. They use same-origin
relative URLs for these existing safe backend endpoints only:

- `GET /v1/health/live`
- `GET /v1/health/ready`
- `GET /v1/auth/capabilities`
- `POST /v1/auth/recovery:request`
- `POST /v1/auth/recovery:confirm`
- `POST /v1/auth/recovery:complete-password`
- `POST /v1/auth/recovery:complete-totp`
- `GET /v1/session/current`
- `POST /v1/auth/local:login`
- `POST /v1/auth/session`
- `POST /v1/auth/session:logout`
- `GET /v1/indexes`
- `POST /v1/indexes`
- `POST /v1/indexes/{indexId}:open`
- `POST /v1/indexes/{indexId}:close`
- `POST /v1/indexes/{indexId}/auto-start`
- `GET /v1/indexes/{indexId}/diagnostics`
- `POST /v1/indexes/{indexId}/fsck`
- `DELETE /v1/indexes/{indexId}`
- `POST /v1/indexes/{indexId}/search`
- `GET /v1/security/subjects`
- `POST /v1/security/subjects`
- `POST /v1/security/subjects:disable`
- `POST /v1/security/subjects:update-security`
- `GET /v1/security/groups`
- `POST /v1/security/groups`
- `POST /v1/security/groups:disable`
- `POST /v1/security/groups:add-subject`
- `POST /v1/security/groups:remove-subject`
- `GET /v1/security/roles`
- `POST /v1/security/roles`
- `POST /v1/security/roles:disable`
- `POST /v1/security/roles:update-permissions`
- `POST /v1/security/roles:assign`
- `POST /v1/security/roles:revoke`
- `GET /v1/security/permissions`
- `POST /v1/security/session-assurance-policies`
- `GET /v1/security/indexes`
- `POST /v1/security/indexes:transfer-owner`
- `POST /v1/security/indexes:grant-acl`
- `POST /v1/security/indexes:revoke-acl`
- `POST /v1/security/indexes:update-confidentiality`
- `POST /v1/security/indexes:update-integrity`
- `POST /v1/security/indexes:update-level-registries`
- `POST /v1/security/indexes:update-conflict`
- `POST /v1/security/indexes:update-accepted-authentication`
- `GET /v1/operations/requests/active`
- `GET /v1/operations/diagnostics/server`
- `GET /v1/health/ready?details=true`
- `GET /v1/health/live`
- `GET /v1/pipelines/components`
- `POST /v1/pipelines/components:update-simulation-policy`
- `GET /v1/pipelines/templates`
- `GET /v1/pipelines/templates/{templateId}`
- `POST /v1/pipelines/templates:activate`
- `POST /v1/pipelines/templates:deprecate`
- `POST /v1/pipelines/templates:disable`
- `POST /v1/indexes/{indexId}/pipeline:bind-template`
- `POST /v1/pipelines/templates/{templateId}:simulate`
- `GET /v1/security/audit-events?limit={1..100}`
- `GET /v1/security/key-providers`
- `GET /v1/security/keys`
- `GET /v1/security/keys/own`
- `POST /v1/security/keys:generate`
- `POST /v1/security/keys:import`
- `POST /v1/security/keys:assign`
- `POST /v1/security/keys:disable-own`
- `POST /v1/security/keys:delete-own`
- `GET /v1/security/api-keys`
- `POST /v1/security/api-keys:issue`
- `POST /v1/security/api-keys:disable`

`GET /v1/session/current` is the frontend session/status endpoint. The legacy authentication-gated
`GET /v1/auth/session` route is not used for current browser status display. `401` from
`GET /v1/session/current` is still treated defensively as an anonymous browser state rather than a
fatal frontend error. Authenticated `SessionStatusResponse` bodies may include optional
`adminCapabilities` booleans for current-session route-family UX hints. The frontend allow-lists
those booleans, treats absent or malformed hints as a conservative no-admin UI state, and never
uses them as authorization. The hints do not expose raw roles, groups, permissions, claims,
certificate evidence, provider details, tokens, secrets, target identifiers, policy internals,
audit internals, or reasons why a capability is absent. The same response exposes only a closed
safe `authenticationMethodFamily` value for session status display; trusted reverse-proxy mTLS is
shown only as safe current-session status, and unknown or malformed values collapse to a generic
authenticated transport state.

`GET /v1/auth/capabilities` is loaded with a same-origin relative URL before showing sign-in
controls. It tells the frontend which authentication affordances may be rendered without exposing
accounts, provider secrets, provider endpoints, trusted proxy headers, cookies, API keys, tokens, or
backend internals. If capability loading fails or returns a malformed body, the frontend uses a
conservative state: local sign-in is unavailable, recovery/reset actions are not shown as active,
and external SSO/provider buttons are not shown.

`POST /v1/auth/recovery:request` is used only when `GET /v1/auth/capabilities` reports
`recovery.selfServiceRequest=true` and `recovery.selfServiceRequestState=ENABLED`. The UI asks for a
bounded username and always renders generic non-enumerating messages such as "If recovery is
available for this account, instructions will be sent through the configured recovery channel." It
does not display account existence, contact addresses, SMTP/provider details, role/elevation state,
or backend policy reasons. The frontend does not send recovery mail and does not perform browser
delivery.

`GET /v1/indexes` supplies the visible/searchable index selector. The frontend displays only backend
returned indexes, respects `maySearch`, and does not infer hidden indexes. The frontend does not
provide bearer-token entry, token storage, SSO, frontend certificate inspection, direct TLS/mTLS
termination, or browser API-key login.

`POST /v1/auth/local:login` submits username, password, and TOTP code to the backend local-login
contract only when `GET /v1/auth/capabilities` reports local login as enabled. The backend owns the
opaque `HttpOnly` browser-session cookie; the frontend never reads the cookie value and stores no
session token, password, TOTP code, API key, or credential material in `localStorage` or
`sessionStorage`. After successful login or logout, the frontend refreshes
`GET /v1/session/current` and `GET /v1/indexes` and clears stale search state.

`POST /v1/auth/session:logout` is used only for the backend browser-session logout route. The
frontend does not display whether a live server-side session was revoked. The browser provides
same-origin cookies and same-origin request evidence according to normal browser behavior; frontend
code does not attempt to set forbidden `Origin` or `Sec-Fetch-*` headers manually.

`POST /v1/indexes/{indexId}/search` executes real search for the selected backend-visible index.
The frontend sends canonical `offset` and `limit` fields and does not send the legacy `maxHits`
alias during normal search. Search metadata is server-projected as `egothor.search-result.v1` and is
rendered as safe text. The browser still revalidates result URLs before making them clickable.
Metadata states such as `NOT_RETURNED` are shown as generic safe display limitations.

The administrator console route uses safe current-session `adminCapabilities` only as UX hints for
the root/search console entry and route-family navigation. Backend route authorization remains
authoritative for every panel request. The console shows generic access-state messages for
anonymous, unavailable, or no-admin-hint sessions. The shell groups pages for overview and operations, index management,
security administration, access policy, identity and credentials, pipelines and keys, and audit and
evidence. Index management now contains a route-local lifecycle panel over the committed index
routes. It can refresh the visible index list, create the supported `STANDARD_PLAIN_TEXT_V1` index
shape with administrator-supplied owner subject id, open and close indexes, configure durable
auto-start, request bounded diagnostics, run bounded fsck, and delete an index only after exact
index-id confirmation. Operations administration now contains a route-backed panel for sanitized
active HTTP request summaries, server diagnostics, detailed readiness, and liveness. The operations
panel is gated by `adminCapabilities.operationsAdministration` as a navigation hint only; actual
data loading still depends on backend route authorization and redacted backend errors. The active
request panel can submit the audited super-admin cancellation probe; the current backend reports
missing/already-completed or non-cancellable state and does not interrupt durable handlers or imply
rollback. The console also includes route-backed browser-session administration for super-admin
inventory and session/subject invalidation, governed recovery administration for contact/state,
one-time secret issuance and invalidation, bounded audit summaries, API-key lifecycle, key/provider
administration, external identity administration, and pipeline administration. It does not implement
repair/archive/restore, fsck repair, raw audit access, SIEM export, WORM/external attestation,
support bundles, generated request execution, browser local-directory indexing, backend-owned
OIDC/SAML protocol handling, or production/compliance/release evidence claims.

The identity and credentials group includes a display-only mTLS/trusted-proxy status panel. It uses
the current safe session summary only, states that backend authentication and trusted reverse-proxy
validation remain authoritative, and documents that sign-out clears EGOTHOR browser-session state
only; browser or proxy certificate presentation can continue outside that lifecycle. The panel does
not inspect, store, or display certificate material, proxy headers, external evidence, claims,
fingerprints, trust-store paths, provider secrets, or backend internals.

Pipeline administration now contains a route-backed panel for safe component discovery, template
inventory and detail, confirmed template activate/deprecate/disable transitions, index-local
template snapshot binding, bounded stored-template simulation, and component simulation-policy
updates. It uses `GET /v1/pipelines/components`,
`POST /v1/pipelines/components:update-simulation-policy`, `GET /v1/pipelines/templates`,
`GET /v1/pipelines/templates/{templateId}`, `POST /v1/pipelines/templates:activate`,
`POST /v1/pipelines/templates:deprecate`, `POST /v1/pipelines/templates:disable`,
`POST /v1/indexes/{indexId}/pipeline:bind-template`, and
`POST /v1/pipelines/templates/{templateId}:simulate`. It uses
`adminCapabilities.pipelineAdministration` as a navigation hint only; backend authorization remains
authoritative for every route. The panel uses structured forms and typed response parsing rather
than raw descriptor editing or raw JSON display. It does not implement template create/update
descriptor editing, draft descriptor simulation, parser or extraction code, foreign-code loading,
scripts, JAR/plugin URL loading, ServiceLoader runtime discovery, network fetches, private file
path ingestion, production evidence, benchmark claims, or compliance claims. Simulation input and
output stay in component memory only; the UI does not persist pipeline data or render token text,
raw diagnostics, class names, scripts, plugin URLs, private paths, secrets, certificate material,
stack traces, raw claims, or backend internals.

Audit administration now contains a route-backed summary panel for `GET
/v1/security/audit-events?limit={1..100}`. It uses `adminCapabilities.auditRead` as a navigation
hint only; backend authorization remains authoritative for the audit-read route. The panel supports
manual refresh, the committed bounded `limit` window, a dense redacted summary table, and a selected
summary detail view using only already-returned fields: event time, event type, request id,
correlation id, actor summary, outcome, reason code, redaction profile, event count, chain-valid
state, and chain diagnostic. It does not implement event export, raw audit JSONL access, filesystem
access, SIEM export, WORM storage, external signing or attestation, support bundles, or chain-state
inspection beyond safe route fields. It does not render raw audit payloads, raw query text, raw
document keys or text, raw metadata, raw external evidence, certificate material, credentials,
tokens, TOTP or recovery secrets, provider secrets, stack traces, filesystem paths, raw
roles/groups/permissions, policy internals, hidden-resource details, or audit hash-chain internals.
Audit responses stay in component memory only.

Key administration now contains a route-backed panel for provider capability inventory, admin-safe
key inventory, caller-owned key inventory, reviewed provider-backed key generation, monitored
filename import, key assignment, and caller-owned key disable/delete. It uses `GET
/v1/security/key-providers`, `GET /v1/security/keys`, `GET /v1/security/keys/own`, `POST
/v1/security/keys:generate`, `POST /v1/security/keys:import`, `POST /v1/security/keys:assign`,
`POST /v1/security/keys:disable-own`, and `POST /v1/security/keys:delete-own`. It uses
`adminCapabilities.keyProviderAdministration` as a navigation hint only; backend authorization
remains authoritative for every route. All state-changing actions require a bounded review step and
confirmation before mutation. Monitored import accepts only a filename for a backend-monitored
source and does not implement browser file upload or arbitrary server path entry. The panel does
not implement API-key browser login, provider metadata update, KMS/HSM integration beyond
committed safe route fields, raw key material display, raw key fingerprints, provider custody
paths, provider confidential material, bearer tokens, API keys, certificate
material, filesystem paths, KMS/HSM internals, hidden-resource details, or backend internals. Key
and provider responses stay in component memory only.

API-key lifecycle administration now contains a route-backed panel for redacted credential
inventory, reviewed API-key issuance, display-once custody of the one-time returned secret, and
reviewed credential disable. It uses `GET /v1/security/api-keys`, `POST
/v1/security/api-keys:issue`, and `POST /v1/security/api-keys:disable`. The panel is distinct from
key-provider/key-reference administration and from browser login. It does not automatically use
issued API keys, does not implement API-key browser login, and never stores issued secrets in
`localStorage`, `sessionStorage`, cookies, URLs, or other browser persistence. The one-time secret
is displayed only after a successful issue operation, kept in component memory only, and cleared on
refresh, navigation away, or another operation. Inventory and detail views never show bearer
secrets, verifier internals, hashes, salts, provider custody paths, certificate material, external
evidence, filesystem paths, hidden-resource details, or backend internals. Rotation/replacement and
richer lifecycle metadata remain future route-design work.

External Identity Administration now contains a route-backed panel for normalized external identity
bindings, enrollment/provisioning policies, pending enrollment decisions, and bounded simulation. It
uses `GET /v1/security/external-bindings`, `POST /v1/security/external-bindings`, `POST
/v1/security/external-bindings:update`, `POST /v1/security/external-bindings:disable`, `GET
/v1/security/external-enrollment-policies?limit={1..100}`, `POST
/v1/security/external-enrollment-policies`, `POST
/v1/security/external-enrollment-policies:update`, `POST
/v1/security/external-enrollment-policies:disable`, `GET
/v1/security/external-enrollments?limit={1..100}`, `POST
/v1/security/external-enrollments:approve`, `POST
/v1/security/external-enrollments:reject`, `POST
/v1/security/external-enrollments:expire`, and `POST
/v1/security/external-enrollments:simulate`. The panel administers normalized evidence only; it does
not implement OIDC/SAML protocol flows, provider registration secrets, API-key browser login, raw
external evidence or claims display, certificate upload or inspection, or provider-token handling.
I15 adds separate login-page buttons for Microsoft Entra ID, Google, and generic OIDC; those buttons
are enabled only from safe backend provider discovery for the NGINX OSS plus oauth2-proxy deployment
model. I16 adds the SAML 2.0 browser sign-in affordance for the NGINX OSS plus isolated
`egothor-saml-sidecar` deployment model. The SAML button remains visible and is enabled only from
safe backend provider discovery for a compatible SAML provider descriptor and same-origin sidecar
login path. Enabled OIDC and SAML buttons navigate only to backend-discovered same-origin login
paths that return to EGOTHOR session-establishment locations; the frontend never handles provider
tokens, SAML assertions, RelayState, claims, evidence, or secrets. Backend route authorization remains authoritative, navigation hints are UX only, all
mutations require review/confirmation, and returned state remains in component memory.

Security administration now contains route-local panels for subjects, groups, roles and
permissions, and session assurance. The panels render only safe identifiers and metadata returned
by committed routes, use bounded forms for creation and assignment, require exact-id confirmation
for disable operations, and show review summaries before policy-sensitive metadata updates. The
permission catalog is read-only. The session assurance panel can store reviewed policy updates
through the committed update route; the backend does not expose a current-policy read route for
this UI slice.

Access policy now contains an index security and policy panel. It refreshes safe index ownership,
ACL, confidentiality, integrity, conflict-of-interest, accepted-authentication, and level-registry
metadata from `GET /v1/security/indexes`. Supported mutations include reviewed owner transfer, ACL
grant/revoke, confidentiality policy update, integrity policy update, level-registry replacement,
conflict policy update, and accepted-authentication policy update. Long subject, group, role,
principal, index, level, and policy identifiers are displayed with bounded monospace chips and full
values available in element titles.

Recovery contact administration, administrator recovery-secret issuance, API-key rotation/replacement,
pipeline create/update descriptor editing, draft descriptor simulation, evidence-oriented pages,
richer external provider discovery/status refinements, audit export/detail refinements, and request
cancellation remain outside this UI slice. The console does not call unsupported
administrative routes, does not display fake
inventories or hidden resources, and does not display raw claims, certificate material, external
evidence, filesystem paths, stack traces, provider secrets, token material, or backend internals.
Frontend visibility is a user-interface affordance only; backend authorization remains
authoritative.

The I9 authentication architecture checkpoint records the current frontend authentication posture:
local username/password/TOTP login, backend-owned browser sessions, logout, capability-gated
recovery request/completion UI, safe authentication capability discovery, and current-session/admin
capability hints are implemented. API keys remain operator/CLI/bootstrap/advanced administration
credentials rather than the primary browser login UX; the I13 lifecycle UI implements only
inventory, issue with display-once custody, and disable, while API-key browser login and
rotation/replacement remain deferred. Trusted reverse-proxy mTLS remains first-class, but browser/proxy certificate
selection and validation stay outside the frontend, and the frontend displays only safe
backend-returned session/status fields. I14 finalizes the preferred first external SSO direction as
reverse-proxy/BFF-terminated OIDC/SAML with normalized evidence into EGOTHOR and implements
route-backed normalized external identity administration. I15 implements the OIDC branch with
NGINX OSS plus oauth2-proxy, safe provider-button discovery, and Microsoft Entra ID, Google, and
generic OIDC login buttons. I16 implements the SAML branch with NGINX OSS plus the isolated
`egothor-saml-sidecar` TypeScript service, safe provider-button discovery, and normalized trusted
SAML evidence handoff. EGOTHOR application sessions created from normalized OIDC or SAML evidence
revalidate the original external binding on restore. Backend-owned OIDC/SAML protocol flows, SAML
Single Logout, provider secrets in frontend assets, and API-key browser login remain deferred.

The backend recovery completion contract is user-facing at the HTTP/OpenAPI level: confirmation
uses the local username plus recovery secret, and password/TOTP completion uses short-lived recovery
transaction tokens with bounded backend lookup rather than public `subjectId` input. The frontend
supports this completion flow when `GET /v1/auth/capabilities` reports
`recovery.adminIssuedCompletion=true` and `recovery.passwordCompletion=true`. TOTP-only capability
does not enable the password-first completion UI. The frontend confirms recovery with `username`
plus `recoverySecret`, stores returned recovery transaction tokens only in the in-memory
`AccountRecoveryService`, completes password recovery with `passwordRecoveryToken` plus
`newPassword`, and completes TOTP recovery with `totpRecoveryToken` only when the backend flow
requires TOTP continuation and `recovery.totpCompletion=true`. Password-only completion remains
valid when `recovery.passwordCompletion=true` and `recovery.totpCompletion=false`, provided the
backend flow does not require TOTP continuation. If the committed backend response returns one-time
TOTP provisioning material, the UI displays only that enrollment material and clears it when the
user continues or cancels.
Recovery completion does not create a browser session, does not auto-login, does not set or inspect
cookies, and returns the user to local sign-in with the safe message "Account recovery is complete.
Sign in with your updated credentials."

## Build Through Gradle

From the repository root:

```bash
./gradlew :egothor-frontend:frontendInstall
./gradlew :egothor-frontend:frontendBuild
./gradlew :egothor-frontend:frontendTest
./gradlew :egothor-frontend:frontendCheck
```

The Gradle convention pins Node and the local Gradle-managed npm version and uses `npm ci` for
reproducible dependency installation. The frontend package engine accepts compatible npm 11.x
versions so container base images can use their bundled npm without a self-update step.

## Direct Frontend Tasks

Frontend developers may run npm tasks directly after dependencies are installed:

```bash
npm run build
npm run test
npm run check
```

Run these commands from `egothor-frontend/`.

## Deployment Model

The build output under `dist/` is intended to be served as static assets by a trusted reverse proxy.
The backend does not serve frontend assets in this slice. The reverse proxy remains responsible for
TLS/mTLS termination, security headers, static-asset caching policy, and routing `/v1/...` API
traffic to `egothor-server`.

I24 adds checked-in deployment packaging for this model:

- `packaging/frontend/Containerfile` builds `egothor-v4-frontend`, a static-only NGINX OSS image.
- `packaging/proxy/Containerfile` builds `egothor-v4`, a consolidated NGINX OSS gateway image that
  serves static assets and routes backend/OIDC/SAML paths.
- `packaging/deployments/egothor-v4.compose.yaml` provides Podman Compose / Docker Compose
  profiles for consolidated, split, OIDC, SAML, OIDC+SAML, and Nginx Proxy Manager experimental
  scenarios.
- `packaging/deployments/create-local-admin.sh` provisions a local password/TOTP browser
  administrator inside the running backend container for local smoke-runs.
- `packaging/deployments/demo-docs-index.mjs` creates and ingests the authenticated `idx-docs-demo`
  documentation index through supported HTTP routes.
- [Deployment architecture](../docs/search-server/deployment-architecture.md) describes the
  supported topologies and their boundaries.

The NGINX reference configurations set a strict same-origin CSP for scripts and API connections,
deny object/embed and frame embedding, restrict form targets to the same origin, and enable
`require-trusted-types-for 'script'` with Angular-compatible Trusted Types policy names. Component
styles require the current limited `style-src 'unsafe-inline'` exception for Angular style
injection; script inline and eval exceptions are not allowed.

Runtime deployment metadata may be supplied at
`/assets/config/egothor-runtime-config.json`. The file is no-secret display metadata only and is
served no-store by the I24 NGINX configs. It must not contain provider secrets, client secrets,
tokens, API keys, certificates, trusted-proxy evidence, hidden-resource details, or authorization
settings.

The search home uses the real typed `/v1/indexes` response for the index selector and executes real
bounded search through `/v1/indexes/{indexId}/search`. The frontend uses offset/limit result windows
and never requests unbounded result sets. It does not display a precise total count unless the
backend explicitly discloses one. For the local compose smoke-run, follow
[the deployment runbook](../docs/search-server/deployment.md) to assemble the root API key, create the
local browser admin, run the docs demo indexer, open `http://127.0.0.1:8443/`, and sign in through
the existing search-page **Sign in** action before searching the demo index. Anonymous search is not
enabled until a future route-backed public index policy exists.

## Security Posture

- No external CDN scripts, remote fonts, trackers, analytics, advertising pixels, or telemetry
  packages are used.
- The reference reverse-proxy configurations set CSP, `X-Content-Type-Options`, `Referrer-Policy`,
  and `Permissions-Policy` headers for static frontend delivery.
- The frontend must not store bearer tokens in `localStorage`.
- The frontend must not store browser-session tokens, passwords, TOTP codes, API keys, or credential
  material in `localStorage` or `sessionStorage`.
- The frontend must not store recovery secrets, recovery transaction tokens, TOTP provisioning
  material, passwords, cookies, API keys, or bearer tokens in browser storage or URLs.
- The frontend must not attempt to read the backend `HttpOnly` browser-session cookie.
- The only frontend-owned persistent browser value in the current shell is the optional non-secret
  `egothor.ui.language` language preference.
- The frontend must not hold provider secrets and must not infer provider availability from
  hard-coded frontend configuration.
- Angular safe text rendering is the default; raw HTML rendering is not part of this slice.
- Angular Trusted Types enforcement is enabled through the reference CSP where the browser supports
  it. The frontend does not define custom bypass policies or use `bypassSecurityTrust*`,
  `document.write`, `eval`, dynamic script injection, or raw `innerHTML` sinks.
- Accessibility hardening is WCAG 2.2 AA-oriented: the shell exposes a skip link, semantic
  landmarks, visible focus styling, labeled language and session controls, localized status text,
  and reduced-motion handling. This is not a formal accessibility certification claim.
- UI hiding is only presentation behavior. Privileged actions go through committed backend
  authorization and audit routes where this frontend implements them, and future privileged
  actions must do the same.
- Backend error envelopes are reduced to safe status, code, message, request id, and correlation id
  display. Raw stack traces, headers, credential material, certificate material, filesystem paths,
  and backend internals must not be rendered.

## Generated And Local Output

Run the OpenAPI type generator after changing the backend OpenAPI contract or before frontend
validation that needs a fresh generated contract:

```bash
npm run generate:api
```

Gradle also runs this command through `frontendGenerateApi` before `frontendBuild` and
`frontendTest`. The selected output is checked in at
`src/app/generated/egothor-contract/` and is generated by `@hey-api/openapi-ts` with the
`@hey-api/typescript` plugin only. Do not hand-edit files in that directory; update
`../egothor-server/src/main/resources/openapi/egothor-t16-openapi.yaml` or the generator command
instead, then regenerate.

The generated type layer is a compile/build integration only. It is not a backend authorization
bypass, does not store credentials, does not configure bearer-token or API-key storage, and does
not weaken backend redaction. Custom binary stream routes and any route whose display policy
requires additional shaping may continue to use hand-authored adapters while consuming generated
DTO types where practical.

Do not commit:

- `node_modules/`
- `dist/`
- `.angular/cache/`
- `coverage/`

## Packaging Validation

I24 adds a deterministic static packaging check:

```bash
node packaging/validation/validate-packaging.mjs
```

Run it from the repository root after changing frontend container, gateway, compose, runtime config,
or deployment documentation files. It checks for secret-like placeholders, NGINX Plus/Apache drift,
missing CSP/Trusted Types posture, trusted evidence header stripping, backend direct exposure in
compose, invalid Temurin base image references, missing compose bind sources, missing SELinux
relabel options on repository bind mounts, baseline gateway dependencies on optional OIDC/SAML
sidecar DNS names, loopback-only backend bind configuration in compose/gateway profiles,
pre-populated backend state subdirectories in the backend image, and non-root runtime posture in the
new frontend/gateway images.
- `playwright-report/`
- `test-results/`

## Authentication Limitations

The current frontend supports only capability-gated backend local username/password/TOTP login and
backend browser-session logout, capability-gated ordinary-user recovery request initiation when the
backend reports it as enabled, capability-gated recovery completion for holders of valid
administrator-issued recovery material, OIDC login buttons backed by safe provider discovery for
the NGINX OSS plus oauth2-proxy deployment model, a SAML login affordance backed by safe provider
discovery for the NGINX OSS plus `egothor-saml-sidecar` deployment model, and the index lifecycle subset of the
administrator console plus supported I8 security administration, access-policy, operations,
pipeline, audit summary, key provider/key inventory, API-key lifecycle inventory/issue/disable, and
external identity administration panels. Backend-owned OIDC/SAML protocol flows, SAML Single Logout,
API-key browser login, generated request execution, direct TLS/mTLS
termination, frontend certificate inspection, and document ingest UI remain future slices.
Elevated or administrator recovery governance remains backend-enforced and is never inferred or
displayed by the frontend.

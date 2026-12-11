# Browser architecture and deployment boundary

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

## One browser origin, several trust decisions

The Angular application is built into static assets and served by the gateway. It calls relative `/v1` URLs on the same origin. The gateway forwards backend API requests; external OIDC/SAML flows, when configured, belong to proxy/sidecar assemblies and the backend's resulting session/identity boundary. The browser does not index local directories, store backend API keys, terminate mTLS, or make BLP/Biba decisions. Backend authorization is required for every privileged request even if a panel is visible.

```mermaid
flowchart LR
    User[Browser user] --> UI[Angular static client]
    UI -->|same-origin /v1| Proxy[Gateway]
    Proxy --> Backend[Backend policy and API]
    Backend --> Kernel[(Kernel index)]
    Backend --> DS[Document server when enabled]
    IdP[External identity provider] -.optional proxy/sidecar flow.-> Proxy
```

*Figure 1 — Browser and service boundaries.* The client owns presentation, language, form validation, and safe error text. The backend owns session validation, authorization, mutation, and search. Optional identity integrations are deployment-specific; the diagram omits TLS certificates and token custody.

## Public shell and lazy administration

The initial route includes search, current-session status, capability discovery, local login/recovery affordances when enabled, and external-provider buttons when configured. The `/console` administrator route is loaded as one lazy bundle. This reduces initial delivery size; it does not hide an administrative API or grant access. A query parameter selects a console section and survives navigation/reload, while backend capability hints decide which navigation links are useful. These hints are safe UX data, not a permission grant.

The frontend uses generated OpenAPI types as type-only contracts but keeps hand-authored request adapters and redaction/display mapping. Browser errors use bounded generic messages. Backend closed codes are mapped to localized English or Czech UI strings. The selected language preference is a non-secret local-storage value; credentials, session tokens, recovery transaction material, and source bytes must not be stored there. The opaque browser session cookie is server-managed and `HttpOnly`.

## Deploy static assets

Build the frontend with its repository toolchain and serve `dist/egothor-frontend/browser/` behind the same gateway that routes `/v1`. The compose gateway image already includes the built assets. Its runtime configuration file is mounted at `/assets/config/egothor-runtime-config.json`; the example values must be reviewed for the target origin. Preserve CSP, `nosniff`, referrer, and other security headers, and avoid caching mutable runtime configuration as an immutable versioned asset. Configure TLS/mTLS at the trusted proxy, not inside the Angular app. Validate direct reload of `/console`, search route loading, and API error handling after deployment.

The current frontend supports English and Czech runtime localization. Its UI includes index selection, bounded search, login/session status, and capability-gated administrative panels for index lifecycle, security, pipelines, keys, operations, and audit summaries. It does not expose a general document-ingest form, a local filesystem crawler, or direct API-key browser login. A backend route's presence does not imply a matching UI workflow.

**Evidence trail:** `egothor-frontend/README.md`, Angular route and API adapters, frontend tests, generated contract, gateway container and runtime config examples. The user and administrator guides use real screenshots from a named running assembly where available.

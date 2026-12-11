# Verify a browser deployment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

The frontend is a static Angular application. Its package currently specifies Node `24.15.0` and npm `>=11.8.0 <12`. A visually correct search page can still be connected to the wrong backend or expose an unsafe proxy boundary, so verify routing and session behavior together.

## Route and asset map

| Browser request | Owner | Acceptance observation |
| --- | --- | --- |
| `/` and deep link `/console` | Gateway's static asset server and SPA fallback | Direct load and reload return the intended app build; no raw source listing. |
| `/assets/config/egothor-runtime-config.json` | Deployer-supplied public, non-secret runtime config | `schema` is `egothor.runtime-config.v1`; deployment name and documentation links identify the intended site. |
| `/v1/auth/capabilities`, `/v1/session/current` | Same-origin gateway to backend | Public capability response and session state match the configured provider and user. |
| `/v1/indexes/.../search` | Backend after gateway routing | Result and denial are bounded by backend policy; UI filtering is only a usability aid. |
| `/oauth2/...` or `/saml/...` when configured | External proxy/sidecar | Redirect, callback, cookies and trusted evidence remain on the approved origin. |

The separate static frontend image does **not** proxy `/v1`, `/oauth2`, or `/saml` itself. Use the consolidated or split trusted reverse-proxy assembly. Do not mount backend API keys, IdP client secrets, private certificates, source bytes, or audit artifacts into the static image or its runtime JSON. The example runtime JSON carries only `schema`, `deploymentName`, and `documentationLinks`.

```mermaid
flowchart LR
    Browser[Browser] -->|same origin| Gateway[Trusted gateway]
    Gateway -->|static files and runtime JSON| UI[Frontend image]
    Gateway -->|/v1| API[Backend]
    Gateway -->|optional login paths| IdP[OIDC proxy / SAML sidecar]
    API --> Policy[Index authorization]
```

*Figure 1 — The route split to verify.* TLS and identity-header sanitation belong to the trusted gateway. A direct static-server request to `/v1` is not a valid backend test.

## Build and smoke procedure

From a source checkout with its locked dependencies and the specified Node/npm versions, build using `npm --prefix egothor-frontend run build`. The production output is `egothor-frontend/dist/egothor-frontend/browser/`. For a container, the repository reference build is `podman build -f packaging/frontend/Containerfile -t egothor-v4-frontend:dev .` from the repository root. These commands are **source-derived examples**; no 0.9.0 artifact build transcript is asserted here. Record their exit status and output hash when qualifying the release.

1. Compare the browser, gateway and backend artifact digests with the release inventory. Fetch the runtime JSON through the public origin and confirm its deployment name and safe documentation links; reject any secret value.
2. Load `/`, then directly reload `/console`. Confirm CSP, `nosniff`, referrer policy, session-cookie `Secure`/`HttpOnly`/`SameSite` settings, and cache policy for mutable runtime JSON in the actual proxy response. The JavaScript bundle may be immutable; runtime configuration must be refreshable after an operator change.
3. Before login, confirm the anonymous search and console states match the [real desktop examples](user-guide.md). Browser loading of an admin shell must not reveal privileged data.
4. Sign in with a disposable subject through the configured method, inspect `/v1/session/current`, run one authorized search, then try one operation that subject cannot perform. Confirm backend denial and safe UI text. If external identity is configured, exercise the actual provider callback rather than relying on a visible provider button.
5. After logout, reload `/console` and confirm no protected response remains in the browser or shared cache. On the built search page, follow the [keyboard search procedure](user-guide.md#use-the-search-form-with-a-keyboard) and [result pagination procedure](user-guide.md#move-between-result-pages). With the site's supported assistive technology, check the pending, populated and empty status messages and confirm that focus remains on the result heading during page changes. In the console, test [session review, cancellation and confirmation](browser-session-administration.md#invalidate-one-session) with disposable accounts. Also check language switching, long result titles, and denied states. Publish one landscape desktop screenshot per distinct visual workflow.

The [user guide](user-guide.md) and [administrator guide](administrator-guide.md) contain real local desktop captures that demonstrate orientation. The [executed index lifecycle walkthrough](administrator-guide.md#create-and-open-an-index-in-a-disposable-deployment) records screenshots, backend readback and audit results for the standalone local configuration.

## Failure isolation

If the page loads but `/v1` fails, inspect the gateway route and backend readiness before changing the frontend. If login succeeds at the provider but the application remains anonymous, inspect normalized evidence, local binding/enrollment and cookie attributes; do not copy raw tokens into tickets. If a button is absent, inspect the safe capability response and authorization under the current session; do not change frontend code to bypass server policy. If a deep link returns a static 404, correct the SPA fallback without routing an API path to `index.html`.

**Evidence trail:** frontend `package.json`, runtime-config examples, `packaging/frontend` container configuration, gateway/proxy templates, frontend routes and tests, current screenshots. **Owner and review point:** web deployment owner; repeat after frontend, gateway, API schema, identity, or cookie-policy changes.

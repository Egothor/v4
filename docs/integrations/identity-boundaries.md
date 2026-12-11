# Connect external identity at a trusted proxy

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

The reference assemblies support NGINX OSS with `oauth2-proxy` for Microsoft Entra ID, Google, or generic OIDC, and NGINX OSS with the isolated `egothor-saml-sidecar` for SAML 2.0. These are deployment patterns; a provider button in the browser is enabled only when the backend's safe capability response reports a configured provider. An external login is not equivalent to index search authorization. The backend still resolves a local subject, applies accepted-authentication policy, and evaluates [index security](../search-server/security-model.md) for each operation.

```mermaid
sequenceDiagram
    participant U as Browser
    participant N as NGINX trusted proxy
    participant P as OIDC proxy or SAML sidecar
    participant I as External IdP
    participant B as EGOTHOR backend
    U->>N: same-origin provider login path
    N->>P: route login
    P->>I: protocol exchange
    I-->>P: signed/validated provider response
    P-->>N: bounded normalized identity evidence
    N->>N: discard client-supplied EGOTHOR headers
    N->>B: POST /v1/auth/session with trusted evidence
    B-->>U: HttpOnly application session cookie
    U->>N: later same-origin /v1 request
    N->>B: application session request
    B-->>U: result after authorization
```

*Figure 1 — Evidence crosses a narrow proxy-to-backend boundary.* The sidecar or OIDC proxy handles provider protocol state; NGINX strips spoofable inbound headers and forwards normalized evidence; EGOTHOR owns its application session and index policy. Ordinary API calls use that application session rather than repeating the provider exchange.

## Configure one provider

For OIDC, register the public redirect URI for the selected provider, such as `https://search.example.org/oauth2/generic-oidc/callback`, with the IdP. Configure issuer/discovery URL, client ID, secret, stable subject claim mapping, and `openid email profile` scopes in the corresponding `oauth2-proxy` instance. Configure a matching backend external-provider descriptor and binding or reviewed enrollment rule. The reference deployment exposes one start and session pair per provider. Route each provider to its own session check.

| Provider | Reference login URL path |
| --- | --- |
| Microsoft Entra | `/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session` |
| Google | `/oauth2/google/start?rd=/oidc/google/session` |
| Generic OIDC | `/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session` |
| SAML | `/saml/login?rd=/saml/session` |

For SAML, register SP entity ID and `https://search.example.org/saml/acs` in the IdP, agree on a stable subject identifier, and provision signed assertion/response policy. Mount IdP metadata or certificate and SP key material as operator-owned secrets. Set `EGOTHOR_SAML_SIDECAR_CONFIG` to the reviewed sidecar JSON. The sidecar package includes a sample configuration at `./examples/saml-sidecar.example.json`. Store production secret material separately. Configure backend provider id `saml`, evidence schema `egothor-saml-sidecar-v1`, supported evidence type `SAML_AUTHENTICATED_SUBJECT`, and a binding or enrollment rule. NGINX routes `/saml/login`, `/saml/acs`, `/saml/metadata`, `/saml/auth`, and `/saml/session` according to the reference include. The sidecar validates response signatures, issuer, audience, and time window before issuing bounded normalized evidence. It does not expose raw assertions or arbitrary attributes to the browser or backend.

## Enforce the trust boundary

Allow the backend to accept trusted evidence only from the NGINX direct source range. NGINX must discard every client-provided `X-Egothor-*` and relevant identity header before setting its own values. Restrict backend listener reachability to that proxy; protect proxy-to-backend networking or add mTLS as required by the deployment. Never derive identity from a browser-provided header. Test with a client request that supplies a forged trusted header and confirm the proxy overwrites it and the backend denies an unbound identity. These tests are deployment-specific and were **not** exercised by the local document-server smoke, whose external providers were not configured.

After configuration, call `GET /v1/auth/capabilities` and check that only the configured provider is enabled. Exercise login through the public origin, verify `GET /v1/session/current` reports the expected local subject and assurance, then test one allowed and one denied index operation. The sidecar's `GET /health/live` and `GET /health/ready` endpoints are useful readiness checks; they do not prove identity mapping or authorization. In the repository sidecar module, `npm run check` validates the package; a successful static check is not an IdP integration test.

Application logout invalidates the EGOTHOR application session. It does not guarantee logout from the upstream IdP or its proxy session. SAML Single Logout is not implemented by this sidecar. Plan the customer-facing sign-out wording and session lifetime accordingly. Keep provider secrets, cookies, SAML material, private keys, and raw attributes out of screenshots and shared logs.

The [external sign-in acceptance guide](../search-server/external-provider-acceptance.md) records the verified backend handoff and provides the installation procedure for checking a live provider.

**Evidence trail:** `packaging/reverse-proxy/nginx/oauth2-proxy/`, `packaging/reverse-proxy/nginx/saml/`, `egothor-saml-sidecar/`, frontend provider-capability UI and backend session route. This guide describes a reference integration, not an exercised federation with a real IdP.

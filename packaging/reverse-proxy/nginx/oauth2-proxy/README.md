# EGOTHOR OIDC With NGINX OSS And oauth2-proxy

This directory contains a reference configuration for the I15 OIDC deployment model. NGINX OSS routes the EGOTHOR frontend and API, oauth2-proxy terminates OIDC, and EGOTHOR receives only normalized trusted external evidence from the proxy boundary.

See [external identity integration](../../../../docs/integrations/identity-boundaries.md) for
provider registration, proxy trust, and the application session exchange.

Do not commit provider secrets. Replace every `CHANGE_ME` value through environment variables or secret files owned by the deployment.

## Provider Buttons

The frontend always renders Microsoft Entra ID, Google, and generic OIDC buttons. A button is enabled only when `GET /v1/auth/capabilities` reports the provider as configured and enabled. EGOTHOR enables those buttons from matching enabled external provider descriptors:

- `microsoft-entra` -> `/oauth2/microsoft-entra/start?rd=/oidc/microsoft-entra/session`
- `google` -> `/oauth2/google/start?rd=/oidc/google/session`
- `generic-oidc` -> `/oauth2/generic-oidc/start?rd=/oidc/generic-oidc/session`

Disabled buttons do not reveal missing client ids, secrets, issuers, claim mappings, or account state.

Each login path starts the matching oauth2-proxy instance and returns to a provider-specific
`/oidc/{provider}/session` location. That location performs a provider-specific `auth_request`,
forwards only normalized trusted evidence headers to `POST /v1/auth/session`, and receives the
EGOTHOR `HttpOnly` application browser-session cookie. Ordinary `/api/` calls then use the EGOTHOR
application session and do not require Google or generic OIDC users to authenticate through the
Microsoft Entra oauth2-proxy instance.

The NGINX provider-prefix locations preserve `/oauth2/{provider}` when forwarding to oauth2-proxy
because the corresponding oauth2-proxy configuration declares the same `proxy_prefix` value.

## Redirect URIs

Register these redirect URIs with the corresponding provider, adjusted to the public EGOTHOR origin:

- `https://egothor.example.com/oauth2/microsoft-entra/callback`
- `https://egothor.example.com/oauth2/google/callback`
- `https://egothor.example.com/oauth2/generic-oidc/callback`

## Microsoft Entra ID

Create an app registration, configure a web redirect URI, issue a client secret or credential, and grant OpenID Connect scopes such as `openid`, `email`, and `profile`. Configure oauth2-proxy with the Entra issuer/tenant and keep the client secret outside frontend assets. Use the `microsoft-entra` provider id in EGOTHOR external identity descriptors and bindings.

## Google

Create an OAuth web client, configure the redirect URI, issue a client secret, and request `openid`, `email`, and `profile`. Keep the client secret in the oauth2-proxy deployment secret store. Use the `google` provider id in EGOTHOR external identity descriptors and bindings.

## Generic OIDC

Register an OIDC client with the issuer, configure the redirect URI, client id, client secret, and scopes, and map a stable subject/email/name source in oauth2-proxy. Use the `generic-oidc` provider id in EGOTHOR external identity descriptors and bindings.

## Operational Boundary

NGINX must strip client-supplied `X-Egothor-*` evidence headers before setting trusted headers for EGOTHOR. EGOTHOR must trust only the NGINX direct source boundary. The frontend never receives access tokens, ID tokens, refresh tokens, provider secrets, raw claims, raw evidence, or proxy headers. Logout clears EGOTHOR application session state only; oauth2-proxy and IdP session logout are deployment concerns outside this I15 scope.

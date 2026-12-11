# EGOTHOR SAML 2.0 With NGINX OSS And A SAML SP Sidecar

This directory contains the I16 SAML deployment reference for NGINX OSS and the isolated
EGOTHOR-maintained TypeScript SAML sidecar in `egothor-saml-sidecar/`. NGINX OSS remains the
required routing layer, the sidecar owns SAML protocol processing, and EGOTHOR receives only
normalized trusted evidence through the existing application-session route.

See [external identity integration](../../../../docs/integrations/identity-boundaries.md) for
provider registration, proxy trust, and the application session exchange.

The reference configuration does not use NGINX Plus or Apache httpd. It does not make `egothor-server` a
SAML service provider, ACS endpoint, XML signature validator, metadata parser, or SAML Single
Logout participant.

## Sidecar Selection

I16 selects the repository-owned `egothor-saml-sidecar` Node.js service. The sidecar uses
`@node-saml/node-saml` 5.1.0 under an isolated package lockfile to perform SAML request generation,
metadata generation, ACS response validation, signature verification, issuer/audience/time-window
checks, and safe profile extraction. The dependency is not added to `egothor-frontend`,
`egothor-server`, or any kernel module.

The sidecar implements:

- SP-initiated login at `/saml/login`;
- ACS at `/saml/acs`;
- SP metadata at `/saml/metadata`;
- an NGINX `auth_request`-compatible session check at `/saml/auth`;
- bounded request and sidecar-session state;
- normalized `X-Saml-Provider-Id`, `X-Saml-Subject`, `X-Saml-Issuer`, `X-Saml-Audience`, and
  `X-Saml-Attributes-Sha256` response headers after successful SAML authentication.

The sidecar never emits raw SAML assertions, raw attributes, tokens, provider secrets, private keys,
or IdP metadata to the browser or EGOTHOR.

## Flow

1. The frontend renders a SAML 2.0 button from `GET /v1/auth/capabilities`.
2. The button is enabled only when EGOTHOR reports the `saml` provider as configured and returns a
   safe same-origin login path such as
   `/saml/login?rd=/saml/session`.
3. The browser navigates to `/saml/login?rd=/saml/session`.
4. The sidecar performs SAML SP-initiated login and consumes the IdP response at `/saml/acs`.
5. After the sidecar session is established, the browser returns to `/saml/session`.
6. NGINX calls `/saml/auth`, strips inbound EGOTHOR evidence headers, sets normalized EGOTHOR
   trusted evidence headers, and proxies a `POST` to `egothor-server` `/v1/auth/session`.
7. EGOTHOR creates its own `HttpOnly` application browser session.
8. Ordinary `/api/` calls use the EGOTHOR application session and do not depend on a SAML
   auth-request check.

## IdP/SP Setup

Configure the IdP with:

- SP entity ID: `egothor-saml-sp` or the deployment-specific replacement.
- ACS URL: `https://egothor.example.com/saml/acs`.
- NameID or subject attribute mapped to a stable non-secret subject identifier.
- Optional `mail` and `displayName` attributes only for sidecar-local normalization.
- Signed response or signed assertion policy required by the selected sidecar.

Configure the sidecar with:

- IdP metadata from an operator-owned secret path.
- SP certificate and private key from operator-owned secret paths.
- the same entity ID and ACS URL registered with the IdP.
- the normalized evidence behavior shown in `saml-sidecar.example.json` and `nginx.conf`.
- a `session.allowedRedirectPrefixes` value that includes `/saml/session`.

Configure EGOTHOR external identity state with:

- provider id `saml`;
- provider kind `saml`;
- evidence schema `egothor-saml-sidecar-v1`;
- supported evidence type `SAML_AUTHENTICATED_SUBJECT`;
- external bindings or enrollment policies for the normalized SAML subject values.

Logout is EGOTHOR application-session logout only. SAML Single Logout remains deferred.

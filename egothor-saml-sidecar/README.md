# EGOTHOR SAML Sidecar

This package is an isolated Node.js SAML 2.0 service-provider sidecar for the EGOTHOR I16
NGINX OSS deployment model. It terminates SAML outside `egothor-server`, validates responses with
`@node-saml/node-saml`, owns a short-lived sidecar session cookie, and exposes normalized safe
headers to NGINX through `/saml/auth`.

It does not parse SAML inside the Angular frontend or inside `egothor-server`. It does not implement
SAML Single Logout.

For provider configuration, proxy trust, and application sessions, see
[external identity integration](../docs/integrations/identity-boundaries.md).

## Commands

```bash
npm install
npm run check
npm audit
```

## Runtime Endpoints

- `GET /health/live`
- `GET /health/ready`
- `GET /saml/metadata`
- `GET /saml/login?rd=/saml/session`
- `POST /saml/acs`
- `GET /saml/auth`

Configuration is read from `EGOTHOR_SAML_SIDECAR_CONFIG`, or from
`./examples/saml-sidecar.example.json` when the environment variable is not set. Production deployments
should mount IdP metadata/certificate and SP key material as operator-owned secret files.

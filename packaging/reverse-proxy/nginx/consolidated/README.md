# EGOTHOR v4 Consolidated NGINX OSS Gateway

The runnable consolidated gateway configuration is `packaging/proxy/nginx.conf`, packaged by
`packaging/proxy/Containerfile` into the `egothor-v4` image.

That gateway:

- serves the static SPA assets from `/usr/share/nginx/html`;
- routes `/v1/**` to `egothor-backend:8080`;
- preserves provider-specific `/oauth2/{provider}` prefixes for oauth2-proxy;
- preserves `/saml/login`, `/saml/acs`, `/saml/metadata`, `/saml/auth`, and `/saml/session` for the
  SAML sidecar flow;
- strips client-supplied EGOTHOR trusted evidence headers before setting proxy-owned normalized
  OIDC or SAML evidence;
- applies the shared I23 CSP, Trusted Types, and security headers from
  `packaging/reverse-proxy/nginx/includes/egothor-security-headers.conf`;
- keeps `index.html` and the runtime config no-store while allowing immutable cache headers for
  hashed static assets.

Use the compose profile `consolidated`, `oidc`, `saml`, or `oidc-saml` in
`packaging/deployments/egothor-v4.compose.yaml` to assemble the scenario.

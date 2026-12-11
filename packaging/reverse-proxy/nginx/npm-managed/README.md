# EGOTHOR v4 Nginx Proxy Manager Feasibility Profile

Classification: `EXPERIMENTAL_PROFILE`.

Nginx Proxy Manager can help less-specialized operators discover NGINX reverse-proxy concepts, but
it is not the regulated baseline for EGOTHOR v4. The supported baseline remains the checked-in
NGINX OSS configuration because EGOTHOR requires precise route ordering, trusted evidence header
stripping, OIDC/SAML path preservation, CSP/Trusted Types headers, cache policy, and reviewable
configuration drift control.

## Adoption-Only Shape

The compose profile `npm-managed-experimental` starts an Nginx Proxy Manager instance. It is not
wired as the authoritative EGOTHOR production gateway. Operators may use it for local adoption
experiments only after applying an advanced configuration equivalent to
`advanced-egothor-v4-snippet.conf`.

## Limitations

- UI-managed configuration can drift from the reviewed security headers and trusted evidence header
  rules.
- Header stripping and proxy-owned normalized evidence forwarding are easier to review in checked-in
  NGINX OSS files.
- OIDC provider-specific `/oauth2/{provider}` prefixes and SAML `/saml/*` routes require exact
  ordering that is less transparent when assembled through a UI.
- Secret and certificate custody depends on the local Nginx Proxy Manager deployment and is not
  modeled by EGOTHOR packaging validation.
- The NPM profile does not add EGOTHOR audit, SIEM, WORM, support-bundle, production evidence, or
  compliance capability.

Do not weaken the primary NGINX OSS baseline to fit this profile.

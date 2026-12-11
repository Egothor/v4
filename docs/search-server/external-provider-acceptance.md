# Qualify external sign-in and local access

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Choose evidence that matches the deployment

The backend accepts normalized evidence from a trusted source. For OIDC and SAML, the gateway's provider integration handles the protocol exchange and forwards the accepted evidence to the Search Server. The operating checks below start at the browser's public origin. Use the same origin for API calls made with the application session cookie.

Enable `trustedProxy.enabled` and restrict `trustedProxy.trustedSources` to the gateway's actual direct source as seen by the backend. For OIDC and SAML, enable `browserSession.enabled`. After provider validation, the gateway exchanges trusted evidence at the backend's `POST /v1/auth/session`. The browser then presents the returned application cookie to `GET /v1/session/current`. Provider discovery reads descriptor compatibility independently of the transport and browser session switches, so verify all three.

| Deployment path | Verify before sign-in | Successful application observation |
| --- | --- | --- |
| OIDC through NGINX and oauth2-proxy | The intended issuer, client and callback belong to the same configured provider. The backend advertises the expected provider ID and login path. | The session reports `EXTERNAL_OIDC` and the intended local subject. |
| SAML through NGINX and the SAML sidecar | The SP, IdP trust configuration and ACS agree. The backend advertises `saml` and the expected same-origin login path. | The session reports `EXTERNAL_SAML` and the intended local subject. |
| Client certificate through a trusted mTLS proxy | The proxy verifies the client chain and supplies a SHA-256 certificate fingerprint to the backend. The existing NGINX example requires an operator-provided SHA-256 implementation. | A request through the proxy resolves the mapped subject and can use the authorized route. This check uses the certificate transport boundary. |

Provider deployment requires a matching enabled backend descriptor. Binding and enrollment administration consumes an existing descriptor. It cannot provision one. The documented stock bootstrap creates root API access and can add local browser credentials. The shipped public CLI and binding/policy HTTP routes do not provide external descriptor provisioning for a fresh root. Establish the approved provisioning mechanism for the installation before scheduling an external login demonstration. For an existing installation, use the [capability response and trusted proxy configuration](hardened-deployment.md) as the first checks. A capability flag checks descriptor compatibility or configured support, while the subsequent sign-in establishes whether the upstream integration is working.

## Exercise the sign-in and authorization sequence

Before using a browser, inspect the gateway's public capability projection. Set
`EGOTHOR_PUBLIC_API` to the gateway's HTTPS API base, such as
`https://search.example.test/v1`.

```bash
curl -fsS "$EGOTHOR_PUBLIC_API/auth/capabilities" |
  jq -e '{browserSession: .browserSession.enabled,
          providers: [.externalIdentity.providers[] |
            {providerId, providerFamily, configured, enabled, loginPath}],
          trustedProxyMtls: .trustedProxyMtls.supported}'
```

For OIDC or SAML, confirm that `browserSession` is true in this projection and that the selected provider has `configured: true`,
`enabled: true` and the expected relative `loginPath`. For certificate evidence,
`trustedProxyMtls: true` confirms the backend's trusted-proxy mode, while the
certificate and subject binding checks still require an authenticated request.

1. **Prepare the local access contrast.** Use a disposable external identity bound to one enabled local subject. Keep a separate administrator session for setup and revocation. Select two open fixture indexes. Grant the subject direct search delegation, target search authority and metadata disclosure on the allowed index. Make the other fixture target inaccessible to that subject using one documented policy or grant difference. Confirm both fixtures through a separately authorized administrator or reviewer. The [multi-subject policy witness](multi-subject-policy-witness.md) shows how to establish and verify such a contrast.
2. **Check capability and complete sign-in.** Read `GET /v1/auth/capabilities` at the public origin. Select the configured OIDC or SAML sign-in button and follow the gateway's same-origin entry path. Complete the upstream sign-in with the disposable identity. Record the provider family and outcome without retaining callback URLs containing protocol data. If the flow returns without an authenticated application session, first distinguish the IdP or proxy step from local binding or enrollment on the backend.
3. **Verify the local account.** In that browser, read `GET /v1/session/current` with its existing application cookie. Require `200`, `state: "AUTHENTICATED"`, the intended `subject.subjectId` and the expected `authenticationMethodFamily`. Stop if the subject differs. Keep the cookie inside the browser and retain only the necessary status and safe response fields.
4. **Verify access twice.** Send the same bounded search to each fixture through the authenticated browser. For the allowed index, require `200` and confirm the synthetic marker. For the inaccessible index, require the closed denial expected for the selected route. Direct physical search currently uses `404` for a hidden or unauthorized target. Record each HTTP status, safe operation result, request ID and policy reason from operator evidence when available.
5. **Verify revocation and new sign-in separately.** Disable the mapping using the separate administrator session. Read the mapping inventory to confirm `enabled: false`, then repeat `GET /v1/session/current` with the original application's cookie and record the refusal. Review any matching automatic enrollment policy before reattempting login. With automatic provisioning active, a new sign-in can create a replacement mapping. For an intended full denial, use a fixture configured to prevent that outcome. See [binding and enrollment administration](external-enrollment-api.md).
6. **Exercise application logout on an enabled mapping.** Use a fresh authorized application session and invoke the browser's sign-out action. Verify that the application session no longer accesses protected routes. Then verify the installation's separately selected upstream logout behavior. A retained upstream session can make the next provider sign-in proceed without another prompt.

The following requests describe the browser-side checks. The gateway may expose an API prefix such as `/api/v1` instead of the backend's `/v1`. Use the deployment's public prefix and include the browser's existing same-origin cookie automatically.

```http
GET /v1/session/current HTTP/1.1
Host: search.example.test
```

```http
POST /v1/indexes/idx-external-allowed/search HTTP/1.1
Host: search.example.test
Origin: https://search.example.test
Content-Type: application/json

{"query":"witness","defaultField":"body","offset":0,"limit":1}
```

For mTLS, perform the subject and route checks through the public HTTPS origin with the intended bound client certificate. Use a second properly issued but unbound client certificate to check the no-binding result under a profile without automatic enrollment. Certificate verification at the proxy and application binding to a local subject are separate decisions. Keep certificate private keys and principal identifiers out of the acceptance report.

## Reproduce the backend evidence

The following existing tests were run against the current repository. The OIDC and SAML session cases use an in-process HTTP server and a test fixture that installs the descriptor and explicit mapping. The untrusted-source cases call the transport authenticator with a simulated direct source address. The certificate case exercises normalized mTLS evidence over the backend HTTP boundary.

```bash
./gradlew --no-daemon :egothor-server:test \
  --tests '*HttpTransportServiceTest.oidcProxyEvidenceCreatesApplicationBrowserSessionWithoutRawEvidenceDisclosure' \
  --tests '*HttpTransportServiceTest.samlSidecarEvidenceCreatesApplicationBrowserSessionWithoutRawEvidenceDisclosure' \
  --tests '*HttpTransportServiceTest.oidcTrustedEvidenceRequiresTrustedSourceBoundary' \
  --tests '*HttpTransportServiceTest.samlTrustedEvidenceRequiresTrustedSourceBoundary' \
  --tests '*HttpTransportServiceTest.trustedProxyCertificateEvidenceReachesProtectedRoutesThroughT6Binding'
```

| Observed case | What the passing assertions establish |
| --- | --- |
| OIDC and SAML capabilities | HTTP `200` and the expected provider identifier, family and login path in the configured fixture. |
| OIDC and SAML session creation and readback | HTTP `200` at the session route, an application cookie, and HTTP `200` with the corresponding authenticated session family on cookie readback. The checked bodies omit raw external evidence. |
| Existing OIDC and SAML session after mapping disable | Cookie readback returned HTTP `401` after the fixture disabled the mapping in its repository. |
| OIDC and SAML evidence from an untrusted source | Both authenticator tests reported unauthenticated outcomes. |
| Bound certificate evidence | Protected request inventory and index inventory returned HTTP `200`. The active request summary identified the mapped local subject and the external authentication mechanism. Checked bodies omitted raw certificate evidence. |

The five tests passed with exit status 0. They verify the backend handoff and session boundaries. Run the operator sequence on the target installation for actual IdP callbacks, proxy evidence handling, TLS, browser behavior, index access with the external session, and upstream logout.

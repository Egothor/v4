# Authentication and session HTTP API

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

## Select the entry point

| Method and route | Input and successful response | Failure and side effects |
| --- | --- | --- |
| `GET /v1/auth/capabilities` | No body or credentials required. HTTP `200` with pre-login capability flags and safe deployment entry points. | Availability flags guide UI rendering. They provide no information about whether a particular account can sign in. |
| `GET /v1/session/current` | No body. HTTP `200` with `state: ANONYMOUS` for a credential-free request or `state: AUTHENTICATED` for a resolved identity. | Unacceptable bearer credentials or a stale application cookie can produce `401 UNAUTHENTICATED`. The route does not issue a cookie. |
| `POST /v1/auth/session` | No body. Authenticate the request's transport evidence. The ordinary success response is HTTP `200` with `subjectId` and `requestId`. | Missing or failed authentication returns `401 UNAUTHENTICATED`. Under a configured external login flow, verified external evidence can establish a browser session and return the full status object plus `Set-Cookie`. |
| `POST /v1/auth/local:login` | JSON strings `username`, `password`, and `totpCode`. HTTP `200` with the full status object and `Set-Cookie`. | Malformed request fields return `400`. Rejected credentials and unavailable local login return the generic `401 AUTHENTICATION_FAILED`. Repeating a successful login can create another session. |
| `POST /v1/auth/session:logout` | No body. HTTP `200` with `status: LOGGED_OUT`, `requestId`, `correlationId`, and a clearing cookie. | If explicit transport credentials are supplied they must pass authentication. Cookie-only requests must satisfy the same-origin baseline. Once accepted, repeat calls return the same acknowledgement even without a live session. |

Authentication calls can also encounter shared transport limits. Treat `429` as throttling and distinguish it from credential failure. Preserve the request and correlation identifiers for diagnosis. Avoid automatic login retries after a response is lost, because the first call may already have created a session. Use current-session readback when the client received and stored the cookie.

### Capability flags and status fields

- `localLogin.enabled` controls local sign-in presentation. The local form takes username and password and requires TOTP when enabled. The handler caps the three strings at 128, 1,024 and 16 Java UTF-16 code units, respectively. Send the TOTP as a string to preserve leading zeroes.
- `browserSession.enabled` and `defaultLifetimeSeconds` describe the configured cookie-session capability and default lifetime. For a particular authenticated session, use its `expiresAt` when present. The body does not carry the session token.
- `recovery.adminIssuedCompletion` and `recovery.selfServiceRequest` describe distinct entry points. See the [recovery reference](account-recovery-api.md) before presenting a recovery form. `apiKey.browserLoginSupported` is false. Use server-side bearer clients for [API credentials](credential-and-key-api.md).
- `externalIdentity` derives sign-in affordances from enabled provider descriptors in the identity repository. Prove proxy routing and provider availability independently. `trustedProxyMtls.supported` describes the trusted-proxy authentication capability. See [external sign-in acceptance](external-provider-acceptance.md) for the applicable proxy and provider boundaries.
- An authenticated status contains `subject.subjectId`, `authenticationMethodFamily`, and `adminCapabilities`; local password-plus-TOTP status includes `mfaSatisfied: true`. The administrator flags are route-family UI hints. Target authorization still applies independently to each operation and object.

### Cookie ownership and authentication precedence

The authenticator first considers recognized trusted-proxy evidence, then explicit bearer credentials, then the application cookie. Development-only trusted subject handling is considered afterward in the explicitly insecure development profile. A failed explicit bearer is terminal for that request, even with a valid application cookie. Send only the credential type intended for the operation.

The browser receives `__Host-egothor_session` with `Path=/`, `HttpOnly`, a configured `SameSite` value, and `Secure` in the secure-cookie profile. Use HTTPS at the browser-facing proxy and let the browser carry the cookie. The cookie value is an opaque secret. The live record is process-local, can expire or be evicted, and is subject to identity restoration checks. An instance restart discards its in-memory sessions.

For an unsafe request using the application cookie, the backend accepts browser `Sec-Fetch-Site: same-origin` or a usable `Origin` whose authority matches the request host, including the implementation's loopback equivalence. Preserve the public host through the trusted proxy and let browsers set their own origin metadata. This baseline does not provide authorization for the requested resource.

Successful logout removes the presented application's cookie session, when present, and clears the client cookie with `Max-Age=0`. It leaves bearer credential state and upstream identity-provider sessions to their respective owners. Use [browser-session administration](browser-session-api.md) for another session or all sessions of a subject, and the [credential reference](credential-and-key-api.md) to disable a bearer credential. A live local logout emits `LOCAL_BROWSER_LOGOUT` with `LOCAL_SESSION_REVOKED`; a repeat acknowledgement alone does not establish that a second session existed.

## Verify the local session lifecycle

Use an isolated fixture on `127.0.0.1:18877`. Adapt the [standalone rehearsal properties](standalone-restart.md#bootstrap-and-start) to that port and a fresh state root. Set `browserSession.enabled=true` and `browserSession.secureCookies=true`. [Bootstrap](administration.md#bootstrap-is-a-one-time-cli-operation) its state root, keep the test bearer and keyring password, then provision a disposable local account before [starting the daemon](operations.md#start-a-standalone-daemon-after-bootstrap). Reuse the same configuration for provisioning and start. With the fixture password in an owner-readable secret file, the provisioning command is:

```bash
egothor-server --config "$fixture_config" --create-local-admin \
  --local-admin-username witness-session-admin --local-admin-password-stdin \
  < "$fixture_password_file"
```

Set `fixture_config` and `fixture_password_file` to the isolated files. Capture the provisioning output privately because it includes the TOTP secret. Enroll that secret in a test authenticator. Supply the username, password, fresh TOTP code and bootstrap bearer through protected environment variables `EGOTHOR_DEMO_USER`, `EGOTHOR_DEMO_PASSWORD`, `EGOTHOR_DEMO_TOTP`, and `EGOTHOR_DEMO_TOKEN`. Run the following probe with Node.js 22 or later. It sends the cookie explicitly over loopback to exercise the backend contract and keeps it in memory. A browser deployment additionally requires the HTTPS and cookie checks in the [deployment guide](deployment.md).

```bash
node --input-type=module <<'JS'
import assert from 'node:assert/strict';

const origin = 'http://127.0.0.1:18877';
const username = process.env.EGOTHOR_DEMO_USER;
const password = process.env.EGOTHOR_DEMO_PASSWORD;
const totpCode = process.env.EGOTHOR_DEMO_TOTP;
const token = process.env.EGOTHOR_DEMO_TOKEN;
assert(username && password && totpCode && token, 'Set all four fixture variables');

async function call(method, path, headers = {}, body) {
  const response = await fetch(origin + path, {
    method,
    headers,
    body,
    redirect: 'error',
    signal: AbortSignal.timeout(10_000),
  });
  return { status: response.status, headers: response.headers, body: await response.json() };
}

function check(label, result, status, value, expected) {
  if (result.status !== status || value !== expected) {
    throw new Error(`${label}: unexpected HTTP status or response shape`);
  }
  console.log(`${label}: ${status} ${String(expected)}`);
}

const capabilities = await call('GET', '/v1/auth/capabilities');
check('capabilities', capabilities, 200, capabilities.body.localLogin?.totp, 'REQUIRED');
const current = '/v1/session/current';
const anonymous = await call('GET', current);
check('anonymous', anonymous, 200, anonymous.body.state, 'ANONYMOUS');

const bearer = { Authorization: 'Bearer ' + token };
const transport = await call('POST', '/v1/auth/session', bearer);
check('transport credential', transport, 200, Boolean(transport.body.subjectId), true);
assert.equal(transport.headers.has('set-cookie'), false);
const login = await call('POST', '/v1/auth/local:login', {
  Origin: origin,
  'Content-Type': 'application/json',
}, JSON.stringify({ username, password, totpCode }));
check('local login', login, 200, login.body.authenticationMethodFamily, 'LOCAL_PASSWORD_MFA');
assert.equal(login.body.mfaSatisfied, true);
const setCookie = login.headers.get('set-cookie');
assert(setCookie?.startsWith('__Host-egothor_session='), 'Expected the application cookie');
const attributes = setCookie.split(';').slice(1).map(attribute => attribute.trim());
assert(attributes.includes('HttpOnly') && attributes.includes('Secure') && attributes.includes('Path=/'),
       'Expected a secure host-scoped cookie');

const cookie = { Cookie: setCookie.split(';')[0] };
const signedIn = await call('GET', current, cookie);
check('session readback', signedIn, 200, signedIn.body.state, 'AUTHENTICATED');

const logout = '/v1/auth/session:logout';
const noOrigin = await call('POST', logout, cookie);
check('cookie-only logout without origin', noOrigin, 401, noOrigin.body.error?.code, 'UNAUTHENTICATED');
const stillSignedIn = await call('GET', current, cookie);
check('session after refused logout', stillSignedIn, 200, stillSignedIn.body.state, 'AUTHENTICATED');

const cleared = await call('POST', logout, { ...cookie, Origin: origin });
check('same-origin logout', cleared, 200, cleared.body.status, 'LOGGED_OUT');
assert(cleared.headers.get('set-cookie')?.includes('Max-Age=0'), 'Expected a clearing cookie');
const revoked = await call('GET', current, cookie);
check('old cookie readback', revoked, 401, revoked.body.error?.code, 'UNAUTHENTICATED');
const repeated = await call('POST', logout, { ...cookie, Origin: origin });
check('repeat logout', repeated, 200, repeated.body.status, 'LOGGED_OUT');
const clearedClient = await call('GET', current);
check('client without old cookie', clearedClient, 200, clearedClient.body.state, 'ANONYMOUS');
JS
```

The standalone run exited `0` and returned the following sanitized output.

```console
capabilities: 200 REQUIRED
anonymous: 200 ANONYMOUS
transport credential: 200 true
local login: 200 LOCAL_PASSWORD_MFA
session readback: 200 AUTHENTICATED
cookie-only logout without origin: 401 UNAUTHENTICATED
session after refused logout: 200 AUTHENTICATED
same-origin logout: 200 LOGGED_OUT
old cookie readback: 401 UNAUTHENTICATED
repeat logout: 200 LOGGED_OUT
client without old cookie: 200 ANONYMOUS
```

An independent [audit read](audit-events-api.md) verified the chain and found one `LOCAL_SESSION_CREATED` event and one `LOCAL_SESSION_REVOKED` event for the fixture subject. The refused logout left the session usable, and the repeat after revocation did not record another revocation.

**Implementation trail** · `EgothorHttpApi`, `HttpTransportAuthenticator`, `HttpAuthCapabilities`, `BrowserSessionStore`, `ServiceBackedHttpApplicationFacade`, and the session cases in `HttpTransportServiceTest`.

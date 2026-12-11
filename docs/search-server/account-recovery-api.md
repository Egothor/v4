# Local account recovery HTTP routes

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

Recovery applies to a **local account** with an enabled local-password credential. A subject identity record alone is insufficient. The administrator path can issue a recovery secret even when ordinary self-service delivery is disabled. A successful public recovery request does not authenticate the requester, prove that the username exists, or guarantee that a message was delivered. Recovery transaction tokens are purpose-limited; they are not bearer API keys or browser sessions.

## Two entry paths, one completion path

```mermaid
flowchart TD
    S[Obtain a one-time recovery secret]
    S --> C[Confirm username and secret]
    C --> P[Use the password token to reset password]
    P --> T[If required, use the TOTP token to rebind]
    T --> L[Establish a fresh local login]
```

The diagram begins **after** one of two entry paths: governed administrator issuance, or optional ordinary-user delivery. It omits contact update and invalidation. `POST /v1/auth/recovery:request` is registered even when delivery is disabled; in that state it returns `503`. When enabled, its generic `202` acknowledgement is the same whether delivery succeeded, the account was ineligible, or the request was throttled. The two completion tokens have different purposes and cannot be substituted for each other. Skip the TOTP step when no rebind was requested.

### Route inventory

| Method and path | Caller | Request body or path | Success | Main result |
| --- | --- | --- | --- | --- |
| `POST /v1/security/subjects:update-contact` | `SECURITY_ADMIN` or `SERVER_ADMIN` session | `subjectId`; `contactValue` or `clearContact` | `200` | Contact-present flag; ordinary subject inventory does not expose the contact. |
| `POST /v1/security/subjects:issue-recovery` | Same administrator permission, plus target rule below | `subjectId`, optional `validityMinutes`, `requireTotpRebind` | `201` | Single plaintext `recoverySecret`, target `contactValue`, expiry. |
| `POST /v1/security/subjects:invalidate-recovery` | Same administrator permission | `subjectId` | `200` | Invalidates an active record if present. |
| `GET /v1/security/subjects/{subjectId}/recovery-state` | Same administrator permission | Path subject ID | `200` | Redacted contact/recovery flags and optional expiry. |
| `POST /v1/auth/recovery:request` | Anonymous | `username` | `202` | Generic `ACCEPTED`, request and correlation IDs. |
| `POST /v1/auth/recovery:confirm` | Anonymous, holding secret | `username`, `recoverySecret` | `200` | Password transaction token and optional TOTP transaction token. |
| `POST /v1/auth/recovery:complete-password` | Anonymous, holding password transaction token | `passwordRecoveryToken`, `newPassword` | `200` | `PASSWORD_RESET` and TOTP-pending flag. |
| `POST /v1/auth/recovery:complete-totp` | Anonymous, holding TOTP transaction token | `totpRecoveryToken` | `200` | `TOTP_REBOUND`, one-time provisioning secret and non-secret provider reference. |

The four administrator routes require authentication before the service checks identity permission; an unauthenticated caller receives `401`, and a caller without the required administrator permission receives a hidden `404`. The administrator issue operation also rejects **self-issuance**. For a target whose enabled role grants `SECURITY_ADMIN` or `SERVER_ADMIN`, the actor must have `SERVER_ADMIN`, at least the target's maximum clearance rank and integrity rank, and every target compartment in the active session. This is an issuance guard over administrator accounts, not a substitute for the index-level Bell–LaPadula or Biba checks described in the [security model](security-model.md). Contact update, invalidation, and state read use the administrator permission gate; do not assume they apply the issue-specific dominance rule.

## Administrator contact and issuance

The recovery contact is optional bounded metadata. `contactValue` is at most 254 characters and is validated as a contact value; `clearContact: true` removes it. A contact address is a delivery destination, **not identity proof**. Before issuance, verify it through the organization's independent contact-verification procedure. The ordinary subject list does not return the value; the issuance response does, so that response needs secret-level handling. The recovery-state route returns only `contactPresent`, not the address.

For `issue-recovery`, `validityMinutes` defaults to **15** and must be **1–60**. `requireTotpRebind` defaults to `false`. The target must be enabled, have a contact, and have an enabled local-password credential. Issuance replaces any active recovery record for that subject. The repository stores salted verifier material, not the plaintext recovery secret. Only the successful issuance response exposes that secret. The caller owns its secure delivery to the intended user; the backend does not send an administrator-issued secret automatically.

These are **source-checked HTTP request templates**, with redacted illustrative responses. They are not a captured deployment transcript. Use a protected client channel; do not place a live recovery secret in a shell argument, terminal history, ticket, log, or unencrypted message.

```http
POST /v1/security/subjects:update-contact HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"subjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","contactValue":"reader@example.test"}
```

```http
POST /v1/security/subjects:issue-recovery HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"subjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa","validityMinutes":15,"requireTotpRebind":true}
```

On success the second call returns HTTP `201`, `status: "SUCCESS"`, `affectedCount: 1`, `contactPresent: true`, `activeRecovery: true`, an `expiresAt` instant, `contactValue`, and a one-time `recoverySecret`. Never copy the actual response into an audit attachment. Verify the resulting state separately:

```http
GET /v1/security/subjects/sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa/recovery-state HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
```

An active issued record returns `contactPresent: true`, `activeRecovery: true`, `totpRebindRequired: true`, `affectedCount: 0`, and its `expiresAt`; it omits both the contact value and secret. The successful mutation response reports the state it just persisted, while this **GET remains the read-after-write check** if a response was lost or another administrator may have changed the account. The flag describes an enabled stored record; clients must also compare `expiresAt` with the current instant before presenting it as usable. Contact update preserves the existing recovery flags and expiry in its response; invalidation preserves `contactPresent` but clears `activeRecovery`, `totpRebindRequired`, and `expiresAt`. Clearing a contact does not invalidate an enabled recovery record: `activeRecovery` can still be `true`, but confirmation rejects the attempt while the contact is absent. Invalidate explicitly when revocation is intended.

`POST /v1/security/subjects:invalidate-recovery` takes `{"subjectId":"..."}`. It returns `200` even when there was no active recovery record for an existing subject; read the redacted state afterward. Removing a subject's contact uses the contact-update route with `clearContact: true`. Do not infer from a contact update that existing recovery transactions have been invalidated; call the invalidate route when revocation is intended.

These three administrator mutations persist identity state **before** recording their outcome audit event. If audit recording fails or the connection closes after persistence, the client can see an error without knowing whether the change took effect. Do not retry issuance automatically: a second issue replaces the first secret, and a lost successful response cannot be recovered from storage. Use the privileged recovery-state GET, inspect protected audit/operational records, then deliberately invalidate and reissue if the secret was lost. Apply the same read-after-write rule to contact update and invalidation.

## Ordinary-user self-service request

Self-service request delivery is **disabled by default**. When configured, the current server supports submission to an operator-managed SMTP relay. It does not provide direct MX delivery, its own mail queue, retry or bounce handling, or inbound mail processing. The deployment owns relay credentials, TLS posture, message retention, delivery monitoring, and validation that the contact destination belongs to the intended user. The server's `recovery.delivery.*` properties select and configure the provider; see the [deployment guide](deployment.md) for the broader secret and trusted-proxy boundary. `GET /v1/auth/capabilities` advertises the safe self-service affordance without naming the delivery provider or exposing relay details.

| Server property | Supported value and purpose |
| --- | --- |
| `recovery.delivery.provider` | `DISABLED` (default) or `SMTP_RELAY`. |
| `recovery.delivery.smtp.host`, `recovery.delivery.smtp.port` | Relay host and port; default port is 587. |
| `recovery.delivery.smtp.tlsMode` | `STARTTLS_REQUIRED` (default), `TLS_REQUIRED`, or `DISABLED`. Select the mode for the operator-managed relay trust boundary. |
| `recovery.delivery.smtp.authMode` | `NONE` (default) or `USERNAME_PASSWORD`; the latter also requires `recovery.delivery.smtp.username` and `recovery.delivery.smtp.password`. |
| `recovery.delivery.smtp.fromAddress`, `recovery.delivery.smtp.replyToAddress` | A valid sender is required for the SMTP provider; reply-to is optional. |
| `recovery.delivery.smtp.connectTimeoutMillis`, `recovery.delivery.smtp.readTimeoutMillis`, `recovery.delivery.smtp.writeTimeoutMillis` | Each defaults to 5,000 ms; the validated range is 1–120,000 ms. |
| `recovery.delivery.smtp.subject` | Fixed bounded subject; default `EGOTHOR account recovery code`. |

The [standalone SMTP witness](#observed-standalone-recovery-through-smtp) demonstrates the loopback configuration. If `SMTP_RELAY` lacks a relay host, sender address, or the username/password required by the selected authentication mode, the provider factory selects the disabled provider and the public request returns `503`. Keep the relay password in the deployment's protected configuration custody and do not copy it into diagnostic output. Test relay submission with a synthetic ordinary account before enabling the user-facing recovery affordance. The SMTP provider does not verify control of a previously stored contact address.

```http
POST /v1/auth/recovery:request HTTP/1.1
Content-Type: application/json

{"username":"reader"}
```

When the provider is enabled, a well-formed request returns HTTP `202` and a JSON object with `status: "ACCEPTED"`, `requestId`, and `correlationId`. The same public shape is used for an unknown, disabled, missing-contact, non-local, administrator, throttled, or delivery-failed account. The implementation uses a bounded in-memory username-digest throttle (default three attempts per 15-minute window, up to 4,096 entries); throttle rejection remains a public `202` rather than disclosing account state. The OpenAPI response list also contains `429`, but this per-account throttle path currently returns `202`. If the delivery provider is globally unavailable, the route returns `503 RECOVERY_REQUEST_UNAVAILABLE`; malformed username or JSON returns `400 RECOVERY_REQUEST_INVALID` or a transport validation error. Do not retry a `202` as proof that no mail arrived.

Only an enabled local-password subject with a stored contact and **without an enabled role granting `SECURITY_ADMIN` or `SERVER_ADMIN`** is eligible for self-service issuance. Other role permissions do not by themselves exclude the subject. The service issues a 15-minute secret and submits it internally to the configured provider. If submission fails, it invalidates the newly issued recovery record while retaining the generic public response. A delivery provider's accepted submission is not proof of mailbox delivery. Accounts with either administrator permission follow the governed issuance path above.

## Observed standalone recovery through SMTP

The [standalone integration witness](examples/tests/integration/policy-witness.test.mjs) bootstraps a disposable Search Server and configures a synthetic recovery contact for an ordinary local user with password and TOTP. It starts a local SMTP sink on a free loopback port. The sink accepts the message only into memory and has no forwarding capability. The sequence starts with recovery delivery disabled, then restarts the server with the following effective settings. The runner supplies the allocated SMTP port.

```properties
recovery.delivery.provider=SMTP_RELAY
recovery.delivery.smtp.host=127.0.0.1
recovery.delivery.smtp.port=<allocated loopback port>
recovery.delivery.smtp.tlsMode=DISABLED
recovery.delivery.smtp.authMode=NONE
recovery.delivery.smtp.fromAddress=recovery@example.test
```

These settings are for the isolated loopback sink. Select a protected relay, TLS mode and authentication appropriate to the deployment before enabling recovery outside this fixture.

From the repository root, build and run with JDK 25 and Node.js 22 or later. Reserve loopback port 18848 for the Search Server, or set `EGOTHOR_WITNESS_PORT` to an unused port. The runner stops the Search Server and closes its SMTP listener when it finishes.

```bash
./gradlew --no-daemon :egothor-server:installDist
node --test docs/search-server/examples/tests/integration/policy-witness.test.mjs
```

The runner compares the public response shape for an unknown username and an eligible account, then checks the corresponding SMTP message counts. It extracts the synthetic recovery code from the accepted message in memory, confirms it, and submits the returned password transaction token to complete the reset. The original password is rejected and the new password works with the existing TOTP factor. The runner checks that confirmation issued no browser cookie and prints only the outcome fields shown below.

```console
# recovery without relay HTTP=503 code=RECOVERY_REQUEST_UNAVAILABLE
# recovery capability HTTP=200 selfServiceRequest=true
# unknown recovery username HTTP=202 relaySubmissions=0
# eligible recovery username HTTP=202 relaySubmissions=1
# recovery confirmation HTTP=200 totpRequired=false cookieIssued=false
# password reset HTTP=200 status=PASSWORD_RESET totpPendingRebind=false
# recovery secret replay HTTP=422
# old password login HTTP=401
# new password and existing TOTP login HTTP=200 subjectMatches=true
```

The integration test exited with status 0. The evidence covers relay submission, single-use confirmation, password reset and subsequent sign-in. It leaves production relay TLS, SMTP authentication, delivery to a mailbox and TOTP rebind outside the observed scenario. The public `202` remains a generic acknowledgement. Use the relay's protected operational reports for delivery investigation.

## Confirm and complete

Both administrator-issued and successfully delivered self-service secrets use the same public completion routes. The recovering user submits the **local username** and secret to `confirm`; a subject ID is not a public recovery selector. Successful confirmation consumes the recovery secret and returns a constrained password token, plus a separate TOTP token only if rebind was required. Both expire with the recovery record. Confirmation does not set a browser cookie or create an ordinary authenticated session.

```http
POST /v1/auth/recovery:confirm HTTP/1.1
Content-Type: application/json

{"username":"reader","recoverySecret":"<ONE_TIME_SECRET>"}
```

```json
{"status":"CONFIRMED","passwordRecoveryToken":"<PASSWORD_TRANSACTION_TOKEN>","totpRecoveryToken":"<TOTP_TRANSACTION_TOKEN>","expiresAt":"<UTC_INSTANT>","totpRequired":true}
```

The JSON response above is an **illustrative redacted shape**, not observed output. Without TOTP rebind, `totpRecoveryToken` is omitted and `totpRequired` is `false`. The recovery secret itself is not echoed. Unknown, expired, replaced, consumed, mismatched, or disabled-account recovery fails closed with `422 RECOVERY_SECRET_INVALID`. A malformed request, duplicate JSON field, or supplied `subjectId` is rejected as `400`. Confirmation consumes the original recovery secret; a replay cannot request another set of transaction tokens. Keep the returned tokens until their intended steps complete and do not treat confirmation as a durable login.

Complete the password step first:

```http
POST /v1/auth/recovery:complete-password HTTP/1.1
Content-Type: application/json

{"passwordRecoveryToken":"<PASSWORD_TRANSACTION_TOKEN>","newPassword":"<NEW_PASSWORD>"}
```

The successful `200` response has `{"status":"PASSWORD_RESET","totpPendingRebind":true}` when a TOTP rebind was requested. The password token is consumed. The new password is stored through the existing local password-verifier policy; the response never echoes it. A replay, expired token, or invalid transaction returns `422`; a `subjectId` field is rejected as `400`. The API accepts a password of at most 256 JSON characters, while the credential policy may reject an over-limit UTF-8 byte sequence with `422 STORE_REJECTED`.

If `totpPendingRebind` is true, complete the TOTP step **after** password reset:

```http
POST /v1/auth/recovery:complete-totp HTTP/1.1
Content-Type: application/json

{"totpRecoveryToken":"<TOTP_TRANSACTION_TOKEN>"}
```

Calling it before password completion returns `422 RECOVERY_SEQUENCE_INVALID`. On success, the server imports a newly generated 16-byte seed into the configured secret provider, stores only its reference in the local credential, and returns `status: "TOTP_REBOUND"`, `totpPendingRebind: false`, `totpSecretRef`, and a **one-time** `totpProvisioningSecret`. The response is sensitive; enroll the new authenticator through the organization's controlled process and discard the plaintext seed after successful provisioning. An unsupported provider returns `422 RECOVERY_TOTP_UNSUPPORTED`. An ordinary login while the credential remains pending rebind fails closed. After completion, establish a **fresh** local login and verify the new password and TOTP according to the configured authentication policy; recovery tokens cannot be used in `Authorization: Bearer`.

## State, disclosure, and failure table

| Situation | HTTP outcome | Safe client/operator action |
| --- | --- | --- |
| Administrator missing required identity permission | Hidden `404` after authentication | Check the actor's current role-derived session; do not probe target existence. |
| Unknown/disabled target, absent contact, absent local credential, or forbidden administrator target during issue | `404` for denial or `422` with bounded reason for service rejection | Use authorized identity and recovery-state inventory; do not expose target information to a lower-authority caller. |
| Issue validity outside 1–60 minutes or invalid contact value | `422 STORE_REJECTED`; wrong JSON type/duplicate field is `400` | Correct the request; do not retry an identical body. |
| Public request accepted | `202 ACCEPTED` | Give the user a neutral message; never claim an account exists or delivery occurred. |
| Public request globally unavailable | `503 RECOVERY_REQUEST_UNAVAILABLE` | Check provider configuration and relay health through protected operations, not public response detail. |
| Invalid/expired/replayed secret or purpose-limited token | `422 RECOVERY_SECRET_INVALID` | Start a new governed recovery; do not convert the token into a session or loosen validation. |
| TOTP completion attempted before password reset | `422 RECOVERY_SEQUENCE_INVALID` | Complete the password transaction first while tokens remain valid. |

The durable identity repository holds a bounded recovery record and salted verifier material. The administrator issue response and the public confirmation/TOTP completion responses carry plaintext secret material **once**; application clients must keep it out of analytics, support bundles, browser storage, logs, and screenshots. Recovery and rejection operations emit security-administration audit events with bounded metadata. Deterministic HTTP tests check that the secret, transaction tokens, password, and contact do not appear in those event strings. **Administrator audit events may contain the actor and target subject IDs**; anonymous recovery events use `anonymous` and a hidden target instead. Protect audit access accordingly. The event-redaction test is not a statement that every downstream mail relay, proxy, browser, or operator procedure has the same properties. A lost issue response cannot be reconstructed from the repository; invalidate and reissue under governance, then verify the redacted state.

**Implementation trail:** bundled `egothor-t16-openapi.yaml`; `EgothorHttpApi.register`; `ServiceBackedHttpApplicationFacade` recovery parsers and response mapping; `LocalAccountRecoveryService`, `LocalAccountRecoveryRecord`, `RecoveryRequestThrottle`, and `RecoveryDeliveryProviderFactory`; `ServerConfigurationLoader`; deterministic recovery cases in `HttpTransportServiceTest` and identity-service tests. The request examples are source-checked templates; a deployment-specific end-to-end mail and multi-subject transcript remains open D4 evidence.

# External identity bindings and enrollment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## The trust boundary

The deployment's trusted authentication component verifies the original credential and passes normalized evidence to the Search Server. An external binding links that evidence to a local subject. The subject's effective permissions and the target index's policies still determine what a session can do. Treat stable external identifiers, evidence fingerprints and subject hashes as sensitive integration metadata. Keep raw tokens, assertions, certificate bodies and claim dumps out of the administrative API.

Use a direct binding when an administrator has independently verified the intended identity and local account. Enrollment policies govern **unknown** external evidence at authentication time. An existing binding has its own lifecycle. Disabling an enrollment policy stops its use for new enrollment decisions and approval. To revoke access, review matching enrollment policies and any other eligible mappings before disabling the mapping. A new sign-in can enter enrollment again if no enabled mapping matches. A matching automatic policy may then provision a replacement binding. Check new sign-in separately from an existing browser session, whose restoration rechecks the original mapping.

```mermaid
flowchart TB
    A[Trusted component verifies external identity] --> B{Existing binding matches}
    B -->|Yes| C[Resolve local subject and evaluate session]
    B -->|Unknown evidence| D{Enrollment decision}
    D -->|Deny| E[No session]
    D -->|Pending| F[Record enrollment for review]
    D -->|Automatic low provisioning| G[Persist local binding]
    F -->|Approve| G
    G --> C
```

*Figure 1. An automatic decision can continue the current authentication. After manual approval, the subject must authenticate again. Downstream session and index checks still apply.*

## Registered administration routes

Every row requires an effective `SECURITY_ADMIN` or `SERVER_ADMIN` permission. A missing or invalid session returns `401`. The service maps an administrator permission denial to a hidden `404`. Request decoding or validation can reject malformed input before the service resolves an operation. Semantic rejection uses `422` and a bounded error envelope.

| Method and path | Request | Success |
| --- | --- | --- |
| `GET /v1/security/external-bindings` | No body | `200`, `bindings` |
| `POST /v1/security/external-bindings` | `subjectId` and evidence fields | `201`, safe binding |
| `POST /v1/security/external-bindings:update` | `mappingId`, `subjectId` and replacement evidence | `200`, updated binding |
| `POST /v1/security/external-bindings:disable` | `mappingId` | `200`, disabled binding |
| `GET /v1/security/external-enrollment-policies` | Optional `limit` | `200`, policy summaries |
| `POST /v1/security/external-enrollment-policies` | Complete policy body | `201`, stored policy |
| `POST /v1/security/external-enrollment-policies:update` | Complete policy body | `200`, stored policy |
| `POST /v1/security/external-enrollment-policies:disable` | `policyId` | `200`, disabled policy |
| `GET /v1/security/external-enrollments` | Optional `limit` | `200`, enrollment summaries with lifecycle states |
| `POST /v1/security/external-enrollments:approve` | `enrollmentId`, optional `subjectId` | `200`, approved enrollment |
| `POST /v1/security/external-enrollments:reject` | `enrollmentId` | `200`, rejected enrollment |
| `POST /v1/security/external-enrollments:expire` | `enrollmentId` | `200`, expired enrollment |
| `POST /v1/security/external-enrollments:simulate` | Evidence fields | `200`, simulation decision |

Binding mutations return `status`, `affectedCount` and a safe `binding` summary. Its fields include mapping, provider and subject IDs, enabled state, binding mode, evidence kind and schema, evidence and certificate fingerprints, verification actor and time, and optional expiry. Enrollment operations return `status`, `reason`, `affectedCount`, `policies` and `enrollments`, with a `simulation` object on simulation. Policy and enrollment inventories accept limits of 1–100 with a default of 20. The facade truncates the arrays after obtaining the summaries, so use array length for the number of items returned. These inventories have no offset or cursor. The binding list has no corresponding limit parameter.

## Manage an explicit binding

The examples are source-checked templates with synthetic IDs. Use a protected administrator client and substitute data from the configured provider and your verified local account.

```http
POST /v1/security/external-bindings HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"subjectId":"sub-aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa",
 "providerId":"trusted-proxy-mtls",
 "certificateFingerprintSha256":"sha256:0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"}
```

This convenience form supplies the certificate fingerprint as the stable external subject, proof fingerprint and certificate summary unless explicit fields override those defaults. The parser defaults the evidence kind and schema to `MTLS_CLIENT_CERTIFICATE` and `egothor-trusted-proxy-mtls-v1`, the audience to `egothor-server` and the verification component to `trusted-reverse-proxy`. It defaults `observedAt` to server time and the challenge status to `CERTIFICATE_VERIFIED`. For other provider types, use the actual normalized evidence fields and identifiers from the configured verification component. The defaults are convenience values for an administrator request. Trust in live authentication evidence comes from the configured transport and provider.

A successful create returns HTTP `201`. Record the returned `mappingId` and read the inventory to confirm the intended provider, subject and fingerprint. To rotate evidence, send the complete new evidence and the subject and mapping IDs to `:update`. To revoke the mapping, send `{"mappingId":"<MAPPING_ID>"}` to `:disable` and confirm `enabled: false`. Use a separate administrator session for these checks.

## Match a policy and evaluate its result

A policy matches normalized evidence by provider ID, evidence kind and schema. Any configured issuer, audience, verification component, trust anchor and certificate summary must also match. Disabled policies are excluded from matching. `ANY` accepts any external subject that passes these selectors. `EXACT_SUBJECT_HASH` adds equality with the implementation's evidence-derived subject hash. Claim names are summary metadata. Two matching policies produce `DENY` with `AMBIGUOUS_POLICY`, even when one uses exact subject matching. Keep selectors disjoint.

The subject hash is SHA-256 over four UTF-8 fields separated by one line feed, with no trailing separator. The fields are `egothor-external-enrollment-subject-hash-v1`, the provider ID, the evidence kind ID and the normalized stable external subject ID. The representation is `sha256:` followed by lowercase hexadecimal. For a reviewed pending enrollment, use its returned `externalSubjectHash` to avoid independently reconstructing a normalized identifier. The hash identifies the subject within that evidence namespace. It differs from the certificate fingerprint and the evidence fingerprint.

| Mode | Result for unknown matching evidence |
| --- | --- |
| `DISABLED` | No enrollment. |
| `PENDING_APPROVAL` | Record or update an enrollment for review. The current authentication attempt obtains no session through this decision. |
| `AUTO_CREATE_LOW` | Create an enabled low subject and its mapping. |
| `AUTO_BIND_EXISTING_LOW` | Require exact subject hash matching and an eligible configured target. If the target is ineligible, `fallbackToPending` selects pending instead of denial. |

Non-disabled modes enforce a `PUBLIC` clearance at rank 0, `LOW` integrity at rank 0 and empty default compartments, group IDs and role IDs. An existing target for low binding must be enabled, have the same default security domain and meet those same posture requirements. The policy's pending lifetime is 1–10,080 minutes and defaults to 1,440. Repeated evidence for the same pending key updates the last-seen time and attempt count while preserving its original expiry.

The create and update routes both store a full replacement by `policyId`. They preserve original creation metadata on replacement. Before sending either request, compare all intended selectors and defaults with inventory, since omitting an optional field can restore its parser default. This is a minimal template for a configured mTLS provider.

```http
POST /v1/security/external-enrollment-policies HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_CREDENTIAL>
Content-Type: application/json

{"policyId":"review-external-readers","mode":"PENDING_APPROVAL",
 "providerId":"trusted-proxy-mtls","providerKindId":"trusted-proxy-mtls",
 "matchMode":"ANY","pendingTtlMinutes":60}
```

Expect HTTP `201` with the effective policy in `policies`. Select `ANY` only for a provider and set of selectors whose entire matching population should be eligible for review. Next submit the intended synthetic evidence fields to `:simulate`, for example the binding template above without `subjectId`. Inspect `simulation.decision`, `reason`, `policyId` and the posture fields. A `200` with `decision: "DENY"` is a successfully computed simulation. Simulation creates no subject, mapping, pending record or session. Test real authentication separately through the trusted component.

## Review and decide

1. Read the enrollment inventory and select the intended `enrollmentId`. Review the associated policy, provider, evidence fingerprint and subject hash using your independent identity verification process. Check `state` and `expiresAt` together. An elapsed deadline prevents approval even when the stored state still reads `PENDING`.
2. To approve and create a low subject, submit `{"enrollmentId":"<ENROLLMENT_ID>"}` to `:approve` under an enabled `PENDING_APPROVAL` policy. To bind an eligible existing low subject, include its `subjectId`. Approval uses the current enabled policy and publishes the mapping and updated record together in the identity repository.
3. To reject or expire an enrollment, submit the same ID to `:reject` or `:expire`. These decisions act on pending records. They are separate from disabling a binding. Review the returned state, decision time and actor and confirm the result in inventory before repeating a decision after a lost response.

An approval response reports the enrollment state. Verify the resulting mapping in binding inventory before asking the subject to authenticate again. The mapping created by manual approval stores no issuer or audience in its evidence summary. Check sign-in explicitly if the provider descriptor requires the mapping's issuer or audience to equal the value in live evidence. For production acceptance, check intended subject resolution, rejection of the original browser session after mapping revocation, the outcome of a fresh sign-in, and the index authority of the resulting session. The examples here are templates. The HTTP tests assert administrative statuses, malformed request rejection and redaction, while the enrollment tests cover policy evaluation and identity publication.

**Implementation trail:** `egothor-t16-openapi.yaml`, `EgothorHttpApi`, `ServiceBackedHttpApplicationFacade`, `ExternalIdentityBindingAdministrationService`, `ExternalEnrollmentService`, and the corresponding HTTP and identity tests.

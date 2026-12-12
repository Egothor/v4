# Configure index confidentiality and integrity

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

This sequence configures the **index-level** control point. Source objects in the document server have a separate policy boundary. The commands below are **request templates checked against the current route handlers and JSON parsers**, not an observed end-to-end transcript for a specific deployment. Substitute safe synthetic IDs first; capture actual HTTP status, safe response code, and audit correlation ID during an installation rehearsal. Successful security mutations return HTTP 200; an authorization failure may be presented as a hidden 404.

## 1. Establish the subject's maximum label

The identity subject's maximum clearance and integrity metadata must be set before relying on its active session attributes. Assume `sub-analyst` already exists through the supported subject-creation route. A freshly authenticated API-key session normally activates the subject's maximum label and compartments, subject to any matching session-assurance policy that narrows them. Use a second, deliberately lower-cleared subject for a denial test.

The bootstrap root subject starts at `TOP_SECRET` rank 100 and `HIGH` integrity rank 100 but has **no compartments**. Before enabling an `ALPHA`-required index policy, add `ALPHA` to that administrative subject, preserving its existing labels and ranks, then authenticate a fresh administrative request. Otherwise the administrator can lock its own subsequent index-security operations out at the compartment check:

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"subjectId":"<ROOT_SUBJECT_ID>","maxClearanceLabel":"TOP_SECRET","maxClearanceRank":100,"compartments":["ALPHA"],"integrityLabel":"HIGH","integrityRank":100}' \
  http://127.0.0.1:8080/v1/security/subjects:update-security
~~~

If the root subject has already been customized, preserve its actual identity and maximum values. An assurance policy can still narrow active compartments; verify the new session before continuing.

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"subjectId":"sub-analyst","maxClearanceLabel":"SECRET","maxClearanceRank":4,"compartments":["ALPHA"],"integrityLabel":"APPROVED","integrityRank":3}' \
  http://127.0.0.1:8080/v1/security/subjects:update-security
~~~

The label and rank are both explicit. A server-side session must still select allowable active attributes and satisfy its authentication assurance. Do not copy a privileged token into shared shell history or published evidence.

## 2. Register the index's level order

The confidentiality and integrity registries establish the ranks against which named labels are validated. Both registries require an enabled `ANONYMOUS` level at rank 0. A newly created standard index has `PUBLIC` confidentiality rank 1 and `REVIEWED` integrity rank 1; retain those existing descriptor entries when replacing a registry. Here the two orders are intentionally small for demonstration:

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","confidentialityLevels":[{"levelId":"ANONYMOUS","rank":0,"enabled":true},{"levelId":"PUBLIC","rank":1,"enabled":true},{"levelId":"SECRET","rank":4,"enabled":true},{"levelId":"TOP_SECRET","rank":100,"enabled":true}],"integrityLevels":[{"levelId":"ANONYMOUS","rank":0,"enabled":true},{"levelId":"REVIEWED","rank":1,"enabled":true},{"levelId":"APPROVED","rank":3,"enabled":true},{"levelId":"HIGH","rank":100,"enabled":true}]}' \
  http://127.0.0.1:8080/v1/security/indexes:update-level-registries
~~~

Registry replacement is a security mutation. Verify every existing descriptor and policy reference before changing an established index. An unregistered or disabled level is not a convenient way to bypass a denied operation.

## 3. Apply the confidentiality rule

This example makes the index `SECRET` rank 4 with compartment `ALPHA`. Read access requires the active session to dominate the index rank and have the required compartment. The selected [`NO_WRITE_DOWN` rule](security-model.md#confidentiality-belllapadula-style-rules) additionally requires trusted **source classification evidence** for a write. A source above the target index rank is rejected. The current HTTP paths provide no source classification rank, so enabling this example on an HTTP ingest target also denies ordinary and backend-owned source writes. Use the example on a disposable index to verify that outcome.

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","classificationLevel":"SECRET","classificationRank":4,"compartments":["ALPHA"],"policy":{"enabled":true,"readRule":"NO_READ_UP","writeRule":"NO_WRITE_DOWN","compartmentRule":"REQUIRE_ALL","compartments":["ALPHA"]}}' \
  http://127.0.0.1:8080/v1/security/indexes:update-confidentiality
~~~

The descriptor and policy are both updated by this route. The JSON parser defaults the nested policy label and rank from the descriptor, but **does not copy compartments**. The nested `policy.compartments` array must explicitly contain `ALPHA`; otherwise this example would not enforce the intended compartment requirement. Inspect the returned safe index summary after mutation.

## 4. Apply the integrity and ingest rule

This example selects the profile emitted by backend-owned source indexing and requires a trusted ingest context. Ordinary HTTP writes have no ingest profile. The confidentiality rule from step 3 still rejects both write paths because the source rank is absent. The example selects Biba-style `NO_READ_DOWN` and `NO_WRITE_UP`. An active subject below rank 3 cannot write to this rank-3 index; an active rank-3 subject reading a lower-rank index would fail `NO_READ_DOWN` when that index applies the rule.

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","integrityLevel":"APPROVED","integrityRank":3,"trustedIngestRequired":true,"allowedIngestProfiles":["document-server-index-from-source"],"policy":{"enabled":true,"readRule":"NO_READ_DOWN","writeRule":"NO_WRITE_UP","trustedIngestRequired":true,"allowedIngestProfiles":["document-server-index-from-source"]}}' \
  http://127.0.0.1:8080/v1/security/indexes:update-integrity
~~~

Both top-level descriptor and nested policy carry the trust requirement; the parser does not infer a nested `trustedIngestRequired` value from the top-level field. If a later mutation omits the required trust signal or selects another profile, expect a denial. The index label alone does not establish that source documents were correctly classified upstream.

## 5. Restrict accepted authentication

An ACL grant is insufficient when the session's provider, authentication method, assurance, or MFA posture does not satisfy the index. The current Bearer API-key transport supplies provider ID `api-key` and method `API_KEY`, but its authorization authentication context does **not** supply positive assurance rank or verified production-provider eligibility. The following sample restricts only the two attributes this path can currently satisfy:

~~~bash
curl -fsS -X POST \
  -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","allowedProviderIds":["api-key"],"allowedAuthenticationMethods":["API_KEY"],"minimumAssuranceRank":0,"requireMfa":false,"allowDevelopmentProviders":false,"requireProductionEligibleProvider":false,"rejectPublicProviders":false,"serviceOnly":false}' \
  http://127.0.0.1:8080/v1/security/indexes:update-accepted-authentication
~~~

Use the provider ID and evidence metadata from the actual deployment, not an assumed name copied from this sample. Setting `minimumAssuranceRank` above 0 or `requireProductionEligibleProvider` to `true` for the present API-key path would deny **all** later index operations by those sessions, including root `INDEX_CONFIGURE_SECURITY`. Validate a different authentication transport and its propagated context before enabling those stronger predicates. The accepted-authentication check runs before index resource access and can deny an otherwise privileged subject.

## 6. Verify effective state and both outcomes

~~~bash
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/security/indexes
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/security/subjects
~~~

Confirm the index's level registry, confidentiality and integrity **descriptor** summaries, policy enablement and rule names, accepted-authentication settings, owner, and ACL. The inventory is a partial projection: it omits nested policy compartments, labels/ranks, trusted-ingest fields, and conflict class/group, so it cannot by itself prove every submitted policy operand. Retain the approved request and use controlled configuration inspection where exact nested values must be attested. Then run one authorized search using a subject whose **active** attributes pass all checks, and one search with a deliberately under-cleared or wrong-compartment subject. The bootstrap root's `HIGH` rank 100 is intentionally **too high to read** this `APPROVED` rank-3 index under `NO_READ_DOWN`; use a correctly labeled analyst session for the positive search. Record the safe status, reason code, and audit correlation ID. A successful rank check is only an intermediate result: accepted authentication, conflict assignment, index state, and discretionary permission must also pass.

| Test input | Expected index-policy result | Next check |
| --- | --- | --- |
| Active clearance rank 4, `ALPHA`, integrity rank 3, accepted API key | Label and compartment tests pass for a rank-4 `ALPHA` read. | Index state, conflict, ACL/role grant, audit. |
| Active clearance rank 2, `ALPHA` | `NO_READ_UP` denies rank-4 index read. | Confirm no hidden index details leak in response. |
| Active clearance rank 4, missing `ALPHA` | `REQUIRE_ALL` denies read. | Confirm safe denial audit. |
| Source classification missing on write | `NO_WRITE_DOWN` denies the write. | Current HTTP write paths have no supported source-rank input. Review the [executed write scenario and source classification boundary](multi-subject-policy-witness.md#source-classification-boundary). |
| Active integrity rank 2 on write | `NO_WRITE_UP` denies rank-3 index write. | Review subject trust/ingest profile separately. |

These are policy expectations, not HTTP response transcripts. The response may use an existence-hiding 404, and a request that fails earlier authentication or index-state checks may never reach the named rule. Keep the low-cleared test identity separate from administrative credentials.

**Source trail:** `EgothorHttpApi` security routes, `ServiceBackedHttpApplicationFacade` request parsers, `SecurityAdministrationService`, `IndexAuthorizationService`, and current authorization tests. No certification or universal noninterference claim follows from enabling these controls.

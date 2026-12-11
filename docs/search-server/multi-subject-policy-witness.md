# Verify search policy with three subjects

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
</div>

## Run the standalone witness

The **standalone local policy witness** starts the installed Search Server in `PRODUCTION` mode with `REQUIRED` access control, bound to `127.0.0.1:18848`. It bootstraps a new state directory under `build/policy-witness-*`, creates three synthetic subjects and stops the server before adding local password and TOTP credentials through the launcher. It restarts with the same state and keyring password. Credentials and cookies remain in the runner process. The state directory remains available for local inspection after the test stops its server.

Use JDK 25 and Node.js 22 or later. From the repository root, build the server and run the [integration test](examples/tests/integration/policy-witness.test.mjs):

```bash
./gradlew --no-daemon :egothor-server:installDist
node --test docs/search-server/examples/tests/integration/policy-witness.test.mjs
```

Reserve the selected port exclusively for this run. Set `EGOTHOR_WITNESS_PORT` to another unused loopback port if the default is occupied. The runner checks port availability before each start and rejects HTTP redirects. Exit code 0 means the test assertions passed. An unexpected HTTP status or audit result fails the test at the relevant step. Each run starts with fresh state.

## Policy and authority in the fixture

Each subject receives the same `witness-reader` role with `INDEX_SEARCH_DIRECT`. Each index grants the same subjects both `INDEX_SEARCH` and `INDEX_READ_METADATA` through its ACL. The first grant permits direct search at the target, and the second permits disclosure of hit metadata. Every index contains one synthetic document whose body is `witness`. The bootstrap administrator indexes that document before enabling the restrictive policies.

| Subject | Active confidentiality | Active integrity | Initial conflict assignment |
| --- | --- | --- | --- |
| `approved` | `SECRET`, rank 4 | `APPROVED`, rank 3 | None |
| `under-cleared` | `PUBLIC`, rank 1 | `APPROVED`, rank 3 | None |
| `higher-integrity` | `SECRET`, rank 4 | `HIGH`, rank 100 | None |

The fixture gives the subjects no compartments and applies no session assurance reduction. On `idx-policy-witness`, Bell–LaPadula `NO_READ_UP` permits a read only when the subject's active confidentiality rank is at least the index's rank of 4. Biba `NO_READ_DOWN` permits a read only when the subject's integrity rank is at most the index's rank of 3. Both conditions must hold. The write rules are set to `WRITE_DISABLED` after seeding the document. The two other indexes retain their default confidentiality and integrity policies and use distinct groups `alpha` and `beta` in the same conflict class, `clients`.

The test signs in each subject with `POST /v1/auth/local:login`, using its password and a current TOTP code. It retains the issued session cookie and uses the loopback origin on its POST requests. To reproduce an individual request in a client that already holds the appropriate session, use this shape:

```http
POST /v1/indexes/idx-policy-witness/search HTTP/1.1
Host: 127.0.0.1:18848
Origin: http://127.0.0.1:18848
Cookie: <SESSION_COOKIE>
Content-Type: application/json

{"query":"witness","defaultField":"body","offset":0,"limit":1}
```

## Decision sequence and observed output

| Request in execution order | Deciding fixture condition | Observed |
| --- | --- | --- |
| Approved subject searches the label-controlled index | Both rank checks pass | `200`, one hit |
| Under-cleared subject searches the same index | Confidentiality 1 is below 4. Integrity still passes | `404 UNAUTHORIZED` |
| Higher-integrity subject searches the same index | Confidentiality passes. Integrity 100 is above 3 | `404 UNAUTHORIZED` |
| Under-cleared subject searches the absent control | The index ID has no record | `404 UNAUTHORIZED` |
| Approved subject searches Alpha, then Beta | Its session first acquires Alpha for `clients` | Alpha `200`, Beta `404 UNAUTHORIZED` |
| Under-cleared subject searches Beta, then Alpha | Its separate session first acquires Beta for `clients` | Beta `200`, Alpha `404 UNAUTHORIZED` |

The runner printed these application lines in the documented run:

```console
# approved HTTP=200 hits=1
# confidentiality HTTP=404 code=UNAUTHORIZED
# integrity HTTP=404 code=UNAUTHORIZED
# absent HTTP=404 code=UNAUTHORIZED
# first-alpha HTTP=200 hits=1
# same-session-beta HTTP=404 code=UNAUTHORIZED
# independent-beta HTTP=200 hits=1
# independent-session-alpha HTTP=404 code=UNAUTHORIZED
```

The implementation returns the same public denial status and code for both label decisions and the absent index. The test compares the stable error fields separately from per-request identifiers. It makes no claim about timing equivalence. The conflict outcome applies to the live browser session used for the search. Use a separate authenticated session for each independent sequence and keep the query, grants and target settings fixed if you want to isolate a different policy check.

## Index writes and independent readback

The same test creates two additional open physical indexes and grants both `INDEX_ADD_DOCUMENT` and `INDEX_UPDATE_DOCUMENT` to the same subjects alongside the existing search and metadata ACLs. The browser requests use the same local sessions and origin as the search case. The administrator first leaves the write policies disabled, then enables one policy per target so an earlier confidentiality decision cannot mask the integrity check.

| Target | Policy enabled for the test | Write requests |
| --- | --- | --- |
| `idx-write-integrity` | `HIGH` integrity at rank 100 with `NO_WRITE_UP`, `READ_UNRESTRICTED`, and no required ingest profile | The rank-3 subject can write before the rule is enabled. After activation it is denied, while the rank-100 subject can still write. |
| `idx-write-confidentiality` | `PUBLIC` classification at rank 1 with `NO_WRITE_DOWN`, `NO_READ_UP` and `IGNORE` for compartments | The rank-100 integrity subject can write before activation. After activation the same subject is denied because the ordinary write request supplies no source confidentiality rank. Its own `SECRET` clearance supplies no source classification. |

Each write uses a distinct key and the same distinct token as its searchable body. This representative request is the accepted Biba case, sent by the rank-100 subject after the policy change:

```http
POST /v1/indexes/idx-write-integrity/documents:put HTTP/1.1
Host: 127.0.0.1:18848
Origin: http://127.0.0.1:18848
Cookie: <SESSION_COOKIE>
Content-Type: application/json

{"externalId":"acceptedbiba","documentKey":"acceptedbiba",
 "fields":[{"name":"body","type":"TEXT","value":"acceptedbiba"}]}
```

The runner uses the rank-100 subject to search independently for each marker. Readback verifies that the accepted writes are searchable and the two rejected markers are absent.

```console
# beforeintegrity HTTP=202 accepted=1 failed=0
# beforeconfidentiality HTTP=202 accepted=1 failed=0
# rejectedbiba HTTP=404 code=INDEX_UNAVAILABLE
# acceptedbiba HTTP=202 accepted=1 failed=0
# rejectedmissinglabel HTTP=404 code=INDEX_UNAVAILABLE
# readback beforeintegrity HTTP=200 hits=1
# readback acceptedbiba HTTP=200 hits=1
# readback rejectedbiba HTTP=200 hits=0
# readback beforeconfidentiality HTTP=200 hits=1
# readback rejectedmissinglabel HTTP=200 hits=0
# audit HTTP=200 diagnostic=VALID verified=150
```

## Source classification boundary

`NO_WRITE_DOWN` compares the source classification rank with the target index rank. Both ordinary HTTP mutation and backend-owned source indexing construct trust contexts with an absent source classification rank. Backend-owned indexing adds the trusted ingest profile `document-server-index-from-source`. That profile carries no source rank. The source-backed HTTP handler checks target write authority before invoking the Document Store. With this BLP rule enabled, target preflight denies the request before a source disclosure decision is needed. The Document Store has its own authorization policy for requests it receives. A caller has no supported JSON field or header for providing it. Plan any source-label handoff as an explicit trust integration before relying on classified ingest through this rule.

The existing evaluator test `IndexAuthorizationServiceTest.bellLaPadulaWriteRules` exercises both sides when a rank is supplied internally. For target rank 2, source rank 1 passes and source rank 3 yields `BLP_WRITE_DENIED`. This test passed alongside `bibaReadAndWriteRules`. The test evidence establishes evaluator behavior with supplied inputs, while the HTTP transcript establishes behavior through current runtime wiring.

```bash
./gradlew --no-daemon :egothor-server:test \
  --tests org.egothor.server.internal.authorization.IndexAuthorizationServiceTest.bellLaPadulaWriteRules \
  --tests org.egothor.server.internal.authorization.IndexAuthorizationServiceTest.bibaReadAndWriteRules
```

## Audit and acceptance scope

The audit query returned HTTP `200` with `chainDiagnostic: "VALID"` and 150 verified events in the executed run. The test checks for the three browser login summaries through the audit API. The chain result applies to the events retained by this local configuration. It does not establish that the server logged each decision at the search or mutation preflight boundaries. The reader contract and its evidence limits are described in [Audit event inspection](audit-events-api.md).

For source disclosure, external provider acceptance and installation-specific audit retention, use the [regulated deployment worksheet](acceptance-and-assurance.md).

# Validate a restored document service

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

Use these acceptance checks for a source-enabled deployment after a coherent capture and isolated restore. [Choose the recovery plan](backup-and-restore.md#choose-the-recovery-plan) before capture. Before admitting traffic, collect evidence for every check below, including current and historical reads and separate evidence from each audit owner.

## The acceptance boundary

```mermaid
flowchart LR
    B[Protected backup set] --> R[Isolated restore]
    R --> H[Current and historical source reads]
    R --> P[Distinct-subject policy decisions]
    R --> I[Index reopen, query, result cards]
    R --> A[Source audit continuity]
    R --> C[Backend audit-chain verification]
    H --> Z[Recovery acceptance record]
    P --> Z
    I --> Z
    A --> Z
    C --> Z
```

*Figure 1 — Five independent observations of one restore.* An `OPENED` index and a `MATERIALIZED` card do not establish retained historical source bytes. A valid backend audit chain does not authenticate the document server's separate source JSONL. Each branch has its own owner and failure mode.

| Check | Protected object or state | Positive observation | Negative or integrity observation |
| --- | --- | --- | --- |
| Current and historical read | Selected item, item version, file version, and sealed payload | Both expected byte fingerprints match after restore. | Wrong version or missing segment cannot be treated as an empty successful read. |
| Object authorization | Durable source labels and verified token claims | Matching subject with matching operation scope can read. | Lower confidentiality, missing compartment, wrong integrity, and wrong operation scope have distinct closed outcomes. |
| Search path | Backend index and `ds:` result-card mapping | Reopened query and authorized cards match the pre-copy inventory. | A hit without a card is a separate failure to investigate. |
| Source audit | Document-server JSONL volume | Pre-copy bytes are retained and new protected operations append records. | A missing/truncated prefix or malformed record rejects the copy; a matching prefix alone does not prove authenticity. |
| Backend audit | Backend `audit/segments/` and `audit/chain-state.json` under `egothor-state` | Authorized audit read reports `chainValid: true`, `chainDiagnostic: "VALID"`, and a nonzero verified event count. | A false chain result, unreadable store, or absent chain state requires investigation before acceptance. |

This procedure extends the bounded [service restore exercise](backup-and-restore.md#executed-isolated-service-restart-and-five-volume-restore). The isolated acceptance run exercised current and historical HTTP reads across a five-volume copy, a wrong-operation-scope denial, source-audit prefix continuity, backend audit-chain verification, reopened index search, and ten materialized cards. The shell snippets below are operator templates; the observed run used an equivalent temporary Node harness, whose safe output is recorded below. The [classified-source rehearsal](#observed-results-for-the-classified-witness) verifies distinct-subject object-label decisions over a separate restored copy. Qualification on the target filesystem remains open.

## Prepare a two-version witness before capture

Choose a **new synthetic** source key in the `default` domain. Record its two item-version IDs and fingerprints in protected recovery notes. Do not use a real customer document as a public test fixture. The document-server token must come from the backend's [token-issue route](backend-handoff.md#issue-a-bounded-source-token), after the acting subject's domain grant and current identity permissions have been reviewed. The stock `document-server-token.mjs` helper does **not** request `DOCUMENT_READ_HISTORICAL` or `DOCUMENT_LIST_VERSIONS`; a recovery witness needs those additional permissions in both the domain policy and issued token. A root API key alone is not a document-server bearer.

This request body is a template for an already authorized backend caller. The backend derives the subject, labels, policy fingerprint, and signing key; the client must not supply them:

```json
{
  "domainIds": ["default"],
  "permissions": [
    "DOCUMENT_STORE",
    "DOCUMENT_READ_CURRENT",
    "DOCUMENT_READ_HISTORICAL",
    "DOCUMENT_LIST_VERSIONS"
  ],
  "ttlSeconds": 300,
  "audience": "egothor-document-server",
  "reason": "isolated synthetic recovery witness"
}
```

Supply the backend API key from protected process custody; keep `set -x` disabled. For example, issue the token into a shell variable without printing the response body. The `jq` predicate rejects an unexpected status or empty bearer:

```bash
set -euo pipefail
set +x
backend_url=http://127.0.0.1:8443
document_url=http://127.0.0.1:8081
test -n "${EGOTHOR_ROOT_API_KEY:?backend credential required}"
source_token="$(curl --fail-with-body --silent --show-error \
  -H "Authorization: Bearer $EGOTHOR_ROOT_API_KEY" \
  -H 'Content-Type: application/json' \
  --data-binary '{"domainIds":["default"],"permissions":["DOCUMENT_STORE","DOCUMENT_READ_CURRENT","DOCUMENT_READ_HISTORICAL","DOCUMENT_LIST_VERSIONS"],"ttlSeconds":300,"audience":"egothor-document-server","reason":"isolated synthetic recovery witness"}' \
  "$backend_url/v1/document-server/tokens" \
  | jq -er 'select(.status == "SUCCESS" and .tokenType == "Bearer") | .accessToken | select(length > 0)')"
```

If the domain policy lacks any requested permission, issuance is denied. Review the current `GET /v1/document-server/domains/default/permission-policy` and replace it only through the authorized administration workflow, preserving unrelated grants. Do not change object labels or weaken policy to make a recovery test pass. The token lifetime is at most fifteen minutes in the baseline issuer; obtain a **fresh** token after restore rather than assuming a pre-copy bearer will remain valid.

Store two versions while the source service is still writable. The Base64 literals below are the synthetic UTF-8 bytes `alpha` and `bravo`; item and file version IDs are deliberately different. Both stores must return HTTP `201`, with `status: "SUCCEEDED"`, before the stopped-writer capture begins.

```bash
for version in 1 2; do
  if [ "$version" -eq 1 ]; then payload=YWxwaGE=; else payload=YnJhdm8=; fi
  curl --fail-with-body --silent --show-error \
    -H "Authorization: Bearer $source_token" \
    -H 'Content-Type: application/json' \
    -H "X-Request-Id: recovery-witness-store-$version" \
    --data-binary "{\"sourceKey\":\"synthetic/recovery-witness\",\"itemVersionId\":\"ivn-recovery-$version\",\"fileEntryId\":\"fle-recovery-main\",\"fileVersionId\":\"fvn-recovery-$version\",\"payloadBase64\":\"$payload\"}" \
    "$document_url/v1/documents/source-key" \
    | jq -e '{status,reason,authorityReason,authorizationReason,requestId}'
done
```

An equivalent direct HTTP client stored this two-version synthetic witness in the isolated compose service before the five-volume copy. Its selected current read returned `bravo`, its historical version-1 read returned `alpha`, and the version list contained both IDs, before and after the restore. The exact shell loop above remains a template rather than a transcript of the Node harness. A source store success is still separate from backend index publication. Use the existing [index-from-source workflow](backend-handoff.md#index-current-sources-under-two-authorities) and record its per-source `indexed` result if this synthetic witness must also be searchable.

## Read the witness after restore

Restart the isolated restored services with their matching key/provider custody material. Confirm both readiness paths, reopen the target index if needed, and issue a new source token with the same authorized subject and scopes. Use a private scratch directory (`umask 077`) for HTTP bodies; those bodies include Base64 source bytes and must follow the site's evidence-retention rule. Send the **same source key and file-entry ID** to the current and historical routes:

```bash
umask 077
scratch="$(mktemp -d)"
current_code="$(curl --silent --show-error -o "$scratch/current.json" -w '%{http_code}' \
  -H "Authorization: Bearer $source_token" -H 'Content-Type: application/json' \
  -H 'X-Request-Id: recovery-witness-current' \
  --data-binary '{"sourceKey":"synthetic/recovery-witness","fileEntryId":"fle-recovery-main"}' \
  "$document_url/v1/documents/source-key/current")"
historical_code="$(curl --silent --show-error -o "$scratch/historical.json" -w '%{http_code}' \
  -H "Authorization: Bearer $source_token" -H 'Content-Type: application/json' \
  -H 'X-Request-Id: recovery-witness-historical' \
  --data-binary '{"sourceKey":"synthetic/recovery-witness","versionId":"ivn-recovery-1","fileEntryId":"fle-recovery-main"}' \
  "$document_url/v1/documents/source-key/versions/read")"
test "$current_code" = 200
test "$historical_code" = 200
jq -e '.status == "SUCCEEDED" and .payloadBytes == 5' "$scratch/current.json" >/dev/null
jq -e '.status == "SUCCEEDED" and .payloadBytes == 5' "$scratch/historical.json" >/dev/null
current_hash="$(jq -er '.payloadBase64' "$scratch/current.json" | base64 --decode | sha256sum | cut -d' ' -f1)"
historical_hash="$(jq -er '.payloadBase64' "$scratch/historical.json" | base64 --decode | sha256sum | cut -d' ' -f1)"
test "$current_hash" = "$(printf bravo | sha256sum | cut -d' ' -f1)"
test "$historical_hash" = "$(printf alpha | sha256sum | cut -d' ' -f1)"
printf 'currentHttp=%s; historicalHttp=%s; currentBytesMatch=true; historicalBytesMatch=true\n' \
  "$current_code" "$historical_code"
```

The final line is the **expected output of the shell template**. An equivalent isolated HTTP client produced the observed result below. A `401` can mean missing/expired operation authority; a hidden `404` can mean absent or unauthorized source; `503` can mean audit or runtime unavailability. Do not collapse these into “data lost.” Query the restored index and require the expected materialization statuses separately. A same-byte result without correct authorization is also a failed recovery acceptance.

### Observed isolated five-volume extension

The extension used fresh isolated compose projects and a private `10.89.27.0/24` subnet. It first ran the shipped documentation-corpus smoke, added the two-version witness under a newly granted scope, verified it, stopped the services, exported all five named volumes, imported them into a separate project, reopened the index, and verified the same witness through the restored document-server HTTP port. It issued a new post-restore token; a token restricted to `DOCUMENT_READ_CURRENT` was then denied by the historical-read route. The source audit check compared the complete pre-copy UTF-8 JSONL prefix from the exported volume with the stopped restored volume and required additional complete lines. The backend audit read invoked its built-in chain verifier. The safe observed output was:

```text
freshPackagingSmoke=PASS
witnessVersionsStored=2
beforeRestoreCurrentHttp=200
beforeRestoreHistoricalHttp=200
beforeRestoreVersionCount=2
beforeRestoreCurrentBytesMatch=true
beforeRestoreHistoricalBytesMatch=true
beforeRestoreBackendAuditChain=VALID
beforeRestoreBackendAuditEvents=19
processRestartRegression=PASS
sourceAuditBeforeLines=737
copiedVolumes=5
restoredIndexOpen=OPENED
cardsAfterVolumeRestore=10
afterRestoreCurrentHttp=200
afterRestoreHistoricalHttp=200
afterRestoreVersionCount=2
afterRestoreCurrentBytesMatch=true
afterRestoreHistoricalBytesMatch=true
historicalWrongScopeHttp=401
afterRestoreBackendAuditChain=VALID
afterRestoreBackendAuditEvents=28
sourceAuditAfterLines=782
sourceAuditPrefixRetained=true
fiveVolumeRestoreRegression=PASS
```

The byte checks decoded Base64 and compared the full five-byte payloads, not merely `payloadBytes`. The ten cards were required to be `MATERIALIZED`, not merely ten search hits. The backend audit counts are verifier snapshots: the audit-read request itself may append a later event. The source-log count increase includes multiple operations from card materialization and witness reads; it is **not** a one-to-one count of the two historical requests. This run establishes a bounded local restore result, not a recovery-time target, malicious-audit-tampering test, external attestation, power-loss test, or policy decision under separate subjects.

## Re-evaluate policy with distinct subjects

Create or select separate synthetic backend subjects through the normal identity administration path. Their document-server tokens must be **issued separately**, each from its own authenticated backend session and matching domain grant. Reusing the authorized subject's bearer with a changed request header does not test subject isolation: the document server uses the signed token claims. The current source-key route profile applies BLP `NO_READ_UP`, `REQUIRE_ALL` compartments, and Biba `SAME_LEVEL_READ` to stored item, selected version, and selected file labels.

| Subject/token against a `TOP_SECRET` rank 4, `finance` + `legal`, `HIGH` rank 3 witness | Expected current-read HTTP | Why |
| --- | ---: | --- |
| Matching ranks and both compartments; `DOCUMENT_READ_CURRENT` | `200` | Operation scope and all object-label tests pass. |
| `SECRET` rank 3, both compartments, `HIGH` rank 3 | `404` | BLP no-read-up hides the object. |
| `TOP_SECRET` rank 4, only `finance`, `HIGH` rank 3 | `404` | Required `legal` compartment is absent. |
| `TOP_SECRET` rank 4, both compartments, `STANDARD` rank 2 | `404` | Biba same-level read fails. |
| Matching labels, only `DOCUMENT_READ_METADATA` | `401` | Token operation scope fails before a successful current read. |

The in-process route test exercises these decisions. The following compose rehearsal repeats them over HTTP with separate backend identities, before capture and after restoring all five volumes. It adds historical read checks to the current-read matrix.

### Exercise the same label decisions after volume restore

The scenario below uses four local backend subjects and one source. The matching subject stores two versions. The other three subjects differ on exactly one label dimension. All four can request tokens for the current and historical read operations under separate domain grants. The metadata-only token belongs to the matching subject and isolates the operation-scope check. This setup distinguishes the backend's permission to mint a scoped token from the document server's subsequent object decision.

```mermaid
flowchart TB
    A["Four distinct backend subjects"] --> B["Issue source tokens under individual domain grants"]
    B --> C["Validate scope at Document Server"]
    C -->|Read scope present| D["Evaluate stored item, version and file labels"]
    C -->|Metadata scope only| E["HTTP 401"]
    D -->|Matching labels| F["Audit and disclose selected version"]
    D -->|BLP or Biba denial| G["Audit and return closed HTTP 404"]
```

*Decision order for the experiment.* Both phases use independently issued source tokens and the same stored label scopes. The scope-denial branch closes before source-object disclosure.

Use a disposable compose deployment with the signing key and verification-material export already configured. Apply the [five-volume procedure](backup-and-restore.md#stopped-writer-export-and-import-with-podman) with distinct source and restore project names. Start each deployment in turn with `EGOTHOR_PUBLIC_HTTPS_PORT=127.0.0.1:18443` and `EGOTHOR_DOCUMENT_SERVER_PORT=18081` in the compose environment. These mappings limit both HTTP listeners to loopback. Check `GET /v1/health/ready` on both origins, including the response status fields. Keep the shipped document-server token clearance and integrity floors at rank zero and the required compartments empty for this fixture. A stricter token floor can deny a test subject before the source-object rule is evaluated.

Set `EGOTHOR_WITNESS_CREDENTIALS` to a new file under an owner-only scratch directory outside both projects' volumes. Keep that file for the second phase. The program writes it with owner-only permissions and never prints bearer values. It keeps the synthetic read payloads in memory. Supply the protected `EGOTHOR_ROOT_API_KEY` for `before`. The `after` phase needs only the stored fixture credentials.

Use Node.js 22 or later. Save the listing as `check-classified-restore.mjs` in the scratch directory. Run the first command before capture. Stop and copy all five volumes, start the restored project and wait for both services to be ready, then run the second command with the same test credential file. The before phase creates roles, subjects, grants and source versions. The after phase authenticates the same subjects against restored state with their existing backend credentials and obtains fresh document-server tokens. Run the provision phase once per new source project.

```bash
node check-classified-restore.mjs before
# Stop and copy the five volumes, start the isolated restored project, and check readiness.
env -u EGOTHOR_ROOT_API_KEY node check-classified-restore.mjs after
```

??? example "Complete classified-source validation client"

    ```javascript title="check-classified-restore.mjs"
    import assert from 'node:assert/strict';
    import { readFile, writeFile } from 'node:fs/promises';

    const backend = 'http://127.0.0.1:18443';
    const documents = 'http://127.0.0.1:18081';
    const credentialsFile = process.env.EGOTHOR_WITNESS_CREDENTIALS;
    const rootBearer = process.env.EGOTHOR_ROOT_API_KEY;
    const phase = process.argv[2];
    assert(credentialsFile && ['before', 'after'].includes(phase),
      'Expected a private credentials path and before or after phase.');
    if (phase === 'before') assert(rootBearer, 'Provisioning requires the fixture root bearer.');

    const members = [
      { label: 'matching', id: 'sub-61000000-0000-4000-8000-000000000001',
        clearance: 'TOP_SECRET', rank: 4, compartments: ['finance', 'legal'], integrity: 'HIGH', integrityRank: 3 },
      { label: 'lower-clearance', id: 'sub-61000000-0000-4000-8000-000000000002',
        clearance: 'SECRET', rank: 3, compartments: ['finance', 'legal'], integrity: 'HIGH', integrityRank: 3 },
      { label: 'missing-compartment', id: 'sub-61000000-0000-4000-8000-000000000003',
        clearance: 'TOP_SECRET', rank: 4, compartments: ['finance'], integrity: 'HIGH', integrityRank: 3 },
      { label: 'different-integrity', id: 'sub-61000000-0000-4000-8000-000000000004',
        clearance: 'TOP_SECRET', rank: 4, compartments: ['finance', 'legal'], integrity: 'STANDARD', integrityRank: 2 },
    ];
    const readScopes = ['DOCUMENT_READ_CURRENT', 'DOCUMENT_READ_HISTORICAL', 'DOCUMENT_READ_METADATA'];
    const roleId = 'docs-classified-reader';
    const grantRoute = '/v1/document-server/domains/default/permission-policy';
    const sourceKey = 'synthetic/classified-restore';
    const fileEntryId = 'fle-classified-main';
    const historicalVersionId = 'ivn-classified-v1';

    async function call(base, path, method, bearer, body, requestId) {
      const headers = { Authorization: 'Bearer ' + bearer, 'Content-Type': 'application/json' };
      if (requestId !== undefined) headers['X-Request-Id'] = requestId;
      const response = await fetch(base + path, { method, headers, redirect: 'error',
        body: body === undefined ? undefined : JSON.stringify(body), signal: AbortSignal.timeout(10_000) });
      return { status: response.status, body: await response.json() };
    }

    function requireStatus(response, expected, label) {
      assert.equal(response.status, expected, label);
      return response.body;
    }

    function admin(path, body, status) {
      return call(backend, path, 'POST', rootBearer, body)
        .then(response => requireStatus(response, status, path));
    }

    async function provision() {
      await admin('/v1/security/roles', { roleId,
        permissions: ['DOCUMENT_TOKEN_ISSUE', ...readScopes] }, 201);
      const writerRole = 'docs-classified-writer';
      await admin('/v1/security/roles', { roleId: writerRole, permissions: ['DOCUMENT_STORE'] }, 201);
      const credentials = {};
      for (const member of members) {
        await admin('/v1/security/subjects', {
          subjectId: member.id, displayName: member.label,
          maxClearanceLabel: member.clearance, maxClearanceRank: member.rank,
          compartments: member.compartments, integrityLabel: member.integrity, integrityRank: member.integrityRank,
        }, 201);
        await admin('/v1/security/roles:assign', { subjectId: member.id, roleId }, 200);
        const issued = await admin('/v1/security/api-keys:issue', {
          subjectId: member.id, verificationSecretRef: 'api-key-bootstrap-verifier',
        }, 201);
        assert(typeof issued.oneTimeSecret === 'string' && issued.oneTimeSecret.length > 0);
        credentials[member.label] = issued.oneTimeSecret;
      }

      await admin('/v1/security/roles:assign', { subjectId: members[0].id, roleId: writerRole }, 200);
      const current = requireStatus(await call(backend, grantRoute, 'GET', rootBearer), 200, 'read grants');
      const grants = current.grants.map(({ principalType, principalId, enabled, permissions }) =>
        ({ principalType, principalId, enabled, permissions }));
      for (const member of members) {
        grants.push({ principalType: 'SUBJECT', principalId: member.id, enabled: true,
          permissions: member.label === 'matching' ? [...readScopes, 'DOCUMENT_STORE'] : readScopes });
      }
      await admin(grantRoute, { domainId: 'default', enabled: true, grants }, 200);
      await writeFile(credentialsFile, JSON.stringify(credentials), { flag: 'wx', mode: 0o600 });
      return credentials;
    }

    async function sourceToken(member, bearer, permissions) {
      const session = requireStatus(await call(backend, '/v1/session/current', 'GET', bearer),
        200, member.label + ' authentication');
      assert.equal(session.subject?.subjectId, member.id, 'Authenticated subject mismatch.');
      const result = await call(backend, '/v1/document-server/tokens', 'POST', bearer, {
        domainIds: ['default'], permissions, ttlSeconds: 300,
        audience: 'egothor-document-server', reason: 'isolated classified restore witness',
      });
      const reply = requireStatus(result, 201, member.label + ' token issue');
      assert(typeof reply.accessToken === 'string' && reply.accessToken.length > 0);
      return reply.accessToken;
    }

    async function storeVersions(bearer) {
      const token = await sourceToken(members[0], bearer, ['DOCUMENT_STORE']);
      for (const [ordinal, text] of [[1, 'alpha'], [2, 'bravo']]) {
        const body = requireStatus(await call(documents, '/v1/documents/source-key', 'PUT', token, {
          sourceKey, itemVersionId: 'ivn-classified-v' + ordinal, fileEntryId,
          fileVersionId: 'fvn-classified-v' + ordinal, payloadBase64: Buffer.from(text).toString('base64'),
        }, 'class-store-' + ordinal), 201, 'store classified version');
        assert.equal(body.status, 'SUCCEEDED');
      }
      console.log('classified versions stored: 2');
    }

    async function readPair(member, token, expected) {
      for (const [view, route, request, text] of [
        ['current', '/current', { sourceKey, fileEntryId }, 'bravo'],
        ['historical', '/versions/read', { sourceKey, fileEntryId, versionId: historicalVersionId }, 'alpha'],
      ]) {
        const id = 'class-' + phase + '-' + member.label + '-' + view;
        const response = await call(documents, '/v1/documents/source-key' + route, 'POST', token, request, id);
        const body = requireStatus(response, expected, id);
        assert.equal(body.requestId, id, 'Source response did not preserve the request ID.');
        if (expected === 200) {
          assert.equal(body.status, 'SUCCEEDED');
          assert(Buffer.from(body.payloadBase64, 'base64').equals(Buffer.from(text)), 'Restored bytes differ.');
        } else {
          assert.equal(body.status, 'DENIED');
          assert.equal(body.reason, expected === 404 ? 'UNAUTHORIZED' : 'AUTHORITY_DENIED');
          assert.equal(body.authorizationReason, 'INSUFFICIENT_OPERATION_PERMISSION');
          assert.equal(body.authorityReason, expected === 404 ? 'NONE' : 'REJECTED_NONE_INSUFFICIENT_PERMISSION');
          for (const field of ['payloadBase64', 'payloadBytes', 'versionIds', 'metadata', 'snippet']) {
            assert(!(field in body), 'Denial disclosed source data.');
          }
          assert(!JSON.stringify(body).includes(sourceKey), 'Denial disclosed the source key.');
        }
        console.log([phase, member.label, view, response.status, body.status, body.authorizationReason].join(' '));
      }
    }

    const credentials = phase === 'before'
      ? await provision() : JSON.parse(await readFile(credentialsFile, 'utf8'));
    if (phase === 'before') await storeVersions(credentials.matching);
    for (const member of members) {
      const token = await sourceToken(member, credentials[member.label], readScopes.slice(0, 2));
      await readPair(member, token, member.label === 'matching' ? 200 : 404);
    }
    const scopeToken = await sourceToken(members[0], credentials.matching, ['DOCUMENT_READ_METADATA']);
    await readPair({ label: 'wrong-scope' }, scopeToken, 401);
    ```

### Observed results for the classified witness

Both phases authenticated the four distinct backend subjects and obtained new source tokens. The matching subject read all five bytes of each selected version. The current payload matched the second version and the historical payload matched the first. The three label mismatches returned `404` for both read routes, with no payload or source key in the response. The metadata-only token returned `401` for both read routes. The two denial classes shared the safe `authorizationReason: INSUFFICIENT_OPERATION_PERMISSION`. The client checks the HTTP status, safe reason fields, request ID, and absence of disclosure fields on every denial. Match the request ID to the source audit for any object-level decision.

```console
classified versions stored: 2
before matching current 200 SUCCEEDED ALLOWED
before matching historical 200 SUCCEEDED ALLOWED
before lower-clearance current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before lower-clearance historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before missing-compartment current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before missing-compartment historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before different-integrity current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before different-integrity historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
before wrong-scope current 401 DENIED INSUFFICIENT_OPERATION_PERMISSION
before wrong-scope historical 401 DENIED INSUFFICIENT_OPERATION_PERMISSION
copiedVolumes=5
after matching current 200 SUCCEEDED ALLOWED
after matching historical 200 SUCCEEDED ALLOWED
after lower-clearance current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after lower-clearance historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after missing-compartment current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after missing-compartment historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after different-integrity current 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after different-integrity historical 404 DENIED INSUFFICIENT_OPERATION_PERMISSION
after wrong-scope current 401 DENIED INSUFFICIENT_OPERATION_PERMISSION
after wrong-scope historical 401 DENIED INSUFFICIENT_OPERATION_PERMISSION
```

The abridged output combines the two client runs with the volume count reported by the isolated restore harness. The restore harness checked source-audit events by operation, request ID, actor and outcome. The source audit retained the original 14 JSONL lines and appended exactly ten lines for the after phase. Each of the two successful source operations recorded `AUTHORIZED` and `SUCCEEDED`. Each of the six object denials recorded one `DENIED` event with reason `UNAUTHORIZED`. No source-object event was recorded for the metadata-only token's two rejected reads. They failed at the earlier token-scope boundary.

```console
audit class-after-matching-current SOURCE_KEY_READ_CURRENT AUTHORIZED NONE
audit class-after-matching-current SOURCE_KEY_READ_CURRENT SUCCEEDED NONE
audit class-after-lower-clearance-current SOURCE_KEY_READ_CURRENT DENIED UNAUTHORIZED
audit class-after-different-integrity-historical SOURCE_KEY_READ_HISTORICAL DENIED UNAUTHORIZED
beforeRestoreBackendAuditChain=VALID
afterRestoreBackendAuditChain=VALID
sourceAuditPrefixRetained=true
fiveVolumeRestoreRegression=PASS
```

The conclusion applies to the shipped local compose arrangement, the four fixture identities and these read routes. The source-log comparison establishes continuity for this capture and restore. Stronger source-log integrity under tampering requires separate evidence and controls.

## Validate both audit owners

The source audit is the file configured by `document-server.source-key.audit.path` (the shipped example uses `/var/log/egothor-document-server/document-server-audit.jsonl` in its **separate** named volume). Before capture, retain its byte length, checksum, record count, and protected archive checksum. After restoring to a new project and completing the synthetic reads, stop writers again and export that audit volume. Extract the actual JSONL member from each exported tar after inspecting `tar -tf`; compare the original file with the same-length prefix of the restored file, then verify that new complete JSON lines follow it. A useful local check is:

```bash
before_bytes="$(wc -c < "$scratch/source-before.jsonl")"
head -c "$before_bytes" "$scratch/source-after.jsonl" | cmp - "$scratch/source-before.jsonl"
test "$(wc -l < "$scratch/source-after.jsonl")" -gt "$(wc -l < "$scratch/source-before.jsonl")"
```

This check assumes the source service was quiescent at both exports, the archive member was extracted faithfully, and the backup checksum inventory was held separately under trustworthy custody. It detects a changed/truncated prefix and lack of an appended line. It **does not authenticate** the JSONL or prove that every attempted denial was recorded. The source sink uses a process-local append lock, with no previous-hash field and no built-in verifier; a malicious rewrite accompanied by a rewritten unprotected checksum can evade this comparison. Apply external retention, immutability or signing controls if the deployment requires stronger evidence. The [signed checkpoint procedure](backup-evidence.md) demonstrates independent verification of the captured prefix. Inspect safe fields such as `operation`, `outcome`, `reason`, `actorSubjectId`, `requestId`, and `correlationId`; do not publish opaque item IDs or actor identity from a real incident.

For the **backend** chain, an authenticated subject with `AUDIT_READ` or security-administrator authority can invoke its bounded audit route. This route verifies all selected local audit segments and the tail checkpoint **before** returning the requested summary page. The response's `eventCount` is the page size, while `totalEventCount` is the verified store count. Check both the Boolean and diagnostic; a valid empty store is insufficient evidence of retained pre-copy events:

```bash
curl --fail-with-body --silent --show-error \
  -H "Authorization: Bearer $EGOTHOR_ROOT_API_KEY" \
  "$backend_url/v1/security/audit-events?limit=1" \
  | jq -e '{status,chainValid,chainDiagnostic,totalEventCount,limit,offset}'
```

Expected acceptance fields are `"status":"SUCCESS"`, `"chainValid":true`, `"chainDiagnostic":"VALID"`, and a `totalEventCount` at least as large as the protected pre-copy inventory. The HTTP audit read itself can append a new backend event after its verification snapshot, so compare counts with that ordering in mind. The verifier checks segment numbering, event sequence, previous-hash links, event hashes, canonical JSON lines, and `chain-state.json`; it is a **local tamper-evidence check**, not external attestation. Its per-segment file bound is 32 MiB and its event bound is 65,536 per segment. An unauthorized caller gets a closed result; do not make the audit volume world-readable to obtain this report.

Let \(A\) be backend audit bytes and \(E\) the number of audit events. A chain verification necessarily reads and validates \(\Theta(A)\) bytes and performs \(\Theta(E)\) event checks, even when the response requests only one summary. A source-log prefix comparison reads \(\Theta(S)\) bytes for the retained prefix of length \(S\). These costs belong in the recovery-time budget. Neither a one-item HTTP page nor a matching `sha256sum` of an uncontrolled archive reduces that verification work or its custody assumptions.

**Acceptance record:** retain the five-volume archive inventory, matching configuration and key-custody references, selected source and index generations, pre/post synthetic fingerprints, current/historical HTTP statuses, separately issued subject identities and denial outcomes, result-card counts, source-audit prefix and appended-event observations, backend chain result, and deviations. Never include raw source payloads, private keys, or bearer tokens. The local runs above cover the named restore and distinct-subject checks. Source-log tamper resistance and the target deployment profile require their own exercise.

**Source and test trail:** `DocumentServerSourceKeyHttpRoutes`, `EgothorDocumentServerApplicationTest`, `DocumentServerSourceKeyRuntime.AppendOnlyAuditSink`, `BoundedAuditReadService`, `AuditLogVerifier`, `ServiceBackedHttpApplicationFacade.auditEvents`, and the shipped compose and properties examples.

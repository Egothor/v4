# Verify source disclosure and target-index authority

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

Use this integration rehearsal to distinguish a target admission denial, a source-object denial, and a target rejection after source disclosure. It uses a fresh source-enabled single-node deployment, a synthetic source, and three independently authenticated backend subjects.

## Follow the decision order

```mermaid
flowchart TD
    Start["Client submits index-from-source"] --> Target{"Search Server admits target write?"}
    Target -->|No| Closed["HTTP 404 · INDEX_UNAVAILABLE"]
    Target -->|Yes| Source{"Document Server authorizes source disclosure?"}
    Source -->|No| SourceFailure["HTTP 207 · UNAUTHORIZED<br/>Target write NOT_ATTEMPTED"]
    Source -->|Yes| Write{"Target accepts the prepared input?"}
    Write -->|No| Field["HTTP 207 · FIELD_NOT_ALLOWED in this fixture"]
    Write -->|Yes| Committed["HTTP 207 · INDEXED"]
    classDef case fill:#eef6fa,stroke:#6492a8,color:#153849
    classDef accepted fill:#e7f5eb,stroke:#65946c,color:#234630
    class Closed,SourceFailure,Field case
    class Committed accepted
```

The client presents a backend credential for target admission and a separately scoped source token for disclosure. A denied target admission stops the handoff before the backend contacts Document Server. Once the source is disclosed, the backend still validates the prepared input, applies the target's write contract, and publishes accepted documents. Each source in the batch has its own outcome. The [HTTP route reference](backend-handoff.md) specifies how to read the response fields.

## Run the isolated fixture

Start a fresh [source-enabled Compose deployment](../search-server/deployment.md#run-the-isolated-functional-smoke) with the signing key and its public verification descriptor configured. The fixture uses gateway address `http://127.0.0.1:18443` and direct Document Server address `http://127.0.0.1:18081`. Set `EGOTHOR_PUBLIC_HTTPS_PORT=127.0.0.1:18443` and `EGOTHOR_DOCUMENT_SERVER_PORT=18081` in the Compose environment. If using the deployment helper, set `--backend-base-url` and `--gateway-base-url` to the gateway address and `--document-server-base-url` to the direct address. Leave the project running for the test by omitting `--stop-after`.

Use Node.js 22 or later. Supply the disposable backend root bearer as `EGOTHOR_ROOT_API_KEY` through protected process custody. If the deployment helper is bootstrapping the fixture, supply and retain your own protected `EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX` before starting it. Combine the `apiKeyCredentialId` reported in the backend bootstrap output with that suffix as `<apiKeyCredentialId>.<suffix>`. The helper retains a generated suffix only for its own run. The [integration test](examples/source-handoff.test.mjs) creates synthetic subjects, roles, credentials, domain grants, an index and a source record. It retains credentials only in memory. Run it once per fresh project.

```bash
EGOTHOR_HANDOFF_FIXTURE=disposable node docs/document-store/examples/source-handoff.test.mjs
```

The test creates a standard physical index and leaves its default target policy in place. All three subjects have target search and metadata permissions. The matching writer and the lower-clearance subject also have target add and update permission. Every subject can obtain a token scoped to `DOCUMENT_INDEX_FROM_SOURCE`. The source reader separately obtains a token for `DOCUMENT_READ_CURRENT`. The two matching subjects have clearance rank 4. The third has rank 3. Their compartment and integrity attributes match, so the lower clearance is the source-label difference.

| Case | Backend observation | Document Server audit for the handoff | Target query |
| --- | --- | --- | --- |
| Matching source reader with no target write grant | Direct source read succeeded with HTTP `200` and the expected bytes. The separate handoff returned `404 INDEX_UNAVAILABLE`. | No matching index-from-source event. | Zero hits. |
| Lower-clearance subject with target write grants | `207`, item `indexed: false`, `reason: UNAUTHORIZED`, `targetIndexReason: NOT_ATTEMPTED`. | `DENIED`. | Zero hits. |
| Matching writer specifies a field outside the target schema | `207`, item `indexed: false`, `reason: FIELD_NOT_ALLOWED`, `targetIndexReason: FIELD_NOT_ALLOWED`. | `AUTHORIZED` and `SUCCEEDED`. The source was disclosed to the backend. | Zero hits. |
| Matching writer uses the configured `body` field | `207`, item `indexed: true`, `reason: NONE`. | `AUTHORIZED` and `SUCCEEDED`. | One known hit. |

The run verified zero hits after each rejected attempt and one after the accepted attempt using an independently authorized target query. The backend audit verifier returned `VALID`. The Document Server audit observations were checked separately against its JSONL log using the backend `requestId` reported for each handoff. Compare the source-event outcomes by that ID and operation `SOURCE_KEY_INDEX_FROM_SOURCE`. A successful source event establishes disclosure under source policy. Use the backend result and target query to establish index publication.

For an authorized check on the isolated host, set `document_server_container` to the fixture's Document Server container name and `request_id` to one of the values printed by the test. This filter reads the log locally and prints only outcomes for that handoff.

```bash
set -o pipefail
podman exec "$document_server_container" cat /var/log/egothor-document-server/document-server-audit.jsonl |
  jq -r --arg id "$request_id" '
    select(.requestId == $id and .operation == "SOURCE_KEY_INDEX_FROM_SOURCE") | .outcome'
```

Look for no matching output after a target admission denial, `DENIED` after a source denial, and `AUTHORIZED` followed by `SUCCEEDED` after source disclosure.

The tested post-disclosure rejection is a target field-validation failure. The [multi-subject policy walkthrough](../search-server/multi-subject-policy-witness.md#source-classification-boundary) describes the separate `NO_WRITE_DOWN` target preflight behavior. The handoff does not carry the source object's classification rank into that target decision. Forced source-audit failure and target policy changes during a handoff require separate acceptance cases.

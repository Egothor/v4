# EGOTHOR v4 Compose Deployment Profiles

The compose file `egothor-v4.compose.yaml` is a deterministic local assembly reference for Podman
Compose and Docker Compose. It does not contain real certificates, provider secrets, private keys,
tenant ids, API keys, or credentials.

Primary developer smoke-run commands are run from the repository root:

```bash
export EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX="$(openssl rand -hex 24)"
podman-compose -f packaging/deployments/egothor-v4.compose.yaml --profile frontend-backend up --build -d
podman-compose -f packaging/deployments/egothor-v4.compose.yaml --profile frontend-backend logs egothor-backend | grep 'apiKeyCredentialId='
podman-compose -f packaging/deployments/egothor-v4.compose.yaml --profile consolidated config
docker compose -f packaging/deployments/egothor-v4.compose.yaml --profile consolidated config
```

Useful profiles:

- `frontend-backend`: consolidated same-origin gateway and backend without OIDC/SAML sidecars.
- `consolidated`: `egothor-v4` NGINX OSS gateway image with static assets and `/v1` routing to the
  backend.
- `oidc`: consolidated gateway plus three oauth2-proxy instances for Microsoft Entra ID, Google,
  and generic OIDC.
- `saml`: consolidated gateway plus the SAML sidecar.
- `oidc-saml`: consolidated gateway with both OIDC and SAML sidecars.
- `split-proxy`: separate frontend and backend NGINX references.
- `npm-managed-experimental`: Nginx Proxy Manager adoption-only evaluation profile.

The additive document-server skeleton is in `egothor-v4-document-server.compose.yaml` and is kept
separate from the direct/backend deployment above:

```bash
podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server config
docker compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server config
```

The skeleton starts `egothor-backend`, `egothor-gateway`, and a distinct
`egothor-document-server` service. The backend reaches the document server only through the
configured internal endpoint `http://egothor-document-server:8081`; it does not mount
document-server source storage or audit volumes. The document-server service owns
`egothor-document-server-store` for source-key storage and `egothor-document-server-audit` for
source disclosure audit. The shared `egothor-document-server-verification` volume carries only the
backend-exported public verification descriptor at
`/var/lib/egothor-document-server-verification/public-verification.json`; it is not private
signing-key material. The backend is the producer for that descriptor, and the document server is
the read-only consumer. Token-protected document-server routes remain unavailable until the document
server can read a valid public descriptor and reports ready. For the local developer smoke only, the
document-server compose profile also binds the document-server HTTP port to
`127.0.0.1:${EGOTHOR_DOCUMENT_SERVER_PORT:-8081}` so the host-run documentation indexing helper can
store source-key documents. That loopback binding is not a public gateway route and should not be
used as a production exposure model.

## Podman-first document-server quickstart

Fedora/RHEL-oriented local development should use Podman first. Install Podman plus either
`podman compose` or `podman-compose`, keep Node available for the deployment helpers, and use the
repository Gradle wrapper for image builds. Docker Compose remains a secondary explicit fallback
when a developer selects it.

The full document-server-enabled smoke is isolated from ordinary Gradle validation and is not part
of ordinary Gradle `test` or `check`:

```bash
node packaging/deployments/document-server-demo-smoke.mjs --plan
node packaging/deployments/document-server-demo-smoke.mjs --run --project-name egothor-k11m6-smoke
```

The helper is Podman-first. It discovers `podman compose`, then `podman-compose`, then falls back to
Docker Compose only when no Podman compose command is available or when the developer explicitly
selects it:

```bash
node packaging/deployments/document-server-demo-smoke.mjs --run --compose-command podman-compose
node packaging/deployments/document-server-demo-smoke.mjs --run --runtime docker
```

The live smoke uses `egothor-v4-document-server.compose.yaml` with profile `document-server`, starts
backend, gateway/frontend, and the separate document-server service. During first-run bootstrap it
uses a temporary backend config with public verification export disabled, generates the dedicated
`document-token-signing-primary` key through the supported backend security administration route,
prepares the demo document-server permission policy, restarts the backend with the normal
document-server-enabled config so the public descriptor reflects that policy, and then waits for
gateway health, backend session route reachability, and document-server readiness. It issues a
short-lived document-server token in memory through `document-server-token.mjs`, stores and indexes
the bounded documentation corpus through `document-server-docs-index.mjs`, verifies result-card
search behavior through `document-server-search-verify.mjs`, and checks gateway UI HTTP
availability unless `--skip-ui-check` is set. Search verification uses the ordinary backend-held
default-domain materialization path and does not pass a document-server token or file-entry id in the
backend search request. It does not start the no-document-server compose file, does not run a
browser, does not create frontend fake data, and does not put Docker or Podman into normal Gradle
unit or integration tests.

The smoke helper keeps the backend root API key and document-server token in process environment or
memory only. It writes only a temporary non-secret backend config copy outside the repository for
the bootstrap phase, captures the token helper output, extracts the token, and does not print the
token, root API key, Authorization headers, cookies, raw source payloads, raw source keys, storage
paths, internal item ids, barrel ids, localDocIds, kernel physical ids, or stack traces. Use
`--project-name` for isolated smoke volumes and `--stop-after` to stop containers without deleting
named volumes after a successful run. Use the K11m5 reset helper and the explicit compose
`down -v --remove-orphans` commands below only for disposable demo cleanup.

A smoke PASS means the local document-server-enabled packaging path started, accepted token
orchestration, indexed documentation through the document server and backend index-from-source
route, returned safe result-card evidence through backend search, and optionally served the gateway
UI HTTP endpoint. It is not K11m closure, K11z closure, production qualification, release
readiness, compliance evidence, FIPS validation, certification, accreditation, audit attestation,
benchmark evidence, p95/p99 evidence, true cold-cache evidence, capacity planning evidence,
authorization-completeness evidence, backup/restore completeness, archive/restore support, or
disaster-recovery support. K11m closure review remains separate.

For EGOTHOR 0.1.0, this document-server smoke is the functional local release
validation for the bounded default-domain flow only. It verifies source-key
storage, backend `documents:index-from-source`, backend search, and backend-held
ordinary result-card materialization without a search-time document-server token
or file-entry id. It does not demonstrate non-default domains, all-domain
tokens, token caching, compliance/FIPS/certification/accreditation claims,
audit-attestation claims, benchmark evidence, capacity evidence, p95/p99
evidence, or true cold-cache evidence.

After the document-server-enabled deployment is running and the backend root API key has been
assembled, K11m2 provides a narrow token helper for later document-server-backed documentation
indexing:

```bash
export EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.$EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX"
node packaging/deployments/document-server-token.mjs --ensure-policy --print-token
unset EGOTHOR_ROOT_API_KEY
```

The helper calls only the backend `/v1/session/current`,
`/v1/document-server/domains/{documentStoreDomainId}/permission-policy`, and
`/v1/document-server/tokens` routes. `--ensure-policy` merges a current-subject grant for the demo
`default` document-store domain rather than creating a CLI-local authorization truth. The issued token is
short-lived, scoped to baseline default-domain document-server source-store permissions needed by later documentation
indexing (`DOCUMENT_STORE`, `DOCUMENT_READ_CURRENT`, and `DOCUMENT_INDEX_FROM_SOURCE`), and is
printed only with `--print-token`. `--include-materialization` additionally requests
`DOCUMENT_MATERIALIZE_RESULT`, `DOCUMENT_READ_METADATA`, and `DOCUMENT_READ_SNIPPET` for setup and
index-from-source flows that need document-server authorization. Ordinary L4c backend search
verification uses backend-held default-domain materialization, does not require this token, and
does not pass it in the search request. Do not put issued tokens in committed files, configuration
examples, logs, browser storage, or shell history where practical.

The document-server token grants source-store authority only. Backend target-index authorization,
index mutation, and search remain backend-owned and still require ordinary backend authentication and
authorization. The backend API key does not become a document-server token, and a document-server
token does not grant backend target-index write, search, or administration authority.

K11m3 adds a document-server-backed documentation indexing helper for deployments where the backend
and document-server endpoints are reachable from the operator shell or an internal deployment helper
container:

```bash
export EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.$EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX"
export EGOTHOR_DOCUMENT_SERVER_TOKEN="<short-lived-document-server-token>"
export EGOTHOR_DOCUMENT_SERVER_BASE_URL="http://egothor-document-server:8081"
node packaging/deployments/document-server-docs-index.mjs
unset EGOTHOR_ROOT_API_KEY EGOTHOR_DOCUMENT_SERVER_TOKEN EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX
```

Use `--dry-run` first to review selected repository-relative Markdown paths and source-key
fingerprints without writing to either service. The helper selects bounded Markdown documentation
from `docs/`, `guidance-examples/docs/`, `README.md`, and `guidance-examples/README.md`, stores each
selected file through `egothor-document-server` source-key routes, and then asks the backend
`POST /v1/indexes/{indexId}/documents:index-from-source` route to index the stored sources. Source
keys use the deterministic `repo-doc:<repository-relative-path>` form and are sent only to the
document-server/backend routes that require them; output prefers repository-relative labels,
source-key fingerprints, counts, closed statuses, request ids, and correlation ids. The helper never
submits public `ds:` keys and does not use the direct `/documents:stream` prepared-document path.

The helper creates or reuses and opens `idx-docs-demo` through supported backend routes unless
`--no-create-index` is supplied. The document-server token remains source-store authority only;
backend target-index authorization still comes from `EGOTHOR_ROOT_API_KEY`. The script does not
verify frontend-visible result cards or UI behavior; that remains K11m4.

K11m4 adds a read-only backend search result-card verification helper for a deployment that has
already completed the K11m3 indexing step:

```bash
export EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.$EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX"
node packaging/deployments/document-server-search-verify.mjs --query rendered
unset EGOTHOR_ROOT_API_KEY EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX
```

The verification helper calls only `POST /v1/indexes/{indexId}/search` in the ordinary L4c mode and
verifies ordinary backend-held default-domain materialization. It does not require `EGOTHOR_DOCUMENT_SERVER_TOKEN`,
does not send `documentServerToken`, and does not send `documentServerFileEntryId`. Omitted domain
means the mandatory baseline `default` domain. The
helper checks that the expected documentation-corpus source-key fingerprint is present with a
materialized `documentServerResultCard` and fails if expected cards are `NOT_REQUESTED`, `DENIED`,
`UNAVAILABLE`, or `UNSUPPORTED`. It reports bounded counts, source-key fingerprints, and closed
status totals such as `UNAVAILABLE` rich fields and `NO_PROJECTION` snippets. It does not store
documents, index documents, create tokens, start containers, run a browser, or claim K11m6 compose
smoke coverage. An explicit advanced caller-token compatibility mode exists only for separate
operator checks and is not the ordinary L4c verification path.

The existing frontend consumes the normal backend search response. K11m4 keeps that path text-only:
safe result-card display metadata may provide a source-key fingerprint fallback, and absent rich
fields remain visible as unavailable/no-projection status text rather than fake titles, snippets,
URLs, or hard-coded cards. The existing no-document-server `demo-docs-index.mjs` remains the direct
backend indexing path.

K11m5 adds local demo reset support and a complete operator runbook for the document-server-enabled
demo flow. The runbook order is:

1. Start `egothor-v4-document-server.compose.yaml` with profile `document-server` after setting a
   fresh `EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX` for a disposable first bootstrap.
2. Collect the backend bootstrap `apiKeyCredentialId` from backend logs and assemble
   `<apiKeyCredentialId>.<EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX>` only in operator secret custody.
3. Wait for the backend to export the public verification descriptor to
   `/var/lib/egothor-document-server-verification/public-verification.json`; the document server
   reads that same descriptor from the shared volume as read-only public verification material.
4. Run `document-server-token.mjs --ensure-policy --print-token` with
   `EGOTHOR_ROOT_API_KEY` set in the environment to issue a short-lived document-server token for
   source-key storage and index-from-source. Add `--include-materialization` when the setup or
   indexing flow needs materialization-scoped document-server authorization.
5. Run `document-server-docs-index.mjs` after exporting `EGOTHOR_DOCUMENT_SERVER_TOKEN` and the
   reachable document-server base URL. Use `--dry-run` first to inspect the bounded Markdown corpus,
   source-key fingerprints, and deterministic oversized-file skips.
6. Run `document-server-search-verify.mjs --query rendered` after K11m3 indexing to verify ordinary
   backend-held default-domain search result-card materialization. Do not export
   `EGOTHOR_DOCUMENT_SERVER_TOKEN` for this ordinary verification step. `UNAVAILABLE` rich fields and
   `NO_PROJECTION` snippets may be reported inside otherwise materialized cards, but an expected
   result card state of `NOT_REQUESTED`, `DENIED`, `UNAVAILABLE`, or `UNSUPPORTED` is a verification
   failure.
7. Reset only local/demo state when a new disposable run is required. K11m6 now automates the
   document-server-enabled smoke path through `document-server-demo-smoke.mjs`; the helper remains
   isolated from ordinary Gradle `test` and `check` gates.

For helper-created or operator-created local scratch state, use the dry-run-first reset helper with
an explicit demo root:

```bash
node packaging/deployments/document-server-demo-reset.mjs --demo-root .egothor-demo/document-server
node packaging/deployments/document-server-demo-reset.mjs --demo-root .egothor-demo/document-server --confirm-reset
```

The helper covers only documented demo-local targets under the supplied root:
`document-server-token`, `document-server-docs-index`, `document-server-search-verify`,
`verification-material`, `document-server-store`, `document-server-audit`, `helper-output`, and
`logs`. It defaults to dry-run, requires `--confirm-reset` before deletion, refuses broad repository
or system paths, does not call shell commands, and does not delete compose named volumes. It is for
local demo scratch paths only; it is not a production cleanup service, backup/restore mechanism,
archive/restore mechanism, purge workflow, or Kappa active-state discovery mechanism.

For a disposable document-server-enabled compose reset, stop the profile and remove named volumes as
an explicit operator action:

```bash
podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server down -v --remove-orphans
docker compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server down -v --remove-orphans
```

Those commands delete local demo backend state/logs, document-server source storage,
document-server audit history, and the shared public verification descriptor volume. Audit reset
destroys demo audit history and is suitable only for disposable local validation, not production
evidence handling. Cleanup/reset is an operator action; it does not define commit success, repair,
or active-state discovery, and it must not be interpreted as Kappa core scanning storage artifacts
to determine active state.

Troubleshooting checklist for the document-server-enabled demo:

- If token-protected document routes fail, confirm the backend has exported
  `public-verification.json` and the document server is configured to read the same shared path.
- If token issuance fails, confirm `EGOTHOR_ROOT_API_KEY` is set only in the environment and that
  `--ensure-policy` has merged the current-subject document-server domain grant.
- If document-server routes return authorization denial, issue a fresh short-lived token; expired
  or wrong-domain tokens fail closed at the document server.
- If indexing fails before mutation, confirm the backend can reach
  `http://egothor-document-server:8081` from the compose network and that the target index is
  open. `--no-create-index` requires pre-existing open target-index state.
- If the operator shell cannot resolve `egothor-document-server`, run the helper from a context
  attached to the compose network or provide a safe deployment-local document-server base URL. Do
  not expose document-server routes publicly unless a later deployment design explicitly owns that
  boundary.
- If search verification returns no materialized cards, rerun K11m3 indexing and verify the search
  query and `EGOTHOR_DEMO_INDEX_ID`.
- If result cards show `UNAVAILABLE` or `NO_PROJECTION`, inspect them as safe status evidence; do
  not fall back to raw source text, raw source keys, storage paths, or browser fake data.
- If frontend build tooling rejects the local Node runtime, use the repository-documented Node
  version before treating that as a source failure.
- Logs may help diagnose service readiness, but do not paste API keys, document-server tokens,
  Authorization headers, raw source payloads, or private state paths into issues or shared reports.

K11m1 through K11m6 provide the deployment skeleton, verification-material/token orchestration,
document-server-backed documentation indexing, live search result-card path verification, and
cleanup/reset runbook coverage, plus isolated Podman-first packaging smoke validation that remains
separate from ordinary Gradle tests. This deployment work is not production
qualification, release readiness, compliance evidence, FIPS validation, certification,
accreditation, audit attestation, benchmark evidence, p95/p99 evidence, true cold-cache evidence,
capacity planning, authorization-completeness evidence, backup/restore completeness,
archive/restore support, or disaster-recovery support.

Backend containers are not published directly in these profiles. Operator-owned volumes under
`./secrets`, `./tls-example`, and the named state/log volumes are placeholders for local validation;
replace them with deployment-managed secret and certificate custody before use.

The backend service initializes a clean named state volume before daemon startup when
`security/identity.json` is absent and skips initialization when the identity repository already
exists. Set `EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX` only for first local initialization, then clear it from
the shell after the root API key has been assembled. The suffix is not a bearer token by itself. The
usable root API key is:

```text
<apiKeyCredentialId printed by backend bootstrap>.<EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX>
```

When `security/identity.json` already exists, clean bootstrap is skipped and exporting a new
`EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX` has no effect. A normal container restart uses the existing named
state volumes and does not require the suffix or the assembled root API key. Client-side and API
operations still require the original assembled root API key or another API key issued through the
supported administration lifecycle.

EGOTHOR intentionally does not store the bootstrap suffix or assembled root API key in recoverable
plaintext. State volumes contain identity repository metadata, verification material, and keyring or
provider material needed to verify a presented credential, but they must not contain enough
plaintext material to reconstruct `<apiKeyCredentialId>.<suffix>`. This is credential verification,
analogous to password verification, not credential recovery. Store the assembled root API key in an
operator secret manager immediately after bootstrap if later automation or demo indexing needs it.
If the suffix or full root API key is lost, it cannot be recovered from `security/identity.json`.
For disposable smoke-runs, reset the named volumes and bootstrap again. For persistent deployments,
use the supported administration/API-key lifecycle to issue a replacement API key where available.
Do not expect build output, restart output, or `identity.json` to reveal the full token later.

For a local browser administrator, provision one local password/TOTP account inside the running
backend container:

```bash
printf '%s\n' '<local-admin-password>' | packaging/deployments/create-local-admin.sh admin
```

The command prints a one-time `totpProvisioningSecret` and restarts `egothor-backend` plus
`egothor-gateway` so the running frontend-backend deployment loads the new local-admin key
reference. Add the TOTP secret to an authenticator and sign in from `http://127.0.0.1:8443/` with
the existing **Sign in** action. The login fields are username, password, and the current TOTP code.
If the bootstrap suffix or local admin password is lost during a disposable smoke-run, stop and
clear the named volumes with `down -v --remove-orphans` and start again with a new suffix.

To create a searchable documentation demo after assembling the root API key:

```bash
export EGOTHOR_ROOT_API_KEY="<apiKeyCredentialId>.$EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX"
node packaging/deployments/demo-docs-index.mjs
unset EGOTHOR_ROOT_API_KEY EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX
```

The demo helper creates or reuses the `idx-docs-demo` index, opens it, and ingests Markdown files under
`docs/` through supported HTTP routes. Anonymous search is not enabled by the current backend
authorization substrate; sign in with the local admin account before using the browser search page
for the demo index.

For operator local-directory indexing, use the Java `:egothor-local-indexer` module rather than the
Node demo helper. The Java CLI is the supported local source walker: it maps local paths to stable
logical URLs, derives document keys from those URLs, sends raw source bytes and safe source
descriptors through the backend raw-source route, and leaves title/description/snippet enrichment to
backend extraction policy. The backend raw-source route currently supports PDF, DOC, DOCX, ODT,
`text/plain`, `text/markdown`, and `text/html` with conservative safe-default extraction. Prepared
clients that already own parsing or field mapping may still use `/v1/indexes/{indexId}/documents:stream`;
the Node `demo-docs-index.mjs` helper remains a demo/smoke helper for that prepared-document path,
not the primary operator indexer.

Example dry-run configuration:

```yaml
server:
  baseUrl: "http://127.0.0.1:8443"
  authentication:
    kind: "bearer-env"
    env: "EGOTHOR_ROOT_API_KEY"
index:
  id: "idx-docs-demo"
source:
  root: "./docs"
  defaultBaseUrl: "https://docs.example.test/"
  include:
    - "**/*.md"
  exclude:
    - "**/.git/**"
urlAliases:
  - localPath: "architecture"
    baseUrl: "https://docs.example.test/architecture/"
ingest:
  mode: "upload-source"
  metadataProfile: "web-public-v1"
  keyPolicy: "canonical-url"
  dryRun: true
report:
  format: "text"
  maxFailures: 100
  showSkipped: true
```

Build and run from the repository root:

```bash
./gradlew --no-daemon :egothor-local-indexer:installDist
egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer index --config ./local-index.yaml
```

Set `dryRun: false` only after confirming derived URLs, selected files, and content type guesses.
Store API keys in an operator secret manager; do not put bearer/API key values directly in the YAML
file.

Backend port `8080` is reachable only on the internal compose network and is not published to the
host in gateway profiles. The local `frontend-backend` gateway is expected at
`http://127.0.0.1:8443/`. If the UI reports that the session endpoint cannot be reached, verify the
gateway-to-backend path:

```bash
podman exec egothor-v4_egothor-gateway_1 sh -c 'wget -S -O- http://egothor-backend:8080/v1/session/current 2>&1 | head -80'
```

The result must not be `Connection refused`; unauthenticated HTTP responses are acceptable for a
connectivity check.

If the UI still reports `Session unavailable`, confirm the gateway health and session routes:

```bash
curl -i http://127.0.0.1:8443/healthz
curl -i http://127.0.0.1:8443/v1/session/current
curl -i http://127.0.0.1:8443/v1/auth/capabilities
```

The baseline `frontend-backend` and `consolidated` gateway profiles use empty auth route includes.
The `oidc`, `saml`, and `oidc-saml` profiles mount the matching NGINX auth route/upstream include
files so optional sidecar DNS names are required only when those sidecars are part of the profile.

Repository-local bind mounts carry SELinux relabel options for Fedora/rootless Podman. Files mounted
into one container use private relabel `Z`; shared runtime config, secret placeholder directories,
and shared NGINX include files use shared relabel `z`. Named volumes are not relabeled.

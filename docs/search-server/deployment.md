# Deploy a single-node search service

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## Choose the supported topology

| Goal | Start here |
| --- | --- |
| Start a standalone Search Server | [Bootstrap and start the standalone server](standalone-restart.md#bootstrap-and-start). |
| Try source-backed search locally | [Preview the source-enabled Compose demonstration](#preview-before-starting). The smoke helper builds and starts a disposable default-domain assembly. |
| Install offline | [Prepare the air-gapped distribution](air-gapped-deployment.md) before transferring it to the target host. |

Use the [durable deployment guidance](#configure-a-durable-deployment) for a persistent source-enabled installation with a managed TLS boundary.

```mermaid
flowchart LR
    Browser[Browser] -->|local HTTP| Gateway[Same-origin gateway]
    Gateway -->|/v1| Backend[Search backend]
    Backend -->|internal HTTP| DS[Document server]
    Backend --> Index[(Kernel indexes and catalog)]
    DS --> Source[(Source catalog and sealed payloads)]
    Backend -->|public verification descriptor only| DS
```

*Figure 1 — The current checkout's release-aligned local assembly.* The gateway serves static assets and forwards API traffic. The backend owns index policy and target-index mutations. The document server owns source objects and their disclosure audit. Host-mounted source and audit volumes are intentionally separate.

`packaging/deployments/egothor-v4-document-server.compose.yaml` is the release-aligned local assembly. It starts `egothor-backend`, `egothor-gateway`, and `egothor-document-server` on an internal network. The gateway publishes host port `8443` to container port `8080` and serves HTTP. The smoke helper connects to `http://127.0.0.1:8443`, and the default Compose gateway mapping leaves the host address unspecified. The document server publishes its host port on loopback for local helper use. The backend reaches it at `http://egothor-document-server:8081` inside the Compose network.

Use the [deployment architecture](deployment-architecture.md) to check which interface each caller uses and which configuration and state each container needs.

## Preview before starting

Use Podman with `podman-compose` or `podman compose` for the local assembly, and Node.js for the deployment helpers. Source builds require JDK 25. From the repository root:

```console
$ node packaging/deployments/document-server-demo-smoke.mjs --plan
K11m6 document-server-enabled smoke plan.
composeCommand=Podman-first auto-discovery; composeFile=packaging/deployments/egothor-v4-document-server.compose.yaml; profile=document-server.
projectName=compose-file-default.
backendBaseUrl=http://127.0.0.1:8443; documentServerBaseUrl=http://127.0.0.1:8081; gatewayBaseUrl=http://127.0.0.1:8443.
scripts=packaging/deployments/document-server-token.mjs,packaging/deployments/document-server-docs-index.mjs,packaging/deployments/document-server-search-verify.mjs; resetHelper=packaging/deployments/document-server-demo-reset.mjs; bootstrapConfig=packaging/deployments/server-document-server.properties.example.
indexId=idx-docs-demo; query=rendered; buildImages=true; uiCheck=true.
Plan mode does not start containers, issue tokens, index documents, search, or clean state.
```

*Observed transcript:* plan mode exited with status `0`. It validates the helper's selected topology, not container readiness. For a container-engine syntax check, run `podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server config`; inspect mounts and published ports before starting. The config command was also executed successfully in this checkout.

## Run the isolated functional smoke

Before using `--run`, confirm the `document-server` profile, the intended gateway bind address and published ports, and that the [fixed Compose subnet](#readiness-and-failure-handling) is free. The local helper expects HTTP at `http://127.0.0.1:8443` by default.

Provide `EGOTHOR_ZEROECHO_KEYRING_PASSWORD` through protected process environment or the deployment secret facility; use a different high-entropy secret for each disposable new state root and preserve it for every restart of that state. Then run:

```bash
node packaging/deployments/document-server-demo-smoke.mjs \
  --run --project-name egothor-docs-check \
  --compose-command podman-compose --stop-after
```

The helper creates a temporary bootstrap configuration, builds images, bootstraps the backend, configures the document-token signing key and default-domain permission policy, exports **public** verification material, waits for readiness, issues a short-lived source token, stores and indexes a bounded documentation corpus, verifies ordinary search result cards, and checks gateway UI availability. `--stop-after` stops the compose project without deleting its named volumes; use a new project name for an isolated rerun. A successful smoke test exits `0` and prints `K11m6 document-server-enabled smoke PASS`. The `K11m6` prefix identifies this helper in the console output. This is a functional local validation, not a backup test, capacity result, production qualification, or compliance assertion.

An isolated local run exited `0` with `K11m6 document-server-enabled smoke PASS`. It reported gateway health `204`, backend session `200`, document-server readiness `200`, 133 sources stored and indexed with zero source failures, 10 search hits, 10 `MATERIALIZED` cards, and UI `200`. The run used a disposable copy of the compose file with a free `10.89.26.0/24` subnet, matched trusted-proxy configuration, project name `egothor-docs-27`, and loopback host ports `18443` and `18081`. These are test-environment adjustments, not defaults of the published compose file. The result demonstrates the stated local flow and does not establish other deployment configurations.

The generated root API key is assembled only in helper memory from the caller-owned bootstrap suffix and returned credential ID. The helper does not print the complete key or document-server token. Avoid placing either in committed properties, compose files, shell history, screenshots, or shared logs. The keyring password is a separate secret: losing it prevents reopening the encrypted keyring. Never try to repair an initialized state by clearing the state root.

## Configure a durable deployment

Use `packaging/deployments/server-document-server.properties.example` and `document-server.properties.example` as **templates**, not secret stores. The backend example enables `PRODUCTION`, `REQUIRED` access, bounded operational logs, an internal document-server endpoint, and public verification export. The document-server example enables default-domain source-key routes, bounded payload/version/snippet limits, strict audit path, and verification-material readiness. Mount configuration read-only, state and audit writable only by the service account, and the verification descriptor read-only in the document-server process. The backend signs; the document server verifies. Do not mount backend private signing keys into the document server.

For a regulated installation, terminate TLS/mTLS at a managed reverse proxy, validate client certificates there, overwrite any incoming EGOTHOR identity headers, and restrict the backend listener to the proxy boundary. Separate configuration, state, indexes, source payloads, audit, operational logs, and provider key custody by filesystem permissions and backup policy. The example compose configuration is a local assembly reference; production operators must supply their own certificates, provider configuration, monitoring, retention, recovery plan, and capacity evidence.

## Readiness and failure handling

A healthy gateway does not prove that the document server is ready for token-protected routes. Readiness requires the public verification descriptor to be valid and available. A missing descriptor, wrong signer, expired source token, wrong domain, or unavailable internal endpoint must fail closed. If index-from-source fails, check **both** target-index authorization in the backend and source-token authority in the document server. If search yields `UNAVAILABLE` or `NO_PROJECTION` in rich result-card fields, report that status; do not substitute raw source contents. Use closed request IDs and status counts for diagnosis.

The example compose file declares a fixed private subnet (`10.89.24.0/24`) and reserves `10.89.24.10` for the document server and `10.89.24.11` for the backend. Stable internal service addresses prevent a running peer from sending requests to an old address after `podman-compose stop/up` recreates a container. A different compose project name does **not** make that subnet unique. On the verification host, an existing network already used it, so the unmodified `--run` failed during `up` with an address-pool overlap. Before starting an additional local project, inspect `podman network ls` and `podman network inspect` for subnet use. If a collision exists, copy the example compose file into a disposable local file, choose a free private subnet, **change both reserved service addresses within it**, and change `trustedProxy.trustedSources` in a matching local server properties copy. Preserve the proxy's trust boundary; do not broaden it to arbitrary source addresses. Other orchestrators should expose a stable service address or virtual IP to long-lived peers. The backend may also fail startup if the document-server public verification descriptor is absent; the smoke helper supplies the required bootstrap phase. Do not treat a direct one-step `compose up` of this profile as equivalent to the helper's initialization sequence.

**Evidence trail:** compose descriptors, container properties, `document-server-demo-smoke.mjs`, document-server readiness handlers, backend token-issue/export services, and the isolated smoke described above.

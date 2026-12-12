# Preserve and restore source-store state

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Choose the recovery plan

| Topology | Capture coherently | Restore in isolation | Accept before traffic |
| --- | --- | --- | --- |
| Standalone Search Server | Capture [backend state and matching key custody](../search-server/backup-key-custody.md#capture-one-coherent-recovery-set). | Reopen an [isolated state root](../search-server/backup-key-custody.md#reopen-and-verify-before-allowing-traffic) with the recovered configuration and keys. | Check readiness, authentication, authorized search, and the backend audit chain. Reconcile security changes since capture. |
| Source-enabled deployment | Include the Document Server and its verification material. For the shipped Compose profile, capture the [five-volume recovery unit](#the-five-volume-compose-recovery-unit), deployed configuration, and matching backend key custody. | Use the [stopped-writer export and import procedure](#stopped-writer-export-and-import-with-podman) for the shipped profile. | Apply all five [restore acceptance checks](recovery-acceptance.md#the-acceptance-boundary), including current and historical reads and both audit owners. |

A source-store backup is **not** a copy of the largest segment or latest-looking catalog filename. The selected `current` pointer identifies a generation root; that root references catalog pages and sealed payload segments. Historical versions and retained generations may reference older segments. Source disclosure is also governed by domain policy and a separate audit trail. A usable restored service therefore needs both byte-level consistency and the authority material needed to make the same decisions.

```mermaid
flowchart TD
    C[Domain current pointer] --> G[Selected generation root]
    G --> P[Referenced catalog pages]
    P --> S[Referenced sealed payload segments]
    H[Retained older roots] --> R
    M[Durable result-card mappings] --> R
    A[Source audit log and policy] --> R[Restore acceptance]
    S --> R
```

*Figure 1 — The source-store recovery closure.* The graph is per domain. The backend has its **own** index, catalog, identity, token-signing and audit recovery set; restoring only this graph does not restore an end-to-end search product.

## Inventory the recovery set

| State family | Why it matters | First validation after restore |
| --- | --- | --- |
| Domain `current`, selected root and referenced catalog pages | Defines selected source-key, version, file-entry, label and segment records. | The document server opens the selected generation without following unreferenced files. |
| Referenced sealed source segments and any retained historical generations | Holds source bytes for current and permitted historical versions. | Read a synthetic current source and a retained historical version through authorized routes; compare expected fingerprints. |
| `materialization-mappings-v2/` under each source-store domain root | Holds durable `ds:` token-to-source evidence for result cards written by the current indexing path. | Reopen the document server and require previously indexed, authorized cards to remain `MATERIALIZED`; corrupt records must fail closed. |
| Domain permission/label policy and backend token-issue configuration | Determines who can issue scoped source authority and which object is disclosed. | One authorized request succeeds and a mismatched domain/operation/label request is denied. |
| Backend public verification descriptor and private signing-key custody | The document server verifies, but does not own, source-token signing authority. | Readiness reaches the expected state; a newly issued token verifies, while a wrong or expired token fails closed. |
| Source-disclosure audit log and separate backend audit | Retain evidence of protected reads, writes and denials in their respective owners. | Confirm the restored source JSONL file has the expected retained records and that a new synthetic operation appends an event. Use the backend's audit verifier for the backend chain; it does not verify the source JSONL. |

Keep the backend's private signing key outside the document-server volume and outside the public verification descriptor. Keyring password, provider state and sidecars need the same retention and access controls as the encrypted material they protect. A backup with ciphertext but no compatible key material is not a recovery. A backup that contains keys but has uncontrolled access is a security incident risk.

For backend file locations and a standalone key-custody rehearsal, see [Restore Search Server state and key custody together](../search-server/backup-key-custody.md).

## The five-volume compose recovery unit

The shipped `egothor-v4-document-server.compose.yaml` defines five named volumes. Compose prefixes each name with its project name. Exporting only `egothor-document-server-store` can preserve source bytes while losing the authority to read them or the index needed to find them.

| Compose volume | Container mount and owner | Recovery purpose |
| --- | --- | --- |
| `egothor-state` | `/var/lib/egothor` in the backend | Backend identity, encrypted signing-key material, product/index state, and backend audit chain state under `server.root`. Reopening it requires the matching ZeroEcho keyring password and provider material. |
| `egothor-logs` | `/var/log/egothor` in the backend | Rotated operational diagnostics. These are distinct from the backend audit chain under `egothor-state`. Retain according to the site's investigation policy. |
| `egothor-document-server-store` | `/var/lib/egothor-document-server` in the document server | Source-store domain root, selected catalog generation, referenced pages, payload segments, and durable result-card mappings. |
| `egothor-document-server-audit` | `/var/log/egothor-document-server` in the document server | Source disclosure and denial JSONL. It is not the backend's chained audit store. |
| `egothor-document-server-verification` | `/var/lib/egothor-document-server-verification` writable to the backend and read-only to the document server | Public token-verification descriptor. The backend can regenerate a compatible descriptor from the restored private authority; the document server must not be given the private signing key. |

The compose file also bind-mounts three configuration files from `packaging/deployments/`: backend properties, document-server properties, and gateway runtime JSON. Archive the **actual deployed copies** of those files and any external proxy certificate/trust configuration with the recovery record. The example uses a fixed `10.89.24.0/24` internal subnet, reserved addresses `.10` for the document server and `.11` for the backend, and host ports `8443` and `8081`. Stable internal addresses prevent a cached DNS answer from pointing at a previous container address after `podman-compose stop/up`. A separate bounded materialization retry handles a stale pooled TCP connection. A rehearsal on a shared host must choose a free subnet **and adjust both reserved addresses** in a controlled compose copy. These network settings are environmental, not persistent source-catalog data.

### Stopped-writer export and import with Podman

Run the following as a **dedicated Bash script** from the repository root, under the owner of the Podman volumes. It is a procedure template: replace the source project, backup path, target project, port/network settings, and protected secret delivery for the site. `podman volume export` and `import` operate on a whole named volume; an archive is not an application transaction. The script checks that all five selected source volumes exist **before** stopping the compose project, and Bash aborts on a failed stop or export. Confirm the project identity and maintenance window with the service owner before execution. The stop precedes every export so the five archives represent one quiescent service state.

```bash
#!/usr/bin/env bash
set -euo pipefail
source_project=egothor-document-server-source
backup_dir=/protected/egothor-rehearsal
volumes=(egothor-state egothor-logs
  egothor-document-server-store egothor-document-server-audit
  egothor-document-server-verification)

for volume in "${volumes[@]}"; do
  if ! podman volume exists "${source_project}_${volume}"; then
    printf 'Missing source volume: %s\n' "${source_project}_${volume}" >&2
    exit 1
  fi
done
if [[ -e "$backup_dir" ]]; then
  printf 'Backup destination already exists: %s\n' "$backup_dir" >&2
  exit 1
fi
export EGOTHOR_COMPOSE_PROJECT_NAME="$source_project"
podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml \
  --profile document-server down --remove-orphans
install -d -m 0700 "$backup_dir"
for volume in "${volumes[@]}"; do
  podman volume export -o "$backup_dir/$volume.tar" \
    "${source_project}_${volume}"
done
(cd "$backup_dir" && sha256sum ./*.tar > SHA256SUMS)
```

`down` here omits `-v`: it stops and removes the containers but **retains** named volumes. Verify that no other process writes those volumes before export; mere volume existence does not prove that the selected project is disposable or that another writer has stopped. Store the archives, checksum file, deployed configuration, and matching key/provider custody material under access control. The checksum file detects accidental archive change only if its own custody is protected; it is not an audit signature. Sites requiring an independently authenticated capture can apply the [signed evidence gate](backup-evidence.md) before volume import.

Restore on an isolated host or a deliberately separate project. The next **dedicated Bash script** checks all five target names **before creating the first volume**. `podman volume create NAME` can succeed when a volume already exists; without the preflight, `import` could overwrite unrelated state. The checksum check aborts the script on any mismatch.

```bash
#!/usr/bin/env bash
set -euo pipefail
backup_dir=/protected/egothor-rehearsal
restore_project=egothor-document-server-rehearsal
volumes=(egothor-state egothor-logs
  egothor-document-server-store egothor-document-server-audit
  egothor-document-server-verification)

(cd "$backup_dir" && sha256sum -c SHA256SUMS)
for volume in "${volumes[@]}"; do
  if podman volume exists "${restore_project}_${volume}"; then
    printf 'Target volume already exists: %s\n' "${restore_project}_${volume}" >&2
    exit 1
  fi
done
for volume in "${volumes[@]}"; do
  podman volume create "${restore_project}_${volume}"
  podman volume import "${restore_project}_${volume}" \
    "$backup_dir/$volume.tar"
done
export EGOTHOR_COMPOSE_PROJECT_NAME="$restore_project"
podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml \
  --profile document-server up -d \
  egothor-document-server egothor-backend egothor-gateway
```

The checksum command should print `OK` for all five archive names and exit zero. That is the **expected** tool output, not a claim about a customer archive. Before `up`, supply the original `EGOTHOR_ZEROECHO_KEYRING_PASSWORD` through protected operator custody and verify the backend's external provider/sidecar requirements. The compose entrypoint initializes a new identity only if `identity.json` is absent; a restored stack must reopen the imported identity rather than silently bootstrap a new one. Do not retry an identity or key failure by deleting a volume. The target host must have non-conflicting network and host-port settings, and only the target service may attach to these imported volumes. After both services report readiness, inspect the backend's index catalog **and open state**. If the restored index is closed, use the authorized `POST /v1/indexes/{indexId}:open` route before testing search. An index configured for startup auto-open may already be open; an additional open request can report `INDEX_ALREADY_OPEN`. The [backend operations guide](../search-server/operations.md) describes the normal authenticated index lifecycle. A `404` search response immediately after restore can mean **closed index** even when its catalog entry and postings are present.

Readiness, a token-protected current source read, an authorized indexed query and result card, a historical source read where retention is configured, a wrong-scope/label denial, and an audit append form the acceptance check. Compare decoded source bytes or cryptographic fingerprints recorded before the stop with the restored read. A `200` health response by itself is insufficient. Verify the backend's audit chain with its own verification path; merely counting JSONL lines cannot validate that chain. The document-server JSONL needs separate integrity and retention controls. The completed acceptance record should identify the selected source catalog generation, backend index generation, archived checksums, current/historical payload fingerprints, policy fingerprint, HTTP statuses, and retained/appended audit counts, without publishing secrets or source bytes.

## Executed isolated service restart and five-volume restore

An isolated local exercise ran the shipped document-server smoke with ten source-backed result cards. The document-server container was then stopped and restarted **three times** while the backend remained up. The first search after each restart returned all ten cards as `MATERIALIZED`. Next, the three containers were stopped, all five volumes were exported and imported into a different compose project, and new processes reopened the copied state. The restored backend index was explicitly opened before search. A controlled temporary compose copy used a separate internal subnet and matching reserved service addresses; the test projects, archives and volumes were removed afterward. The following is the observed output from the isolated service exercise:

```text
freshPackagingSmoke=PASS
documentServerAddressInitial=10.89.27.10
cardsBeforeRestart=10
documentServerRestartCycle=1
documentServerAddressCycle1=10.89.27.10
cardsAfterRestartCycle1=10
documentServerRestartCycle=2
documentServerAddressCycle2=10.89.27.10
cardsAfterRestartCycle2=10
documentServerRestartCycle=3
documentServerAddressCycle3=10.89.27.10
cardsAfterRestartCycle3=10
processRestartRegression=PASS
copiedVolumes=5
restoredIndexOpen=OPENED
cardsAfterVolumeRestore=10
fiveVolumeRestoreRegression=PASS
```

The verification required ten materialized cards at each search boundary and checked each card’s materialization state. The document-server address stayed at `10.89.27.10` across all three restarts in the isolated subnet. The exercise reuses the same protected keyring password and the copied source store, including `materialization-mappings-v2/`. A separate earlier cold-copy fixture compared current source bytes and a retained historical version. Neither exercise validates customer filesystem power-loss behavior, archive corruption handling, source-audit record integrity, or the backend audit chain.

```mermaid
sequenceDiagram
    participant B as Reopened backend index
    participant D as Restarted document server
    participant M as Durable mapping file
    participant S as Source catalog and segment
    B->>D: materialize-result(ds token)
    D->>M: Read and verify token-bound record
    M-->>D: Canonical source key and file-entry ID
    D->>S: Resolve source and enforce current authority
    S-->>D: Authorized source evidence
    D-->>B: MATERIALIZED card
```

*Figure 2 — A restored result card.* The mapping file supplies identity evidence, not read authority. The document server still evaluates token scope and stored object labels. A missing token mapping remains non-disclosing; damaged or invalid mapping state fails closed. The [binary record layout](catalog-and-segments.md#durable-result-card-mapping-records) and its publication order are documented separately.

This first exercise did **not** perform a historical HTTP read, wrong-label denial, corrupted-archive test, backend audit-chain verification, or measurement on a customer filesystem. A [subsequent isolated extension](recovery-acceptance.md#observed-isolated-five-volume-extension) verified historical HTTP bytes, wrong-operation-scope denial, source-audit prefix continuity, and the backend chain after a separate five-volume restore. A [classified-source restore](recovery-acceptance.md#observed-results-for-the-classified-witness) also verified distinct-subject object-label decisions. Malicious archive corruption and target-filesystem qualification remain open. The storage-layer fixture below independently proves a historical read within a small offline copy of the source store.

## Rehearse a consistent capture

1. Establish a maintenance window, identify all backend and document-server writers, and record the selected index manifest and source catalog generations. For the simplest reference procedure, **stop writes and both services cleanly**. An online snapshot is acceptable only after its filesystem and application consistency have been separately qualified.
2. Capture the full owning state roots, not selected filenames, plus configuration, identity/pipeline catalogs, relevant key/provider material, and separate audit stores under the site's backup custody policy. Record checksums and the backup tool's success or failure. Avoid copying a live mutable `current` pointer at a different instant from its referenced pages and segments.
3. Restore into an **isolated** state root with no route to production clients. Preserve ownership and permissions; supply the matching private keyring material through its normal secure mechanism. Do not initialize a new empty catalog over the restored root.
4. Start the backend and document server using the documented bootstrap/reopen sequence. Confirm backend readiness and document-server verification readiness separately. An absent public descriptor is a closed state, not permission to bypass token checks.
5. Execute a synthetic source-key current read, version read where retained, backend index-from-source or existing indexed-query check, and one result-card materialization. Check an authorized positive path and at least one denial for wrong scope or label. Confirm that each owning audit store retains the expected prior records and records new events. Verify the backend chain with its supported verifier; the source JSONL needs separate retention and integrity controls.
6. Record the observed generation IDs, object fingerprints, HTTP statuses, request IDs, and timestamps in the rehearsal record. Compare them with the backup inventory. Keep the restored copy separate from the operational service until the recovery owner accepts the result.

## Executed storage-layer cold-copy exercise

The repository includes a [source-store cold-copy example](examples/DocsKappaColdCopy.java) for developers who need to inspect the catalog's recovery boundary. It uses **internal** Document Store classes, so it is an educational and regression exercise rather than a supported application API or an operator backup utility. Run it from the repository root with Java 25 after compiling the document-store module:

```console
$ ./gradlew -q :egothor-document-store:classes
$ mkdir -p build/classes/docs-kappa
$ javac -cp egothor-document-store/build/classes/java/main \
    -d build/classes/docs-kappa docs/document-store/examples/DocsKappaColdCopy.java
$ java -cp build/classes/docs-kappa:egothor-document-store/build/classes/java/main \
    org.egothor.documentstore.internal.kappa.DocsKappaColdCopy
copiedFiles=21
selectedGeneration=2
selectedGenerationMatches=true
policyFingerprintMatches=true
currentBytesMatch=true
historicalBytesMatch=true
```

This output comes from the isolated storage-layer exercise. The program writes two synthetic versions, completes all writes, copies the **whole** store root to a separate directory, opens the selected generation from the copy, and compares its descriptor, policy fingerprint, current payload and earlier payload with the pre-copy values. The test only establishes these properties for a small stopped-writer source-store fixture on the local filesystem. It does not exercise document-server token verification, source-object authorization, audit continuity, backend index recovery, process restart, filesystem power-loss behavior or a customer backup tool. The separate compose exercise above covers some of those service boundaries but does not close the remaining deployment-specific acceptance checks.

## Recovery objectives and failure interpretation

The present site has **no measured recovery time or recovery point objective**. Define RTO and RPO from the deployment's business need, then measure them in a rehearsal including key retrieval, source catalog validation, index reopen, policy checks, and audit continuity. A healthy `/health/live` response does not prove that a source payload, retained version, or protected search result can be recovered. The document-server functional smoke demonstrates a fresh local path and does not exercise these steps.

If the selected catalog root or referenced page/segment fails validation, preserve the entire restored copy and the error evidence. Do not select a greater generation number, edit a digest, or reconstruct a pointer from filenames. Re-acquire a coherent backup or use an explicitly reviewed recovery procedure. Cleanup is retention maintenance, not repair. If a valid source catalog opens but backend search is empty, check the **separate** index state and analyzer/profile compatibility before reingesting; a source object is not automatically an indexed document.

**Evidence trail:** source-store catalog and segment readers, source-key route tests, backend token-issue and public verification export, [source-store file map](catalog-and-segments.md), and current local smoke evidence. **Owner and review point:** deployment operations owner; sign off only after an executed restore drill on the target filesystem and security profile.

# Restore Search Server state and key custody together

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Recovery procedure</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

A backup is usable when the restored process can open its durable state, resolve the same key references, and authenticate and authorize the intended subjects. This guide covers the standalone Search Server with the bundled ZeroEcho provider. For the source-enabled deployment, add the Document Server volumes and the shared public verification descriptor using the [five-volume recovery procedure](../document-store/backup-and-restore.md#the-five-volume-compose-recovery-unit).

## Capture one coherent recovery set

Stop all writers to the affected state, including key administration, or use a consistent snapshot procedure validated for the deployment. Retain the protected configuration and the deployment's storage layout. Include any separate mounts beneath `server.root` in the same capture as the catalog. Restore those mounts to isolated copies at the corresponding paths.

| Capture | Recovery dependency |
| --- | --- |
| Server properties, catalog, index-local settings, index roots and pipeline registry | The catalog and index-local settings identify the managed targets, the published index state and the analysis contract. |
| Identity repository and key-reference catalog | Restored identities, credential records, permissions and key references must agree with the restored provider state. A credential ID or provider reference alone cannot authenticate a client. |
| ZeroEcho keyring and its sidecars | The shipped backend uses `<server.root>/security/bootstrap-zeroecho.keyring`, together with `bootstrap-zeroecho.keyring.nonce` and `bootstrap-zeroecho.keyring.lock`. Preserve the owning directory and its permissions. |
| Keyring password in separate protected custody | The process receives `EGOTHOR_ZEROECHO_KEYRING_PASSWORD` through its protected startup environment. Recover the password that belongs to the captured keyring. Keep it separate from the archive and available to authorized recovery operators. |
| Backend audit directory and operational logs | Preserve the audit segments and chain state as one set. Retain the separate rotated diagnostics according to site policy. |
| Reverse proxy and external provider material | Preserve the deployed proxy configuration, trust stores, and relevant provider custody information. Apply the site's controls to private TLS material and external providers. |

The nonce sidecar carries provider reservation state. The lock sidecar coordinates exclusive ownership of one filesystem path. It cannot coordinate two copies of the keyring. Copy the complete provider directory as a stopped-writer set. Continue writes from only one copy, including during isolated rehearsals. Use a disposable keyring for a rehearsal that will write while the source deployment continues to operate. For a stale capture taken before later provider writes, use a provider-qualified recovery procedure before allowing writes.

## Reopen and verify before allowing traffic

1. Restore to an isolated state root and restore service ownership and permissions. Point the launcher at the restored configuration. Use the existing root and matching keyring password. Bootstrap is reserved for a new installation.
2. Check process start and readiness. Read the management inventory and open a manually managed index if necessary. Check both the catalog state and runtime search availability using the [standalone restart procedure](standalone-restart.md#interpret-discrepancies).
3. Authenticate with an authorized recovery credential and a permitted test credential backed by a known provider reference. Run a synthetic search and check the returned record. Inspect the [backend audit chain](audit-events-api.md). In a source-enabled deployment, also verify policy-controlled source disclosure and result-card materialization under the recovered signing authority.
4. Reconcile security changes made after the capture boundary before admitting traffic. Pay particular attention to retired credentials, revoked grants and changed provider references. A retained local chain can verify the captured history while omitting changes made after capture.

| Observation | Check first |
| --- | --- |
| Startup reports that the keyring password is unavailable | Check delivery of the environment secret under the deployed service identity. |
| Startup reports that the ZeroEcho keyring could not be opened | Verify that the password belongs to the capture, that the provider files are coherent and owned by the service account, and that no other process holds the keyring. Preserve the failing copy for diagnosis. |
| Service is reachable but a previously issued test bearer fails | Check restored credential status, time bounds, subject and verifier-reference availability. Use another authorized credential for inventory instead of issuing a replacement key over an unexplained mismatch. |
| Authentication succeeds but an expected index remains unavailable | Check its runtime handle, index configuration, catalog, provider references and on-disk generation. Use authorized diagnostics to establish the cause. |
| Ordinary search works but source-backed cards are unavailable | Check the Document Server's readiness, matching public verification descriptor and recovered source mappings. The Search Server's private source-token signing key stays in backend custody. |

## Executed standalone recovery rehearsal

Run the [recovery script](examples/check-key-custody-restore.sh) from the repository root with the installed Search Server distribution, JDK 25, Bash, OpenSSL, jq and curl 8.3 or later. Set `EGOTHOR_CUSTODY_CHECK_PORT` to an unused loopback port if needed. The script creates an isolated fixture and retains its protected scratch directory. It does not handle live deployment data.

The fixture provisions a ZeroEcho verifier, issues a test bearer, and writes one searchable document. It stops the original process before copying the state and checks that the keyring and nonce sidecar match the capture. The script starts the copy with an unrelated password, verifies that startup fails, then checks that both files still match. Using the original password, it reopens the copy and authenticates with the previously issued bearer. The bootstrap credential authorizes the index open, search and audit checks. The original process stays stopped throughout the rehearsal.

```console
$ bash docs/search-server/examples/check-key-custody-restore.sh
daemonReadiness=READY
issuedCredentialBeforeCopy=OK
daemonStopExit=143
copiedKeyringAndSidecars=3
wrongPasswordStartupExit=2
daemonReadiness=DEGRADED
issuedCredentialAfterRestore=OK
OPENED
afterIndexOpen=READY
restoredHits=1
restoredAudit=VALID
daemonStopExit=143
```

The restored daemon authenticated the existing bearer while readiness was `DEGRADED`. In this fixture, the restored index still had a persisted open state and needed an explicit runtime open. That operation brought readiness to `READY`. The two `143` statuses follow the script's deliberate `SIGTERM` shutdown. The script itself exited successfully.

**Implementation trail.** `ServerStateBootstrapService`, `HttpRuntimeAssembly`, and `ZeroEchoSecretProvider` define the keyring path, password intake, and startup behavior. ZeroEcho owns the storage layout and sidecar contracts.

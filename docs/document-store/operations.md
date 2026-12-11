# Operate the default-domain source store

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

## Authority and endpoint checklist

| Action | Endpoint owner | Credential |
| --- | --- | --- |
| Configure domain permission policy and issue source token | Search backend | Backend administrative bearer credential. |
| Store or read source key | Document server | Short-lived document-server token with matching domain and operation scope. |
| Index from source into a target index | Search backend, which calls document server | Backend credential for target index; source authority supplied through the supported orchestration. |
| Ordinary search and default-domain result card | Search backend | Search-authorized backend session; no caller-supplied document-server token in the configured ordinary path. |

The document-server process stores its source catalog and audit separately from the kernel index. The backend exports only a public verification descriptor to the document-server shared volume. The [backend authority and handoff reference](backend-handoff.md) explains the policy, token, and index-from-source requests used by the helpers below. A 503 from token-protected routes before readiness is an expected fail-closed state, not permission to bypass verification.

## Safe local workflow

1. Run the deployment helper's `--plan` and then its isolated `--run` smoke; see the [deployment guide](../search-server/deployment.md) for a verified plan transcript.
2. For a manually operated local demo, assemble the backend root API key from the bootstrap credential ID and caller-held suffix in secret custody. Set `EGOTHOR_ROOT_API_KEY` only in the operator process environment.
3. Run `node packaging/deployments/document-server-token.mjs --ensure-policy --print-token` only where its printed short-lived token can be captured without logs or history. The helper updates the default-domain current-subject grant through backend policy routes, then issues a scoped document-server token. Export it as `EGOTHOR_DOCUMENT_SERVER_TOKEN` for the source-store step.
4. Run `node packaging/deployments/document-server-docs-index.mjs --dry-run` first. Review selected repository-relative document names, sizes, safe source-key fingerprints, and skips. Then run the same helper without `--dry-run`; it stores sources in the document server and requests backend index-from-source into `idx-docs-demo`.
5. Clear the source token from the operator environment. Run `node packaging/deployments/document-server-search-verify.mjs --query rendered` with backend authority. This ordinary search verification does not pass `documentServerToken` or `documentServerFileEntryId`. Inspect the `MATERIALIZED` expected-card state and closed rich-field statuses.

The helper output contains counts and fingerprints rather than raw source keys or file bodies. `--dry-run` must not write either service. The source helper reads bounded Markdown from configured repository documentation inputs; it is a local release demonstration, not an unrestricted crawler or production import framework.

## Failure matrix

| Observation | Check | Safe response |
| --- | --- | --- |
| Document server not ready | Public verification descriptor and backend exporter | Restore valid public descriptor and restart/recheck; never copy private signing material into the document server. |
| Source route denied | Token expiry, domain, operation scope, security labels | Issue a new correctly scoped token through backend policy; do not lower labels to make the test pass. |
| Index-from-source denied | Target-index ACL/BLP/Biba and source authority | Diagnose each decision point independently. |
| Search returns no expected card | Index state, query, selected corpus, materialization status | Recheck the ingestion report and backend result-card state; do not expose raw source payload as a fallback. |
| Catalog or payload validation fails | Active catalog generation and referenced sealed segment | Stop mutation, preserve evidence, use supported diagnostics; do not edit files or scan for an apparent latest artifact. |

For disposable local scratch data, `document-server-demo-reset.mjs --demo-root <safe-path>` previews targets and requires `--confirm-reset` for deletion. Named compose volumes are separate and must not be deleted as a routine repair step. Production source payloads, catalog history, and audit records require a documented retention and backup process; the local functional smoke does not validate restore.

**After a document-server restart:** inspect the backend index's open state, then verify both hits **and** source-backed result cards. The document server reopens token-to-source evidence from durable mapping files under the source-store domain root. The [isolated restart and five-volume restore exercise](backup-and-restore.md#executed-isolated-service-restart-and-five-volume-restore) returned ten `MATERIALIZED` cards after each boundary. An unknown token remains non-disclosing; damaged mapping state fails closed. Do not broaden a reader's permission or disclose raw source bytes as a fallback.

**Evidence trail:** source-key route handlers, backend token and index-from-source services, deployment helper scripts, source-store catalog tests, and current implementation. Manual helper calls above are procedures derived from implemented scripts; the live combined smoke outcome is recorded on the status page.

# Bootstrap and administer an index

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--admin">Administration</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## Bootstrap is a one-time CLI operation

A clean state root contains no authenticated subject. For a **standalone installation**, run the exported `egothor-server` launcher as the dedicated state owner with `EGOTHOR_ZEROECHO_KEYRING_PASSWORD` supplied through protected environment. Supply a high-entropy bootstrap token suffix through standard input; do not put it in a command-line argument. Replace the two paths with paths owned by the operator before running:

```bash
EGOTHOR_STATE_ROOT=/var/lib/egothor
EGOTHOR_BOOTSTRAP_SUFFIX_FILE=/run/secrets/egothor-bootstrap-suffix
egothor-server --init --server-root "$EGOTHOR_STATE_ROOT" \
  --runtime-mode PRODUCTION --access-mode REQUIRED \
  --bootstrap-token-stdin < "$EGOTHOR_BOOTSTRAP_SUFFIX_FILE"
```

An isolated standalone bootstrap used the installed distribution with a fresh `build/docs-standalone-bootstrap` root, a generated high-entropy suffix sent through stdin, and a generated keyring password held only in the process environment. Its sanitized output was:

```console
EGOTHOR server state initialized.
rootSubjectId=sub-<generated-id>
rootRoleId=root-admin
apiKeyCredentialId=api-key-<generated-id>
apiKeyTokenFormat=api-key-<generated-id>.<caller-supplied-token-suffix>
verificationSecretRef=api-key-bootstrap-verifier
secretMaterial=redacted
exitStatus=0
```

Only the generated IDs were redacted in this transcript; the launcher never printed the token suffix. The usable root API key is `<apiKeyCredentialId>.<caller-held-suffix>`. Keep the suffix and keyring password in independent secret custody. Bootstrap refuses a non-empty root; never delete existing catalog or keyring files to force it. The launcher writes identity, catalog, indexes, audit, and pipeline state and bounded provenance. This test established clean initialization, not daemon readiness or backup recovery.

The initialized root contains `catalog/`, `indexes/`, `audit/`, `pipelines/`, and owner-protected `security/`. The bootstrap identity is in `security/identity.json`; `audit/bootstrap-provenance.json` contains bounded identifiers and `secretMaterial=redacted`-equivalent provenance, not a backup or credential export. The keyring and its lock/nonce state belong to the configured secret provider. Check the directory and provenance file through ordinary read-only filesystem inspection under the service account; never use their contents as a substitute for the authenticated administrative API.

| Bootstrap input or state | Expected safe outcome |
| --- | --- |
| Missing `--init` or `--bootstrap-token-stdin` partner flag | Command usage failure. |
| Blank, longer than 512 characters, or dotted suffix | Input rejection before a usable root key is issued. |
| Existing nonempty state root | Bootstrap refused; retain the state for normal reopen or supported recovery. |
| Wrong or missing keyring password at later start | Keyring unlock/startup failure; do not generate a replacement keyring over existing state. |

These are failure contracts derived from the bootstrap service and launcher, not a transcript of every failure. An installation rehearsal should record the actual status and redacted diagnostic for its build.

## Authenticate and inspect capability

Use a client that redacts `Authorization` headers in logs. The following requests are **illustrative commands** using placeholders; substitute the actual endpoint and secret at execution time. The server may return a policy-selected hidden `404` for inaccessible objects.

```bash
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/session/current
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/security/permissions
```

The API examples below assume a standalone server reachable on `http://127.0.0.1:8080`. In the local Compose assembly, the backend port is internal; send the same requests through the gateway at `http://127.0.0.1:8443` instead. The first response should identify the current subject safely; the second lists closed permission names. Do not copy raw bearer values into shell history or terminal captures. A browser session and a root API key are different credentials. Create ordinary subjects and roles before delegating operations; group membership does not automatically grant a role.

## Create, grant, and open

The supported standard preset constrains index creation. The following JSON uses synthetic identifiers; execute only after reviewing the selected profile and the actual permission catalog.

```bash
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","displayName":"Example index","ownerSubjectId":"<SUBJECT_ID>","preset":"STANDARD_PLAIN_TEXT_V1"}' \
  http://127.0.0.1:8080/v1/indexes
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  -H 'Content-Type: application/json' \
  --data '{"indexId":"idx-example","principalKind":"GROUP","principalId":"<GROUP_ID>","permission":"INDEX_SEARCH"}' \
  http://127.0.0.1:8080/v1/security/indexes:grant-acl
curl -fsS -X POST -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/indexes/idx-example:open
```

An ACL grant is only the discretionary layer. The session, accepted-authentication policy, BLP, Biba, compartments, conflict policy, and index state must also permit search. Ownership does not bypass those checks. `:close` drains the serving handle without deleting persistent state. Configure `/v1/indexes/{indexId}/auto-start` only after deciding global and per-owner startup quotas; owner status alone is not sufficient for that operation.

## Analyzer pipelines and versioned bindings

`GET /v1/pipelines/components` lists the safe code-free component catalog. A template is drafted, simulated on synthetic input, activated, and then bound to an index with the descriptor fingerprint returned by template detail. Binding materializes an index-local snapshot; editing a global template does not silently rewrite old postings. A change that alters token bytes or positions requires a deliberate reindexing strategy. Do not load arbitrary classes, scripts, JARs, URLs, or filesystem paths through the template API.

## Configure security deliberately

Create a confidentiality and integrity level registry before referring to non-default labels. Set subject maximum clearance and integrity metadata, then configure the index's classification, compartments, integrity policy, accepted-authentication policy, and ACLs. Follow the [worked label-policy setup](label-policy-setup.md) for request bodies, order, and denial cases. Test a permitted and a denied subject. Under `NO_WRITE_DOWN`, supply validated source classification evidence; under a trusted-ingest requirement, supply the allowed trust profile. Do not weaken label ranks to make a demonstration pass. Read `GET /v1/security/indexes` to verify the effective safe policy summary.

## Verify and recover

```bash
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/indexes
curl -fsS -H 'Authorization: Bearer <ROOT_API_KEY>' \
  http://127.0.0.1:8080/v1/indexes/idx-example/diagnostics
```

Check state, owner, labels, ACL, pipeline binding, and bounded diagnostics. A failed open can be caused by quota, incompatible storage, unavailable key provider, or policy. Use the reported safe status and audit request ID; do not inspect or edit index files as a substitute for supported diagnostics. See [operations](operations.md) for readiness and audit review.

**Evidence trail:** server launcher and CLI parser, lifecycle and security route handlers, and current tests. This is a task guide; the complete schema and conditional route inventory remain in the versioned API contract.

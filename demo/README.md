# Local BLP/Biba search demo

This directory starts the EGOTHOR backend and its bundled frontend gateway with Podman Compose,
then configures identities, three physical indexes, two named metaindexes, and a bounded Markdown
corpus. The files are public repository documentation. Their `INTERNAL` label is an **example
authorization label**, not a claim that the source files contain confidential information.

## Requirements and order

Use Java 25, Node.js, Podman, `podman-compose`, and the repository Gradle wrapper. Run commands
from the repository root. The gateway binds only to `127.0.0.1`; its port is plain HTTP despite the
port number `8443`.

1. Edit [config.json](config.json) to select the local port, account names, labels, source directories,
   and metaindex membership. Keep subject IDs unique canonical `sub-<UUID>` values. The supported
   demo labels are `PUBLIC` (rank 1), `INTERNAL` (rank 2), `TOP_SECRET` (rank 100), `LOW` (rank 0),
   `APPROVED` (rank 3), and `HIGH` (rank 100). Leave secrets out of JSON.
2. Set private bootstrap and keyring secrets in your operator shell. Use values generated for this
   disposable demo and retain the keyring password for every later start:

   ```bash
   export EGOTHOR_BOOTSTRAP_TOKEN_SUFFIX="$(openssl rand -hex 24)"
   read -rsp 'Keyring password: ' EGOTHOR_ZEROECHO_KEYRING_PASSWORD; echo
   export EGOTHOR_ZEROECHO_KEYRING_PASSWORD
   demo/init.sh
   ```

3. Set passwords for the browser accounts. Each password is read from the named environment
   variable and sent to the backend CLI on standard input. It is never placed in the configuration
   file or a command argument:

   ```bash
   read -rsp 'Admin password: ' EGOTHOR_DEMO_ADMIN_PASSWORD; echo
   read -rsp 'Public reader password: ' EGOTHOR_DEMO_PUBLIC_PASSWORD; echo
   read -rsp 'Approved reader password: ' EGOTHOR_DEMO_APPROVED_PASSWORD; echo
   read -rsp 'Internal reader password: ' EGOTHOR_DEMO_INTERNAL_PASSWORD; echo
   export EGOTHOR_DEMO_ADMIN_PASSWORD EGOTHOR_DEMO_PUBLIC_PASSWORD
   export EGOTHOR_DEMO_APPROVED_PASSWORD EGOTHOR_DEMO_INTERNAL_PASSWORD
   node demo/configure.mjs
   unset EGOTHOR_DEMO_ADMIN_PASSWORD EGOTHOR_DEMO_PUBLIC_PASSWORD
   unset EGOTHOR_DEMO_APPROVED_PASSWORD EGOTHOR_DEMO_INTERNAL_PASSWORD
   ```

   `init.sh` saves the non-secret bootstrap credential ID in `.state/bootstrap-id`;
   `configure.mjs` combines it with the suffix still held in your shell. Alternatively set
   `EGOTHOR_ROOT_API_KEY` from external
   secret custody. Record the one-time TOTP seeds printed for `admin` and the readers in your
   authenticator. Each browser login requires username, password, and a current TOTP code. The
   script stops the backend while it provisions local credentials because the running backend holds
   an exclusive keyring lock. It then starts the services again. It keeps a non-secret local
   completion marker in `.state/accounts.json`. If credential
   provisioning stops midway, inspect the account state before rerunning; do not delete the marker
   to try to recreate an existing credential.

4. Ingest the selected Markdown files using short-lived API keys for dedicated writer subjects:

   ```bash
   node demo/index.mjs
   ```

   The indexing script recursively selects regular Markdown files in sorted order, up to each
   index's `maxDocuments` (1–64). Files over 128 KiB and non-Markdown files are skipped. The
   default configuration selects several dozen files across the three indexes. Configuration
   generates one ZeroEcho verifier key reference per writer. Indexing issues a
   30-minute API credential in memory, sends bounded NDJSON records, and disables that credential
   at the end. On an unexpected process termination the credential expires after 30 minutes.
   `EGOTHOR_ROOT_API_KEY` or the original bootstrap suffix is needed for this step.

5. Open `http://127.0.0.1:8443/` (or your configured port). Sign in as a reader, select
   `Documentation by current clearance` or `Approved documentation`, and search for `EGOTHOR`,
   `index`, or `security`. The `admin` account can use `/console` for inspection. To stop the
   containers while preserving state, run `podman-compose -f demo/compose.yaml stop`. The named
   volumes are intentionally left intact. Removing volumes destroys this disposable demo state,
   including its audit history.

## What the configuration creates

| Identity | BLP clearance | Biba integrity | Direct physical search | Purpose |
| --- | ---: | ---: | --- | --- |
| `admin` | `TOP_SECRET` 100 | `HIGH` 100 | Administrative role | Browser administration |
| `reader-public` | `PUBLIC` 1 | `LOW` 0 | No | General reader |
| `reader-approved` | `INTERNAL` 2 | `APPROVED` 3 | No | Shows Biba read restriction |
| `reader-internal` | `INTERNAL` 2 | `LOW` 0 | No | Shows BLP higher clearance |
| Public and internal indexers | Same BLP level as their target | `HIGH` 100 | No | Write documents only |

The two indexers are API identities, not browser accounts. Each writer receives only add and
update ACL rights on its assigned indexes, because the supported stream is an upsert path. The
regular readers receive per-index `INDEX_SEARCH` and `INDEX_READ_METADATA` ACL grants so that
metaindex results can display document titles and source paths. They never receive
`INDEX_SEARCH_DIRECT`, `INDEX_MANAGE`, or administration roles. The backend enforces this
distinction: `/v1/search-targets` exposes named metaindexes, while the direct physical search
route is denied to a reader even when its underlying index can participate in a metaindex search.
The reader's `/v1/indexes` inventory is empty in this configuration.

| Physical index | Source group | BLP | Biba | Public reader | Approved reader | Internal reader |
| --- | --- | --- | --- | --- | --- | --- |
| `idx-demo-public-low` | README and Theta operations | `PUBLIC` 1 | `LOW` 0 | Allowed | Denied by Biba | Allowed |
| `idx-demo-public-approved` | Architecture documents | `PUBLIC` 1 | `APPROVED` 3 | Allowed | Allowed | Allowed |
| `idx-demo-internal-low` | Engineering, deployment, and operator docs | `INTERNAL` 2 | `LOW` 0 | Denied by BLP | Denied by Biba | Allowed |

`meta-demo-all` contains all three physical indexes. Each request selects only the members that
the current reader may search. `meta-demo-approved` contains the public approved index. Neither
metaindex is a separate physical copy, and neither grants access beyond the underlying physical
authorization decision. The frontend displays only named search targets, not hidden member lists.

The confidentiality policy uses `NO_READ_UP`: a reader cannot read a higher classified index.
Its write rule is `SAME_LEVEL_WRITE`, so the public and internal writers are separate. The direct
HTTP ingest route does not carry a trusted source classification rank; using `NO_WRITE_DOWN` for
that route would reject the write without such evidence. The integrity policy uses `NO_READ_DOWN`
and `NO_WRITE_UP`: an approved reader cannot ingest lower-integrity information by reading a
`LOW` index, and a low-integrity writer cannot write into an `APPROVED` index. The writer accounts
have `HIGH` integrity for the bounded demo ingestion task. ACLs remain required even where a
subject's labels satisfy BLP and Biba.

## Editing and deployment boundary

`config.json` controls the demo identities, source assignment, labels, and metaindex definitions.
`server.properties` controls backend runtime settings; `runtime-config.json` controls public
frontend deployment text. `compose.yaml` mounts these files and builds the existing backend and
gateway images. Changing a policy or a source list on an already configured state requires an
operator review of the existing subject, index, and metaindex state before rerunning the scripts.
The scripts do not silently revoke old ACLs or remove prior documents when configuration shrinks.

This assembly is for local evaluation. Production deployment needs an externally secured HTTPS
gateway, managed keyring and account secrets, protected state and audit volumes, operational
backups/recovery, monitoring, and a reviewed source-classification process. The editable JSON can
be used as a planning template, but the local HTTP Compose stack is not a production deployment.
The backend retains `Secure` browser cookies; modern browsers permit these on loopback. Keep the
gateway bound to loopback while using plain HTTP.

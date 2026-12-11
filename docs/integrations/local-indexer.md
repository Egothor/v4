# Index a local directory

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The local indexer has two targets with different ownership. **Direct** mode creates a persistent local resident index and currently accepts `text/plain` with the `plain-text` or `plain-text-lowercase` analyzer. **Server** mode streams raw source bytes and safe descriptors to `POST /v1/indexes/{indexId}/document-sources:stream`; the backend performs [extraction](../analysis/formats.md), authorization, audit, and index mutation. A direct index is not automatically registered with a server, and a server upload does not create a local index.

```mermaid
flowchart LR
    F[Local file tree] --> W[Local indexer: discover, map URL, derive key]
    W -->|direct mode: supported text| R[(Local resident index)]
    W -->|server mode: EGDS v1 source stream| B[Backend: authorization and extraction]
    B --> I[(Server index)]
```

*Figure 1 — The two targets share discovery and identity rules but have separate storage, authentication, and audit boundaries.*

## Prepare one source and inspect the mapping

Use JDK 25 from the repository root. Create a disposable input directory and a plain-text file. The following transcript used `build/docs-indexer-source/example.txt` containing 73 UTF-8 bytes. `build/` is disposable repository-local test state; choose a different target for persistent use. The Gradle application task runs with a module working directory, so pass absolute source and target paths, or install the distribution and invoke its launcher directly.

```console
$ ./gradlew -q :egothor-local-indexer:run --args='--help'
EGOTHOR local directory raw-source indexer

Usage:
  egothor-local-indexer index --server <url> --index <indexId> --map <localRoot>=<publicBaseUrl> [options]
  egothor-local-indexer index --target local-directory --target-directory <path> --source-root <path> --default-base-url <url> [options]
# ... additional options omitted here
```

The help command exited `0`; its complete option list is available through the installed launcher. Run a dry run before mutation:

```console
$ ./gradlew -q :egothor-local-indexer:run --args='index --target local-directory --target-directory /home/galambos/work-home/v4/build/docs-direct-index --source-root /home/galambos/work-home/v4/build/docs-indexer-source --default-base-url https://example.invalid/docs/ --include *.txt --analyzer plain-text-lowercase --dry-run'
targetMode=local-directory
discovered=1
documents=1
selected=1
skipped=0
totalBytes=73
documentKeyStrategy=CANONICAL_PUBLIC_URL_UTF8_V1
analyzer=plain-text-lowercase
mutations=0
/home/galambos/work-home/v4/build/docs-indexer-source/example.txt -> https://example.invalid/docs/example.txt key=https://example.invalid/docs/example.txt bytes=73
```

*Observed output; exit status `0`.* The path is specific to the verification checkout. Substitute the absolute paths on your machine. The `*.txt` pattern selects a file at the source root; `**/*.txt` did not select this root-level file in the exercised run. The `.invalid` domain is a reserved example, not a reachable content service. A dry run does not contact the backend, create a target, or print file contents.

## Build a direct local index

Remove `--dry-run` from the reviewed command. In the exercised run, the same discovery and identity lines appeared, without `mutations=0`; the command exited `0` and created the target index. Direct mode refuses a nonempty target by default. Keep the target outside the source root and do not use `--replace-existing` on a directory holding data you need. The analyzer's lowercase stage is deterministic one-code-point lowercasing, not full Unicode case folding. Direct mode does not accept PDF, Office, HTML, or Markdown content.

For a reusable installation, run `./gradlew :egothor-local-indexer:installDist` and use `egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer`. This avoids the Gradle task's working-directory ambiguity. To query or reopen the result, use a compatible [kernel lifecycle](../kernel/query-and-lifecycle.md) client; direct mode itself is a build utility, not a browser search server.

## Upload sources to a server

Use the server target only after creating and opening the target index and granting the calling subject index mutation authority. Map the source root to a public base URL and supply a bearer credential through a protected environment variable or mounted secret file:

```bash
egothor-local-indexer index \
  --target server \
  --server https://search.example.org \
  --index idx-docs \
  --map /srv/published/docs=https://docs.example.org/ \
  --include '*.pdf' \
  --bearer-env EGOTHOR_INDEXER_TOKEN \
  --dry-run
# Remove --dry-run after checking every URL and selected file.
```

The [server upload and resume walkthrough](local-indexer-server-upload.md) shows executed CLI commands and target readback for text, HTML and PDF fixtures. The [office and legacy-text walkthrough](local-indexer-office-and-charset.md) covers DOC, DOCX and ODT and shows how to verify uploads after explicit conversion to UTF-8. Server mode sends raw bytes with content type, size, last-modified time, root-relative path, source URL, and metadata profile. The [server API](../search-server/http-api.md) and [security model](../search-server/security-model.md) govern acceptance and extraction. `--gzip auto` is the default. Choose `--gzip on` or `--gzip off` to set the transport explicitly.

For repeatable jobs, `--config path/to/indexer.yaml` accepts the documented constrained YAML subset: top-level sections, scalar fields and lists, and URL aliases. Put only the *name* of a bearer environment variable in configuration. Unsupported YAML tags, anchors, executable extensions, and multi-document streams are rejected. Avoid embedding secrets in command arguments or configuration.

## Identity, resume, and recovery

A root mapping converts a normalized relative path into a public URL. For example, `Team Plan.pdf` beneath `/srv/published/docs` maps to `https://docs.example.org/Team%20Plan.pdf`. The canonical URL can itself be the document key, or the configured policy can derive `url-sha256:<sha256(canonical-url)>`. Duplicate URLs or keys fail before mutation. An alias for `docs/api` takes precedence over `docs` for files beneath both aliases. A public URL is logical identity; the local absolute file path is diagnostic input, not a portable identifier stored in the index by default.

The [document-identity walkthrough](local-indexer-identity.md) compares emitted keys across both modes and shows what a key-strategy change does to an existing managed index.

For server upload, `--state /var/tmp/egothor-docs.state` records per-document progress and `--resume /var/tmp/egothor-docs.state` reads it on restart and updates it as the run progresses. Check that the file exists before resuming because a missing state file starts with empty progress. The V2 state header binds the normalized server, index, route/media type, key strategy, run identity, and mapping fingerprint. A changed mapping or changed already-accepted file fails closed. State contains metadata and statuses. Its same-directory temporary write and replacement protect local state, but a crash between backend acceptance and recording acceptance can cause a replay. Use deterministic keys and reconcile ambiguous results with server state. A document already recorded as rejected is skipped on resume. Correct input or authority before starting a reviewed new run.

**Failure checks** · On a first run with zero selected files, check the glob and source root. On resume, also check whether the files were already processed. Use server mode for formats supported by the backend extractor. Resolve duplicate keys through URL mapping and investigate HTTP denials through the backend subject, target index and access policy. Keep source bytes and credential values out of shared diagnostics.

# EGOTHOR Local Indexer

`egothor-local-indexer` is a standalone Java operator utility for indexing local files. It maps
local files to public URLs, derives deterministic document keys from those URLs, and supports two
explicit target modes:

- **server upload mode** sends raw source bytes and safe source descriptors to an EGOTHOR backend.
  Backend authorization, audit, extraction, enrichment, and indexing policy remain authoritative.
- **direct local-directory mode** builds a persistent EGOTHOR resident index in a configured local
  directory without `egothor-server`.

Server upload mode does not parse PDF, DOC, DOCX, ODT, HTML, Markdown, plain text, or other document
formats into title/body fields inside the CLI; backend extraction and indexing policy remain
authoritative. The current backend raw-source route provides safe-default extraction for PDF, DOC,
DOCX, ODT, `text/plain`, `text/markdown`, and `text/html`. Direct local-directory mode currently
indexes supported source text through the documented local analyzer subset described below. That
analyzer subset is private to this operator CLI and is not a new public kernel API.

## Server Upload Mode

```bash
egothor-local-indexer index \
  --target server \
  --server https://egothor.example.com \
  --index docs \
  --map /srv/published/docs=https://docs.example.com/
```

The command uploads EGDS v1 raw-source streams to:

```text
POST /v1/indexes/{indexId}/document-sources:stream
Content-Type: application/vnd.egothor.document-source-stream.v1
```

Server mode requires a backend base URL, target backend index id, and credential source unless the
run is a dry-run. It is appropriate when documents must enter a regulated EGOTHOR server deployment
and use backend-owned extraction/enrichment.

## Direct Local-Directory Mode

Direct mode creates a persistent local resident index without a server:

```bash
egothor-local-indexer index \
  --target local-directory \
  --target-directory /var/lib/egothor/indexes/site-index \
  --source-root /srv/published/docs \
  --default-base-url https://docs.example.com/ \
  --analyzer plain-text-lowercase
```

The direct target directory must not overlap the source root, repository root, filesystem root, or a
parent directory of the source root. Existing non-empty targets are rejected by default. Use
`--replace-existing` only for an intentionally disposable target directory.

Direct mode currently supports:

- source content type: `text/plain`;
- analyzer: `plain-text`;
- analyzer: `plain-text-lowercase`.

The direct `plain-text-lowercase` analyzer mirrors the current analyzer runtime's deterministic
one-code-point lowercase behavior. It does not perform full Unicode case folding,
locale-sensitive lowercase, or multi-code-point expansion.

Unsupported filters such as `STOPLIST`, `RADIXOR`, arbitrary analyzer options, and unsupported
content types fail clearly. Markdown, HTML, PDF, DOC, DOCX, and ODT direct-mode extraction remains
outside this pass unless an existing public extraction path is wired in a future task. Server upload
mode remains the path for backend-owned extraction and enrichment.

## Dry Run

```bash
egothor-local-indexer index \
  --target server \
  --server https://egothor.example.com \
  --index docs \
  --map /srv/published/docs=https://docs.example.com/ \
  --include "**/*.pdf" \
  --exclude "**/drafts/**" \
  --dry-run
```

Dry-run does not contact the backend, does not create or replace a direct-mode target directory, and
does not read or print raw file contents. It reports the target mode, analyzer strategy for direct
mode, document-key strategy, derived URL, derived document key, local path, file size, document
count, selected count, skipped count, and total outgoing source bytes.

Use JSON summary output with:

```bash
egothor-local-indexer index ... --dry-run --report json
```

## YAML Configuration

For repeatable operator runs, prefer a YAML configuration file:

```yaml
server:
  baseUrl: "http://127.0.0.1:8443"
  authentication:
    kind: "bearer-env"
    env: "EGOTHOR_ROOT_API_KEY"

index:
  id: "idx-docs-demo"

source:
  root: "/srv/www/site"
  defaultBaseUrl: "https://example.org/"
  include:
    - "**/*.html"
    - "**/*.md"
    - "**/*.pdf"
  exclude:
    - "**/.git/**"
    - "**/node_modules/**"
    - "**/target/**"

urlAliases:
  - localPath: "docs"
    baseUrl: "https://docs.example.org/"
  - localPath: "downloads"
    baseUrl: "https://cdn.example.org/files/"
  - localPath: "docs/api"
    baseUrl: "https://example.org/reference/api/"

ingest:
  mode: "upload-source"
  metadataProfile: "web-public-v1"
  keyPolicy: "canonical-url"
  dryRun: true
  maxFileBytes: 10485760
  failOnUnsupportedContentType: false

report:
  format: "text"
  maxFailures: 100
  showSkipped: true
```

The same source mapping can target a direct local index:

```yaml
target:
  kind: "local-directory"

localDirectory:
  path: "/var/lib/egothor/indexes/site-index"
  indexId: "site-index"
  replaceExisting: false
  analyzer:
    tokenizer: "PLAIN_TEXT"
    filters: "LOWERCASE"

source:
  root: "/srv/www/site"
  defaultBaseUrl: "https://example.org/"
  include:
    - "**/*.txt"
  exclude:
    - "**/.git/**"
    - "**/node_modules/**"

urlAliases:
  - localPath: "docs"
    baseUrl: "https://docs.example.org/"

ingest:
  metadataProfile: "web-public-v1"
  keyPolicy: "url-sha256-or-canonical-url"
  dryRun: true

report:
  format: "text"
  maxFailures: 100
  showSkipped: true
```

Run it with:

```bash
egothor-local-indexer index --config ./local-index.yaml
```

Command-line arguments may override the corresponding YAML fields for simple operational changes,
for example `--dry-run`, `--target`, `--target-directory`, `--server`, `--index`,
`--metadata-profile`, `--key-policy`, filters, limits, analyzer, and credential source options.
YAML authentication currently supports `kind: bearer-env`. The configuration file should contain
the environment variable name, not the bearer/API key value.

The built-in parser intentionally supports only the documented subset used by the operator config:
top-level sections, scalar `key: value` fields, scalar lists, and `urlAliases` list entries with
`localPath` plus `baseUrl`. It does not implement arbitrary YAML tags, anchors, multi-document
streams, or executable extensions.

## Real Server Upload

Use a noninteractive credential source:

```bash
EGOTHOR_BEARER_TOKEN="$(security-tool print-token)" \
egothor-local-indexer index \
  --target server \
  --server https://egothor.example.com \
  --index docs \
  --map /srv/published/docs=https://docs.example.com/
```

Explicit credential options are also available:

```bash
egothor-local-indexer index ... --bearer-env EGOTHOR_BEARER_TOKEN
egothor-local-indexer index ... --bearer-file /run/secrets/egothor-token
printf '%s\n' "$EGOTHOR_BEARER_TOKEN" | egothor-local-indexer index ... --stdin-token
```

Credentials are sent as bearer credentials to the backend. They are not printed, logged, or written
to resume state by the CLI.

## Gzip

The default `--gzip auto` compresses source-stream requests when the request body is large enough
to justify compression. Operators may force or disable compression:

```bash
egothor-local-indexer index ... --gzip on
egothor-local-indexer index ... --gzip off
```

## Direct Build

Run a direct build after validating the same configuration with `dryRun: true`:

```bash
egothor-local-indexer index \
  --target local-directory \
  --target-directory /var/lib/egothor/indexes/site-index \
  --source-root /srv/published/docs \
  --default-base-url https://docs.example.com/ \
  --include "**/*.txt" \
  --analyzer plain-text-lowercase
```

Direct builds do not use backend credentials, HTTP, resume state, or backend audit. The generated
resident index uses the configured logical URLs and document-key policy as stable document identity.
The direct implementation does not store host-specific absolute filesystem paths as public document
identity by default.

## Resume

Create or update a local state file during server upload:

```bash
egothor-local-indexer index \
  --server https://egothor.example.com \
  --index docs \
  --map /srv/published/docs=https://docs.example.com/ \
  --state /var/tmp/egothor-docs.state
```

Resume a failed run:

```bash
egothor-local-indexer index \
  --server https://egothor.example.com \
  --index docs \
  --map /srv/published/docs=https://docs.example.com/ \
  --resume /var/tmp/egothor-docs.state
```

The state file records a V2 identity header for the normalized server URL, target index id,
command/route identity, EGDS media type and version, document key strategy, run identity, and a
mapping/configuration fingerprint. It also records deterministic document key, public URL,
root-relative path, size, last-modified time, and status. It does not contain credentials, raw file
contents, or raw file bytes. State files from older incompatible formats are rejected.

On resume, the CLI fails closed before traversal or upload if the state identity does not match the
current server, index, route, key strategy, or mappings. Documents durably recorded as `ACCEPTED`
in the state file are skipped. If an accepted document's key, URL, relative path, size, or
last-modified time changes, resume fails closed by default. Rejected documents are not retried by
default.

State updates are written through a same-directory temporary file, file-content force, and atomic
replace where the filesystem supports it, with a replace fallback when atomic move is unavailable.
There remains an unavoidable distributed crash window: if the backend accepts a document and the
CLI crashes before that acceptance is durably recorded, a later resume may not know that the
document was accepted. Deterministic document keys and backend update semantics mitigate duplicate
logical document creation, but the CLI does not claim perfect exactly-once delivery. The concrete
guarantee is that documents durably recorded as `ACCEPTED` in the state file are not resent on
resume.

## Mapping

Root mappings derive URLs from normalized root-relative paths:

```bash
--map /srv/published/docs=https://docs.example.com/library/
```

`/srv/published/docs/Team Plan.pdf` becomes:

```text
https://docs.example.com/library/Team%20Plan.pdf
```

Exact file mappings map one file to one URL:

```bash
--file-map /srv/private/report.odt=https://docs.example.com/reports/report.odt
```

Duplicate canonical URLs or document keys fail before server upload or direct build. Local absolute
paths are local CLI diagnostics only and are not sent as backend metadata or stored as public
direct-mode document identity by default.

When `source.root` and `source.defaultBaseUrl` are configured, `urlAliases` may map selected
subdirectories to different public URL prefixes. Alias paths are root-relative, must not be
absolute, and must not contain `..` traversal. If aliases overlap, the longest normalized alias
wins. Public base URLs must be `http` or `https` directory-style prefixes without query or fragment
components. For example, `docs/api` is selected before `docs` for `docs/api/Open API.pdf`.

The CLI derives stable document keys from the canonical logical URL. With `keyPolicy:
canonical-url`, the document key is the URL itself. With `keyPolicy: url-sha256-or-canonical-url`,
the document key is `url-sha256:<sha256(canonical-url)>`. In server mode, the original logical URL
is sent as `sourceUrl` for display and backend enrichment. In direct mode, the logical URL is stored
in document metadata for local result materialization by supported readers. The CLI does not use
host-specific absolute filesystem paths as document identity.

## Backend Enrichment Boundary

In server mode, the local indexer uploads raw source bytes plus a safe source descriptor. The
descriptor includes the logical source URL, content type, content length, last-modified timestamp,
root-relative path, source label, and selected metadata profile. Title, description, snippet, parser
diagnostics, and search-result display metadata are backend-owned enrichment responsibilities on
the raw-source ingest route. The CLI does not parse PDF, DOC, DOCX, ODT, HTML, Markdown, or plain
text content to manufacture server search metadata.

Current backend extraction support is authoritative. The backend raw-source route currently
supports PDF, DOC, DOCX, ODT, `text/plain`, `text/markdown`, and `text/html`. Lightweight
text/markup extraction is conservative: Markdown may be indexed as source text, and HTML extraction
removes script/style content and strips tags without claiming browser-equivalent rendering. Files
whose content type is not supported by the backend may be rejected by the raw-source route. Use
`--dry-run` to verify path-to-URL mapping and content type guesses before upload. Use
`--fail-on-unsupported-content-type` when unknown `application/octet-stream` files should fail the
local plan instead of being sent.

Direct mode is separate from backend enrichment. It currently indexes `text/plain` source content
into the configured body field with the selected `plain-text` or `plain-text-lowercase` analyzer.
Additional direct extraction support for Markdown, HTML, PDF, DOC, DOCX, or ODT requires a later
task using supported public extraction APIs.

## Filters And Limits

Include and exclude patterns use Java `glob:` path-matcher semantics over normalized relative
paths. Excludes override includes:

```bash
--include "**/*.pdf" --include "**/*.odt" --exclude "**/archive/**"
```

Traversal and byte limits:

```bash
--max-files 100000
--max-total-bytes 1073741824
--max-file-bytes 20971520
--max-depth 64
--max-diagnostics 100
```

Hidden files are skipped by default.

## Symlinks

Symlinks are skipped by default:

```bash
egothor-local-indexer index ... --dry-run
```

Follow symlinks explicitly:

```bash
egothor-local-indexer index ... --follow-symlinks
```

When following symlinks, the CLI tracks real directories to avoid cycles and skips followed targets
that leave the mapped root.

## Boundaries

- The browser frontend does not index arbitrary local directories.
- The CLI does not read browser cookies or scrape frontend storage.
- The CLI does not ask operators to paste browser session cookies.
- Browser-assisted CLI login remains deferred.
- Backend-owned OIDC/SAML protocol implementation is not part of this tool.
- The implementation does not claim production qualification, release readiness, compliance, FIPS
  validation, certification, accreditation, audit attestation, or benchmark evidence.

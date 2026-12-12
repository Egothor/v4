# Upload a directory and resume an interrupted run

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

!!! note "Resuming after a failure"
    Preserve the server, target index, URL mapping, key strategy, source snapshot and state file. Check that the original state file exists before using `--resume`.

    The server may have accepted a document whose final outcome is missing from local progress. If acceptance is uncertain, check the target independently using the expected logical key and available server evidence before deciding whether to resend. Follow the [resume procedure](#resume-with-the-same-configuration) and the [lost-response walkthrough](#recover-after-the-server-accepted-a-document).

The indexer sends one raw source per request in an EGDS v1 frame. The server validates the request, extracts searchable text, and applies the index mutation. The CLI writes local progress after a response provides the final document status. See [local indexing and upload boundaries](local-indexer.md) and the [EGDS framing and response contract](../search-server/raw-source-ingestion-api.md).

For an office-format batch or a known legacy text encoding, use the [office and legacy-text walkthrough](local-indexer-office-and-charset.md).

## Prepare a disposable target and sources

For the interruption exercise, bootstrap and start a [standalone backend](../search-server/operations.md#start-a-standalone-daemon-after-bootstrap) on `127.0.0.1:18868` with a fresh state root. Create and open `idx-resume-demo` with the `STANDARD_PLAIN_TEXT_V1` preset. The [index administration procedure](../search-server/administration.md#create-grant-and-open) describes the setup. The exercised backend ran in `PRODUCTION` mode with `REQUIRED` access control.

Supply `EGOTHOR_INDEXER_TOKEN` through your protected environment. The disposable fixture used its bootstrap credential. For a managed deployment, use an authorized ingest credential scoped to the intended operation and target. The readback below uses `EGOTHOR_SEARCH_TOKEN` with direct search authority on the fixture index. Keep both values out of command arguments and shell tracing.

Use JDK 25 to install the CLI from the repository root, then create three synthetic sources. The interruption exercise also uses Node.js 22 or later, curl 8.3 or later, and jq. The public URL prefix establishes logical keys and does not need to resolve for this upload.

```bash
./gradlew :egothor-local-indexer:installDist
indexer="$PWD/egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer"
mkdir -p build
work=$(mktemp -d "$PWD/build/indexer-resume.XXXXXX")
mkdir "$work/input"
printf 'cedar checkpoint\n' > "$work/input/a.txt"
printf '%s\n' '<!doctype html><html><body><p>maple checkpoint</p></body></html>' > "$work/input/b.html"
printf 'birch checkpoint\n' > "$work/input/c.txt"
state="$work/upload.state"
```

In another terminal, run the supplied [loopback test gateway](examples/indexer-resume-gateway.mjs). Leave the same process running through the initial upload and resume. It accepts only the fixture upload route, sends HTTP `503` on its second request before forwarding it, and passes the other requests to the disposable backend. It is an interruption fixture for local use.

```console
$ node docs/integrations/examples/indexer-resume-gateway.mjs
Resume fixture listening on http://127.0.0.1:18869
```

In the first terminal, define the fixed upload configuration. The state file stays outside the input directory.

```bash
base_url=https://example.invalid/fixture/
upload() {
  "$indexer" index --target server --server http://127.0.0.1:18869 \
    --index idx-resume-demo --map "$work/input=$base_url" \
    --gzip off --bearer-env EGOTHOR_INDEXER_TOKEN --report json "$@"
}
```

## Review the selection and run the upload

Run a dry run to confirm the selection. The default text report lists the path, URL and key for up to 20 selected files. The JSON summary below reports counts. The gateway saw no upload request during the dry run.

```console
$ upload --dry-run
{"discovered":3,"targetMode":"server","documents":3,"selected":3,"skipped":0,"totalBytes":99,"documentKeyStrategy":"CANONICAL_PUBLIC_URL_UTF8_V1","dryRun":true}
```

Start the live upload with `--state`. The process exited with status `1` after the injected `503`. The first request had already returned HTTP `202` from the backend. The test gateway stopped the second request before it reached the server.

```console
$ upload --state "$state"
egothor-local-indexer: Backend source upload failed with HTTP status 503.
$ awk -F '\t' '$1 == "doc" { print $4, $7 }' "$state"
a.txt ACCEPTED
```

The state excerpt projects only relative filenames and statuses. In the independent backend check, `cedar` returned one hit while `maple` and `birch` returned none. In an operating deployment, a `503` or lost connection alone does not establish whether the backend applied the last request. The controlled gateway establishes that fact for this exercise.

## Resume with the same configuration

Leave the source snapshot and its mapping unchanged. Confirm that the state file exists before passing it to `--resume`; a missing file starts with empty progress. The run exited with status `0` and selected two documents. The CLI skipped the previously accepted `a.txt`. A second resume selected nothing and sent no upload requests.

```console
$ upload --resume "$state"
{"discovered":3,"targetMode":"server","documents":3,"selected":2,"skipped":0,"totalBytes":82,"documentKeyStrategy":"CANONICAL_PUBLIC_URL_UTF8_V1","dryRun":false}
$ awk -F '\t' '$1 == "doc" { print $4, $7 }' "$state"
a.txt ACCEPTED
b.html ACCEPTED
c.txt ACCEPTED
$ upload --resume "$state"
{"discovered":3,"targetMode":"server","documents":3,"selected":0,"skipped":0,"totalBytes":0,"documentKeyStrategy":"CANONICAL_PUBLIC_URL_UTF8_V1","dryRun":false}
```

The JSON field `selected` counts documents chosen for upload. It can differ from the accepted count. The `skipped` counter is for discovery exclusions and diagnostics, so it remains zero even though resume omitted `a.txt`. In this example the state and backend readback confirm acceptance. A document-level rejection is written to standard error and can coexist with process exit `0`. Treat the per-document state and the backend verification as part of the ingestion result.

## Verify the target independently

Send search to the backend itself. The test gateway only serves the upload route. The examples below show the observed hit counts projected from the response.

```bash
count_hits() (
  set -o pipefail
  jq -nc --arg query "$1" '{query:$query,defaultField:"body",offset:0,limit:10}' |
    curl -fsS --variable %EGOTHOR_SEARCH_TOKEN \
      --expand-header 'Authorization: Bearer {{EGOTHOR_SEARCH_TOKEN}}' \
      -H 'Content-Type: application/json' --data-binary @- \
      http://127.0.0.1:18868/v1/indexes/idx-resume-demo/search |
    jq -e '.returnedCount | numbers'
)
```

```console
$ count_hits checkpoint
3
$ count_hits maple
1
```

The second search finds text from the HTML source. The observed upload sequence was HTTP `202`, injected `503`, then two HTTP `202` responses. Stop the loopback test gateway after the exercise.

## Recognize blocked resume attempts

| Condition | Observed outcome | Operator action |
| --- | --- | --- |
| Same state file, different public base URL | Exit `2`, `Resume state identity does not match current server, index, route, or mappings.` | Restore the intended original mapping or reconcile the target and start a reviewed new run. |
| A previously accepted file changes size or modification time | Exit `2`, `Accepted input changed since the resume state was written.` | Keep each job's input stable. Reconcile the changed document against the target before submitting an update under the same logical key. |
| All selected files are already accepted in the state | Exit `0`, `selected: 0` | Verify target state if the run is being used as delivery evidence. |

Both blocked cases sent zero upload requests. The changed-file exercise appended content to the already accepted `a.txt`. State binds the run to the normalized server, index and mapping, and uses file metadata for accepted-input checks. It is not a content hash or an audit log. A locally recorded `REJECTED` document is skipped on resume. Correct rejection causes before planning a new run. If a commitment was made on the server before the CLI recorded it, a subsequent run can resend that logical key. Review the [upload identity and recovery contract](local-indexer.md#identity-resume-and-recovery) for that boundary.

## Recover after the server accepted a document

To exercise a missing confirmation, start a separate disposable backend with an empty `idx-resume-demo`, use a fresh working directory and state file, and keep the upload configuration from the earlier example. Prepare only `a.txt` and the [synthetic PDF fixture](../analysis/examples/fixtures/structured.pdf). Restart the loopback test gateway with the option below. In this mode the second request reaches the backend. The gateway drops the reply after reading a complete HTTP `202` response from the server.

```bash
mkdir -p build
work=$(mktemp -d "$PWD/build/indexer-replay.XXXXXX")
mkdir "$work/input"
state="$work/upload.state"
printf 'cedar checkpoint\n' > "$work/input/a.txt"
cp docs/analysis/examples/fixtures/structured.pdf "$work/input/b.pdf"
```

```console
$ node docs/integrations/examples/indexer-resume-gateway.mjs --lose-second-response
Resume fixture listening on http://127.0.0.1:18869
```

In the upload terminal, use the same `upload` and `count_hits` functions. This run exited with status `1`. The client had recorded only `a.txt`, but independent search already found text from the PDF.

```console
$ upload --state "$state"
egothor-local-indexer: HTTP/1.1 header parser received no bytes
$ awk -F '\t' '$1 == "doc" { print $4, $7 }' "$state"
a.txt ACCEPTED
$ count_hits structured
1
```

The local record for `b.pdf` is absent because the CLI saw no final document outcome. The process error cannot establish whether the write reached the server. In an operating deployment, reconcile the expected logical document key and available server evidence before deciding whether to resend. Keep the mapping and source content stable during reconciliation.

Resume reselected the PDF under `https://example.invalid/fixture/b.pdf`. The backend accepted that request too. A separate read of the disposable index's active manifest pointer confirmed that the PDF replay published an index change. Search still found one live hit for `structured`; the stable key replaced the previous live document in this fixture. A later resume selected nothing.

```console
$ upload --resume "$state"
{"discovered":2,"targetMode":"server","documents":2,"selected":1,"skipped":0,"totalBytes":832,"documentKeyStrategy":"CANONICAL_PUBLIC_URL_UTF8_V1","dryRun":false}
$ awk -F '\t' '$1 == "doc" { print $4, $7 }' "$state"
a.txt ACCEPTED
b.pdf ACCEPTED
$ count_hits structured
1
```

This distinction matters even when the visible hit count is unchanged. The state file tracks confirmations available to the client. A successful replay can still perform another server mutation.

## Inspect a document-level rejection

With the same disposable fixture after the PDF replay, add the [malformed PDF sample](../analysis/examples/fixtures/malformed.pdf) under a new name. Resume selects this one new source. The backend returns HTTP `207` with a rejected record. The CLI reports the document reason on standard error and writes `REJECTED` to the state file. Process exit status `0` means the CLI reached the end of the selected inputs.

```console
$ cp docs/analysis/examples/fixtures/malformed.pdf "$work/input/c.pdf"
$ upload --resume "$state"
egothor-local-indexer: document rejected: doc-30f0469ccff426d9f4e7f7bbfac52395d229fec08b795006cc576d67802a2b36 reason=EXTRACTION_REJECTED_MALFORMED_INPUT
{"discovered":3,"targetMode":"server","documents":3,"selected":1,"skipped":0,"totalBytes":15,"documentKeyStrategy":"CANONICAL_PUBLIC_URL_UTF8_V1","dryRun":false}
$ awk -F '\t' '$1 == "doc" { print $4, $7 }' "$state"
a.txt ACCEPTED
b.pdf ACCEPTED
c.pdf REJECTED
```

The rejected source left the active manifest unchanged. A subsequent resume selected zero files, including the rejected PDF. Correct the source and use a reviewed new run when you intend to retry a recorded rejection.

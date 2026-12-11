# Raw-source ingestion over HTTP

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

Use `POST /v1/indexes/{indexId}/document-sources:stream` when Search Server should extract text from supplied files. Use the [prepared mutation routes](physical-index-api.md) for client-produced field values and [index-from-source](../document-store/backend-handoff.md#index-current-sources-under-two-authorities) to index files already managed by Document Store. Raw upload submits the file bytes in the request. The source URL is identity and display metadata. Search Server takes the content from the frame, so the example can use an `example.invalid` URL.

The route authenticates the backend caller and checks the target before reading frames. Preflight requires authority for both `INDEX_ADD_DOCUMENT` and `INDEX_UPDATE_DOCUMENT`, including for streams containing only new keys. A denied preflight returns the closed `404 INDEX_UNAVAILABLE` response. The route reserves a writer slot for the request, checks mutation authority again as it processes frames, and passes accepted extraction output into the ordinary target-index mutation path. The descriptor supplies no trusted classification or integrity evidence. The [index security model](security-model.md) governs whether the effective subject may write to the target.

## Encode an EGDS v1 request

Set `Content-Type: application/vnd.egothor.document-source-stream.v1`. For compression, gzip the entire stream and send `Content-Encoding: gzip`. Lengths inside frames describe decoded bytes. Integer fields are signed and big-endian. The six-byte stream prefix occurs once.

| Location | Width | Value |
| --- | ---: | --- |
| Stream offset 0 | 6 bytes | `45 47 44 53 01 0A` (`EGDS`, binary version 1, line feed). |
| Frame offset 0 | 4 bytes | Descriptor length `D` in UTF-8 bytes, from 1 through 16,384. |
| Frame offset 4 | 8 bytes | Payload length `P` in bytes, nonnegative and subject to the per-document limit. |
| Frame offset 12 | `D` bytes | One JSON descriptor object. |
| Frame offset `12 + D` | `P` bytes | Original file bytes. |

The next frame begins exactly `12 + D + P` bytes after the current frame starts. Use EOF at a frame boundary to end the stream. There is no delimiter between the descriptor and file bytes. For example, a 200-byte descriptor with a 10-byte file begins with the header `00 00 00 C8 00 00 00 00 00 00 00 0A`. Including the stream prefix, that single-frame body is 228 bytes before compression.

| Descriptor member | Contract |
| --- | --- |
| `clientRecordId` | Required. Up to 128 characters from ASCII letters, digits, dot, underscore and hyphen. Choose an opaque identifier safe to return in the result. |
| `documentKey` | Required. Stable logical key, up to 4,096 UTF-8 bytes. The target must accept the `default-document-key` mutation policy used for these bytes. The ordinary mutation path reserves the `ds:` prefix for the trusted Document Store handoff. |
| `documentKeyStrategy` | Required. Up to 64 characters. Use a token made of uppercase letters, digits and underscores. The supplied key determines the mutation identity. For the canonical public URL convention, the sender generates both the URL and the matching key. |
| `sourceUrl` | Required. An HTTP(S) URL without a fragment, up to 2,048 characters. Supply a canonical public URL without credentials or sensitive parameters. |
| `contentLength` | Required integer. Must equal the frame's payload length. |
| `displayUrl` | Optional. Same URL constraints, defaults to `sourceUrl`. |
| `contentType` | Optional. Declared media type, up to 128 characters. An absent or unrecognized declaration falls back to bounded byte-based detection. A recognized text type with invalid charset parameters is rejected. Declare the type explicitly for text. |
| `lastModified` | Optional. A Java `Instant` string, up to 64 characters. |
| `seedMetadata` | Optional. Included in the overall descriptor byte limit. The current raw-source writer does not consume this member. |

The current parser rejects unknown top-level fields. The writer supports PDF, DOC, DOCX, ODT, plain text, Markdown and HTML. For text and markup, declare UTF-8 or omit the charset parameter and supply valid UTF-8. HTML extraction removes script and style content and strips tags. Markdown may be indexed as source text. Binary extraction can yield usable partial text with diagnostics. A record can be accepted with `extractionStatus: PARTIAL_WITH_DIAGNOSTICS`, Check that field when completeness matters. Lightweight text can also be truncated while reporting `EXTRACTED`. See [binary document extraction](../analysis/binary-document-extraction.md) and [character-set boundaries](../analysis/charset-boundaries.md).

## Read the result and reconcile commitments

| HTTP | What the client can conclude |
| --- | --- |
| `202` | The stream reached EOF without a recorded rejection or failure. Check `acceptedCount` against the number sent. A prefix-only stream can return zero accepted records. |
| `207` | Inspect aggregate counts, per-record results, and `closedReasonCode`. A document rejection can coexist with accepted records before or after it. A duplicate record ID or key terminates the stream at that descriptor. A malformed or truncated later frame can terminate the stream after earlier records were handled. |
| `400` | Invalid stream. Framing errors before any accepted or rejected document can return a stream result with `MALFORMED_FRAME` or `TRUNCATED_STREAM`. A body I/O or encoding failure can instead return an error envelope. |
| `401`, `404` | Check authentication and authorized target visibility. A closed `404` does not distinguish an unavailable target from hidden denial. |
| `413`, `415`, `429` | Inspect the error code for a size/count limit, unsupported media type, or a request/writer admission limit, respectively. |

Every accepted mutation has a **per-document** commitment. A stream-ending error, including an error envelope without counts, does not roll back prior commitments. The default transport allows 8 MiB of incoming bytes, 32 MiB after decompression, 1 MiB per file payload, and 10,000 frames per request. It returns details for at most 128 records and sets `resultRecordsTruncated` if it omits details. Reverse-proxy and extraction limits can be stricter. Size requests to stay inside the response-record limit when every individual outcome must be reconciled.

The aggregate `status` is one of `ACCEPTED`, `PARTIAL`, `REJECTED` and `FAILED`. For a stream-result response, `closedReasonCode` is one of `END_OF_STREAM`, `DUPLICATE_RECORD`, `TRUNCATED_STREAM` and `MALFORMED_FRAME`. `END_OF_STREAM` can accompany document rejections. An error envelope uses its own error code.

Each returned record contains `clientRecordId`, `status`, `reason`, `sourceStatus` and `extractionStatus`. The current response uses `sourceStatus: RECEIVED` even for synthetic failure records and duplicates. Use `status` and `reason` to decide whether to correct the input or investigate authority or service state. `receivedBytes` counts fully read file payloads, excluding framing and descriptor bytes. It need not equal `acceptedBytes + rejectedBytes`, for example when a duplicate's declared length contributes to `rejectedBytes` but the server stops before reading that payload.

Persist the mapping from record ID to stable document key and retain confirmed outcomes. Reconcile an unknown outcome through authorized target readback or operational evidence before replaying. Duplicate checks apply **within one request**. A new request may update the existing logical record under the same key and publish fresh index state. Keep bearer credentials, input payloads, and sensitive key or URL values out of logs. Retain safe reason codes with request and correlation IDs for diagnosis.

## Upload three office documents and verify the indexed text

Start an isolated [standalone daemon](operations.md#start-a-standalone-daemon-after-bootstrap). In that fixture create and open `idx-egds-demo` with `STANDARD_PLAIN_TEXT_V1` using [index administration](administration.md#create-grant-and-open). The example uses Python 3, curl 8.3 or later and jq. Supply a fixture credential with write and direct-search authority through the protected `EGOTHOR_DEMO_TOKEN` environment variable. Use the loopback origin below for this disposable exercise.

From the repository root, encode the three synthetic office files and one empty plain-text file. All three office files contain the phrase `structured extraction sample`. The empty text is placed between valid files to show that a record-level rejection does not prevent subsequent extraction.

```bash
origin=http://127.0.0.1:18870
mkdir -p build
work=$(mktemp -d build/egds-demo.XXXXXX)
python3 - "$work/request.egds" <<'PY'
import json
from pathlib import Path
import struct
import sys

fixtures = Path("docs/analysis/examples/fixtures")
sources = [
    ("structured.doc", "application/msword"),
    ("empty.txt", "text/plain"),
    ("structured.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    ("structured.odt", "application/vnd.oasis.opendocument.text"),
]
with Path(sys.argv[1]).open("wb") as stream:
    stream.write(b"EGDS\x01\n")
    for name, media_type in sources:
        payload = b"" if name == "empty.txt" else (fixtures / name).read_bytes()
        url = f"https://example.invalid/egds/{name}"
        descriptor = json.dumps({
            "clientRecordId": name,
            "sourceUrl": url,
            "documentKey": url,
            "documentKeyStrategy": "CANONICAL_PUBLIC_URL_UTF8_V1",
            "contentType": media_type,
            "contentLength": len(payload),
        }, separators=(",", ":")).encode("utf-8")
        stream.write(struct.pack(">iq", len(descriptor), len(payload)))
        stream.write(descriptor)
        stream.write(payload)
PY
```

Submit the frames and project the safe fields. HTTP `207` is a successful HTTP exchange with mixed document outcomes.

```bash
curl -fsS --variable %EGOTHOR_DEMO_TOKEN \
  --expand-header 'Authorization: Bearer {{EGOTHOR_DEMO_TOKEN}}' \
  -H 'Content-Type: application/vnd.egothor.document-source-stream.v1' \
  --data-binary "@$work/request.egds" -o "$work/result.json" -w '%{http_code}\n' \
  "$origin/v1/indexes/idx-egds-demo/document-sources:stream"
jq -r '[.status,.acceptedCount,.rejectedCount,.failedCount,.closedReasonCode] | @tsv' "$work/result.json"
jq -r '.resultRecords[] | [.clientRecordId,.status,.reason,.extractionStatus] | @tsv' "$work/result.json"

curl -fsS --variable %EGOTHOR_DEMO_TOKEN \
  --expand-header 'Authorization: Bearer {{EGOTHOR_DEMO_TOKEN}}' \
  -H 'Content-Type: application/json' \
  --data '{"query":"structured","defaultField":"body","offset":0,"limit":10}' \
  "$origin/v1/indexes/idx-egds-demo/search" | jq -e '.returnedCount'
```

The standalone fixture ran with required access control. The commands exited with status `0` and produced this output.

```console
207
PARTIAL  3  1  0  END_OF_STREAM
structured.doc   ACCEPTED  OK                EXTRACTED
empty.txt        REJECTED  EXTRACTION_EMPTY  EXTRACTED
structured.docx  ACCEPTED  OK                EXTRACTED
structured.odt   ACCEPTED  OK                EXTRACTED
3
```

The first numeric line is HTTP status. The last line is the number of hits returned by a separate search request for `structured` in `body`. TSV columns are aligned here for readability. The empty file reached extraction and returned no indexable fields, which explains the combination `EXTRACTED` and `EXTRACTION_EMPTY`. The two records after that rejection were processed successfully. This run covers uncompressed EGDS transport, office-format extraction and immediate search readback on the open index.

## Verify the per-document byte limit

This isolated boundary check uses the default HTTP transport, a fresh open index named `idx-budget-demo` with `STANDARD_PLAIN_TEXT_V1`, and the same fixture bearer as above. Start the daemon on `127.0.0.1:18876`. Python 3 generates two synthetic text files and one EGDS frame per file. From the repository root, install the CLI with `./gradlew :egothor-local-indexer:installDist` if needed. Bash, curl 8.3 or later, jq and gzip submit the fixtures and inspect the results. The fixtures differ by one byte in total length and each begins with its own short searchable term.

```bash
set -e -o pipefail
umask 077
origin=http://127.0.0.1:18876
indexer="$PWD/egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer"
mkdir -p build
work=$(mktemp -d "$PWD/build/egds-budget.XXXXXX")
mkdir "$work/input"

python3 - "$work" <<'PY'
import json
from pathlib import Path
import struct
import sys

root = Path(sys.argv[1])
for name, marker, length in [
    ("at.txt", b"atboundary ", 1_048_576),
    ("over.txt", b"overboundary ", 1_048_577),
]:
    payload = marker + b" " * (length - len(marker))
    (root / "input" / name).write_bytes(payload)
    url = f"https://example.invalid/budget/{name}"
    descriptor = json.dumps({
        "clientRecordId": name,
        "sourceUrl": url,
        "documentKey": url,
        "documentKeyStrategy": "CANONICAL_PUBLIC_URL_UTF8_V1",
        "contentType": "text/plain",
        "contentLength": len(payload),
    }, separators=(",", ":")).encode("utf-8")
    (root / f"{name}.egds").write_bytes(
        b"EGDS\x01\n" + struct.pack(">iq", len(descriptor), len(payload)) + descriptor + payload
    )
PY

preview() {
  local expected=$1
  shift
  "$indexer" index --target server --server "$origin" --index idx-budget-demo \
    --map "$work/input=https://example.invalid/budget/" \
    --dry-run --report json "$@" |
    jq -ce --argjson selected "$expected" 'select(.discovered == 2 and .selected == $selected) |
      {discovered,selected,skipped,totalBytes}'
}
preview 2
preview 1 --max-file-bytes 1048576

api() {
  curl -sS --variable %EGOTHOR_DEMO_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_DEMO_TOKEN}}' "$@"
}
submit() {
  local file=$1 expected=$2 status
  gzip -n -c "$work/$file.txt.egds" > "$work/frame.gz"
  status=$(api -H 'Content-Type: application/vnd.egothor.document-source-stream.v1' \
    -H 'Content-Encoding: gzip' --data-binary "@$work/frame.gz" \
    -o "$work/result.json" -w '%{http_code}' \
    "$origin/v1/indexes/idx-budget-demo/document-sources:stream")
  test "$status" = "$expected"
  printf '%s\n' "$status"
}

submit at 202
jq -ce 'select(.acceptedCount == 1 and .acceptedBytes == 1048576) | {acceptedCount,acceptedBytes}' \
  "$work/result.json"
submit over 413
jq -ce 'select(.error.code == "DOCUMENT_TOO_LARGE") | {error:.error.code}' "$work/result.json"

verify_hits() {
  jq -nc --arg term "$1" '{query:$term,defaultField:"body",limit:10}' |
    api --fail -H 'Content-Type: application/json' --data-binary @- \
      "$origin/v1/indexes/idx-budget-demo/search" |
    jq -er --argjson expected "$2" '.returnedCount | select(. == $expected)'
}
verify_hits atboundary 1
verify_hits overboundary 0
```

The command sequence produced this output from a standalone Search Server. The first two lines are dry-run counts at the default and explicit CLI limits. The last two are independent query results.

```console
{"discovered":2,"selected":2,"skipped":0,"totalBytes":2097153}
{"discovered":2,"selected":1,"skipped":1,"totalBytes":1048576}
202
{"acceptedCount":1,"acceptedBytes":1048576}
413
{"error":"DOCUMENT_TOO_LARGE"}
1
0
```

The exact-size fixture became searchable. The server rejected the one-byte-over fixture from its EGDS frame header before reading the descriptor or file payload.

The client preview reports candidate selection. The server applies its own decoded-frame limit even when a gzip request is small enough to arrive. Use a client cap consistent with the deployed transport and retain the independent extraction and proxy limits in the operating configuration.

## Verify text coverage in a mixed PDF batch

Generate `text.pdf`, `image.pdf`, and `mixed.pdf` with the [text-layer fixtures](../analysis/binary-document-extraction.md#distinguish-page-pixels-from-extractable-text). Keep `pdf_work` set to the generated directory. Start a [disposable standalone daemon](operations.md#start-a-standalone-daemon-after-bootstrap) on `127.0.0.1:18878`. [Create, grant and open](administration.md#create-grant-and-open) a fresh index named `idx-pdf-layers` with `STANDARD_PLAIN_TEXT_V1`. Supply a protected fixture bearer with write, lifecycle and direct-search authority as `EGOTHOR_DEMO_TOKEN`. Use Bash, Python 3, curl 8.3 or later and jq.

The upload deliberately places the image-only document between two text-bearing documents. The assertions check all three record outcomes, then close and reopen the same index to verify durable search evidence. Use the lifecycle steps only on this disposable index. For a repeat run, generate a fresh `pdf_work` and use a fresh fixture index or daemon state.

```bash
set -e -o pipefail
umask 077
origin=http://127.0.0.1:18878
target="$origin/v1/indexes/idx-pdf-layers"

python3 - "$pdf_work" <<'PY_EGDS'
import json
from pathlib import Path
import struct
import sys

directory = Path(sys.argv[1])
with (directory / "pdf-layers.egds").open("xb") as stream:
    stream.write(b"EGDS\x01\n")
    for fixture in ("text.pdf", "image.pdf", "mixed.pdf"):
        payload = (directory / fixture).read_bytes()
        source = f"https://example.invalid/layers/{fixture}"
        descriptor = json.dumps({
            "clientRecordId": fixture,
            "sourceUrl": source,
            "documentKey": source,
            "documentKeyStrategy": "CANONICAL_PUBLIC_URL_UTF8_V1",
            "contentType": "application/pdf",
            "contentLength": len(payload),
        }, separators=(",", ":")).encode("utf-8")
        stream.write(struct.pack(">iq", len(descriptor), len(payload)))
        stream.write(descriptor)
        stream.write(payload)
PY_EGDS

api() {
  curl -sS --variable %EGOTHOR_DEMO_TOKEN \
    --expand-header 'Authorization: Bearer {{EGOTHOR_DEMO_TOKEN}}' "$@"
}
status=$(api -H 'Content-Type: application/vnd.egothor.document-source-stream.v1' \
  --data-binary "@$pdf_work/pdf-layers.egds" \
  -o "$pdf_work/response.json" -w '%{http_code}' "$target/document-sources:stream")
test "$status" = 207
printf 'upload HTTP %s\n' "$status"
jq -ec '
  select(.acceptedCount == 2 and .rejectedCount == 1 and .failedCount == 0) |
  select([.resultRecords[] | [.clientRecordId,.status,.reason,.extractionStatus]] == [
    ["text.pdf","ACCEPTED","OK","EXTRACTED"],
    ["image.pdf","REJECTED","EXTRACTION_EMPTY","EXTRACTED"],
    ["mixed.pdf","ACCEPTED","OK","EXTRACTED"]
  ]) | {acceptedCount,rejectedCount,failedCount}
' "$pdf_work/response.json"
jq -r '.resultRecords[] | [.clientRecordId,.status,.reason,.extractionStatus] | join(" ")' \
  "$pdf_work/response.json"

for action in close open; do
  status=$(api --fail -X POST -o /dev/null -w '%{http_code}' "$target:$action")
  test "$status" = 200
  printf '%s HTTP %s\n' "$action" "$status"
done

verify_marker() {
  jq -nc --arg term "$1" '{query:$term,defaultField:"body",limit:10}' |
    api --fail -H 'Content-Type: application/json' --data-binary @- "$target/search" |
    jq -er --arg term "$1" --argjson count "$2" \
      'select(.returnedCount == $count) | "\($term) hits=\(.returnedCount)"'
}
verify_marker textlayeralpha 1
verify_marker mixedlayerbeta 1
verify_marker ink 0
```

The standalone run exited `0` with these responses and search results:

```console
upload HTTP 207
{"acceptedCount":2,"rejectedCount":1,"failedCount":0}
text.pdf ACCEPTED OK EXTRACTED
image.pdf REJECTED EXTRACTION_EMPTY EXTRACTED
mixed.pdf ACCEPTED OK EXTRACTED
close HTTP 200
open HTTP 200
textlayeralpha hits=1
mixedlayerbeta hits=1
ink hits=0
```

The image-only PDF reaches the extractor and returns `EXTRACTED` with zero fields. The server records `EXTRACTION_EMPTY` and does not publish an index mutation for that record. The mixed PDF has an indexable field from its second page, so it is admitted. After reopen, the two textual markers can be found and the image marker cannot. Base ingest and search acceptance on representative text coverage when scanned and mixed PDFs matter to the workload.

**Implementation trail:** `HttpSourceStreamFormat`, `HttpSourceStreamDescriptor`, `EgothorHttpApi.streamDocumentSources`, `DocumentSourceStreamingWriter`, `HttpTransportLimits`, and the source-stream cases in `HttpTransportServiceTest`.

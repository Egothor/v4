# Upload office documents and converted legacy text

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--operations">Operations</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

The Local Indexer sends original office bytes to Search Server, where format-specific extraction runs before analysis and indexing. For plain text, the server requires valid UTF-8. When a source's encoding is known from its producer or export profile, convert it at the ingest boundary and retain the original separately according to your retention requirements. The [character-set reference](../analysis/charset-boundaries.md) explains the difference between selecting a decoder and identifying plausible encodings. The [raw-source HTTP reference](../search-server/raw-source-ingestion-api.md) specifies framing and server outcomes.

## Stage three office files and one legacy source

Use the [standalone setup](local-indexer-server-upload.md#prepare-a-disposable-target-and-sources), with Search Server listening on `127.0.0.1:18871`. Create and open a fresh `idx-office-demo` using the `STANDARD_PLAIN_TEXT_V1` preset. Supply `EGOTHOR_INDEXER_TOKEN` with ingest authority and `EGOTHOR_SEARCH_TOKEN` with direct search authority through your protected environment. The disposable acceptance run used its bootstrap credential for both operations.

Use a UTF-8 terminal with `iconv`, jq, and curl 8.3 or later. From the repository root, copy three [synthetic office fixtures](../analysis/binary-document-extraction.md#trace-each-binary-format-through-index-reopen) to a staging directory. Create one Windows-1250 file from a fixed UTF-8 literal. The three input directories share one public URL mapping. In particular, both copies of `legacy.txt` map to the same URL and therefore to the same logical document key.

```bash
set -e -o pipefail
indexer="$PWD/egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer"
origin=http://127.0.0.1:18871
base_url=https://example.invalid/office-ingest/
mkdir -p build
work=$(mktemp -d "$PWD/build/indexer-office.XXXXXX")
mkdir "$work/office" "$work/original" "$work/converted"

fixtures=docs/analysis/examples/fixtures
cp "$fixtures/structured.doc" "$fixtures/structured.docx" "$fixtures/structured.odt" "$work/office/"
printf '%s\n' 'konverze Příliš žluťoučký kůň' |
  iconv -f UTF-8 -t WINDOWS-1250 > "$work/original/legacy.txt"

upload_batch() {
  "$indexer" index --target server --server "$origin" --index idx-office-demo \
    --map "$work/$1=$base_url" --gzip on --bearer-env EGOTHOR_INDEXER_TOKEN \
    --state "$work/$1.state" --report json
}

show_state() {
  awk -F '\t' '$1 == "doc" { print $4, $7 }' "$work/$1.state"
}

hits() {
  jq -nc --arg query "$1" '{query:$query,defaultField:"body",offset:0,limit:10}' |
    curl -fsS --variable %EGOTHOR_SEARCH_TOKEN \
      --expand-header 'Authorization: Bearer {{EGOTHOR_SEARCH_TOKEN}}' \
      -H 'Content-Type: application/json' --data-binary @- \
      "$origin/v1/indexes/idx-office-demo/search" |
    jq -e '.returnedCount | numbers'
}
```

## Upload office files and verify extraction

Run the first batch. All three fixtures contain `structured extraction sample`. The output below projects the CLI report to the selection and source-byte counts, then reads the per-file outcomes from the state file.

```bash
upload_batch office | jq -c '{selected,totalBytes}'
show_state office
hits structured
```

The standalone target produced this output.

```console
{"selected":3,"totalBytes":10971}
structured.doc ACCEPTED
structured.docx ACCEPTED
structured.odt ACCEPTED
3
```

The status lines come from the three individual uploads. The last line is an independent query against the backend. Treat the JSON `selected` count as input selection and the state file as the record of per-document outcomes.

## Compare the original with the UTF-8 conversion

Run the original and the converted copy as separate batches. A per-document rejection can coexist with process exit `0`, so examine the state and the diagnostic on standard error. Use a fresh state file for the corrected input. Resuming the original job would skip its already recorded rejection.

```bash
upload_batch original | jq -c '{selected,totalBytes}'
show_state original
hits konverze

iconv -f WINDOWS-1250 -t UTF-8 "$work/original/legacy.txt" > "$work/converted/legacy.txt"
upload_batch converted | jq -c '{selected,totalBytes}'
show_state converted
hits konverze
hits žluťoučký
hits kůň
hits structured
```

On the same target, the legacy batch exited with status `0` and recorded `REJECTED` with `EXTRACTION_REJECTED_MALFORMED_INPUT`. The converted batch also exited with status `0` and recorded `ACCEPTED`. The combined transcript below abbreviates the synthetic record ID and places the diagnostic beside the first upload.

```console
egothor-local-indexer: document rejected: doc-… reason=EXTRACTION_REJECTED_MALFORMED_INPUT
{"selected":1,"totalBytes":30}
legacy.txt REJECTED
0
{"selected":1,"totalBytes":39}
legacy.txt ACCEPTED
1
1
1
3
```

The zero is the count for `konverze` before conversion. After conversion, `konverze`, `žluťoučký`, and `kůň` each return one hit, and `structured` still returns the three office documents. The search terms are complete whitespace-separated tokens in this fixture. Decode failures and term-matching behavior occur at separate stages. For punctuation, stemming, or language-specific expectations, test the actual [index and query analysis profile](../analysis/pipeline.md) with representative text.

All uploads in this exercise used whole-request gzip. The result establishes the workflow for these fixtures, a known source encoding and the standard single-field preset. If source encoding is unknown, establish it before converting. If conversion fails, discard or quarantine the staged output and investigate the cause before attempting upload. Keep ingest state files protected because they include source URLs and logical keys.

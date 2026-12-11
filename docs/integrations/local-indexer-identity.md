# Verify document identity across Local Indexer targets

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Integration guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

Both Local Indexer targets derive a document key from the mapped public URL. The canonical policy uses the URL's UTF-8 bytes. The `url-sha256-or-canonical-url` option in the current CLI emits `url-sha256:` followed by lowercase SHA-256 hex of the canonical URL bytes. The digest covers the URL string, including percent escapes. It does not cover the document contents. Equal emitted key strings across modes establish a shared **logical source convention**. The direct kernel indexes under its strategy-specific document-key policy. Search Server uses its own `default-document-key` policy when it accepts the supplied key bytes.

Use the [standalone restart guide](../search-server/standalone-restart.md#bootstrap-and-start) to start the disposable daemon on `127.0.0.1:18875`. Create and open a fresh `idx-identity-demo` with `STANDARD_PLAIN_TEXT_V1` using [index administration](../search-server/administration.md#create-grant-and-open). Supply its fixture bearer in `EGOTHOR_IDENTITY_TOKEN` through a protected environment. It needs both ingest and direct-search authority. The isolated run used the bootstrap credential. Run the commands from the repository root in one Bash shell with jq, curl 8.3 or later, and `sha256sum`.

## Compare the two mappings

Stage one plain-text file under two different local paths. Both paths use the same public base URL and relative filename. The second local path is the server-mode input directory on the **indexer host**.

```bash
set -e -o pipefail
umask 077
indexer="$PWD/egothor-local-indexer/build/install/egothor-local-indexer/bin/egothor-local-indexer"
origin=http://127.0.0.1:18875
index=idx-identity-demo
base_url=https://example.invalid/identity/
mkdir -p build
work=$(mktemp -d "$PWD/build/indexer-identity.XXXXXX")
mkdir "$work/direct-input" "$work/upload-input"
printf 'maple identity\n' > "$work/direct-input/Field Notes.txt"
cp "$work/direct-input/Field Notes.txt" "$work/upload-input/"

direct_index() {
  "$indexer" index --target local-directory --target-directory "$work/resident" \
    --source-root "$work/direct-input" --default-base-url "$base_url" "$@"
}
server_index() {
  "$indexer" index --target server --server "$origin" --index "$index" \
    --map "$work/upload-input=$base_url" --gzip off --bearer-env EGOTHOR_IDENTITY_TOKEN "$@"
}
show_mapping() {
  sed -n 's/^.* -> //p'
}

direct_index --key-policy canonical-url --dry-run | show_mapping > "$work/direct.map"
server_index --key-policy canonical-url --dry-run | show_mapping > "$work/server.map"
test -s "$work/direct.map"
cmp "$work/direct.map" "$work/server.map"
cat "$work/direct.map"

direct_index --key-policy url-sha256-or-canonical-url --dry-run | show_mapping > "$work/direct-hash.map"
server_index --key-policy url-sha256-or-canonical-url --dry-run | show_mapping > "$work/server-hash.map"
cmp "$work/direct-hash.map" "$work/server-hash.map"
digest=$(printf '%s' "${base_url}Field%20Notes.txt" | sha256sum | cut -d ' ' -f 1)
grep -F "key=url-sha256:$digest " "$work/server-hash.map"

test ! -e "$work/resident"
```

The two comparisons produced these mapping rows.

```console
https://example.invalid/identity/Field%20Notes.txt key=https://example.invalid/identity/Field%20Notes.txt bytes=15
https://example.invalid/identity/Field%20Notes.txt key=url-sha256:42dd83b4838981437b772302cbcc041a3b4a8178b3ae03151113cef0eef7ef17 bytes=15
```

Prefix removal suppresses the local absolute path in the transcript. The compared value contains the mapped URL, supplied key and byte count. Both comparisons exit successfully only if those fields match exactly. In an operational run, inspect the full dry-run mapping privately before accepting it.

## Build locally, upload, and read back

The direct run creates a local `CURRENT` pointer and no server upload state. The server run has its own managed index. Compare the source key recorded in the server job with the mapping. Use a separate search request to confirm visibility.

```bash
direct_index --key-policy canonical-url --report json | jq -c '{targetMode,selected,dryRun}'
test -s "$work/resident/CURRENT"
printf 'localCurrent=present\n'

server_index --key-policy canonical-url --state "$work/canonical.state" --report json |
  jq -c '{targetMode,selected,dryRun}'
accepted_key() {
  awk -F '\t' -v key="$2" '
    $1 == "doc" && $2 == key && $7 == "ACCEPTED" { print $2, $7; matched++ }
    END { if (matched != 1) exit 1 }
  ' "$1"
}

canonical_key="$base_url"Field%20Notes.txt
accepted_key "$work/canonical.state" "$canonical_key"

hits() {
  jq -nc '{query:"maple",defaultField:"body",offset:0,limit:10}' |
    curl -fsS --variable %EGOTHOR_IDENTITY_TOKEN \
      --expand-header 'Authorization: Bearer {{EGOTHOR_IDENTITY_TOKEN}}' \
      -H 'Content-Type: application/json' --data-binary @- \
      "$origin/v1/indexes/$index/search" |
    jq -er --argjson expected "$1" '.returnedCount | select(. == $expected)'
}
hits 1
```

The direct build and first upload both exited with status `0`.

```console
{"targetMode":"local-directory","selected":1,"dryRun":false}
localCurrent=present
{"targetMode":"server","selected":1,"dryRun":false}
https://example.invalid/identity/Field%20Notes.txt ACCEPTED
1
```

The direct check establishes successful CLI execution and the presence of its persistent publication pointer. The independent search in this fixture reads the managed target. A Java application opening that root must match the [persistent compatibility contract](../kernel/compatibility-and-upgrade.md), including the exact analyzer descriptor, hash, and direct-writer profile. A matching public URL alone does not establish compatible index formats, analyzers, or runtime ownership.

## Observe a strategy change on the disposable index

First confirm that a freshly submitted copy using the existing canonical policy leaves one live hit. Then upload the **same bytes and URL** using the digest policy and a fresh state file. This exercise intentionally sends a different supplied key to the same managed index.

```bash
server_index --key-policy canonical-url --state "$work/canonical-replay.state" --report json |
  jq -ce 'select(.selected == 1) | {selected}'
accepted_key "$work/canonical-replay.state" "$canonical_key"
hits 1

server_index --key-policy url-sha256-or-canonical-url --state "$work/hashed.state" --report json |
  jq -ce 'select(.selected == 1) | {selected}'
accepted_key "$work/hashed.state" "url-sha256:$digest"
hits 2
```

The repeated canonical upload left one live hit. The digest-key upload was also accepted and the independent query then returned two live hits.

```console
{"selected":1}
https://example.invalid/identity/Field%20Notes.txt ACCEPTED
1
{"selected":1}
url-sha256:42dd83b4838981437b772302cbcc041a3b4a8178b3ae03151113cef0eef7ef17 ACCEPTED
2
```

Changing the key strategy in a populated target can create a second logical record for the same source. Decide on a policy before first ingest and keep it consistent across jobs that share the target. For a deliberate change, reconcile the old and new records under authorized index maintenance. A [V2 resume state](local-indexer.md#identity-resume-and-recovery) binds the key strategy and mapping, so a change requires a separately reviewed job. Matching a key across two systems does not transfer authorization, audit evidence, or target state.

# Index structured user-data records

## Purpose

`GE-USER-DATA-INPUT-001` demonstrates how a small, example-owned structured input file can be
loaded as UTF-8 text, converted to public `DocumentInput` values, committed, reopened, and verified
with deterministic exact search.

This is a Guidance Examples input format only. It is not a kernel persistent format, not a general
JSON or JSONL parser, and not a production ingestion tool.

## What this example demonstrates

- accepts a caller-supplied persistent index path,
- loads the default `ge4-user-data-records-v1` fixture or a supplied `--input <path>` file,
- parses a bounded tab-separated record format owned by Guidance Examples,
- maps record text to the public body `DocumentField`,
- maps optional record keys to public `DocumentKey`,
- maps optional record metadata to UTF-8 `DocumentMetadata`,
- rejects records that have neither key nor metadata before passing them to the kernel,
- commits, closes, reopens, and runs exact search for a stable fixture term,
- renders safe hit summaries and prints key/metadata materialization only for the committed default
  fixture.

## Input format

The format is `guidance-user-data-v1-tab-separated`.

Each data line has four UTF-8 tab-separated columns:

```text
externalId<TAB>documentKey<TAB>metadata<TAB>body
```

Blank lines and lines beginning with `#` are ignored.

Rules:

- `externalId` must be present.
- `documentKey` may be blank when `metadata` is present.
- `metadata` may be blank when `documentKey` is present.
- records with both blank `documentKey` and blank `metadata` are rejected.
- `body` must be present and is indexed as the example body field.
- duplicate non-blank document keys are rejected by the example loader.
- physical input bytes, line length, parsed character count, and record count are bounded by the
  example loader.

## Command

Use the default committed fixture:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-user-data --index <scratch-index>'
```

Use a local fixture file in the same format:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-user-data --index <scratch-index> --input <records.tsv>'
```

The command output reports only `input-source=default-resource` or `input-source=supplied-file`;
it does not print the local absolute input path. For a supplied input file, hit key and metadata
values are redacted from command output because they may contain user data.

## Expected output shape

Output includes:

- `example-id=GE-USER-DATA-INPUT-001`,
- `input-format=guidance-user-data-v1-tab-separated`,
- `fixture-set=ge4-user-data-records-v1` when the default fixture is used,
- `hit-detail-mode=default-fixture-materialization` for the committed default fixture or
  `hit-detail-mode=supplied-input-redacted` for supplied input,
- `input-records=<n>`,
- `output-status=demonstration-only-not-production-ingestion-or-evidence`,
- first-open commit counters,
- reopen marker,
- `query-term=structured`,
- hit lines with public score, plus key/metadata values only for the committed default fixture.

## Source code map

- `GuidanceExamplesMain` remains the thin process launcher.
- `GuidanceExamplesCli` routes the `index-user-data` command.
- `IndexUserDataCommand` owns argument validation and the end-to-end flow.
- `GuidanceUserDataInputLoader` loads the example-owned structured input format.
- `GuidanceUserDataRecord` represents one loaded record before public API conversion.
- `UserDataDocumentInputs` maps records to public `DocumentInput`, `DocumentKey`, and
  `DocumentMetadata` values.
- `PersistentExampleSupport` opens, commits, closes, reopens, and runs exact search through
  public/facade APIs.
- `SearchHitRenderer` renders public hit fields.

## Matching test

`GuidanceExamplesIndexUserDataCommandTest#indexUserDataCommandIndexesDefaultFixtureClosesReopensAndSearches`

The loader is covered by `GuidanceUserDataInputLoaderTest`, including default fixture loading,
deterministic file order, missing key/metadata rejection, missing body rejection, and duplicate-key
rejection.

## Step-by-step flow

1. Parse `--index <path>` and optional `--input <path>`.
2. Load default fixture records or the supplied UTF-8 record file.
3. Validate each record before kernel ingestion.
4. Convert each record to an add mutation using public document input APIs.
5. Commit and close the persistent index.
6. Reopen the same persistent index.
7. Run exact search for `structured`.
8. Render hit summaries without raw source body text or absolute paths.

## What this proves

The example proves that local structured input can be prepared, validated, indexed, committed,
reopened, and queried through public/facade APIs only.

## Intentionally not demonstrated

- arbitrary JSON or JSONL parsing,
- recursive directory crawling,
- large-file ingestion,
- binary files or caller-selected character sets,
- query-string, prefix, phrase, or proximity search,
- scoring diagnostics,
- mutation examples,
- cleanup execution,
- storage report output,
- production ingestion reports,
- production benchmark evidence.

## Common mistakes

- treating the input format as a kernel persistent format,
- assuming the command accepts arbitrary TSV, CSV, JSON, or JSONL,
- omitting both document key and metadata,
- expecting metadata to act as a lookup key,
- expecting command output to qualify ingestion throughput or production readiness.

## Related reading

- [documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [identity vs evidence vs materialization](../concepts/identity-vs-evidence-vs-materialization.md)
- [public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)
- [non-goals and limits](../reference/non-goals-and-limits.md)
- [command reference](../reference/command-reference.md)

# Guidance Examples

`guidance-examples` is an executable, author-led guidance module for public/facade API usage.

It demonstrates complete command flows for external integrators:

- `help`
- `version`
- `catalog`
- `index-keyed-exact`
- `index-metadata-exact`
- `index-user-data`
- `document-key-lifecycle`
- `cleanup-dry-run`
- `cleanup-execute`
- `storage-report`
- `diagnostics`
- `index-docs-corpus`
- `document-server-docs-demo`
- `search-query`
- `search-prefix`
- `search-phrase`
- `search-proximity`
- `search-scoring`
- `search-failure-diagnostics`
- `failure-diagnostics`
- `bug-report-template`

The implemented exact-search examples are `index-keyed-exact`, `index-metadata-exact`, and
`index-docs-corpus`. Search examples add fixed query-string, prefix, phrase, proximity, scoring,
and failed-query diagnostics commands over `ge5-search-documents-v1`.
`document-server-docs-demo` is the K11l runnable document-server-backed documentation demo. It
indexes the full selected Markdown documentation corpus through exported document-store facades for
source-key storage, index-from-source, and safe result-card materialization, and keeps route-backed
index-from-source deferred.
`index-user-data` demonstrates a bounded Guidance Examples structured input format and is not a
production ingestion tool or a general JSON/JSONL parser.
Cleanup and operator-visibility commands demonstrate public cleanup execution, public cleanup
result storage visibility, and aggregate public diagnostics without production tooling or production
evidence claims. `cleanup-execute`, `storage-report`, and `diagnostics` expect an empty or missing
scratch index path.
`failure-diagnostics` demonstrates controlled failure handling through public query diagnostics,
structured-input validation, missing-key mutation behavior, rejected open-path handling, and cleanup
dry-run diagnostics. It is not a production diagnostics, fsck, repair, or incident-response tool.
`bug-report-template` prints a reproducible issue-report template with safety and redaction
warnings. It does not collect telemetry, production data, persistent files, or environment details.

## Read this module

Start here:

- [`docs/index.md`](docs/index.md)
- [`docs/onboarding/index.md`](docs/onboarding/index.md)

Suggested order:

1. `docs/getting-started.md`
2. `docs/onboarding/index.md`
3. `docs/reference/public-contract-vs-implementation-detail.md`
4. `docs/index.md`
5. `docs/reference/glossary.md`
6. `docs/reference/terminology-index.md`
7. `docs/reference/documentation-style-guide.md`
8. `docs/reference/adding-a-new-example.md`
9. `docs/decision-guides/index.md`
10. `docs/concepts/data-model-overview.md`
11. `docs/cookbook/index.md`
12. one concept page in `docs/concepts/`
13. one example page in `docs/examples/`
14. `docs/troubleshooting/index.md`
15. `docs/reference/source-map.md`
16. `docs/reference/diagram-index.md`
17. `docs/reference/command-reference.md`
18. `docs/reference/public-api-boundaries.md`

## Running examples

- Help:
  - `./gradlew --no-daemon :guidance-examples:run --args='help'`
- Version:
  - `./gradlew --no-daemon :guidance-examples:run --args='version'`
- Catalog:
  - `./gradlew --no-daemon :guidance-examples:run --args='catalog'`
- Indexed keyed exact example:
  - `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index <path>'`
- Metadata-only exact example:
  - `./gradlew --no-daemon :guidance-examples:run --args='index-metadata-exact --index <path>'`
- Structured user-data input example:
  - `./gradlew --no-daemon :guidance-examples:run --args='index-user-data --index <path>'`
- DocumentKey lifecycle example with delete, update, and add-or-update:
  - `./gradlew --no-daemon :guidance-examples:run --args='document-key-lifecycle --index <path>'`
- Cleanup dry-run example:
  - `./gradlew --no-daemon :guidance-examples:run --args='cleanup-dry-run --index <path>'`
- Cleanup execution and operator visibility examples:
  - `./gradlew --no-daemon :guidance-examples:run --args='cleanup-execute --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='storage-report --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='diagnostics --index <path>'`
- Source documentation corpus exact-search example:
  - `./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <path>'`
- Document-server-backed documentation demo:
  - `./gradlew --no-daemon :guidance-examples:run --args='document-server-docs-demo --demo-root <path>'`
- Search examples:
  - `./gradlew --no-daemon :guidance-examples:run --args='search-query --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='search-prefix --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='search-phrase --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='search-proximity --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='search-scoring --index <path>'`
  - `./gradlew --no-daemon :guidance-examples:run --args='search-failure-diagnostics --index <path>'`
- Failure diagnostics example:
  - `./gradlew --no-daemon :guidance-examples:run --args='failure-diagnostics --index <path>'`
- Reproducible bug-report template:
  - `./gradlew --no-daemon :guidance-examples:run --args='bug-report-template'`
- Unknown command path:
  - `./gradlew --no-daemon :guidance-examples:run --args='unsupported'`

## Previewing documentation locally

If you have MkDocs Material installed locally, you can preview the documentation from the module root:

```bash
cd guidance-examples
mkdocs serve
```

The generated site output appears in `site/` and should not be committed.

Mermaid diagram rendering uses MkDocs Material with PyMdown Extensions in your local preview setup.

## Running tests

- Module tests: `./gradlew --no-daemon :guidance-examples:test`
- Reproducer tests are located in `guidance-examples/src/test/java/org/egothor/examples` and are
  designed to be copied for bug reports.

## Source, docs, and fixtures

- executable logic: `src/main/java/org/egothor/examples`
- deterministic tests: `src/test/java/org/egothor/examples`
- runtime fixture resources: `src/main/resources/org/egothor/examples/fixtures`
- test-only fixture resources: `src/test/resources/org/egothor/examples/fixtures`
- documentation map: `docs/index.md`

## Catalog and command coverage

- `src/main/resources/org/egothor/examples/example-catalog.md` is the concise catalog index.
- `docs/examples/*.md` are focused walkthroughs.
- `docs/reference/*.md` contains quick-look reference pages.
- `docs/concepts/*.md` explains the API model behind each flow.

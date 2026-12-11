# Command reference

## Purpose

Concise command list for executable guidance flows.

## What the reader will learn

- exact command syntax used by this module,
- when each command succeeds or fails,
- where to find matching JUnit coverage.

## Commands

| Command | Purpose | Arguments | Example command | Output summary | JUnit test | Guide |
|---|---|---|---|---|---|---|
| `help` | Show command availability and usage text | none | `./gradlew --no-daemon :guidance-examples:run --args='help'` | Stable help text and command list | `GuidanceExamplesMainTest#helpCommandExitsSuccessfully` | [Getting started with guidance-examples](../getting-started.md) |
| `version` | Report example module version information | none | `./gradlew --no-daemon :guidance-examples:run --args='version'` | Stable version line | `GuidanceExamplesMainTest#versionCommandExitsSuccessfully` | [Getting started with guidance-examples](../getting-started.md) |
| `catalog` | Print the implemented and consolidated example catalog plus status vocabulary | none | `./gradlew --no-daemon :guidance-examples:run --args='catalog'` | Stable catalog text with implemented and consolidated entries; no deferred row is runnable | `GuidanceExamplesMainTest#catalogCommandExitsSuccessfullyAndPrintsStableCatalog` | [Example catalog reference](example-catalog.md) |
| `index-keyed-exact` | Keyed open/index/close/reopen + exact search | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index'` | Lifecycle counters and deterministic hit output | `GuidanceExamplesIndexKeyedExactCommandTest#indexKeyedExactCommandIndexesCloseReopenAndSearch` | [first run onboarding](../onboarding/first-run.md) |
| `index-metadata-exact` | Metadata-only open/index/close/reopen + exact search | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='index-metadata-exact --index /tmp/guidance-examples-metadata-index'` | Lifecycle counters and materialized metadata output | `GuidanceExamplesIndexMetadataExactCommandTest#indexMetadataExactCommandIndexesMetadataOnlyDocsCloseReopenAndSearch` | [`index-metadata-exact`](../examples/index-metadata-exact.md) |
| `index-user-data` | Structured user-data input + exact search | `--index <path>` and optional `--input <path>` | `./gradlew --no-daemon :guidance-examples:run --args='index-user-data --index /tmp/guidance-examples-user-data-index'` | Input-format marker, input count, lifecycle counters, safe hit output, and fixture-only key/metadata materialization | `GuidanceExamplesIndexUserDataCommandTest#indexUserDataCommandIndexesDefaultFixtureClosesReopensAndSearches` | [Index structured user-data records](../examples/index-user-data.md) |
| `document-key-lifecycle` | Delete/update/add-or-update by key and verify logical lifecycle after reopen | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='document-key-lifecycle --index /tmp/guidance-examples-document-key-lifecycle-index'` | Delete/update/add-or-update counters and phase-specific hit verification | `GuidanceExamplesDocumentKeyLifecycleCommandTest#documentKeyLifecycleCommandDeletesAndUpdatesByDocumentKeyAndReopens` | [`document-key-lifecycle`](../examples/document-key-lifecycle.md) |
| `cleanup-dry-run` | Run lifecycle + cleanup dry-run, then verify logical state invariance | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='cleanup-dry-run --index /tmp/guidance-examples-cleanup-dry-run-index'` | Lifecycle counters, cleanup candidate summary, pre/post hit checks | `GuidanceExamplesCleanupDryRunCommandTest#cleanupDryRunCommandClassifiesCandidatesAndPreservesLogicalSearchState` | [`cleanup-dry-run`](../examples/cleanup-dry-run.md) |
| `cleanup-execute` | Run lifecycle + delete-mode cleanup, then verify logical state invariance | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='cleanup-execute --index /tmp/guidance-examples-cleanup-execute-index'` | Lifecycle counters, delete-mode cleanup result, deleted candidate count, pre/post hit checks | `GuidanceExamplesCleanupDryRunCommandTest#cleanupExecuteCommandDeletesEligibleCandidatesAndPreservesLogicalSearchState` | [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md) |
| `storage-report` | Render storage visibility from public cleanup dry-run result fields | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='storage-report --index /tmp/guidance-examples-storage-report-index'` | Retained file count, obsolete candidate count, unknown-file counters, warnings, and retained/deleted byte counters | `GuidanceExamplesCleanupDryRunCommandTest#storageReportCommandRendersPublicCleanupVisibilityWithoutProductionClaims` | [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md) |
| `diagnostics` | Render aggregate public operator diagnostics for a deterministic persistent example | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='diagnostics --index /tmp/guidance-examples-diagnostics-index'` | Persistent marker, manifest aggregate counters, query flags, storage aggregate counters, and diagnostic message count | `GuidanceExamplesCleanupDryRunCommandTest#diagnosticsCommandRendersPublicAggregateSnapshotWithoutPhysicalIdentity` | [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md) |
| `index-docs-corpus` | Index source Markdown docs as UTF-8 text and run exact searches | `--index <path>` and optional `--docs <path>` and optional `--dynamization <value>` | `./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index /tmp/guidance-examples-docs-corpus-index --dynamization strategy=k-merge-capacity,strategy-arity=5'` | Document count, close/reopen markers, exact probe hit counts, and safe metadata hit lines | `GuidanceExamplesIndexDocumentationCorpusCommandTest#indexDocsCorpusCommandIndexesClosesReopensAndSearches` | [Index the guidance documentation corpus](../examples/index-docs-corpus.md) |
| `document-server-docs-demo` | Run the document-server-backed documentation indexing demo | `--demo-root <path>` and optional `--docs <path>` | `./gradlew --no-daemon :guidance-examples:run --args='document-server-docs-demo --demo-root /tmp/egothor-document-server-docs-demo'` | Demo root summary, full selected Markdown corpus count, bounded corpus identifiers, source-key fingerprints, trusted `ds:` indexing status, exact query hit count, and K11j result-card statuses | `GuidanceExamplesDocumentServerDocumentationDemoCommandTest#documentServerDocsDemoStoresIndexesSearchesAndMaterializes` | [Document-server-backed documentation demo](../examples/document-server-docs-demo.md) |
| `search-query` | Fixed query-string search over search fixtures | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-query --index /tmp/guidance-examples-search-query-index'` | Query expression, hit counts, public scores, keys, metadata, and demonstration-only marker | `GuidanceExamplesSearchCommandTest#searchQueryCommandRunsFixedQueryStringExample` | [Search Examples](../examples/search-examples.md) |
| `search-prefix` | Fixed direct prefix search over search fixtures | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-prefix --index /tmp/guidance-examples-search-prefix-index'` | Prefix expression, diagnostic counts, hit counts, public scores, keys, and metadata | `GuidanceExamplesSearchCommandTest#searchPrefixCommandRunsFixedPrefixExample` | [Search Examples](../examples/search-examples.md) |
| `search-phrase` | Fixed phrase query-string search over search fixtures | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-phrase --index /tmp/guidance-examples-search-phrase-index'` | Phrase expression, diagnostic counts, hit count, public score, key, and metadata | `GuidanceExamplesSearchCommandTest#searchPhraseCommandRunsFixedPhraseExample` | [Search Examples](../examples/search-examples.md) |
| `search-proximity` | Fixed bounded proximity query-string search over search fixtures | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-proximity --index /tmp/guidance-examples-search-proximity-index'` | Proximity expression, diagnostic counts, hit counts, public scores, keys, and metadata | `GuidanceExamplesSearchCommandTest#searchProximityCommandRunsFixedBoundedProximityExample` | [Search Examples](../examples/search-examples.md) |
| `search-scoring` | Fixed query with explicit public BM25 scoring options | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-scoring --index /tmp/guidance-examples-search-scoring-index'` | Scoring-model marker, hit counts, public scores, keys, and metadata | `GuidanceExamplesSearchCommandTest#searchScoringCommandRunsFixedScoringOptionsExample` | [Search Examples](../examples/search-examples.md) |
| `search-failure-diagnostics` | Fixed unsupported query with safe public diagnostics | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='search-failure-diagnostics --index /tmp/guidance-examples-search-failure-index'` | Failed-closed marker, exception class, diagnostic counts, and diagnostic codes | `GuidanceExamplesSearchCommandTest#searchFailureDiagnosticsCommandReportsControlledUnsupportedQuery` | [Search Examples](../examples/search-examples.md) |
| `failure-diagnostics` | Fixed controlled failure and diagnostic scenarios | `--index <path>` | `./gradlew --no-daemon :guidance-examples:run --args='failure-diagnostics --index /tmp/guidance-examples-failure-diagnostics-index'` | Fail-closed markers, exception class names, bounded diagnostic counters, and redaction markers | `GuidanceExamplesFailureDiagnosticsCommandTest#failureDiagnosticsCommandRunsControlledPublicFailureScenarios` | [Failure diagnostics](../examples/failure-diagnostics.md) |
| `bug-report-template` | Print the reproducible issue-report template | none | `./gradlew --no-daemon :guidance-examples:run --args='bug-report-template'` | Deterministic Markdown template with required fields, reproduction steps, and redaction warnings | `GuidanceExamplesBugReportTemplateCommandTest#bugReportTemplateCommandPrintsCanonicalTemplate` | [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md) |

## Execution and performance model

The command matrix is designed for deterministic verification, not maximum throughput.

Per-command execution model:

- single command invocation per process run,
- deterministic fixture initialization and deterministic marker assertions,
- explicit lifecycle checkpoints (`open`, `close`, `reopen`) where persistence semantics are in scope.

Complexity posture:

- complexity is dominated by command-specific fixture size and query breadth,
- there are no parallel path guarantees in this module,
- and performance behavior should be treated as representative, not normative.

Use this guide as an operator contract map, then evaluate production tuning on the host platform and workload profile.

## Unknown or malformed commands

- commands not in this table return non-zero exit status and usage diagnostics.

## Exact-search examples

The implemented exact-search examples are:

- `index-keyed-exact`, using deterministic keyed fixture documents;
- `index-metadata-exact`, using deterministic metadata-only fixture documents;
- `index-docs-corpus`, using source Markdown documentation files as UTF-8 text.
- `document-server-docs-demo`, using source-key document-server storage and K11k index-from-source.

The structured user-data example is `index-user-data`. It uses an example-owned bounded
tab-separated UTF-8 input format, maps records to public document input APIs, and verifies indexing
through exact search. It is not a general ingestion framework or JSON/JSONL parser.

The document-server-backed demo is separate from the direct/raw `index-docs-corpus` path. It uses a
caller-supplied demo root with deterministic `document-store`, `target-index`, `audit`, and `tmp`
subdirectories. It seeds through supported in-process facades, not HTTP, because route-backed
index-from-source remains deferred until a safe route owner can validate both source authority and
target-index write authorization.

These commands cover persistent open/create, indexing, close/reopen, exact search, and public hit
materialization for their fixture families. There is no standalone `search exact` command in this
module phase.

## Search Examples

The implemented search commands are fixed demonstrations over `ge5-search-documents-v1`:

- `search-query`, using a public query-string expression;
- `search-prefix`, using public `PrefixQuery` and public search options;
- `search-phrase`, using a quoted phrase query-string expression;
- `search-proximity`, using a bounded ordered two-term proximity expression;
- `search-scoring`, using explicit public BM25 scoring options and public hit scores;
- `search-failure-diagnostics`, using public failed-query diagnostics.

These commands are deterministic examples, not an arbitrary query shell.

## Cleanup And Operator-Visibility Examples

The implemented cleanup and visibility commands are fixed demonstrations over `cleanup-dry-run-v1`:

- `cleanup-dry-run`, using public dry-run cleanup options;
- `cleanup-execute`, using public delete-mode cleanup;
- `storage-report`, rendering only public cleanup dry-run result fields;
- `diagnostics`, rendering aggregate public resident diagnostics.

These commands treat cleanup as explicit maintenance. They do not parse persistent files, infer
active state from directory contents, repair or roll back storage, expose stable physical document
identity, or produce production cleanup, storage-overhead, or qualification evidence.
`cleanup-execute`, `storage-report`, and `diagnostics` require an empty or missing scratch index
path before they create their deterministic fixtures.

## Failure Diagnostics Example

The implemented failure diagnostics command is a fixed demonstration over `ge8-failure-diagnostics-v1`:

- `failure-diagnostics`, using public failed-query diagnostics, structured-input validation,
  missing-key mutation behavior, invalid persistent-open path handling, and cleanup dry-run
  diagnostics.

The command is deterministic and bounded. It is not the bug-report-template command, production
diagnostics tool, fsck proof, repair workflow, rollback workflow, or incident-response workflow.

## Reproducible Bug-Report Template

The implemented bug-report template command is:

- `bug-report-template`, printing the checked-in `repro-bug-report-template-v1` Markdown template.

The command is stdout-only and deterministic. It does not collect telemetry, inspect persistent
storage, read environment details, write report files, or request production data. The template
asks for minimal sanitized command output, fixture labels, expected behavior, actual behavior, and
safe environment fields.

## Limitations

- only the commands above are runnable in this module phase.
- Search commands use fixed query expressions and do not accept arbitrary query text.
- Cleanup and visibility commands operate on deterministic example-owned scratch roots and are
  not production cleanup, storage-report, diagnostics, or filesystem validation tools.
- `failure-diagnostics` operates on a deterministic example-owned scratch root and does not parse
  persistent files, repair state, or render host-specific paths.
- `bug-report-template` prints guidance only; it does not create files, collect environment data,
  request persistent files, or generate production incident artifacts.
- general wildcard, range, fuzzy, regex, unordered proximity, and span syntax are not demonstrated.
- `index-user-data` accepts only the documented Guidance Examples tab-separated format.
- `index-docs-corpus` may load a caller-supplied source Markdown docs directory through `--docs`;
  it treats files as UTF-8 text input and does not parse generated HTML.
- `document-server-docs-demo` uses the full selected bounded Markdown documentation corpus and
  displays status-aware safe result-card fields. Rich title, URL, storedAt, content-type,
  description, and snippet text remain unavailable unless persisted K5/K6 evidence exists;
  `NO_PROJECTION` is preserved.
- all commands keep output deterministic and avoid printing local absolute paths.
- `index-user-data --input <path>` redacts supplied hit key and metadata values from command output.

## Recipe shortcuts

- [Recipe: create or open a persistent index](../cookbook/create-or-open-persistent-index.md)
- [Recipe: index keyed documents](../cookbook/index-keyed-documents.md)
- [Recipe: index metadata-only documents](../cookbook/index-metadata-only-documents.md)
- [Recipe: run exact search](../cookbook/run-exact-search.md)
- [Recipe: render search results safely](../cookbook/render-search-results.md)
- [Recipe: delete, update, and add-or-update by DocumentKey](../cookbook/delete-and-update-by-document-key.md)
- [Recipe: run cleanup dry-run](../cookbook/run-cleanup-dry-run.md)
- [Cleanup, storage visibility, and diagnostics](../examples/cleanup-storage-diagnostics.md)
- [Failure diagnostics](../examples/failure-diagnostics.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Recipe: index source markdown corpus](../cookbook/index-source-markdown-corpus.md)

## Troubleshooting entry points

- [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)
- [Troubleshooting: DocumentKey mutation does not match](../troubleshooting/document-key-mutation-does-not-match.md)
- [Troubleshooting: cleanup dry-run is misunderstood](../troubleshooting/cleanup-dry-run-is-misunderstood.md)

## Decision guidance links

- If you need help choosing a first command to run, use:
  - [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
  - [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
  - [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
  - [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)

For model-level context before implementation decisions, read:

- [Guidance examples data model overview](../concepts/data-model-overview.md)
- [Identity, evidence, and result materialization](../concepts/identity-vs-evidence-vs-materialization.md)
- [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md)

## Next reading

- [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)
- [Non-goals and current limits](non-goals-and-limits.md)

# Getting started with guidance-examples

## Purpose

This module is an author-led integration guide that shows how to use external-facing EGOTHOR APIs through runnable examples.

## What the reader will learn

- how to launch the example CLI,
- how to run the `@TempDir`-based JUnit reproducer tests,
- where the implementation, fixtures, and docs are located,
- how to keep commands deterministic and reproducible.
- how to choose an example path using decision guides.

## Architectural and operator model

This module is an executable documentation contract with three explicit guarantees:

- observable command boundaries (`help`, `version`, command entry points),
- deterministic lifecycle orchestration (`open`, `close`, `reopen`) per example,
- and stable, reproducible output markers for verification and bug reporting.

`DocumentKey` is treated as a logical identity and correlation handle.
The documentation intentionally avoids requiring internal storage geometry, posting codecs, file names, or planner internals.

## Performance posture

The getting-started path is correctness- and reproducibility-oriented.
It does not define throughput limits or allocation budgets for production.

- fixture sizes are intentionally bounded,
- outputs are normalized for deterministic assertions,
- and workloads are serial command runs rather than concurrent benchmark sweeps.

For architecture-grade performance decisions, first establish semantic correctness through these flows, then test at representative load in your production-style harness.

## First-time reader path

If you have not used this module before, start with:

- [Onboarding map](onboarding/index.md)
- [First run guide](onboarding/first-run.md)

Then continue with this getting-started page for command and test workflow.

Before source-level reading, review:

- [Data model overview](concepts/data-model-overview.md) to understand how user input, identity, and materialization connect.
- [Guidance examples glossary](reference/glossary.md) to align terminology before code inspection.

## Prerequisites

- Gradle is available through `./gradlew`.
- The module is a dependency-safe executable example module built from public/facade APIs.
- The examples do not use production datasets.
- No internal modules/packages are required.

## Previewing the documentation locally

If you want a rendered documentation view:

1. Install MkDocs and Material locally.
2. From the `guidance-examples` directory run:

```bash
cd guidance-examples
mkdocs serve
```

Open the local URL shown by MkDocs. The generated site output is created under `guidance-examples/site/` and is excluded from versioned sources.

If Mermaid blocks do not render, confirm your local MkDocs Material setup enables Mermaid support for fenced diagrams.

## How to run the CLI

Use the module launcher entry point through Gradle:

```bash
./gradlew --no-daemon :guidance-examples:run --args='help'
./gradlew --no-daemon :guidance-examples:run --args='version'
./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index'
```

Replace `/tmp/...` with a workspace-local path.

### Command examples

- [index-keyed-exact](examples/index-keyed-exact.md)
- [index-metadata-exact](examples/index-metadata-exact.md)
- [document-key-lifecycle](examples/document-key-lifecycle.md)
- [cleanup-dry-run](examples/cleanup-dry-run.md)

## How to run tests

Run the module tests:

```bash
./gradlew --no-daemon :guidance-examples:test
```

The full module verification command is:

```bash
./gradlew --no-daemon :guidance-examples:javadoc
./gradlew --no-daemon :guidance-examples:pmdMain :guidance-examples:pmdTest
./gradlew --no-daemon test javadoc pmdMain check
```

## Where source, tests, fixtures, and docs live

- source:
  - `guidance-examples/src/main/java/org/egothor/examples`
- tests:
  - `guidance-examples/src/test/java/org/egothor/examples`
- fixtures:
  - `guidance-examples/src/test/resources/org/egothor/examples/fixtures`
- documentation:
  - `guidance-examples/docs`

## Why these examples exist as runnable documentation

Each command is intentionally authored as executable teaching code:

- deterministic input,
- deterministic output,
- no dynamic CLI framework,
- testable through the same command runners used in production entrypoint.

The same command flow is available as an integration unit test to act as a copyable reproducer.

## What remains outside the guide

- arbitrary parser input formats,
- arbitrary query shells,
- wildcard, range, fuzzy, regex, unordered proximity, and span search variants,
- production cleanup policy,
- production storage accounting,
- telemetry, evidence bundle generation, or production diagnostics,
- external dataset ingestion.

## Cookbook and troubleshooting entry points

Use the recipe pages when you need a task-first path:

- [Cookbook index](cookbook/index.md) - high-level entry for short workflows.
- [Recipe: create or open a persistent index](cookbook/create-or-open-persistent-index.md)
- [Recipe: run exact search](cookbook/run-exact-search.md)

Use troubleshooting guides when expected behavior diverges from a command:

- [Troubleshooting index](troubleshooting/index.md)
- [Troubleshooting: search result is missing](troubleshooting/search-result-is-missing.md)
- [Troubleshooting: output contains sensitive or local data](troubleshooting/output-contains-sensitive-or-local-data.md)

## Related reading

- [Public API boundaries for guidance examples](reference/public-api-boundaries.md)
- [Command reference](reference/command-reference.md)
- [Non-goals and current limits](reference/non-goals-and-limits.md)
- [Decision guides](decision-guides/index.md)
- [Guidance examples source map](reference/source-map.md)
- [Public contract versus implementation detail](reference/public-contract-vs-implementation-detail.md)
- [Guidance examples diagram index](reference/diagram-index.md)
- [Guidance Examples glossary](reference/glossary.md)

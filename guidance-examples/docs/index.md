# Guidance Examples documentation

## Purpose

This is the entry point for `guidance-examples` documentation.
It is a structured guide for integrators who want to reuse the public/facade APIs from example-grade code.

New users should start with the onboarding path:

- [Onboarding for first users](onboarding/index.md)

Before command-specific usage, start with:

- [Data model overview](concepts/data-model-overview.md) for operator-facing flow and roles.
- [Reference diagram index](reference/diagram-index.md) for a map of conceptual and source-structure diagrams.
- [Contract boundaries](reference/public-contract-vs-implementation-detail.md) for safe integration boundaries.
- [Guidance Examples glossary](reference/glossary.md) for recurring terminology.
- [Terminology index](reference/terminology-index.md) for term-to-topic discovery.

## What this guide covers

- how to run the module and tests,
- how the example command flow maps to public APIs,
- how the example output is interpreted for verification and bug reports,
- conceptual boundaries and non-goals for the current implementation slice.

## Architecture and performance expectations

This documentation set is organized around contract verification, not an internal optimization manual.

What this layer proves:

- public command behavior under close/reopen/index/search cycles,
- deterministic evidence generation for reproducer and regression workflows,
- predictable lifecycle invariants around `open`, `close`, `reopen`, and cleanup verification.

What this layer intentionally avoids:

- stable claims about low-level posting codecs,
- hard throughput guarantees,
- internal storage geometry,
- micro-benchmark claims that are not reproducible from these examples.

Use this guide path as a preconditioning layer before any runtime design decision:

- first choose the documented public surface,
- then choose the example flow and its matching troubleshooting path,
- then evaluate whether any missing behavior requires a public API extension.

## Recommended reading order

1. [Getting started with guidance examples](getting-started.md)
2. [Onboarding map](onboarding/index.md)
3. [Data model overview](concepts/data-model-overview.md)
4. [Persistent index lifecycle](concepts/persistent-index-lifecycle.md)
5. [Reference diagram index](reference/diagram-index.md)
6. [Decision guides index](decision-guides/index.md) for first-pass usage choices.
7. [Cookbook index](cookbook/index.md)
8. [Documents, keys, and metadata concept](concepts/documents-keys-and-metadata.md)
9. [Identity, evidence, and result materialization](concepts/identity-vs-evidence-vs-materialization.md)
10. [Search and result materialization](concepts/search-and-result-materialization.md)
11. [DocumentKey mutation behavior](concepts/document-key-mutations.md)
12. [Logical state and storage surfaces](concepts/logical-state-and-storage-surfaces.md)
13. [Cleanup and storage maintenance](concepts/cleanup-and-storage-maintenance.md)
14. one command walkthrough in `examples/`.
15. [`documentation style guide`](reference/documentation-style-guide.md).
16. [Adding a new guidance example](reference/adding-a-new-example.md) before adding new walkthroughs.
17. [Troubleshooting index](troubleshooting/index.md) when an integration failure appears.
18. [Reproducible bug reports for guidance examples](testing/reproducible-bug-reports.md)
19. [Guidance examples source map](reference/source-map.md)
20. [Public contract versus implementation detail](reference/public-contract-vs-implementation-detail.md)
21. `reference/*` pages for quick lookup.

## Reading paths

- Start with one command you plan to run:
  - [index-keyed-exact](examples/index-keyed-exact.md)
  - [index-metadata-exact](examples/index-metadata-exact.md)
  - [index-user-data](examples/index-user-data.md)
  - [index-docs-corpus](examples/index-docs-corpus.md)
  - [document-server-docs-demo](examples/document-server-docs-demo.md)
  - [search-examples](examples/search-examples.md)
  - [document-key-lifecycle](examples/document-key-lifecycle.md)
  - [cleanup-dry-run](examples/cleanup-dry-run.md)
  - [cleanup-storage-diagnostics](examples/cleanup-storage-diagnostics.md)
  - [failure-diagnostics](examples/failure-diagnostics.md)
- Use reference pages for quick lookup:
  - [Command reference](reference/command-reference.md)
  - [Example catalog reference](reference/example-catalog.md)
  - [Public API boundaries for guidance examples](reference/public-api-boundaries.md)
  - [Public contract versus implementation detail](reference/public-contract-vs-implementation-detail.md)
- [Guidance Examples glossary](reference/glossary.md)
- [Terminology index for guidance examples](reference/terminology-index.md)
- [Documentation style guide for guidance-examples](reference/documentation-style-guide.md)
- [Adding a new guidance example](reference/adding-a-new-example.md)
- [Example walkthrough page template](reference/example-page-template.md)
- [Non-goals and current limits](reference/non-goals-and-limits.md)
- Use decision guides when you need to choose:
  - [Choosing document identity for your first guidance example](decision-guides/choosing-document-identity.md)
  - [Choosing a search entry point for guidance code](decision-guides/choosing-search-entry-point.md)
  - [Choosing a DocumentKey mutation pattern](decision-guides/choosing-mutation-pattern.md)
  - [Choosing cleanup usage in guidance examples](decision-guides/choosing-cleanup-usage.md)
- Use recipes for operational flows:
  - [Recipe: index keyed documents](cookbook/index-keyed-documents.md)
  - [Recipe: index metadata-only documents](cookbook/index-metadata-only-documents.md)
  - [Recipe: index source markdown corpus](cookbook/index-source-markdown-corpus.md)
  - [Recipe: run exact search](cookbook/run-exact-search.md)
  - [Recipe: write a JUnit reproducer](cookbook/write-a-junit-reproducer.md)
- Use troubleshooting guides for quick root-cause checks:
  - [Troubleshooting: persistent open or reopen fails](troubleshooting/persistent-open-or-reopen-fails.md)
  - [Troubleshooting: search result is missing](troubleshooting/search-result-is-missing.md)
  - [Troubleshooting: metadata is not rendered](troubleshooting/metadata-is-not-rendered.md)
  - [Troubleshooting: DocumentKey mutation does not match](troubleshooting/document-key-mutation-does-not-match.md)
  - [Troubleshooting: cleanup dry-run is misunderstood](troubleshooting/cleanup-dry-run-is-misunderstood.md)
  - [Failure diagnostics](examples/failure-diagnostics.md)

## Prerequisites

- Java 25 module-aware test/tooling.
- Gradle wrapper in this repository.
- No production data required for these examples.

## Related examples

- If you are validating behavior in a bug report or CI, start with
  [Reproducible bug reports for guidance examples](testing/reproducible-bug-reports.md).
  The matching command is `bug-report-template`.
- The executable example registry is maintained in
  [Example catalog reference](reference/example-catalog.md) and the resource
  [Main/Resources/Org/Egothor/Examples/Example Catalog](../src/main/resources/org/egothor/examples/example-catalog.md).

## Limitations

- this guide intentionally keeps cleanup, storage visibility, and diagnostics outputs as
  demonstration-only programmer documentation.
- it is a runnable integration learning path, not an exhaustive coverage manual for all public APIs.
- durable persistence behavior is demonstrated, but no production benchmarking, regression thresholds,
  or B9 qualification is claimed.

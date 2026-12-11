# Non-goals and current limits

## Purpose

Document explicit scope boundaries for the current guidance examples slice.

## Architectural and decision boundary

This page defines an explicit exclusion set to prevent misleading engineering assumptions:

- implementation-specific internal optimizer behavior is not in scope;
- no query parser expansion path is guaranteed;
- no production maintenance or capacity policy is implied by the examples.

Performance claims are intentionally absent:

- no throughput or latency thresholds are specified,
- no benchmark envelopes are promised,
- only bounded deterministic demonstration behavior is described.

## What is intentionally not covered

- general user-provided document parsing pipelines,
- generated HTML indexing,
- Markdown-aware indexing or Markdown parser support,
- arbitrary query shells,
- arbitrary query text for search commands,
- wildcard, range, fuzzy, regex, unordered proximity, and span search variants,
- production cleanup policy,
- production storage accounting,
- production diagnostics or filesystem validation,
- telemetry or environment capture,
- evidence bundle generation,
- production benchmark evidence,
- p95/p99 claims,
- B9 production qualification wording.

## Why these are deferred

Each omitted topic requires additional public API surface, behavior definition, operator policy, or
benchmark framing that is not part of the current guidance teaching sequence.
Future additions must return to the catalog and guide before they become runnable guidance.

If you are deciding which feature to defer first, use the decision guides in `docs/decision-guides/`.

## Current behavioral claims

- only implemented commands are documented in [Command reference](command-reference.md);
- implemented examples are runnable and deterministic;
- no additional storage semantics are introduced in these pages.

## Relation to examples

- `index-keyed-exact`, `index-metadata-exact`, `index-docs-corpus`, and
  `document-server-docs-demo` are implemented exact-search examples.
- `index-keyed-exact` uses deterministic keyed documents.
- `index-metadata-exact` uses deterministic metadata-only documents.
- `index-user-data` uses a bounded Guidance Examples tab-separated input format and is not a
  production ingestion tool.
- `document-key-lifecycle` focuses on mutation semantics and logical visibility.
- `search-query`, `search-prefix`, `search-phrase`, `search-proximity`, `search-scoring`, and
  `search-failure-diagnostics` are fixed search examples, not an arbitrary query shell.
- `cleanup-dry-run`, `cleanup-execute`, `storage-report`, and `diagnostics` focus on bounded
  maintenance and operator-visibility examples, not production cleanup or diagnostics tooling.
- `failure-diagnostics` focuses on controlled public failure paths.
- `bug-report-template` prints a deterministic issue-report template and does not collect telemetry
  or production data.
- `index-docs-corpus` focuses on source Markdown as UTF-8 text input, not Markdown syntax.
- `document-server-docs-demo` focuses on a practical local document-server-backed facade flow, not
  a route-backed index-from-source route, production deployment, or rich persisted projection store.

## Related decisions

- [Choosing a search entry point for guidance code](../decision-guides/choosing-search-entry-point.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)
- [Troubleshooting index](../troubleshooting/index.md)

If you add new examples or new pages, apply the process in:

- [Documentation style guide for guidance-examples](documentation-style-guide.md)
- [Adding a new guidance example](adding-a-new-example.md)

## Cookbook shortcuts

- use [Cookbook index](../cookbook/index.md) for task-first choices,
- use [Recipe: write a JUnit reproducer](../cookbook/write-a-junit-reproducer.md) before opening an issue.

## Next reading

- [Getting started with guidance-examples](../getting-started.md)
- [Reference index and roadmap summary](example-catalog.md)
- [Guidance Examples glossary](glossary.md)
- [Terminology index for guidance examples](terminology-index.md)

# Guidance Examples glossary

## Purpose

Use this glossary to map recurring terms to user-facing meaning before reading examples or opening an issue.

## How to use this page

- each term is defined at the level needed for runnable guidance,
- each entry points to where it is used in current guidance content,
- where relevant, each entry includes a caution for common mistakes.

### guidance-examples

- Definition: an author-led, runnable module that demonstrates public/facade API usage through integration-first examples.
- Appears in: [README](../../README.md), [Guidance Examples documentation](../index.md), [Getting started with guidance-examples](../getting-started.md), [Example catalog reference](example-catalog.md).
- Do not assume: it is not a hidden kernel module or API test harness.
- Related page: [Public API boundaries for guidance examples](public-api-boundaries.md)

### public/facade API

- Definition: documented surface intended for external integrators to use directly, including public interfaces and behavior contracts.
- Appears in: all command and support classes in `src/main/java/org/egothor/examples`, and the surrounding example pages.
- Do not assume: you can rely on undocumented internals, runtime-specific layout choices, or behavior not listed in public contracts.
- Related page: [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)

### internal API

- Definition: non-public kernel package types or behaviors not part of the guided integration contract.
- Appears in: the term appears only as a boundary rule; guidance code is required to avoid using it.
- Do not assume: availability for external use or backward compatibility.
- Related page: [Public API boundaries for guidance examples](public-api-boundaries.md)

### persistent index

- Definition: the durable, caller-managed directory-backed search container used by the examples to show commit/reopen safety.
- Appears in: [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md), [Guidance examples data model overview](../concepts/data-model-overview.md), example pages.
- Do not assume: that local directory content alone is the full source of logical truth.
- Related page: [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)

### index path

- Definition: a user-chosen directory path passed through `--index` that owns the durable example index.
- Appears in: all runnable examples and the corresponding tests.
- Do not assume: that the path points to preexisting engine-managed artifacts.
- Related page: [Recipe: create or open a persistent index](../cookbook/create-or-open-persistent-index.md)

### open/create

- Definition: public persistent lifecycle operation that yields an index handle; in examples, one command uses the same invocation to handle both cases.
- Appears in: all example command walkthroughs.
- Do not assume: that open and create expose identical initialization side effects in every external environment.
- Related page: [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)

### commit/publication

- Definition: durable state publication step after accepted write operations, represented through public index lifecycle APIs.
- Appears in: [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md), [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md).
- Do not assume: publication implies immediate physical cleanup of obsolete artifacts.
- Related page: [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md)

### close/reopen

- Definition: explicit resource finalization and rehydration flow used to prove logical state through the public API.
- Appears in: all implemented commands and their reproducer tests.
- Do not assume: that it is equivalent to deletion, repair, or index rebuild.
- Related page: [`index-keyed-exact`](../examples/index-keyed-exact.md)

### document

- Definition: logical unit supplied to ingestion for searchability in the example fixtures.
- Appears in: concept pages and fixture builders.
- Do not assume: internal storage shape or physical routing behavior from examples.
- Related page: [Guidance examples data model overview](../concepts/data-model-overview.md)

### DocumentInput

- Definition: public request-time representation of caller-provided document content and fields.
- Appears in: conceptual data model and example fixture discussions.
- Do not assume: every ingestion pipeline or field format from this module applies to production parsers.
- Related page: [Guidance examples data model overview](../concepts/data-model-overview.md)

### DocumentKey

- Definition: caller-facing logical identity used by key-based lifecycle operations.
- Appears in: [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md), [`document-key-lifecycle`](../examples/document-key-lifecycle.md).
- Do not assume: it is a physical storage route or a global routing map.
- Related page: [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)

### DocumentMetadata

- Definition: materialization payload returned with search hits when available.
- Appears in: [Identity, evidence, and result materialization](../concepts/identity-vs-evidence-vs-materialization.md), `index-metadata-exact` content.
- Do not assume: identity semantics or routing behavior.
- Related page: [`index-metadata-exact`](../examples/index-metadata-exact.md)

### key-only document

- Definition: example document that carries `DocumentKey` and searchable body fields but no metadata.
- Appears in: [`index-keyed-exact`](../examples/index-keyed-exact.md), command and fixture builders.
- Do not assume: metadata fields are always present in result output.
- Related page: [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)

### metadata-only document

- Definition: searchable document with no `DocumentKey`, using metadata only for materialized output.
- Appears in: [`index-metadata-exact`](../examples/index-metadata-exact.md).
- Do not assume: it can be targeted by key-based mutation APIs.
- Related page: [`index-metadata-exact`](../examples/index-metadata-exact.md)

### key-plus-metadata document

- Definition: document form that has both external identity and materialization payload.
- Appears in: concept comparisons and decision discussions.
- Do not assume: all APIs require this form for search or rendering.
- Related page: [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)

### exact search

- Definition: deterministic term query style used to verify persistence and lifecycle before query parser variants.
- Appears in: all runnable commands that validate persisted state.
- Do not assume: this is equivalent to full query-language behavior.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### query-string search

- Definition: higher-level query syntax path demonstrated by the fixed `search-query`,
  `search-phrase`, and `search-proximity` commands.
- Appears in: [Search Examples](../examples/search-examples.md) and the search decision guide.
- Do not assume: the fixed examples are an arbitrary query shell or complete query language manual.
- Related page: [Search Examples](../examples/search-examples.md)

### prefix search

- Definition: query variant searching term prefixes, demonstrated by the fixed `search-prefix`
  command.
- Appears in: [Search Examples](../examples/search-examples.md) and the search decision guide.
- Do not assume: prefix behavior requires direct lexicon or persistent-file parsing.
- Related page: [Search Examples](../examples/search-examples.md)

### phrase search

- Definition: query variant for adjacent ordered terms, demonstrated by the fixed `search-phrase`
  command.
- Appears in: [Search Examples](../examples/search-examples.md) and the search decision guide.
- Do not assume: phrase examples cover every parser variant or ranking interpretation.
- Related page: [Search Examples](../examples/search-examples.md)

### proximity search

- Definition: query variant constrained by token distance, demonstrated by the fixed
  `search-proximity` command.
- Appears in: [Search Examples](../examples/search-examples.md) and the search decision guide.
- Do not assume: unordered proximity, span syntax, or fuzzy/range variants are covered.
- Related page: [Search Examples](../examples/search-examples.md)

### SearchRequest

- Definition: public query request used to express exact matching in the examples.
- Appears in: search-related command implementations and concept pages.
- Do not assume: parser syntax or scoring internals not explicitly documented as public contracts.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### SearchHit

- Definition: result element returned by public search calls.
- Appears in: result rendering pages and example output checks.
- Do not assume: every public field is stable across unrelated implementation details.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### result materialization

- Definition: transforming `SearchHit` into stable, user-visible output values (`key`, `metadata`, optional scoring details).
- Appears in: [Search and result materialization](../concepts/search-and-result-materialization.md), `SearchHitRenderer`.
- Do not assume: materialization replaces persistent internal storage formats.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### score

- Definition: public numeric measure exposed in result rendering where available.
- Appears in: example output and result renderer guidance.
- Do not assume: benchmark-level meaning or cross-engine comparability.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### diagnostics

- Definition: public optional diagnostic values exposed by the result API.
- Appears in: renderer and command output documentation.
- Do not assume: exhaustive internal trace data is available publicly.
- Related page: [Search and result materialization](../concepts/search-and-result-materialization.md)

### failure diagnostics

- Definition: bounded developer-facing failure output demonstrated by `failure-diagnostics` and
  failed-query search diagnostics.
- Appears in: [Failure diagnostics](../examples/failure-diagnostics.md), [Search Examples](../examples/search-examples.md), and troubleshooting.
- Do not assume: diagnostics are fsck proof, repair output, telemetry, or production incident
  response.
- Related page: [Failure diagnostics](../examples/failure-diagnostics.md)

### bug-report template

- Definition: deterministic Markdown issue-report scaffold printed by `bug-report-template`.
- Appears in: [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md) and the command reference.
- Do not assume: the command collects environment details, persistent files, telemetry, or production
  data.
- Related page: [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)

### command output marker

- Definition: stable text label used by tests and documentation to make expected states explicit.
- Appears in: command output examples and test assertions.
- Do not assume: markers are stable storage identifiers or external compatibility fields.
- Related page: [Guidance examples source map](source-map.md)

### fixture

- Definition: deterministic synthetic inputs used by runnable examples and tests.
- Appears in: resource and fixture builder pages.
- Do not assume: external production dataset behavior.
- Related page: [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)

### JUnit reproducer

- Definition: a copyable test scaffold that narrows a reproducibility question to one command flow.
- Appears in: each example test and bug-report guidance.
- Do not assume: it replaces full integration test design for production suites.
- Related page: [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)

### @TempDir

- Definition: JUnit extension that provides an isolated temporary directory managed by the framework.
- Appears in: all example integration tests that create persistent index directories.
- Do not assume: any arbitrary host path is part of the public fixture contract.
- Related page: [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)

### delete by DocumentKey

- Definition: public lifecycle operation that marks a keyed document as not live and verifies through search after reopen.
- Appears in: `document-key-lifecycle` command flow.
- Do not assume: physical postings are rewritten in place at delete time.
- Related page: [`document-key-lifecycle`](../examples/document-key-lifecycle.md)

### update by DocumentKey

- Definition: replacement operation expressed as delete plus add in command-level lifecycle.
- Appears in: [DocumentKey lifecycle](../examples/document-key-lifecycle.md).
- Do not assume: update mutates existing postings in place.
- Related page: [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)

### delete plus add

- Definition: canonical lifecycle pattern used for update semantics in key-based mutation.
- Appears in: concept and decision pages for mutation.
- Do not assume: immediate physical compaction of prior payload is guaranteed.
- Related page: [DocumentKey mutations](../concepts/document-key-mutations.md)

### live/deleted logical state

- Definition: public logical view of whether a document is visible to search at a given committed state.
- Appears in: mutation and logical-state concept pages.
- Do not assume: a visible state check only from local file enumeration.
- Related page: [DocumentKey mutations](../concepts/document-key-mutations.md)

### cleanup

- Definition: explicit storage maintenance flow over persisted artifacts.
- Appears in: maintenance concept and example pages.
- Do not assume: cleanup performs logical state publication.
- Related page: [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)

### cleanup dry-run

- Definition: maintenance mode that reports likely candidates without deleting files.
- Appears in: `cleanup-dry-run` command and troubleshooting guidance.
- Do not assume: search-visible logical state will change because cleanup is dry-run.
- Related page: [`cleanup-dry-run`](../examples/cleanup-dry-run.md)

### storage maintenance

- Definition: explicit upkeep activity after write-heavy or lifecycle-heavy usage.
- Appears in: maintenance concept pages and troubleshooting notes.
- Do not assume: equivalent to commit, repair, rollback, or active-state discovery.
- Related page: [Cleanup and storage maintenance](../concepts/cleanup-and-storage-maintenance.md)

### production qualification

- Definition: formal readiness level for operational readiness claims.
- Appears in: non-goals and public boundary pages.
- Do not assume: this slice supplies any production readiness guarantees.
- Related page: [Non-goals and current limits](non-goals-and-limits.md)

### benchmark evidence

- Definition: observed performance measurement across defined hardware and workload conditions.
- Appears in: non-goals pages where such evidence is intentionally deferred.
- Do not assume: example command output is a benchmark result.
- Related page: [Non-goals and current limits](non-goals-and-limits.md)

### B9 production qualification

- Definition: specific readiness label currently outside the current guidance scope.
- Appears in: non-goals and API-boundary language.
- Do not assume: any command here satisfies or demonstrates B9 criteria.
- Related page: [Non-goals and current limits](non-goals-and-limits.md)

### public API gap

- Definition: a required behavior that cannot be implemented with current public contracts and requires escalation.
- Appears in: public boundary and architecture check pages.
- Do not assume: internal usage is allowed as a replacement.
- Related page: [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)

### source map

- Definition: page that maps CLI entry, commands, fixtures, support, and rendering classes for reading and extending examples.
- Appears in: reference index and this navigation tree.
- Do not assume: an internal module graph.
- Related page: [Guidance examples source map](source-map.md)

### Mermaid diagram

- Definition: visual flow block used in documentation for integration concepts and source boundaries.
- Appears in: concept, reference, and decision pages.
- Do not assume: visual labels are API contracts or storage layouts.
- Related page: [Guidance examples diagram index](diagram-index.md)

### MkDocs site

- Definition: rendered documentation output produced by running MkDocs locally for review.
- Appears in: [README](../../README.md), [Getting started with guidance-examples](../getting-started.md), and `mkdocs.yml`.
- Do not assume: generated output is versioned or committed.
- Related page: [Project README](../README.md)

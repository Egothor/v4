# Public contract versus implementation detail

## Purpose

Define which concepts are safe for external integrations and which are not suitable as integration dependencies.

## What the reader will learn

- a practical boundary between observable API behavior and internal representation,
- what to assert in tests and bug reports,
- where to stop when examples appear to require non-public internal detail.

| Topic | Safe to depend on? | How guidance examples use it | What not to assume |
|---|---|---|---|
| `DocumentInput` | Yes | Deterministic fixtures are created through public ingestion paths | fixture internals or file-based token shapes |
| `DocumentKey` | Yes | Used for delete/update/add-or-update examples and deterministic external correlation | a physical routing path, mutable posting location, or global routing table |
| `DocumentMetadata` | Yes | Used for result materialization and assertion output | identity semantics, mutation key behavior, or hidden storage key |
| Guidance Examples structured records | Yes, as example input | Loaded as bounded UTF-8 text and converted to public `DocumentInput`, `DocumentKey`, and `DocumentMetadata` values | kernel persistent format, arbitrary JSON/JSONL support, production ingestion tool behavior |
| `SearchRequest` / exact query | Yes | Used to drive deterministic query checks after open/reopen | parser internals, planner path, or score semantics beyond exposed fields |
| `FieldTermKey` / `ExactTermQuery` | Yes | Used to build deterministic exact queries through public structural term identity | direct persistent-file lookup, lexicon dependency, or private posting layout |
| query-string search APIs | Yes | Used by fixed query-string, phrase, proximity, scoring, and failed-query examples | arbitrary query shell behavior or unsupported grammar variants |
| `PrefixQuery` | Yes | Used by the fixed prefix command | direct local-lexicon parsing or persistent-file enumeration |
| `SearchHit` | Yes | Rendered deterministically in example output for reproducible assertions | that every hit field maps to a stable storage record |
| public cleanup API | Yes | Exercised in dry-run mode to verify maintenance behavior and stable logical state | immediate physical compaction behavior or delete candidate retention guarantees |
| public diagnostics snapshot | Yes | Rendered as bounded aggregate operator-facing diagnostics | production qualification, filesystem validation, repair, or fsck proof |
| bug-report template resource | Yes, as example-owned guidance | Printed as deterministic issue-report scaffolding | telemetry, evidence bundle generation, environment capture, or production support readiness |
| source Markdown files | Yes, as example input | Loaded as UTF-8 text and converted to public `DocumentInput` values | Markdown-aware indexing, generated HTML behavior, or parser completeness |
| JUnit `@TempDir` usage | Yes | Provides deterministic command-level filesystem scope | direct index-path semantics on any host outside public example expectations |
| `GuidanceExamplesMain` / CLI commands | Yes | Entry points for runnable documentation and command tests | stable private process behavior unrelated to command contracts |
| command output markers | Yes (within module docs) | Used as reproducible anchors for checks and reproducer tests | immutable storage markers or external compatibility contract |
| persistent directory contents | No | Used only for local investigation where needed | source of truth for committed logical correctness |
| internal persistent files | No | Not consumed as API dependencies | names, suffixes, field encodings, or mutation ordering |
| liveDocs implementation | No | Mentioned conceptually only as logical visibility model | exact bitmap/page shape, retention policy, or mutability assumptions |
| local lexicons | No (as API dependency) | Mentioned as optional internal accelerator | direct file-level or ranking behavior inference from their presence |
| internal posting layout | No | Not used by example assertions | stable record boundaries, codec layout, or offset math |
| scoring internals | No | Used only as optional exposed diagnostics in rendering | private tuning, thresholds, segment-level ranking formula |

## Boundary rules for integrator-facing work

Use public/facade APIs as the only dependency boundary for production integrations.

## Architectural and evidence discipline

For any command documented in this module:

- the public contract is verified through command output and tests,
- internal behavior is treated as volatile until published through stable facade APIs,
- and performance statements are limited to deterministic order-of-magnitude behavior (`single process`, `fixture bound`, `reproducible sequence`) rather than product benchmarks.

This keeps integrators focused on behavior correctness under documented contracts and avoids locking the docs to private implementation pivots.

Some public APIs are intentionally structural, such as `FieldTermKey` and `DocumentKey` hashing.
Guidance Examples may use them directly when that is the supported public surface. If a future
helper would make the same usage easier, record it as a non-blocking public facade cleanup
candidate rather than treating current public usage as an internal dependency.

If a behavior cannot be achieved through public APIs:

1. reduce the example to a smaller observed contract,
2. create a reproducible command/test that captures the exact user need,
3. report an API gap before introducing any internal dependency.

## Documentation-level source map

- Example command classes map to public API calls shown in [Guidance examples source map](source-map.md).
- Data model boundaries are covered in [Guidance examples data model overview](../concepts/data-model-overview.md).
- Decision and cookbook pages link to this table when behavior selection is uncertain.

## Why this helps

This table gives you a practical filter when expanding a working integration:

- keep integration code on public contracts,
- keep debugging focused on command-level behavior,
- avoid brittle dependence on internal variants that may change across versions.

## Related pages

- [Public API boundaries for guidance examples](public-api-boundaries.md)
- [Guidance examples source map](source-map.md)
- [Recipe: load markdown documentation corpus](../cookbook/load-markdown-documentation-corpus.md)
- [Guidance examples data model overview](../concepts/data-model-overview.md)
- [Logical state and storage surfaces](../concepts/logical-state-and-storage-surfaces.md)
- [Troubleshooting: output contains sensitive or local data](../troubleshooting/output-contains-sensitive-or-local-data.md)
- [Guidance Examples glossary](glossary.md)
- [Terminology index for guidance examples](terminology-index.md)

## Related examples

- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [Index structured user-data records](../examples/index-user-data.md)
- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Index the guidance documentation corpus](../examples/index-docs-corpus.md)

## Next reading

- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Choosing a DocumentKey mutation pattern](../decision-guides/choosing-mutation-pattern.md)
- [Choosing cleanup usage in guidance examples](../decision-guides/choosing-cleanup-usage.md)

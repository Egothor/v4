# Documentation style guide for guidance-examples

## Purpose

This guide defines the documentation conventions for `guidance-examples` so contributors can add pages that stay aligned with the public/facade example-first structure.

Public/facade API usage is the primary integration boundary this documentation is written against.

## Audience

Use this guide when writing for:

- external integrators learning the runnable examples,
- maintainers adding a new guide or example,
- users creating reusable bug reproductions from `@TempDir`-based tests.

## Page-type families and required structure

### Onboarding pages

Keep onboarding pages short and sequential.
Each page should contain:

- `Purpose`
- a compact `How` section or ordered steps,
- one or more links to the next concept or example page,
- a short `What this does not prove` or scope note.

Avoid long architecture history and implementation internals.

### Concept pages

Concept pages explain behavior that is stable at API level for integrators.
Required sections:

- `Purpose`
- `What you will learn`
- `Related pages`
- `Limitations`

Use clear terminology and avoid internal storage layout claims.

### Decision guide pages

Decision pages should help readers choose options, not repeat all conceptual prose.
Required sections:

- `Purpose`
- `When to use`
- `Pitfalls`
- `Related examples` (or `What to read next`)

### Example walkthrough pages

Each example page should be executable-focused and source-traceable.
Required sections:

- `Purpose`
- `Command`
- `Step-by-step` flow
- `Source code map`
- `Matching test`
- `What this proves`
- `What this does not prove`
- `Common mistakes`

### Cookbook pages

Keep each recipe task-oriented and small.
Required sections:

- `Purpose`
- `When to use`
- `APIs and classes`
- `Steps`
- `Common pitfalls`
- `What this recipe does not cover`

### Troubleshooting pages

Troubleshooting content must stay diagnostic and reproducible.
Required sections:

- `Symptom`
- `Likely causes`
- `What to inspect first`
- `Related command/test`
- `Safe bug-report information`
- `What not to include`

### Reference pages

Reference pages should map terms, boundaries, and source structures.
Keep them concise and indexable:

- short `Purpose`,
- direct links to concept and example pages,
- one-line boundaries for usage and non-usage.

### Glossary and terminology pages

Glossary pages are definitions, not design essays.
Terminology index pages are navigational shortcuts.

## How to structure readable pages

Avoid monolithic pages unless the page is a minimal reader map.
Use linked section pages:

- conceptual detail in `docs/concepts`,
- operation recipes in `docs/cookbook`,
- error handling in `docs/troubleshooting`.

Prefer short cross-links to a full duplicate explanation.

## Required writing patterns

- explain intent (`why`) before detail,
- keep assertions and checks deterministic and copyable,
- preserve absolute references to commands, tests, fixtures, and public API names,
- use stable output markers only as testing anchors, not storage contracts.

No monolithic pages should replace linked, role-specific pages.

## Mermaid and diagrams

Use Mermaid for conceptual flow only:

- no byte-level layouts,
- no internal physical contract claims,
- no decorative visuals.

Use diagrams to answer reader questions (for example: where close/reopen fits in, or where mutation and maintenance diverge).

## API boundary language

When documenting source usage:

- prefer public/facade API names,
- avoid `internal.*` packages in recommendation text,
- explicitly call out if an API path is not available publicly,
- stop and file a public API gap if a requested behavior has no public surface.

## Output safety and claim discipline

- never expose secrets, credentials, PII, or raw external data,
- do not include absolute local paths unless they are intentionally sanitized,
- avoid production benchmark evidence, B9 readiness, p95/p99 behavior, regression thresholds, and storage-overhead guarantees in guidance examples documentation.

## Public page-keeping rules

Keep README and [Example catalog reference](example-catalog.md) concise:

- entry points, not full manuals,
- stable links, not full conceptual duplication,
- links that move the reader into the next relevant section.

No `internal APIs` are recommended as extension points in these guides.

## Cross-reference and link-text quality

All links must use meaningful labels. Readers should understand destination intent from the label alone.

Use one of:

- the target page title,
- a canonical role phrase (`Reference`, `Recipe`, `Decision`, `Troubleshooting`, `Diagram`, `Catalog`),
- or an explicit operational statement (`Prepare reproducible bug report`, `Interpret missing metadata`, etc.).

Disallowed patterns include:

- labels that are only file names,
- raw path fragments as labels,
- and labels that require deducing intent from the URL.

For [Guidance Examples documentation](../index.md) targets, always use a contextual title (`Decision guides`, `Cookbook index`, `Troubleshooting index`) instead of [Guidance Examples documentation](../index.md).

## Architecture and performance content expectations

For non-trivial operator paths, include three explicit constraints:

- contract boundary exercised (public/facade only or private behavior),
- reproducibility scope (fixture size, deterministic output anchors, fixed command sequence),
- and explicit non-guarantees (latency, allocation, I/O, storage claims).

Avoid publishing benchmark thresholds unless the target page describes a dedicated, controlled benchmark harness.

## Related reading

- [Adding a new guidance example](adding-a-new-example.md)
- [documentation maintenance templates](example-page-template.md)
- [command reference](command-reference.md)

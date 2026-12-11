# Choosing a search entry point for guidance code

## Purpose

Help you decide when examples should use exact search and when the search commands fit better.

## What the reader will learn

- why exact search is first in this slice,
- what exact search demonstrates,
- what exact search does not cover,
- when query-string, prefix, phrase, proximity, scoring, and failed-query diagnostics commands fit.

## Why this slice starts with exact search

Exact search is used first because it is deterministic with small fixtures and provides stable assertions for:

- index lifecycle checks,
- close/reopen correctness,
- basic output interpretation.

For a first-pass integration, this reduces parser and query-grammar coupling while still validating
persistence and materialization contracts.

## When exact search is appropriate

- when validating close/reopen boundary behavior,
- when you need reproducible hit ordering for fixture assertions,
- when you want deterministic baseline behavior before grammar extensions.

## Implemented exact-search examples

- `index-keyed-exact` is the small keyed fixture path.
- `index-metadata-exact` is the small metadata-only fixture path.
- `index-docs-corpus` is the source documentation corpus path.

All three examples use fixed exact terms and public/facade APIs.

## Implemented Search Examples

- `search-query` demonstrates a fixed query-string expression.
- `search-prefix` demonstrates a fixed direct prefix query.
- `search-phrase` demonstrates a fixed phrase expression.
- `search-proximity` demonstrates fixed bounded ordered two-term proximity.
- `search-scoring` demonstrates explicit public BM25 scoring options and printed hit scores.
- `search-failure-diagnostics` demonstrates safe failed-query diagnostic codes.

Use these commands after exact-search behavior is understood and when the integration question is
about query-family selection rather than basic persistence lifecycle.

## What exact search does not demonstrate

- full parser family behavior,
- arbitrary query input or a production search shell,
- general wildcard, range, fuzzy, regex, unordered proximity, or span syntax,
- scoring explanations beyond public scores and diagnostics,
- production ranking evidence.

These commands remain fixed examples over `ge5-search-documents-v1`.

## Pitfalls

- expecting exact search to behave like a general query parser,
- treating printed output markers as storage fields,
- inferring production ranking guarantees from example scores.

## Recommended reading

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Command reference](../reference/command-reference.md)
- [Non-goals and current limits](../reference/non-goals-and-limits.md)
- [Recipe: run exact search](../cookbook/run-exact-search.md)
- [Recipe: render search results safely](../cookbook/render-search-results.md)
- [Search Examples](../examples/search-examples.md)
- [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)

## Related reading

- [`index-keyed-exact`](../examples/index-keyed-exact.md)
- [`index-metadata-exact`](../examples/index-metadata-exact.md)
- [Index the guidance documentation corpus](../examples/index-docs-corpus.md)

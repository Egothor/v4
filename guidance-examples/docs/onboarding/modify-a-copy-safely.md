# Modify a copy safely

## Purpose

Show how to adapt an example flow safely when you need a reproducer for a local
issue.

## What to copy first

- the command-specific reproducer test,
- fixtures and constants used in that test,
- command assertions that protect output hygiene.

## Safe adaptation pattern

1. copy `GuidanceExamplesIndexKeyedExactCommandTest` as a base class,
2. keep `@TempDir` and deterministic command arguments,
3. replace only the minimum fixture-related assertions needed for your case,
4. keep the same strict assertions for status and output hygiene.

## Replacing fixture data

When adapting fixture values:

- keep data deterministic,
- keep terms and keys small,
- keep documents UTF-8 stable,
- prefer local synthetic values over production payloads.

## Preserving output cleanliness

Keep assertions for:

- no internal package names,
- no `internal.` text,
- no absolute local paths in expected output unless intentionally recorded,
- expected lifecycle markers where they are part of the behavior check.

## What to include in bug reports

- exact command and arguments,
- copied test method,
- fixture edits,
- observed stdout/stderr,
- environment summary without absolute temporary paths.

## When to stop and report a public API gap

If the requested behavior cannot be implemented with public/facade APIs, stop
adding internal dependencies and file a public API gap. Prefer documenting the
required public contract first.

## Related guidance

- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Public API boundaries for guidance examples](../reference/public-api-boundaries.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

# Troubleshooting: output contains sensitive or local data

## Purpose

Help integrators avoid leaking sensitive context in command output and tests while preserving reproducibility.

## Symptom

- assertion output includes absolute paths, credentials, environment secrets, or unexpected internal package identifiers,
- copied bug reproducer contains path or environment values from one machine only.

## Likely causes

- tests assert on full absolute command environment details,
- log format copied from ad-hoc local debugging,
- fixture text includes sensitive or external data.

## What to inspect first

1. Replace absolute path assertions with presence/absence checks for sanitized markers.
2. Ensure `@TempDir` usage in reproducer tests replaces host-specific paths.
3. Check that fixture values are deterministic synthetic values only.
4. Remove package internals and internal diagnostic phrases from expected diagnostic text.

## Related command and test

- Any command test can be affected when custom assertions are added.
- Start with `GuidanceExamplesMainTest` checks and command-specific tests in `src/test/java/org/egothor/examples`.

## Related concept

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- command and arguments,
- sanitized index location description (no absolute path),
- sanitized excerpt of relevant output anchors,
- fixture provenance and modification summary.

## What not to include

- secrets, credentials, private API keys, access tokens,
- production document text,
- absolute file paths and host-specific temporary directories.

## Next step

- Use [Recipe: write a JUnit reproducer](../cookbook/write-a-junit-reproducer.md) and keep the first failing assertion minimal and reproducible.

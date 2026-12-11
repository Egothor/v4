# Troubleshooting: search result is missing

## Purpose

Guide integrator checks when expected exact-search hits do not appear.

## Symptom

- expected hit count is zero when fixture should match,
- key/metadata marker for a known term is absent,
- post-mutation result does not match expected lifecycle shape.

## Likely causes

- searched term does not match seeded fixture text,
- command validated against pre- or post-open phase unexpectedly,
- indexing phase did not complete before close/reopen,
- mutation flow did not include expected keyed or metadata records.

## What to inspect first

1. Confirm the exact term used in fixtures and command query.
2. Confirm the command reached expected phase markers before search checks.
3. Verify whether failure occurs before or after close/reopen.
4. Confirm test copy uses deterministic fixture constructors.

## Related command and test

- command: `index-keyed-exact` / `index-metadata-exact`
- test: `GuidanceExamplesIndexKeyedExactCommandTest` or `GuidanceExamplesIndexMetadataExactCommandTest`.

## Related concept

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- captured command output around search phase labels,
- exact fixture or term expectations from the selected command,
- close/reopen markers and whether both phases executed,
- status code and first non-empty diagnostic lines.

## What not to include

- absolute local filesystem paths,
- secrets, credentials, external IDs, or personal data,
- undocumented assumptions about internal file names.

## Next step

- If search terms and markers are correct, validate whether mutation-specific assertions are in the wrong phase by using [Troubleshooting: DocumentKey mutation does not match](document-key-mutation-does-not-match.md).

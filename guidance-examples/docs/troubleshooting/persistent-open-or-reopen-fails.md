# Troubleshooting: persistent open or reopen fails

## Purpose

Diagnose why an index open or reopen does not succeed when using the guidance example commands.

## Symptom

- command exits non-zero on `--index <path>`,
- immediate `null`/`IOException` style message,
- inconsistent behavior between first open and reopen.

## Likely causes

- path is not writable or not accessible in the current test process,
- stale or partially created index artifacts from prior interrupted runs,
- external cleanup outside the command between open and reopen,
- missing directory creation/permissions assumptions in environment.

## What to inspect first

1. Verify the path is writable and under test-owned control (`@TempDir` recommended).
2. Check whether a prior run partially wrote to the same index root.
3. Compare output around generation/phase markers to confirm where failure occurs.
4. Re-run with only one command to isolate whether failure is in setup or in lifecycle steps.

## Related command and test

- command: `index-keyed-exact`, `index-metadata-exact`, `document-key-lifecycle`, or `cleanup-dry-run`
- test: matching command test class in `src/test/java/org/egothor/examples`.

## Related concept

- [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- command line and exact `--index` argument shape,
- command exit status and first failure line,
- output phase sequence (open/create, close, reopen),
- concise environment facts (OS/JDK/Gradle invocation),
- whether `@TempDir` was used.

## What not to include

- full absolute local index paths,
- secrets or private environment-specific credentials,
- raw user documents from production traces.

## Next step

- If the path exists and is writable but reopen still fails, use [Troubleshooting: search result is missing](search-result-is-missing.md) to validate a simpler invariant once lifecycle is reachable.

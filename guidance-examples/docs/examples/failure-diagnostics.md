# Failure diagnostics

## Purpose

`failure-diagnostics` is the dedicated example for controlled failure handling.
It runs fixed scenarios that are safe to copy into a developer report without parsing persistent
files, exposing physical document identity, or treating diagnostics as repair output.

## What this example demonstrates

- failed query handling through public query diagnostics,
- invalid structured user-data input rejection,
- missing `DocumentKey` mutation behavior,
- rejected persistent open path handling,
- cleanup dry-run diagnostics as maintenance visibility.

All output is demonstration-only programmer documentation. It is not production benchmark evidence,
production qualification evidence, release-readiness evidence, fsck proof, repair proof, rollback
proof, or incident-response readiness evidence.

## Prerequisites

- Java 25.
- A scratch path that is missing or empty.
- No production index or production data.

## Command

```bash
./gradlew --no-daemon :guidance-examples:run --args='failure-diagnostics --index <path>'
```

The command creates deterministic subdirectories under `<path>`. Use a scratch directory because
the command rejects a non-empty root before it creates scenario fixtures.

## Expected output shape

Stable output includes:

- `failure-diagnostics: example-id=GE-FAILURE-DIAGNOSTICS-001`;
- `failure-diagnostics: fixture-set=ge8-failure-diagnostics-v1`;
- `scenario=unsupported-query` with `UnsupportedQueryException` and diagnostic code markers;
- `scenario=invalid-structured-input` with `invalid-input-status=rejected`;
- `scenario=missing-key-mutation` with `deleted-live-documents=0`;
- `scenario=invalid-open-path` with a bounded exception class name;
- `scenario=cleanup-dry-run-diagnostics` with public cleanup dry-run counters.

The command deliberately omits absolute host paths, raw invalid input, physical local document
identity, and persistent layout details.

## Source code map

- Command: `src/main/java/org/egothor/examples/FailureDiagnosticsCommand.java`
- Search diagnostics helper: `src/main/java/org/egothor/examples/PersistentExampleSupport.java`
- Structured input loader: `src/main/java/org/egothor/examples/GuidanceUserDataInputLoader.java`
- Cleanup helper: `src/main/java/org/egothor/examples/CleanupExampleSupport.java`
- Catalog row: [Main/Resources/Org/Egothor/Examples/Example Catalog](../../src/main/resources/org/egothor/examples/example-catalog.md)

## Matching test

`GuidanceExamplesFailureDiagnosticsCommandTest#failureDiagnosticsCommandRunsControlledPublicFailureScenarios`
asserts the output anchors, bounded diagnostic fields, and redaction boundaries.

## Step-by-step flow

1. Create an example-owned scratch root and reject a non-empty root.
2. Index search fixtures, run the fixed unsupported query `alpha*beta`, and render public query
   diagnostics.
3. Write a tiny invalid structured input file, pass it through the structured input loader, and render a safe
   rejection summary.
4. Create a deterministic keyed lifecycle index and call public missing-key deletion to show a
   fail-closed zero-mutation result.
5. Try to open a regular file as a persistent root and render only the public exception class name.
6. Create deterministic cleanup candidates, run public dry-run cleanup, and render maintenance
   counters without inferring active state from files.

## What this proves

The command proves that Guidance Examples can demonstrate bounded user-facing failure diagnostics
through public/facade and operator-facing surfaces.

## Intentionally not demonstrated

- Bug-report template command behavior.
- Production diagnostics, fsck, repair, rollback, cleanup tooling, or incident-response workflows.
- Direct persistent-file parsing.
- Stable physical document identity.
- Arbitrary query text, arbitrary structured input formats, or general ingestion tooling.

## Common mistakes

- Reusing a non-empty scratch root and expecting the command to merge with existing data.
- Reading persistent files to infer active state after a diagnostic.
- Treating cleanup diagnostics as repair or rollback output.
- Including host-specific paths or raw data payloads in a report.

## Related reading

- [Search examples](search-examples.md)
- [Structured user-data input](index-user-data.md)
- [DocumentKey lifecycle](document-key-lifecycle.md)
- [Cleanup, storage visibility, and diagnostics](cleanup-storage-diagnostics.md)
- [Persistent open or reopen fails](../troubleshooting/persistent-open-or-reopen-fails.md)
- [Reproducible bug reports](../testing/reproducible-bug-reports.md)

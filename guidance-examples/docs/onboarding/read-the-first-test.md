# Read the first test

## Purpose

Use the first executable reproducer test as the shortest path to trustworthy
evidence of example behavior.

## Where to find the test

- `guidance-examples/src/test/java/org/egothor/examples/GuidanceExamplesIndexKeyedExactCommandTest.java`

## Why `@TempDir`

The test uses JUnit `@TempDir` so the index directory is:

- deterministic for the test run,
- automatically cleaned up after execution,
- isolated from host directories that could hold unrelated files.

## What the assertions prove

- command success:
  - status `0`,
  - command id `GE-INDEX-KEYED-EXACT-001` in output,
  - no unexpected `@stderr` entries.
- close/reopen behavior:
  - `phase=first-open`,
  - `phase=reopen-open` markers,
  - stable search output after reopen.
- output hygiene:
  - no `internal.` names,
  - no absolute scratch index path,
  - no internal package names in output checks.

## Production integration note

This test verifies the guidance flow with deterministic fixture data and should be
treated as a starting point for issue reproduction, not as a complete production
integration template.

## How to use this test for bug reports

- copy the class,
- keep the command invocation and status/hygiene assertions,
- replace only minimal fixture or expected assertions for your case,
- include the full command and observed output in the report.

Related guidance:

- [Modify a copy safely](modify-a-copy-safely.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Troubleshooting: search result is missing](../troubleshooting/search-result-is-missing.md)

# Troubleshooting index

## Purpose

Help integrators quickly narrow the first likely cause before collecting full traces.

## What the reader will learn

- where expected lifecycle behavior is checked in examples,
- which command/test pair to run first,
- what evidence to include in a report that is safe and useful.

## Triage map

- open/reopen failures:
  - [Troubleshooting: persistent open or reopen fails](persistent-open-or-reopen-fails.md)
- search expectations not met:
  - [Troubleshooting: search result is missing](search-result-is-missing.md)
- missing metadata:
  - [Troubleshooting: metadata is not rendered](metadata-is-not-rendered.md)
- mutation not applied:
  - [Troubleshooting: DocumentKey mutation does not match](document-key-mutation-does-not-match.md)
- cleanup interpretation confusion:
  - [Troubleshooting: cleanup dry-run is misunderstood](cleanup-dry-run-is-misunderstood.md)
- controlled failure diagnostics:
  - [Failure diagnostics](../examples/failure-diagnostics.md)
- safe output check:
  - [Troubleshooting: output contains sensitive or local data](output-contains-sensitive-or-local-data.md)

## Related reading

- [troubleshooting workflow checklist](../getting-started.md)
- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- `bug-report-template` command for the canonical sanitized report outline.

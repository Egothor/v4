# Reproducible bug reports for guidance examples

## Purpose

Provide a deterministic pattern for copying example tests into bug-report reproducers.
The `bug-report-template` command prints the canonical issue-report template:

```bash
./gradlew --no-daemon :guidance-examples:run --args='bug-report-template'
```

## What the reader will learn

- how to preserve reproducibility and environment hygiene,
- what assertions to keep,
- where to place custom fixture edits,
- what details are useful in an issue report.
- what details must be removed before sharing.

## Recommended workflow

1. Copy the closest command test class, for example
   `GuidanceExamplesIndexKeyedExactCommandTest` or
   `GuidanceExamplesFailureDiagnosticsCommandTest` for controlled failure diagnostics.
2. Keep the same `@TempDir` setup.
3. Keep command outputs and assertions intact.
4. Replace only:
   - fixture source selection (if needed),
   - expected assertions for the tested term/keys/metadata.
5. Add a short preface in the issue that references the matching recipe:
   [Recipe: write a JUnit reproducer](../cookbook/write-a-junit-reproducer.md).

If you plan to adapt this flow outside a full product repro, review
[Modify a copy safely](../onboarding/modify-a-copy-safely.md) first.

## Required assertions for reproducibility

- command status:
  - success paths: status `0`,
  - failure path: non-zero where expected.
- expected hits:
  - exact count checks or expected key/metadata presence,
  - negative checks for deleted keys/terms.
- lifecycle checks:
  - close/reopen phases or equivalent explicit markers in output.
- output hygiene:
  - no internal package names in any casing,
  - no `internal.` package names,
  - no absolute local paths unless intentional and explicit.

## Fixture customization

Tests consume deterministic fixture builders in `src/main/java`.
For new reproductions:

- first modify fixture construction in a dedicated fixture class,
- keep values small and deterministic,
- avoid secrets and production data,
- keep metadata text short and UTF-8 stable.

## Bug report content checklist

- affected command,
- command line,
- test class/method copied,
- fixture identity and path used,
- observed output (stdout and stderr),
- diagnostics and status,
- environment summary (JDK/OS/commands), without absolute index paths.

## Command template

Use `bug-report-template` for the canonical report structure. It asks for:

- command invoked,
- Guidance Examples command name,
- fixture or input used,
- expected behavior,
- actual behavior,
- minimal reproduction steps,
- public output or diagnostic snippet,
- sanitized environment fields,
- whether the report concerns an example, public API usage, documentation, or a possible kernel issue.

The template warns against including secrets, credentials, private document text, personal data,
absolute local paths, hostnames, usernames, proprietary data, persistent `.gdb*` files, manifests,
`CURRENT`, heap dumps, full logs, or production data by default.

## Common report templates

### Minimal reproducible template

Copy this structure when opening an issue:

- Command or test:
  - command: `index-keyed-exact` (or another `guidance-examples` command)
  - test class: `GuidanceExamplesIndexKeyedExactCommandTest`
- Data used:
  - fixture family and any fixture override
  - deterministic index directory policy (`@TempDir` path label)
  - exact search terms and expected terms/keys/metadata
- Expected behavior:
  - status and expected success/failure,
  - expected counters, search hits, and lifecycle markers,
  - expected logical state assertions (for mutation examples, deleted, updated, added, and
    retained terms).
- Actual behavior:
  - command status from test,
  - exact output lines that differ from expectation,
  - whether search state changed when it should not.
- Sanitized evidence:
  - include only sanitized output snippets (remove absolute local paths),
  - remove host machine paths, secrets, and raw external identifiers,
  - include environment summary: JDK version, OS, and command/test name.
- Repro step:
  - link the exact Gradle command and test method,
  - preserve the `--index` argument pattern used by the original test.

## Related pages

- [`document-key-lifecycle`](../examples/document-key-lifecycle.md)
- [`cleanup-dry-run`](../examples/cleanup-dry-run.md)
- [Failure diagnostics](../examples/failure-diagnostics.md)
- See `GuidanceExamples*CommandTest` classes for reusable reproducer patterns.
- [Recipe: write a JUnit reproducer](../cookbook/write-a-junit-reproducer.md)
- [Troubleshooting index](../troubleshooting/index.md)
- [Troubleshooting page template](../reference/troubleshooting-page-template.md)
- [Guidance Examples glossary](../reference/glossary.md)
- [Terminology index for guidance examples](../reference/terminology-index.md)

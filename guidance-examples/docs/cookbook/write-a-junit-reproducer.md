# Recipe: write a JUnit reproducer

## Purpose

Copy an existing example test into a minimal reproducible case when behavior differs from expectation.

## When to use this recipe

Use when command output, lifecycle behavior, or search state is unexpected and you want a fast, actionable issue artifact.

## Public/facade APIs and guidance classes involved

- any command-specific test class in `src/test/java/org/egothor/examples`.
- `GuidanceCommandResult` and command runners in `GuidanceExamplesCli`.
- deterministic fixtures in command-specific document helper classes.

## Step-by-step outline

1. Copy the closest command test to a local branch branch or bug-tracker template.
2. Preserve the `@TempDir` setup and index path strategy.
3. Keep assertions for:
   - command status,
   - fixture-driven hit presence/absence checks,
   - close/reopen markers,
   - hygiene checks (`internal`, roadmap naming).
4. Reduce assertions only where scope changed.
5. Keep command strings and expected deterministic markers synchronized.

## Command

- Print the canonical report template:

```bash
./gradlew --no-daemon :guidance-examples:run --args='bug-report-template'
```

- Run with module tests while iterating:

```bash
./gradlew --no-daemon :guidance-examples:test
```

## Matching test

- Start from any command test class in:
  - `GuidanceExamplesIndexKeyedExactCommandTest`
  - `GuidanceExamplesIndexMetadataExactCommandTest`
  - `GuidanceExamplesDocumentKeyLifecycleCommandTest`
  - `GuidanceExamplesCleanupDryRunCommandTest`
  - `GuidanceExamplesBugReportTemplateCommandTest`

## Common pitfalls

- introducing non-deterministic timestamp or local-path assertions,
- replacing fixture values before confirming one command at a time,
- adding production data or secrets to fixtures.

## What this recipe does not cover

- fixing kernel bugs in production data stores,
- environment-specific behavior without deterministic input.

## Related pages

- [Reproducible bug reports for guidance examples](../testing/reproducible-bug-reports.md)
- [Troubleshooting index](../troubleshooting/index.md)
- [Command reference](../reference/command-reference.md)

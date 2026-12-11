# Guidance Examples reproducible bug-report template

Template id: `repro-bug-report-template-v1`
Example id: `GE2-BUG-REPORT-TEMPLATE`
Command: `bug-report-template`
Output status: demonstration-only programmer documentation; not production evidence.

Use this template for minimal, reproducible issue reports about Guidance Examples commands, public
API usage, documentation, or a possible kernel issue. Fill in only sanitized, bounded fields.

## Report classification

- Report category: `[example command | public API usage | documentation | possible kernel issue]`
- Guidance Examples command name:
- Command invoked:
- Related example id:
- Related test class or method:
- Fixture or input used:

## Minimal reproduction steps

1. Start from a clean branch or isolated test copy.
2. Use a JUnit `@TempDir` or another disposable scratch directory.
3. Run the smallest Guidance Examples command or copied test that reproduces the behavior.
4. Paste only the sanitized command line, status code, and relevant output lines.
5. State whether the behavior also appears in `failure-diagnostics`, if that command is relevant.

## Expected behavior

- Expected command status:
- Expected output marker:
- Expected fixture or input interpretation:
- Expected search, mutation, cleanup, or diagnostic result:

## Actual behavior

- Actual command status:
- Actual output marker:
- Actual public diagnostic code or message:
- First differing assertion or output line:

## Sanitized public output snippet

Paste the smallest public stdout or stderr snippet needed to understand the issue.
Remove host-specific paths, usernames, hostnames, private document text, credentials, tokens,
personal data, and proprietary values.

```text
<sanitized output snippet>
```

## Safe environment summary

- Java version:
- Operating system family:
- Repository commit or branch:
- Gradle task or JUnit test name:
- Temporary directory label: `@TempDir` or another disposable path label only

Do not include absolute local paths, usernames, hostnames, machine identifiers, private repository
URLs, credentials, tokens, personal data, or proprietary data.

## What not to attach by default

- Do not attach persistent `.gdb*` files.
- Do not attach manifests or `CURRENT`.
- Do not attach heap dumps.
- Do not attach full logs.
- Do not attach production data or private corpora.
- Do not attach secrets, credentials, tokens, personal data, hostnames, usernames, or proprietary
  data.

Small synthetic fixtures and short sanitized command output are preferred.

## Boundary statement

This report is a developer reproduction aid. It is not production incident-response tooling,
telemetry, a production diagnostic report, fsck proof, repair proof, a benchmark, a measurement,
a qualification result, or release-readiness evidence.
It is not telemetry and not production support readiness.

## Related starting points

- `GuidanceExamplesBugReportTemplateCommandTest`
- `GuidanceExamplesFailureDiagnosticsCommandTest`
- `guidance-examples/docs/testing/reproducible-bug-reports.md`
- `guidance-examples/docs/cookbook/write-a-junit-reproducer.md`

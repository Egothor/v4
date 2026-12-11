# Troubleshooting page template

## Symptom

Describe the observed failure in one sentence and where it appears.

## Likely causes

- host-independent likely causes first,
- test-determinism issues,
- command argument/order assumptions,
- fixture expectations.

## What to inspect first

1. command syntax and argument parsing,
2. `@TempDir` or index path setup,
3. command output markers and expected lifecycle markers,
4. close/reopen validation lines,
5. known related concept page.

## Related command/test

- command under inspection,
- exact command reference,
- matching `GuidanceExamples*CommandTest`.

## Related concept page

- one concept page that explains the underlying model behind the symptom.

## Safe information to include in a bug report

- command or test name,
- expected vs actual behavior,
- sanitized fixture and output excerpt,
- environment summary without secrets or absolute paths.

## What not to include

- absolute local paths,
- secrets, credentials, PII,
- inference claims from internal storage files as public correctness evidence.

## Related reading

- troubleshooting siblings,
- reproducer guidance,
- documentation style guide.

## Architectural and performance requirements

- describe failures against public/facade behavior contracts only;
- keep reproduction sequence minimal and deterministic;
- avoid internal storage claims when the symptom is an integration-level output mismatch.

Performance profile of this documentation style page:

- no benchmark output;
- no performance diagnostics are introduced in the template unless directly supported by a concrete command contract;
- output examples should remain small and deterministic for regression capture.

# Adding a new guidance example

## Purpose

This guide explains the documentation and code checklist for adding a future guidance example without breaking the existing structure or API boundaries.

## 1. Define intent and scope

Choose a stable example ID first.
Use a stable, explicit identifier like:

- `GE-EXAMPLE-NAME-001`

Document:

- what integration goal it demonstrates,
- prerequisites and explicit limitation,
- whether it is deferred for future work or implemented now.

## 2. Add or update command wiring

- keep `GuidanceExamplesMain` a thin launcher,
- add the command in `GuidanceExamplesCli` dispatch only,
- add a focused command class (for example `IndexExampleCommand`),
- keep the class package-private unless command stability requires export.

## 3. Add implementation support

Add fixture or flow classes where they improve clarity:

- fixture builder class for deterministic input,
- support/reuse helper only where it makes flow readable,
- renderer class only for deterministic output assertions.

Avoid wrapping core lifecycle flow inside `GuidanceExamplesMain`.

When an example requires source content but no dedicated parser:

- create a focused, example-side corpus loader under `org.egothor.examples` (for example a Markdown loader),
- keep loading deterministic and UTF-8 text-only,
- add only the minimal metadata your example flow needs,
- convert to public/facade `DocumentInput` objects in the command layer only after the corpus is represented as stable guidance records.

## 4. Add deterministic tests

When persistent behavior is involved:

- add a JUnit test using `@TempDir`,
- assert command status,
- assert close/reopen proof where relevant,
- assert stable output and cleanliness.

Tests must remain copyable by users as bug-report reproducer starting points.

## 5. Update documentation surface

Required documentation updates:

- [Example catalog reference](example-catalog.md) status and implemented/consolidated marker,
- example walkthrough page,
- matching cookbook recipe if the task is reusable,
- troubleshooting page for new failure mode,
- decision guide links if new choice is introduced,
- [Command reference](command-reference.md),
- [Guidance examples source map](source-map.md),
- MkDocs navigation and docs index where needed.

When a new example is reusable across common goals, add a cookbook entry.
If it introduces a new failure category, add troubleshooting content.

If the example uses source documentation as input, also link the corpus-loading recipe:

- [Recipe: load markdown documentation corpus](../cookbook/load-markdown-documentation-corpus.md)

## 6. Maintain public API discipline

Checklist for API safety:

- no `internal.*` imports in new guidance example code,
- do not add internal kernel module dependencies,
- if behavior cannot be written through public/facade APIs, stop and report a **public API gap**,
- do not replace missing public surface with internal package usage.

## 7. Update documentation quality gates

After adding pages:

- update documentation structure tests for new page existence,
- add non-brittle heading/link checks for required sections,
- confirm no forbidden internal details or unsupported production claims were added.

## 8. Run verification

- module unit tests,
- `javadoc`,
- PMD checks,
- full module quality gates used by this repository.

No behavior changes outside documentation are required for this slice.

## Public API gap path

If a requested example requires internal behavior:

- record the gap in the example record,
- keep the proposal outside the runtime catalog,
- do not backfill with internal implementation details.

## Related reading

- [Documentation style guide for guidance-examples](documentation-style-guide.md)
- [Public API boundaries for guidance examples](public-api-boundaries.md)
- [Guidance examples source map](source-map.md)
- [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)

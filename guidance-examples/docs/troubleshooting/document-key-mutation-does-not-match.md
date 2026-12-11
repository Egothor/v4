# Troubleshooting: DocumentKey mutation does not match

## Purpose

Diagnose when `deleteByDocumentKey`, `updateByDocumentKey`, or
`addOrUpdateDocumentsByDocumentKey` does not change expected search state.

## Symptom

- documents expected to disappear still appear,
- replacement content never appears,
- add-or-update content is present for a missing key but no old content was removed,
- unaffected documents fail after mutation sequence.

## Likely causes

- incorrect key values in fixtures and test assertions,
- mutation executed in different lifecycle phase than asserted,
- add-or-update input used a missing key and therefore added a new document instead of replacing
  an existing live document,
- searching before reopen when committed state is the expected signal,
- using keyless fixtures for key-driven mutation commands.

## What to inspect first

1. Verify fixture keys are stable and match the key used by the command.
2. Confirm command output phase order (`delete`, `update`, and `add-or-update` counters) and whether close/reopen happened.
3. Run exact checks immediately after each mutation phase and after reopen.
4. Use a small isolated reproduction test with one key and one replacement term.

## Related command and test

- command: `document-key-lifecycle`
- test: `GuidanceExamplesDocumentKeyLifecycleCommandTest#documentKeyLifecycleCommandDeletesAndUpdatesByDocumentKeyAndReopens`

## Related concept

- [DocumentKey mutations](../concepts/document-key-mutations.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- command arguments and selected document keys,
- expected deleted/replacement keys and terms,
- output with pre/post mutation markers,
- assertion lines for each verification phase.

## What not to include

- unsupported assumptions about physical posting removal,
- local filesystem cleanup details as proof of logical state,
- secrets or production identifiers in copied output.

## Next step

- If lifecycle markers are present but behavior is still unexpected, check mutation and search ordering with the write-a-junit-reproducer recipe.

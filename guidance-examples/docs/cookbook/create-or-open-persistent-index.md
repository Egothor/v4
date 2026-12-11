# Recipe: create or open a persistent index

## Purpose

Create a deterministic first step for every example: obtain a usable persistent index handle from a caller-supplied path.

## When to use this recipe

Use this recipe when you need a stable index location for repeatable command execution and close/reopen verification.

## Public/facade APIs and guidance classes involved

- `GuidanceExamplesCli` for argument parsing and command dispatch.
- `PersistentExampleSupport.openAndIndex(...)` and `PersistentExampleSupport.openAndReopen(...)` to exercise public lifetime boundaries.
- `GuidanceText` for output labels and deterministic logging.
- example commands:
  - `index-keyed-exact`
  - `index-metadata-exact`
  - `document-key-lifecycle`
  - `cleanup-dry-run`

## Step-by-step outline

1. Choose a writable directory path, for example `/tmp/guidance-examples-index`.
2. Call the command with `--index <path>` using your selected recipe command.
3. Let the command open or create the directory-backed index before any mutation.
4. Ensure command output shows deterministic lifecycle markers (`generation` and phase headers).
5. Keep the path under temporary test ownership (`@TempDir`) to avoid host-state coupling.

## Command

- `./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /tmp/guidance-examples-index'`

## Matching test

- `GuidanceExamplesIndexKeyedExactCommandTest#indexKeyedExactCommandIndexesCloseReopenAndSearch`

## Common pitfalls

- using a read-only path that cannot hold manifest or barrel metadata,
- using a stable absolute path from one developer machine as an implicit test input,
- skipping `close/reopen` validation and treating live writer state as committed proof.

## What this recipe does not cover

- query parser variants,
- cleanup execution in non-dry-run mode,
- production durability benchmarking.

## Related pages

- [Persistent index lifecycle](../concepts/persistent-index-lifecycle.md)
- [Troubleshooting: persistent open or reopen fails](../troubleshooting/persistent-open-or-reopen-fails.md)
- [Command reference](../reference/command-reference.md)

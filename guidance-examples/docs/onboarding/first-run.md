# First run

## Purpose

Guide the first runnable interaction with the module from command line to first
search result.

## Prerequisites

- Java 25 and `./gradlew` available,
- the path for a writable scratch directory,
- a short terminal session.

## Architecture and operator model for first run

The first run path establishes the module’s minimum correctness contract:

- CLI command discovery through `help`,
- lifecycle-bound initialization through `version`,
- deterministic index path ownership in user-controlled temporary directories.

No internal storage assumptions are made from this path; only public/facade behavior and deterministic output are used as proof points.

## Performance and reproducibility posture

This guide intentionally avoids benchmark assertions.

- commands are executed serially,
- fixture set and output are bounded,
- success criteria are marker-based and deterministic.

This keeps first-run onboarding stable across developer environments.

## What to run

1. Show available commands:

   ```bash
   ./gradlew --no-daemon :guidance-examples:run --args='help'
   ```

2. Check module version metadata:

   ```bash
   ./gradlew --no-daemon :guidance-examples:run --args='version'
   ```

3. Choose a scratch index directory you can clean up later. Prefer a repository-local
   temporary directory, for example one under `build/` or any path controlled by
   the current user.

4. Run the first persistence proof example:

   ```bash
   ./gradlew --no-daemon :guidance-examples:run --args='index-keyed-exact --index /path/to/scratch-index'
   ```

## Expected high-level output

- `GE-INDEX-KEYED-EXACT-001` appears once.
- phase markers show lifecycle transitions, including `phase=first-open` and
  `phase=reopen-open` in this implementation.
- an exact hit section with `exact-hits=` and at least one stable hit line such as
  `index-keyed-exact-hit[0]`.
- a deterministic document key value such as `example-doc-001` if the fixture
  set is unchanged.

## What not to infer from output alone

- phase markers are diagnostic/test anchors, not public storage fields;
- the command output is not a guarantee of production throughput or durability
  benchmarking;
- a visible hit line is a result-materialization signal, not a direct proof of all
  internal layout choices.

## Next steps after first run

- open [Read the first test](read-the-first-test.md),
- compare output markers against assertions,
- and continue with the guided path.

## Related pages

- [Command reference](../reference/command-reference.md)
- [`index-keyed-exact`](../examples/index-keyed-exact.md)

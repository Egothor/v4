# Document-server-backed documentation demo

## Purpose

`GE-DOCSERVER-DOCS-DEMO-001` is the K11l practical runnable documentation demo. It stores the full
selected committed Markdown documentation corpus in the document-server source-key store, indexes
those stored sources through the K11k facade, runs a known exact query, and materializes safe
result-card output through K11g/K11e/K11j.

This is a runnable local demonstration, not production qualification, release readiness, compliance
evidence, benchmark evidence, p95/p99 evidence, true cold-cache evidence, capacity planning, or an
authorization-completeness claim.

## Command

```bash
./gradlew --no-daemon :guidance-examples:run --args='document-server-docs-demo --demo-root <demo-root>'
```

To use another documentation source root:

```bash
./gradlew --no-daemon :guidance-examples:run --args='document-server-docs-demo --demo-root <demo-root> --docs <docs-root>'
```

The demo root must be an empty directory or a missing directory that can be created. The command
refuses a repository root and refuses any non-empty directory, including a root from a previous run
that has not been cleaned up. The demo creates deterministic subdirectories:

- `document-store`
- `target-index`
- `audit`
- `tmp`

Cleanup is explicit: delete the supplied demo root after the run before reusing the same path.

## Corpus

The default corpus is the full selected committed Markdown documentation corpus. It includes these
roots and files when present:

- `docs/`
- `guidance-examples/docs/`
- `README.md`
- `guidance-examples/README.md`
- `guidance-examples/src/main/resources/org/egothor/examples/example-catalog.md`

The allow-list is Markdown files only. The traversal excludes generated or local working-state paths
such as `build`, `site`, `.git`, `.gradle`, `.codex`, `.agents`, `node_modules`, and `docs/codex`.
The command fails closed if the selected corpus exceeds a configured bound; it does not silently
index only a prefix of the corpus.

The demo enforces:

- maximum selected file count: `256`
- maximum bytes per selected file: `1000000`
- maximum selected corpus bytes: `4000000`
- maximum displayed corpus entries: `12`
- maximum displayed result cards: `8`
- maximum display field characters: `160`
- UTF-8 text input
- deterministic lexicographic order by repository-relative normalized path

The known query term is `metadata`.

## Flow

1. Prepare the local demo root.
2. Discover and load the full selected documentation corpus as bounded UTF-8 text.
3. Store each document through `DocumentServerSourceKeyRuntime` with deterministic `repo-doc:<relative-path>` source keys.
4. Validate local demo bearer evidence through `DocumentServerVerificationReadiness`.
5. Index current/latest stored sources through `DocumentServerIndexFromSourceRuntime`.
6. Write trusted `ds:` documents into the caller-owned target writer.
7. Commit and reopen the target index through public resident search APIs.
8. Run the exact query `metadata`.
9. Materialize each `ds:` hit through K11g/K11e/K11j result-card status fields.

The seed boundary is in-process exported facades, not HTTP. Route-backed index-from-source remains
deferred because no safe route/module boundary currently owns both document-server source authority
and target-index authorization/write semantics.

## Expected output

Output includes:

- demo root summary,
- selected corpus count and a bounded prefix of corpus identifiers and byte counts,
- stored and indexed document counts,
- source-key fingerprints, not raw source keys,
- trusted `ds:` indexing status,
- query term, result count, and bounded top result-card count,
- status-aware result-card fields for displayed hits,
- `NO_PROJECTION` when no safe projection material exists,
- cleanup instruction marker.

Rich title, URL, display URL, storedAt, content type, source type, description, and snippet text
remain explicitly unavailable unless persisted K5/K6 metadata/projection evidence exists.

## Direct/raw variant

The direct/raw documentation indexing command remains separate:

```bash
./gradlew --no-daemon :guidance-examples:run --args='index-docs-corpus --index <scratch-index>'
```

That path maps Markdown files directly to public `DocumentInput` values. It is not replaced by the
document-server-backed demo and remains useful for direct public-kernel documentation-corpus examples.

## Source code map

- `DocumentServerDocumentationDemoCommand` implements the runnable command.
- `DocumentServerSourceKeyRuntime` stores source-key documents through the supported document-store facade.
- `DocumentServerIndexFromSourceRuntime` indexes current/latest stored sources through the K11k facade.
- `PersistentExampleSupport` opens and searches the local target index through public resident APIs.

## What is intentionally not demonstrated

This demo does not add a route-backed index-from-source route, frontend behavior, browser demo,
crawler, URL fetcher, DNS lookup, redirect resolution, network fetch, parser/extractor execution in
Kappa materialization, raw-payload snippet scanning, background worker, queue, scheduler, target-index
membership storage in Kappa, new search engine, new query semantics, new scoring/ranking behavior,
external PDP/PIP, external database, object store, new dependency, or production evidence program.

## Matching test

`GuidanceExamplesDocumentServerDocumentationDemoCommandTest#documentServerDocsDemoStoresIndexesSearchesAndMaterializes`

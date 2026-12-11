# Recipe: render search results safely

## Purpose

Render search output in a reproducible format suitable for assertions, while keeping `SearchHit` materialization constrained to public/facade values.

## When to use this recipe

Use when you need stable assertions for regression checks, bug reports, or CI validations without parsing internal storage details.

## Public/facade APIs and guidance classes involved

- `SearchHitRenderer` for deterministic serialization shape.
- `SearchHit` public result model from search execution APIs.
- example commands that print deterministic render output:
  - `index-keyed-exact`
  - `index-metadata-exact`
  - `document-key-lifecycle`
  - `cleanup-dry-run`

## Step-by-step outline

1. Run command flow and capture `Result.out()`.
2. Confirm render output includes:
   - `example-id`,
   - `mutation` or `generation` markers,
   - `hit` lines with key and/or metadata and score/diagnostics where exposed.
3. Assert deterministic values against fixtures and known terms.
4. Keep assertions focused on stable anchors rather than internal identifier formats.

## Command

- Use any implemented command; this recipe is a rendering concern inside those commands.
- Typical entry:
  - `./gradlew --no-daemon :guidance-examples:run --args='index-metadata-exact --index /tmp/guidance-examples-index-metadata'`

## Matching test

- `GuidanceExamplesIndexMetadataExactCommandTest#indexMetadataExactCommandIndexesMetadataOnlyDocsCloseReopenAndSearch`

## Common pitfalls

- treating emitted markers as persistence-internal schema,
- including absolute filesystem paths in assertions,
- asserting on non-deterministic ordering from unrelated log lines.

## What this recipe does not cover

- internal index internals,
- score interpretation as SLA or SLA-like performance claim.

## Related pages

- [Search and result materialization](../concepts/search-and-result-materialization.md)
- [Troubleshooting: metadata is not rendered](../troubleshooting/metadata-is-not-rendered.md)
- [Troubleshooting: output contains sensitive or local data](../troubleshooting/output-contains-sensitive-or-local-data.md)

# Troubleshooting: metadata is not rendered

## Purpose

Help integrators validate result materialization when expected metadata fields are missing or unexpected.

## Symptom

- hit lines include only keys or scores,
- metadata block is missing for metadata-only or keyed+metadata flows,
- debug output appears to skip key or metadata sections.

## Likely causes

- selected fixture class returns key-only documents for the tested command,
- metadata builder uses empty or intentionally minimal fields,
- rendering path differs from the command under test,
- assertion expects a metadata shape that was not emitted.

## What to inspect first

1. Confirm which example command you executed and its documented document shape.
2. Inspect the corresponding fixture class output:
   - keyed command variants,
   - metadata-only variants.
3. Confirm `SearchHitRenderer` branch used for the command.
4. Validate whether test checks compare only required stable anchors.

## Related command and test

- command: `index-metadata-exact` if metadata-only output is expected.
- test: `GuidanceExamplesIndexMetadataExactCommandTest`.

## Related concept

- [Documents, keys, and metadata](../concepts/documents-keys-and-metadata.md)
- [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)

## Safe bug-report checklist

- command and command arguments,
- command output section that should contain metadata,
- fixture name and class used,
- exact assertion text that failed.

## What not to include

- raw document payloads from external sources,
- private values copied from production content,
- full absolute file paths.

## Next step

- If metadata contract is correct but output still differs, capture a reduced test using the cookbook render workflow.

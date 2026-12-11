# Terminology index for guidance examples

## Start here

- [I want to identify documents.](#identify-documents)
- [I want to return metadata.](#return-metadata)
- [I want to search.](#search-results)
- [I want to delete or update.](#delete-or-update)
- [I want to understand cleanup.](#understand-cleanup)
- [I want to report a bug.](#report-a-bug)
- [I want to know what is public API.](#what-is-public-api)

## @

- [@TempDir](glossary.md#tempdir): deterministic temporary directory support used by reproducible tests.

## Identify documents

For identity-based operations and delete/update planning, begin with:

- [DocumentKey](glossary.md#documentkey)
- [DocumentInput](glossary.md#documentinput)
- [key-plus-metadata document](glossary.md#key-plus-metadata-document)

## Return metadata

For result payload decisions and display behavior:

- [DocumentMetadata](glossary.md#documentmetadata)
- [result materialization](glossary.md#result-materialization)
- [SearchHit](glossary.md#searchhit)

## Search results

For query entry points and result interpretation:

- [exact search](glossary.md#exact-search)
- [query-string search](glossary.md#query-string-search)
- [prefix search](glossary.md#prefix-search)
- [phrase search](glossary.md#phrase-search)
- [proximity search](glossary.md#proximity-search)
- [SearchRequest](glossary.md#searchrequest)
- [SearchHit](glossary.md#searchhit)

## Delete or update

For lifecycle mutation choices:

- [delete by DocumentKey](glossary.md#delete-by-documentkey)
- [update by DocumentKey](glossary.md#update-by-documentkey)
- [delete plus add](glossary.md#delete-plus-add)
- [live/deleted logical state](glossary.md#livedeleted-logical-state)

## Understand cleanup

For maintenance intent and invariance checks:

- [cleanup](glossary.md#cleanup)
- [cleanup dry-run](glossary.md#cleanup-dry-run)
- [storage maintenance](glossary.md#storage-maintenance)
- [live/deleted logical state](glossary.md#livedeleted-logical-state)

## Report a bug

For a reproducible report path:

- [JUnit reproducer](glossary.md#junit-reproducer)
- [bug-report template](glossary.md#bug-report-template)
- [failure diagnostics](glossary.md#failure-diagnostics)
- [command output marker](glossary.md#command-output-marker)
- [@TempDir](glossary.md#tempdir)
- [public API gap](glossary.md#public-api-gap)
- [reproducible bug reports](../testing/reproducible-bug-reports.md)

## What is public API?

- [public/facade API](glossary.md#publicfacade-api)
- [internal API](glossary.md#internal-api)
- [public API gap](glossary.md#public-api-gap)
- [source map](glossary.md#source-map)

## A

- [@TempDir](glossary.md#tempdir): test-only temporary directory support for deterministic filesystem scope.

## B

- [benchmark evidence](glossary.md#benchmark-evidence): measured performance claim, not part of current examples.
- [bug-report template](glossary.md#bug-report-template): deterministic sanitized report scaffold.

## C

- [command output marker](glossary.md#command-output-marker): reproducible text anchors used in tests.
- [commit/publication](glossary.md#commitpublication): durable public write boundary in these examples.
- [cleanup](glossary.md#cleanup): maintenance flow, not logical commit.
- [cleanup dry-run](glossary.md#cleanup-dry-run): non-destructive maintenance mode.

## D

- [document](glossary.md#document): caller-provided logical record for ingestion.
- [delete by DocumentKey](glossary.md#delete-by-documentkey): targeted lifecycle deletion path.
- [delete plus add](glossary.md#delete-plus-add): update pattern for key-based replacement.
- [DocumentInput](glossary.md#documentinput): ingestion input abstraction.
- [DocumentKey](glossary.md#documentkey): logical identity for key-based lifecycle APIs.
- [DocumentMetadata](glossary.md#documentmetadata): hit materialization payload.
- [diagnostics](glossary.md#diagnostics): optional public result diagnostics.
- [do not assume](glossary.md#public-api-gap): boundary marker when a behavior is outside public contract.

## F

- [failure diagnostics](glossary.md#failure-diagnostics): bounded public failure output for
  developer troubleshooting.

## G

- [guidance-examples](glossary.md#guidance-examples): runnable integrator-facing guide module.
- [Glossary](glossary.md): canonical term definitions for this module.

## I

- [index path](glossary.md#index-path): caller-supplied location for persistent index data.
- [internal API](glossary.md#internal-api): non-public surface not for integrator use.

## J

- [JUnit reproducer](glossary.md#junit-reproducer): copyable test pattern for bug reports.

## K

- [key-only document](glossary.md#key-only-document): documents with `DocumentKey` but no materialization metadata.
- [key-plus-metadata document](glossary.md#key-plus-metadata-document): both key and materialized metadata.

## L

- [live/deleted logical state](glossary.md#livedeleted-logical-state): document visibility model for search.

## M

- [MkDocs site](glossary.md#mkdocs-site): local documentation render target.
- [Mermaid diagram](glossary.md#mermaid-diagram): concept and source structure flow diagrams.
- [metadata-only document](glossary.md#metadata-only-document): searchable docs without `DocumentKey`.
- [metadata](glossary.md#documentmetadata): shorthand for `DocumentMetadata`.

## O

- [open/create](glossary.md#opencreate): persistent lifecycle entry operation in commands.

## P

- [persistent index](glossary.md#persistent-index): durable container in the examples.
- [production qualification](glossary.md#production-qualification): readiness claim not demonstrated here.
- [public API gap](glossary.md#public-api-gap): when public contracts are insufficient.
- [public/facade API](glossary.md#publicfacade-api): supported integration surface.
- [publication](glossary.md#commitpublication): durable state boundary.

## Q

- [query-string search](glossary.md#query-string-search): fixed query-string example family.

## S

- [score](glossary.md#score): numeric result detail where exposed.
- [search](glossary.md#exact-search): public example search primitive.
- [SearchHit](glossary.md#searchhit): hit object returned by public search path.
- [SearchRequest](glossary.md#searchrequest): request shape for exact lookup.
- [source map](glossary.md#source-map): source-level code-reading map.
- [storage maintenance](glossary.md#storage-maintenance): explicit upkeep path.

## U

- [update by DocumentKey](glossary.md#update-by-documentkey): delete-plus-add replacement pattern.

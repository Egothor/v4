# Guidance examples source map

## Purpose

Show where each runtime responsibility lives and how command logic is split across focused classes.

## What the reader will learn

- how to read command flow from launcher to rendering,
- which classes own fixtures versus command orchestration,
- which helper layers to reuse when adding a future example.

## Runtime flow

```mermaid
flowchart TD
    A[GuidanceExamplesMain] --> B[GuidanceExamplesCli]
    B --> C[GuidanceCommand]
    C --> D[GuidanceCommandResult]
    B --> E[HelpCommand]
    B --> F[VersionCommand]
    B --> AG[CatalogCommand]
    B --> G[IndexKeyedExactCommand]
    B --> H[IndexMetadataExactCommand]
    B --> V[IndexUserDataCommand]
    B --> I[DocumentKeyLifecycleCommand]
    B --> J[CleanupDryRunCommand]
    B --> Y[CleanupExecuteCommand]
    B --> Z[StorageReportCommand]
    B --> AA[DiagnosticsCommand]
    B --> AC[FailureDiagnosticsCommand]
    B --> AD[BugReportTemplateCommand]
    B --> AE[SearchExampleCommand]
    B --> S[IndexDocumentationCorpusCommand]
    B --> AH[DocumentServerDocumentationDemoCommand]
    G --> K[KeyedExactExampleDocuments]
    H --> L[MetadataExactExampleDocuments]
    V --> W[GuidanceUserDataInputLoader]
    V --> X[UserDataDocumentInputs]
    I --> M[DocumentKeyLifecycleExampleDocuments]
    J --> N[CleanupDryRunExampleDocuments]
    Y --> AB[CleanupExampleSupport]
    Z --> AB
    AA --> AB
    AC --> AB
    S --> T[GuidanceDocumentationCorpusLoader]
    S --> U[DocumentationCorpusDocumentInputs]
    AH --> T
    AH --> O
    AE --> AF[SearchExampleDocuments]
    G --> O[PersistentExampleSupport]
    H --> O
    V --> O
    I --> O
    J --> O
    Y --> O
    Z --> O
    AA --> O
    AC --> O
    AE --> O
    S --> O
    AH --> O
    O --> P[Public kernel facade APIs]
    AH --> AI[Public document-store facades]
    G --> Q[SearchHitRenderer]
    H --> Q
    V --> Q
    I --> Q
    J --> Q
    Y --> Q
    AE --> Q
    S --> Q
    J --> R[CleanupResultRenderer]
    Y --> R
    Z --> R
```

## Class map

### Bootstrap and dispatch

- `GuidanceExamplesMain` — thin launcher that forwards to CLI.
- `GuidanceExamplesCli` — argument parsing and command dispatch.

### Command boundary

- `GuidanceCommand` — minimal command seam contract.
- `GuidanceCommandResult` — execution status and output contract for testable runners.
- `HelpCommand`, `VersionCommand`, `CatalogCommand` — auxiliary command implementations.

### Example commands

- `IndexKeyedExactCommand` — full lifecycle with keyed fixtures.
- `IndexMetadataExactCommand` — lifecycle with metadata-only documents.
- `IndexUserDataCommand` — bounded structured user-data input with exact-search verification.
- `DocumentKeyLifecycleCommand` — keyed delete/update/add-or-update flow.
- `CleanupDryRunCommand` — lifecycle plus dry-run maintenance path.
- `CleanupExecuteCommand` — lifecycle plus delete-mode maintenance path.
- `StorageReportCommand` — public cleanup result storage visibility.
- `DiagnosticsCommand` — aggregate public operator diagnostics.
- `FailureDiagnosticsCommand` — controlled public failure diagnostics and redaction checks.
- `BugReportTemplateCommand` — stdout-only reproducible issue-report template output.
- `SearchExampleCommand` — shared implementation for fixed query-string, prefix, phrase, proximity,
  scoring, and failed-query diagnostics examples.
- `IndexDocumentationCorpusCommand` — source Markdown documentation corpus indexing and exact-search verification.
- `DocumentServerDocumentationDemoCommand` — document-server-backed source-key storage,
  index-from-source, exact-search, and safe result-card materialization demo.

### Fixtures

- `KeyedExactExampleDocuments`
- `MetadataExactExampleDocuments`
- `GuidanceUserDataInputLoader`
- `GuidanceUserDataRecord`
- `UserDataDocumentInputs`
- `DocumentKeyLifecycleExampleDocuments`
- `CleanupDryRunExampleDocuments`
- `SearchExampleDocuments`
- `GuidanceDocumentationCorpusLoader`
- `GuidanceDocumentationDocument`
- `MarkdownTitleExtractor`
- `DocumentationCorpusDocumentInputs`

### Support and output

- `PersistentExampleSupport` — indexed lifecycle and reopen/search helper methods.
- `CleanupExampleSupport` — shared cleanup fixture setup and exact-search verification.
- `SearchHitRenderer` — deterministic `SearchHit` materialization output.
- `CleanupResultRenderer` — cleanup summary output for dry-run and delete-mode cleanup.
- `GuidanceText` — stable human-readable labels.

### Concept-level map

- [Guidance examples data model overview](../concepts/data-model-overview.md) maps user-level index flow from input through searchable hits.
- [Identity, evidence, and result materialization](../concepts/identity-vs-evidence-vs-materialization.md) explains `DocumentKey`, `DocumentMetadata`, and result materialization boundaries.
- [Public contract versus implementation detail](public-contract-vs-implementation-detail.md) defines what to depend on.

## Adding a new example without bloating the launcher

1. Add one command-specific class with one public command method.
2. Add a focused fixture builder if deterministic data is required.
3. Add minimal support and rendering helpers only where shared behavior is clear.
4. Add a new command class, then wire it only through `GuidanceExamplesCli`.
5. Add a JUnit example test and recipe link.

## Missing API handling

- If required behavior is missing in public/facade surfaces, stop and record an API gap.
- Keep the example outside the runtime catalog until the API is available.
- Do not add internal package usage as a replacement.
- If a new example uses a new integration pathway, follow [Adding a new guidance example](adding-a-new-example.md).

## Related docs

- [Public API boundaries for guidance examples](public-api-boundaries.md)
- [Command reference](command-reference.md)
- [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)
- [Adding a new guidance example](adding-a-new-example.md)
- [Guidance examples data model overview](../concepts/data-model-overview.md)
- [Next paths](../onboarding/next-paths.md)

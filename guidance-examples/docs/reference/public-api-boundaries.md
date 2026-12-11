# Public API boundaries for guidance examples

## Purpose

State what the module may use from the platform and how to handle missing public surface.

## Source responsibility diagram

```mermaid
flowchart TD
    A[GuidanceExamplesMain] --> B[GuidanceExamplesCli]
    B --> C[HelpCommand]
    B --> D[VersionCommand]
    B --> Q[CatalogCommand]
    B --> E[IndexKeyedExactCommand]
    B --> F[IndexMetadataExactCommand]
    B --> R[IndexUserDataCommand]
    B --> S[IndexDocumentationCorpusCommand]
    B --> AD[DocumentServerDocumentationDemoCommand]
    B --> T[SearchExampleCommand]
    B --> G[DocumentKeyLifecycleCommand]
    B --> H[CleanupDryRunCommand]
    B --> U[CleanupExecuteCommand]
    B --> V[StorageReportCommand]
    B --> W[DiagnosticsCommand]
    B --> X[FailureDiagnosticsCommand]
    B --> Y[BugReportTemplateCommand]

    E --> I[KeyedExactExampleDocuments]
    F --> J[MetadataExactExampleDocuments]
    R --> Z[UserDataDocumentInputs]
    S --> AA[DocumentationCorpusDocumentInputs]
    AD --> AA
    T --> AB[SearchExampleDocuments]
    G --> K[DocumentKeyLifecycleExampleDocuments]
    H --> L[CleanupDryRunExampleDocuments]

    I --> M[PersistentExampleSupport]
    J --> M
    Z --> M
    AA --> M
    AB --> M
    K --> M
    L --> M
    T --> M
    U --> M
    V --> M
    W --> M
    X --> M
    AD --> M

    E --> N[SearchHitRenderer]
    F --> N
    R --> N
    S --> N
    AD --> N
    T --> N
    G --> N
    H --> N
    U --> N
    H --> O[CleanupResultRenderer]
    U --> O
    V --> O

    M --> P[Public/facade kernel APIs]
    N --> P
    O --> P
    W --> P
    X --> P
    AD --> AC[Public document-store facades]
```

The diagram shows a narrow example source structure:

- `GuidanceExamplesMain` is an entrypoint launcher.
- `GuidanceExamplesCli` performs parsing and dispatch.
- command classes own example steps.
- fixture providers keep deterministic document construction local to the example.
- support and renderer classes are reusable, but each command remains explicit and visible.
- catalog and template commands read Guidance Examples-owned resources only.
- the document-server documentation demo uses exported document-store facades only; it does not
  import package-internal Kappa classes or add route-backed index-from-source support.

## What the reader will learn

- required dependency direction from public/facade APIs,
- why internal packages are not allowed,
- what to do if a needed API is not currently public.

## Authoring boundary

`guidance-examples` is intentionally written as external-integrator code.
It therefore uses only documented public/facade API calls.

If behavior cannot be expressed via public API:

1. capture the need as a documented gap,
2. stop implementation for that path,
3. report the gap rather than adding internal package usage.

## Supported dependency direction

- use public modules directly,
- avoid `internal.*` package imports,
- avoid implementation shortcuts that rely on private kernel structure.
- document low-level-but-public helper pressure as a backlog item rather than hiding it.

## Practical checks

- command code is module-scoped and local,
- fixture builders are deterministic and local to guidance code,
- tests verify `internal.` is not exposed in command output and source for this module.

## Architectural and performance boundaries for contributors

When a feature request crosses from documentation to production tuning, enforce explicit separation:

- public/facade dependencies remain the sole integration contract,
- persistence internals remain uncommitted implementation detail,
- new example commands must remain deterministic and reproducible,
- and any new profiling work is explicitly documented as outside the stable documentation contract.

This boundary protects future optimization work by preventing documentation from becoming coupled to temporary allocator, codec, or planner behavior.

Use [Public contract versus implementation detail](public-contract-vs-implementation-detail.md) before depending on any concept outside the documented public/facade surface.

For documentation additions, follow the maintenance guide:

- [Documentation style guide](documentation-style-guide.md) for page-level conventions and anti-drift rules.
- [Adding a new guidance example](adding-a-new-example.md) for the required documentation and verification checklist.

## Source-map and growth path

- Use [Source-map and command registry map](source-map.md) to map commands, fixtures, support helpers, and renderers.
- If a future example needs behavior that is not available through public/facade APIs, stop and document a public API gap before proceeding.
- Add new commands through `GuidanceExamplesCli` with one focused command class, one fixture path, and minimal explicit support helpers.

## Response to API gaps

- record an API-gap proposal outside the runtime catalog,
- keep the example outside the runtime catalog until public APIs are available,
- avoid replacing missing public APIs with internal calls.

## Public API Gap Review Outcome

The public API gap review found no blocking gap for the implemented Guidance Examples surface. Current examples
use public and explicitly supported facade/operator-facing APIs. A few future cleanup candidates
remain useful but non-blocking:

- exact-term query construction facade for reducing manual `FieldTermKey` and hash alignment code,
- common UTF-8 `DocumentKey` construction helper for reducing repeated policy/preimage/hash code,
- bounded operator diagnostics summary facade for rendering safe aggregate diagnostics.

These candidates are deferred backlog items, not current closure blockers.

## Related pages

- [Example catalog reference](example-catalog.md)
- [Non-goals and current limits](non-goals-and-limits.md)
- [Public contract versus implementation detail](public-contract-vs-implementation-detail.md)
- [Guidance Examples glossary](glossary.md)
- [Terminology index for guidance examples](terminology-index.md)
- [Choosing document identity for your first guidance example](../decision-guides/choosing-document-identity.md)
- [Guidance examples source map](source-map.md)

## Limitations

- this page is not a kernel implementation manual,
- no direct storage layout dependency.

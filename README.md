<img src="Ev4-banner.png" width="100%" alt="EGOTHORv4 logo" />

Egothor v4 combines a reusable Java full-text search kernel with document analysis and extraction,
source-document services, a regulated search server, a web client, and integration tools.

## Documentation

The public documentation website is a single MkDocs Material project rooted at `docs/`. Its
[home page](docs/index.md) is the project directory for six Parts. Install the pinned
documentation tools from `requirements-docs.txt`, then build with `mkdocs build --strict` or
preview with `mkdocs serve`. The site uses locally bundled imagery and system fonts.

To enable publication, choose **GitHub Actions** as the source in **Settings → Pages**.
The **Publish MkDocs to GitHub Pages** workflow builds and publishes the site on pushes to
the default branch. You can also run it manually from the **Actions** tab using that branch.

## Repository principles

- Strict multi-module build conventions through `buildSrc` plugins.
- Explicit quality gates through compiler warnings-as-errors, PMD, and Javadoc doclint.
- Professional API documentation for public packages, records, interfaces, and enums.
- Clear separation between API contracts and runtime implementations.
- Immutable API value objects with validation and defensive copies for mutable inputs.
- Typed configuration, schema, manifest, storage, lexicon, live-docs, and codec SPI contracts before runtime implementation.

## Historical beta foundation

- `kernel-api` - immutable interfaces, records, enums, and SPI descriptors used as stable contracts by implementation code.
- `kernel-ingest` - deterministic document projection and resident barrel construction for the resident kernel.
- `kernel-resident` - resident exact search, volatile and persistent lifecycle, key-based document mutation, liveDocs publication, cleanup diagnostics, FieldTermKey sidecars, and B9 evidence tooling.

## Architectural guardrails captured by the API

- Published barrels are immutable; commit is a manifest publication concern.
- Posting evidence is barrel-local and uses dense `localDocId` values.
- Exact term lookup is numeric through `FieldTermKey` and deterministic `TermHash` values.
- Prefix, wildcard, and range queries are explicit barrel-local lexicon enumeration operations.
- Manifest snapshots and reader snapshots define the commit and isolation model.
- Schema fields and analyzers have explicit numeric identities and capability declarations.
- Posting layout planning is deterministic and byte-oriented.
- SPI providers are discovered, validated, instantiated, and resolved in the control plane; posting and scoring hot loops receive direct component references, never registry lookups or reflection.

## API baseline extension

The API now includes non-implementation contracts for manifest snapshots, schema/analyzer registries, typed configuration profiles, posting codec SPI, page/frame directory descriptors, live-document views, local lexicons, document mutation commands, storage backend SPI, stable error types, batch top-K scoring, optional runtime specialization, and a concrete SPI provider/resolver lifecycle. These contracts are intentionally lightweight so implementation modules can remain replaceable without violating the v4 invariants.

## Beta resident slice

The current resident implementation supports exact term search over immutable resident barrels,
query-style delete, update as delete plus add, reader snapshots, compact encoded posting layout,
persistent open through `CURRENT -> manifest -> files`, durable add/delete/update/mixed publication,
key-based delete/update resolution, and resident-internal replacement/dynamization support. Exact
lookup uses numeric `FieldTermKey` values and does not require a term lexicon.

Persistent storage includes `.gdbb` barrel files, liveDocs sidecars, document-key lookup and
candidate-filter structures, optional local lexicons, position artifacts, FieldTermKey full-hash
sidecars, and skip sidecars where selected by the current resident publication path. Cleanup remains
maintenance, not logical commit success.

`ResidentTankerKernel.diagnostics()` returns immutable on-demand diagnostics for manifest state,
active barrels, exact-query behavior, resolver strategy, sidecar status, compact layout utilization,
checksum and atomic-boundary policy, storage-policy status, cleanup status, and resident-internal
replacement/dynamization status.

## Deployment and evidence documentation

See the [Kernel validation guide](docs/kernel/validation-and-assurance.md),
[performance methodology](docs/kernel/performance-methodology.md), and
[Search Server deployment guide](docs/search-server/deployment.md).

B9 evidence is profile-bound, environment-bound, and claim-bound. Local generated evidence under
build directories remains ignored local evidence unless a future explicit retention decision selects
curated artifacts. The current B9 evidence set must not be read as release readiness, final
production qualification, universal capacity-planning proof, true cold-cache proof, p95/p99
threshold compliance, broad production soak, all-platform portability, Lucene comparison proof, or
retained-heap qualification unless a later retained evidence bundle and final review explicitly
satisfy that claim.

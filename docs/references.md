# References

Use this directory to find technical chapters and task guides for EGOTHOR v4 0.9.0.

## Search Kernel

- **First use and API:** [First persistent index](kernel/first-index.md) · [Complete resident lifecycle](kernel/resident-lifecycle-example.md) · [Public Java API](kernel/public-api.md) · [SPI control plane](kernel/spi-control-plane.md).
- **Theory and design:** [Term identity](kernel/term-identity.md) · [Dynamization model](kernel/dynamization.md) · [Strategy mechanics](kernel/dynamization-strategies.md).
- **Indexing and mutations:** [Fields and query capabilities](kernel/schema-and-queries.md) · [Ordered mutations](kernel/indexing-and-mutations.md) · [Document keys](kernel/document-key-lifecycle.md).
- **Storage and encodings:** [Posting pages and codecs](kernel/posting-layout.md) · [Persistent postings format (G5)](kernel/g5-file-format.md) · [Positions](kernel/position-evidence.md) · [Position-mode planner](kernel/g5-position-mode-planner.md) · [Skip directories](kernel/skip-directory.md) · [LiveDocs](kernel/live-docs-layout.md).
- **Search and ranking:** [Query-string syntax](kernel/query-language.md) · [Search API contracts and failures](kernel/search-api-contracts.md) · [Boolean evaluation](kernel/boolean-query-evaluation.md) · [Phrase and ordered proximity](kernel/phrase-and-proximity-execution.md) · [Prefix enumeration](kernel/prefix-enumeration.md) · [Query lifecycle](kernel/query-and-lifecycle.md) · [Scoring and cost](kernel/scoring-and-cost.md).
- **Persistence and assurance:** [Persistent generations](kernel/persistence.md) · [Compatibility and upgrade](kernel/compatibility-and-upgrade.md) · [Configuration comparisons and capacity](kernel/performance-methodology.md) · [Position-storage profiles](kernel/measured-positional-queries.md) · [Validation](kernel/validation-and-assurance.md).

## Other Parts

- **Analysis and Extraction:** [Pipeline identity](analysis/pipeline.md) · [First analyzer](analysis/first-analyzer.md) · [Tokenization](analysis/tokenization-and-filters.md) · [Radixor stemming](analysis/radixor.md) · [Markdown extraction](analysis/markdown-extraction.md) · [Source formats](analysis/formats.md) · [Admission and failures](analysis/admission-and-failures.md).
- **Document Store:** [Architecture](document-store/architecture.md) · [Catalog and segments](document-store/catalog-and-segments.md) · [Source-object policy](document-store/security.md) · [Source-key HTTP API](document-store/http-api.md) · [Operations](document-store/operations.md) · [Backup and restore](document-store/backup-and-restore.md).
- **Search Server:** [Server architecture](search-server/architecture.md) · [Security model](search-server/security-model.md) · [Label-policy setup](search-server/label-policy-setup.md) · [HTTP API](search-server/http-api.md) · [Authentication and session API](search-server/authentication-http-api.md) · [Physical-index routes](search-server/physical-index-api.md) · [Raw-source ingestion](search-server/raw-source-ingestion-api.md) · [Metaindex routes](search-server/metaindex-api.md) · [Pipeline routes](search-server/pipeline-api.md) · [Index security routes](search-server/index-security-api.md) · [Local identity routes](search-server/identity-administration-api.md) · [Browser-session administration API](search-server/browser-session-api.md) · [Account recovery routes](search-server/account-recovery-api.md) · [Credential and key routes](search-server/credential-and-key-api.md) · [External identity routes](search-server/external-enrollment-api.md) · [Audit event inspection](search-server/audit-events-api.md) · [Deployment](search-server/deployment.md) · [Hardened deployment](search-server/hardened-deployment.md) · [Administration](search-server/administration.md) · [Operations](search-server/operations.md) · [Standalone restart and recovery](search-server/standalone-restart.md) · [Server diagnostics and active requests](search-server/operational-http-api.md) · [Regulated acceptance](search-server/acceptance-and-assurance.md) · [Multi-subject search policy witness](search-server/multi-subject-policy-witness.md) · [External sign-in acceptance](search-server/external-provider-acceptance.md).
- **Web Client:** [Search user guide](web-client/user-guide.md) · [Administrator guide](web-client/administrator-guide.md) · [Metaindex administration](web-client/metaindex-administration.md) · [Browser session administration](web-client/browser-session-administration.md) · [Local role administration](web-client/local-role-administration.md) · [Browser architecture](web-client/architecture.md) · [Deployment verification](web-client/deployment-verification.md).
- **Integrations:** [Local indexer](integrations/local-indexer.md) · [Document identity across targets](integrations/local-indexer-identity.md) · [Server upload and resume](integrations/local-indexer-server-upload.md) · [Office and legacy-text upload](integrations/local-indexer-office-and-charset.md) · [Identity boundaries](integrations/identity-boundaries.md) · [Runnable examples](integrations/examples.md) · [Interoperability](integrations/interoperability.md).

Use [product scope and deployment checks](status.md) to choose an entry point and identify the checks relevant to your installation.

## Academic sources and source discipline

- K. Mehlhorn and M. H. Overmars, “Optimal Dynamization of Decomposable Searching Problems,” *Information Processing Letters* **12** (1981), 93–98. The [dynamization chapter](kernel/dynamization.md) separates its general result from EGOTHOR's implemented planner.
- L. Galambos, “Dynamization in IR Systems,” *Intelligent Information Processing and Web Mining*, IIPWM 2004. The article explains a historical size-class construction; current v4 behavior is checked independently in the kernel chapter.
- L. Galambos, “From Lexical Transformation to Reproducible Retrieval” (2026). An overview of the Radixor research program. The [Radixor chapter](analysis/radixor.md) describes the EGOTHOR v4 adapter using its source code and examples. [DOI 10.13140/RG.2.2.24253.63209](https://doi.org/10.13140/RG.2.2.24253.63209)
- M. F. Porter, “An Algorithm for Suffix Stripping,” *Program* **14**(3) (1980), 130–137. A classic rule-based baseline for stemming discussions; EGOTHOR does not claim that its adapter implements Porter's algorithm.

The software source, public Javadoc, tests, and observed commands determine current product behavior. A historical article or accepted architecture decision is useful context but does not prove that a feature is implemented in the current implementation. This site describes EGOTHOR's implemented mechanisms, workload fit, and measured limits; independent comparative studies require their own matched experimental evidence.

Mathematical notation is rendered locally with MathJax 3.2.2, distributed under the [Apache License 2.0](assets/vendor/mathjax/LICENSE). No external mathematics service is required by the published site.

## Conflux

Conflux provides a shared processing context and an event bus. The Search Server declares it
as a runtime dependency. [Project home](https://www.egothor.org/conflux/) ·
[Javadoc](https://www.egothor.org/conflux/javadoc/) · [GitHub repository](https://github.com/Egothor/conflux)

## About the documentation

The Egothor project prepared this documentation from developer notes, architectural records,
research papers including work by Leo Galambos, and comments and Javadoc in the source code.
The current implementation, public APIs, tests, and observed runs provide the evidence for
claims about shipped behavior. The [academic sources above](#academic-sources-and-source-discipline)
provide historical and theoretical context.

EGOTHOR v4 documentation is written with assistance from JAI’s `docs-author` agent in Codex.
The agent guides the choice of documentation format and helps check technical claims and written
procedures. [JAI documentation](https://leogalambos.github.io/JAI/) ·
[`docs-author` agent](https://github.com/leogalambos/JAI/blob/main/.ai/agents/docs-author.md)

JAI is a provider-neutral library of IT roles, agents, and workflows. Depending on the task,
`docs-author` can draw on five JAI role profiles.

- [Technical Writer](https://leogalambos.github.io/JAI/reference/output-contracts/role-technical-writer/)
- [Content Designer](https://leogalambos.github.io/JAI/reference/output-contracts/role-content-designer/)
- [Developer Advocate](https://leogalambos.github.io/JAI/reference/output-contracts/role-developer-advocate/)
- [Knowledge Manager](https://leogalambos.github.io/JAI/reference/output-contracts/role-knowledge-manager/)
- [IT Trainer](https://leogalambos.github.io/JAI/reference/output-contracts/role-it-trainer/)

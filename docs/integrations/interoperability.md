# Choose and qualify an integration path

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

## Get data into an index

| What you have | Start here | Who prepares searchable fields | Who owns the index |
| --- | --- | --- | --- |
| A Java application that needs its own index | [Embed the Search Kernel](../kernel/first-index.md). | The application supplies fields and configures analysis. | The application owns the local root and its admission and access policy. |
| Local plain-text files for an application-owned index | [Use the Local Indexer in direct mode](local-indexer.md#build-a-direct-local-index). | The Local Indexer reads the files and analyzes plain text locally. | The operator owns the target directory under local filesystem and process authority. |
| Fields your client has already prepared | [Send JSON or NDJSON mutations](../search-server/physical-index-api.md#document-mutation-and-search). | The client extracts and maps the source. Search Server analyzes the supplied fields for the target. | Search Server owns the index and checks mutation authority. |
| File bytes you want Search Server to extract | [Send a raw-source request](../search-server/raw-source-ingestion-api.md) or [upload mapped files with the Local Indexer](local-indexer-server-upload.md). | Search Server extracts the content and applies the target's analysis. | Search Server owns the index, mutation policy and audit. |
| A `sourceKey` and file entry ID for bytes already in Document Store | [Request index-from-source](../document-store/backend-handoff.md#index-current-sources-under-two-authorities). | Search Server gets authorized source-derived bytes from Document Server and prepares input for the target. | Search Server checks target-write authority. Document Server independently checks source-object authority. |

If publication is uncertain after an embedded write, inspect the manifest generation. Direct mode refuses a nonempty target by default and creates an index outside the server catalog. For server uploads, see [resume and server readback](local-indexer-server-upload.md#recover-after-the-server-accepted-a-document). Document Server source publication and Search Server index publication have separate outcomes.

## Search or administer through the service

Use the [browser search guide](../web-client/user-guide.md#run-a-search) or [administrator console](../web-client/administrator-guide.md#choose-the-task) for same-origin search and administration under a backend session. After an administrative change, refresh and check the resulting state. For a programmatic integration, use the [HTTP API and its route-specific credentials](../search-server/http-api.md). Keep browser cookies in the browser session.

```mermaid
flowchart TB
    File[Local source file] --> CLI[Local indexer]
    CLI -->|direct, text only| Resident[(Application-owned resident index)]
    CLI -->|server raw-source upload| Backend[Backend policy and extraction]
    Source[Source-key client] -->|scoped source token| Store[Document server]
    Store -->|authorized source retrieval| Backend
    Backend --> Product[(Server-owned index)]
    Browser[Browser session] --> Backend
```

*Figure 1 — Integration paths and ownership.* The source-key client cannot write the target index by holding only a document-server token. The browser does not inherit filesystem traversal authority from the CLI. This diagram omits the gateway and audit volumes; each service retains its own decision and evidence trail.

## Supported integration surfaces

The examples below establish the stated boundaries on their fixtures. Use the same interfaces to qualify your own schema, files, identity provider and deployment limits.

| Components and interface | Verified path or shipped entry point | Deployment boundary |
| --- | --- | --- |
| Java application → persistent kernel | The [resident lifecycle example](../kernel/resident-lifecycle-example.md) compiles against the public Java API and reopens its index. | The embedding application supplies compatible schema, analyzer and hash configuration and owns the state root. |
| Local Indexer → resident index or Search Server | The [identity walkthrough](local-indexer-identity.md) verifies both URL key strategies across the two CLI targets. [Upload and resume](local-indexer-server-upload.md) exercises the EGDS route and replay. [Office and legacy text](local-indexer-office-and-charset.md) covers DOC, DOCX and ODT, encoding rejection and explicit conversion. | Direct mode writes its own index directory. Server mode sends source bytes and depends on target permissions, extraction policy and deployment limits. |
| Independent client → Search Server | [Prepared JSON and NDJSON](../search-server/physical-index-api.md#document-mutation-and-search) carry client-built fields. The [raw-source HTTP reference](../search-server/raw-source-ingestion-api.md) includes an executed mixed EGDS batch and search readback. | Choose the route according to which application owns parsing and field mapping. |
| Search Server ↔ Document Store | The [isolated service smoke](../search-server/deployment.md#run-the-isolated-functional-smoke) exercises scoped token issue, source store, index-from-source and materialized search cards. The [source-key reference](../document-store/source-key-route-reference.md) records independent HTTP evidence. | Use distinct backend and source authorities. Qualify deployment-specific object labels and filesystem recovery separately. |
| Web Client → gateway → Search Server | The [browser deployment verification](../web-client/deployment-verification.md) covers same-origin routing and local application sessions. | The gateway serves the static client and forwards the API. Backend session and index policy govern subsequent requests. |
| Configured OIDC provider → NGINX and oauth2-proxy → Search Server | Shipped [reference assembly and callback patterns](identity-boundaries.md#configure-one-provider). The [external sign-in acceptance guide](../search-server/external-provider-acceptance.md) records backend handoff evidence. | Provision a matching provider descriptor and mapping before running the provider-specific acceptance procedure. |
| Configured SAML provider → NGINX and SAML sidecar → Search Server | Shipped [SAML sidecar reference assembly](identity-boundaries.md#configure-one-provider) and backend handoff cases. | The sidecar owns protocol validation. Qualify the live provider and application-session lifecycle at the installation boundary. |

Source acquisition from remote sites and archives is outside the shipped connector surface. An integration that fetches such content elsewhere can submit the resulting authorized bytes through EGDS or use the source-key path with separately issued authority. A public URL supplied in an EGDS descriptor serves as identity and display metadata.

## Map identities without leaking host details

In local-indexer server mode, normalize the root-relative path and map it to a public URL. Use that canonical URL or its configured SHA-256-derived logical key as stable document identity; the local absolute path is not a portable identifier. Review duplicate URLs before upload. `--dry-run` is the appropriate first step because it shows selected files and mapping without mutation. The backend's server upload receives raw source bytes; it, not the CLI, chooses the supported extraction path. Direct mode's text-only analyzer and the backend's PDF/Office/HTML/Markdown support are different capabilities.

For retry, preserve the CLI state file with the same server/index/mapping identity. A durably accepted item is skipped on resume; a changed mapping fails closed. An acceptance response lost before the CLI records it creates an unavoidable distributed uncertainty window. Retain the submitted logical key in protected job state. Reconcile the outcome through authorized application readback, such as a query for a unique fixture term, and the available operational evidence. A same-key retry can still publish another index generation. Source-store versions and index generations are likewise separate publications; a multi-service workflow requires reconciliation after a partial failure.

## Deployment handoff

The application team supplies schema, analyzer/term-hash compatibility, stable logical keys, request/response expectations and error handling. The platform team supplies network routes, TLS, trust proxies, runtime versions, storage, backup, monitoring and secret custody. The security team supplies subject binding, selected index/source policies, denial tests and audit retention. A successful local smoke demonstrates only the profile it ran; OIDC/SAML provider patterns remain reference configurations until exercised with a named provider.

**Evidence trail:** public kernel facade, local-indexer CLI and V2 state code/tests, backend raw-source and source-key routes, document-server authorization, deployment packaging. **Owner and review point:** integration owner; refresh after any route, resume-state, analyzer, token, or artifact-version change.

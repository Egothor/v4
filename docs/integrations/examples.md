# Choose a runnable integration example

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Developer guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

| Goal | Entry point | State and authority |
| --- | --- | --- |
| Build and reopen an embedded index | `guidance-examples index-keyed-exact` | Local persistent kernel, no server identity layer |
| Exercise phrase/proximity or deletion | `guidance-examples search-phrase`, `search-proximity`, `document-key-lifecycle` | Local example fixtures and kernel contracts |
| Index local text directly | `egothor-local-indexer --target local-directory` | Operator-owned target directory, no backend audit |
| Upload raw sources to an index | `egothor-local-indexer --target server` | Backend authentication, extraction, audit, and target policy |
| Exercise source-store to search-card path | `document-server-demo-smoke.mjs --run` | Disposable backend, document server, gateway, and synthetic documentation corpus |

The [first persistent index tutorial](../kernel/first-index.md) includes an observed Java command and output. The [local indexer guide](local-indexer.md) includes a dry run and direct-build evidence. The [deployment guide](../search-server/deployment.md) includes the observed smoke plan and successful local result. These are independent workflows. A passing example shows that its fixture and environment work; it does not establish a general throughput, ranking, or regulated-deployment guarantee.

With JDK 25 from the repository root, run `./gradlew -q :guidance-examples:run --args='catalog'`. Each entry has a stable example ID in source and its own expected phase markers. Use a fresh index path when a command creates persistent state. For server workflows, first inspect the backend capability and policy profile, then use an authorized credential. Do not copy bootstrap secrets into shell history or adapt a prepared-document demo stream as though it were the raw-source operator indexer.

The current-checkout document-server smoke exercises a default-domain path aligned with the bounded 0.1.0 release scope, using synthetic repository documentation. Its observed run stored and indexed 133 sources, found 10 hits for its bounded verification query, and returned 10 `MATERIALIZED` result cards. The helper also reported `unavailableFieldCount=60` and `noProjectionCount=10` for fields not projected in the test. These are a particular fixture's observed counts, not a guarantee for other documents. The smoke runs with its own disposable state; it should not be pointed at an operational installation. It did not configure external identity; a separate local browser login and search walkthrough produced the screenshots in the Web Client Part.

For integration testing, preserve the distinction between *API acceptance* and *search visibility*: after a server upload, confirm the index is open, the caller has search authority, the request returns a safe status, and a query finds an expected synthetic term. For source-backed cards, inspect `MATERIALIZED`, `NO_PROJECTION`, or `UNAVAILABLE` explicitly. A card status does not authorize direct retrieval of source bytes. Reuse deterministic synthetic fixtures and a fresh isolated state root; avoid production data in demonstrations.

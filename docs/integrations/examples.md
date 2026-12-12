# Choose a runnable integration example

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Developer guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

| Goal and guide | Entry point | What you should see with the guide's fixture | State and authority |
| --- | --- | --- | --- |
| [Build and reopen an embedded index](../kernel/first-index.md#run-the-supported-example) | `guidance-examples index-keyed-exact` | `reopen-generation=1` and one exact hit for `quick`. | Local persistent kernel |
| [Try phrase and proximity queries](../kernel/phrase-and-proximity-execution.md#run-the-shipped-phrase-and-proximity-examples) | `guidance-examples search-phrase`, `search-proximity` | One hit for the phrase and two for the proximity query. | Local example fixtures |
| [Delete and update by key](../kernel/document-key-lifecycle.md) | `guidance-examples document-key-lifecycle` | `phase=post-delete-verify` and zero exact hits for `deletetoken`. | Local example fixtures |
| [Index local text directly](local-indexer.md#build-a-direct-local-index) | `egothor-local-indexer --target local-directory` | One selected text file and a new local index directory after the live run. | Operator-owned target directory |
| [Upload raw sources and resume](local-indexer-server-upload.md) | `egothor-local-indexer --target server` | A local `ACCEPTED` entry for `a.txt` after the interruption and independent search readback for `cedar`. | Backend authentication, extraction, audit and target policy |
| [Exercise the source-to-search-card path](../search-server/deployment.md#run-the-isolated-functional-smoke) | `document-server-demo-smoke.mjs --run` | `K11m6 document-server-enabled smoke PASS` and materialized cards in the verification query. | Disposable backend, document server, gateway and synthetic documentation corpus |

A passing example establishes the observed behavior for its fixture and environment. Throughput, ranking and regulated deployment require their own evidence.

With JDK 25 from the repository root, run `./gradlew -q :guidance-examples:run --args='catalog'`. Each entry has a stable example ID in source and its own expected phase markers. Use a fresh index path when a command creates persistent state. For server workflows, first inspect the backend capability and policy profile, then use an authorized credential. Do not copy bootstrap secrets into shell history or adapt a prepared-document demo stream as though it were the raw-source operator indexer.

The deployment packaging originally documented this smoke as local release validation for the bounded default-domain flow in EGOTHOR 0.1.0. [Historical packaging README](https://github.com/Egothor/v4/blob/13af14011618de8d2c2cc07b9ca7a8d32f52c19e/packaging/deployments/README.md#L111-L118)

The [product scope](../status.md) identifies this manual as EGOTHOR v4 0.9.0. Gradle-built distributions can still carry the project artifact version `0.1.0` in their filenames. Run the default-domain Compose smoke only with disposable state. See the [deployment guide](../search-server/deployment.md#run-the-isolated-functional-smoke) for the recorded run and its profile adjustments.

The recorded run stored and indexed 133 synthetic documentation sources, found 10 hits for its bounded verification query, and returned 10 `MATERIALIZED` result cards. The helper also reported `unavailableFieldCount=60` and `noProjectionCount=10` for fields not projected in the test. The browser screenshots come from a separate local sign-in and search walkthrough. External identity requires its own [provider acceptance procedure](../search-server/external-provider-acceptance.md).

For integration testing, preserve the distinction between *API acceptance* and *search visibility*: after a server upload, confirm the index is open, the caller has search authority, the request returns a safe status, and a query finds an expected synthetic term. For source-backed cards, inspect `MATERIALIZED`, `NO_PROJECTION`, or `UNAVAILABLE` explicitly. A card status does not authorize direct retrieval of source bytes. Reuse deterministic synthetic fixtures and a fresh isolated state root; avoid production data in demonstrations.

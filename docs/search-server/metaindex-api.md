# Metaindex administration and federated search

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

A **metaindex** is a catalog definition that names physical indexes and assigns each a positive weight. It does not own another posting index, copy documents, or change the authority of its members. The server selects currently authorized members for each request. Consequently, two subjects can submit the same query to the same group and receive different result sets. A group can be administered without being searchable: a search requires at least one currently eligible member.

The routes in this chapter are registered only when their corresponding services are configured. The administrative family requires `metaIndexAdministration`; search-target discovery requires `metaIndexSelection`; federated search requires `metaIndexSearch`. An unavailable route in a deployment is not evidence that a group does or does not exist.

## The two boundaries

```mermaid
flowchart TB
    A[Manager: group and member authority] --> D[Metaindex catalog]
    U[Authenticated searcher] --> S[Eligible member selection]
    D --> S
    S --> B[Physical branch searches]
    B --> M[Bounded weighted merge]
    M --> V[Authority and source recheck]
    V --> R[Safe global result page]
```

*Figure 1. Definition management and search execution are separate authority paths.* A manager sees only memberships for which the current subject also has physical-index management authority; the view omits hidden members **and their count**. Search selection performs current per-member policy checks, including conflict-of-interest state. Read-only discovery and definition views do not reserve a conflict assignment; search execution and targeted membership mutations can. The server buffers the result page and rechecks authority and source generations before releasing it. These checks do not constitute a transaction across independent authority stores and network delivery.

!!! note "Check authority for the action"

    Treat the management view as a filtered list and use it to identify individual members for targeted edits. Search uses the members eligible for the current request. For a conflict-protected membership edit, verify both the management grants and a usable browser-session binding. The [browser administration walkthrough](../web-client/metaindex-administration.md) shows the workflow with separate manager and searcher accounts.

## Administer a definition

Administrative calls accept a browser session or API-key bearer credential. `META_INDEX_MANAGE` is necessary for the family. Definition updates, membership changes, and deletion also require the owner, or `SERVER_ADMIN` together with `META_INDEX_MANAGE`. Each membership mutation additionally requires current `INDEX_MANAGE` authority on the named physical index. Denial, unknown identity, stale revision, invalid incarnation, and invalid membership are intentionally collapsed to `404 META_INDEX_UNAVAILABLE` after authentication. Treat that response as a failed operation; do not infer existence or which condition failed.

A definition contains at most **64 physical members**. For a member with conflict-of-interest policy enabled, add, weight update, and removal call the physical-management conflict selector and can reserve its conflict group in the current **browser session**. A mutation can therefore fail if no usable browser binding exists or if the session has an incompatible assignment, even when `INDEX_MANAGE` would otherwise allow it. `GET` list, detail, and eligible-index inventory are read-only and do not reserve an assignment. Plan administrative membership edits with that session effect in mind; an API-key bearer credential alone does not provide a browser binding for a protected member.

### List definitions

`GET /v1/admin/metaindexes` returns `200` with `{"metaIndexes":[...]}` for definitions the caller may manage. A group view has `id`, `incarnationId`, `name`, `description`, `revision`, `prefetchPages`, and `members`. Each visible member has `physicalIndexId`, `displayName`, and a canonical decimal-string `weight`. Hidden memberships are not represented. A caller must not use this filtered array as the complete membership set for a replacement operation.

### Find eligible physical indexes

`GET /v1/admin/metaindexes/eligible-indexes` returns `200` with `{"indexes":[{"indexId":"...","displayName":"..."}]}`. Candidates require current physical-index management authority. Ineligible protected or conflicting candidates are omitted. This is a safe **membership picker**, not a search-target list.

### Create an empty definition

`POST /v1/admin/metaindexes` creates an **empty** definition and returns `201` with its group view. Supply `id` (at most 64 characters) and `name` (at most 256); optional `description` is at most 1,024 characters. Optional `prefetchPages` is an integer from 1 to 10 and defaults to 1. The authenticated creator becomes the definition owner. Creation does not create, open, or populate a physical index.

```http
POST /v1/admin/metaindexes HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_API_KEY>
Content-Type: application/json

{"id":"research","name":"Research corpus","prefetchPages":2}
```

This is a **request template**, not a captured service transcript. On success, use the returned `revision` and `incarnationId` in the next mutation; do not invent an incarnation identifier or assume a revision after a concurrent edit.

### Read one definition

`GET /v1/admin/metaindexes/{metaIndexId}` returns `200` with the same safe, partial group view. It is the read step before a targeted edit. `404` does not distinguish an absent definition from a denied or hidden one.

### Edit display properties

`PUT /v1/admin/metaindexes/{metaIndexId}` changes display properties and `prefetchPages` only. Supply the `revision` and `incarnationId` from a current GET, plus `name`; `description` and `prefetchPages` are optional in the request, with handler defaults of empty text and 1 respectively. If preserving current optional values matters, send them explicitly. The response is `200` with the updated partial view. This route does **not** replace membership; hidden members remain in the catalog.

### Add one member

`POST /v1/admin/metaindexes/{metaIndexId}/members` adds one physical member. Supply `revision`, `incarnationId`, `physicalIndexId`, and a positive decimal-string `weight` from `0.000001` through `1000000`, with at most six fractional digits. The service validates the physical target and the caller's current `INDEX_MANAGE` authority. Returns `200` with the updated safe group view. A duplicate member is rejected through the closed unavailable response.

```http
POST /v1/admin/metaindexes/research/members HTTP/1.1
Authorization: Bearer <REDACTED_ADMIN_API_KEY>
Content-Type: application/json

{"revision":<REVISION_FROM_GET>,"incarnationId":"<INCARNATION_FROM_GET>","physicalIndexId":"idx-research-a","weight":"1.5"}
```

The angle-bracketed values are **placeholders**. Replace the numeric revision with a JSON number, not a quoted string. A second member addition needs the *new* revision returned by the first call or a fresh GET.

### Change one member weight

`PUT /v1/admin/metaindexes/{metaIndexId}/members` changes the weight of exactly one existing physical member. The body uses the same four fields as the add request. Returns `200` with an updated safe view. It does not alter any other membership. Current physical-index management authority is checked again.

### Remove one member

`DELETE /v1/admin/metaindexes/{metaIndexId}/members` removes one member using JSON `revision`, `incarnationId`, and `physicalIndexId`. Returns `200` with an updated safe view. The physical index and its documents remain intact. This is a body-bearing DELETE; clients and proxies must preserve its JSON body.

### Delete the definition

`DELETE /v1/admin/metaindexes/{metaIndexId}` deletes **only the definition**. Send `revision`, `incarnationId`, and `"confirmDefinitionOnly":true` in the JSON body. Success is `204` with no body. Physical indexes, their documents, and their separate lifecycle remain intact. An empty-body DELETE is not a valid substitute.

All edits use optimistic concurrency. If an edit returns the closed `404`, reauthenticate as appropriate, GET the definition again, and reconcile the requested single-field or single-member change with the current view. Do not retry an old revision blindly. If a hidden member might be involved, the partial view cannot resolve that fact; use an authorized manager rather than attempting a full membership rewrite.

## Discover and search

### Discover search targets

`GET /v1/search-targets` returns `200` with `targets`, each containing `kind` (`META_INDEX` or `PHYSICAL_INDEX`), `id`, and `label`. A metaindex appears when it has at least one eligible member and every member eligible for this search has an open runtime handle on this node. Its member IDs, weights, and excluded-member count remain hidden. A physical target requires direct-search delegation, current physical search authority and an open runtime handle. An empty array is valid. `401` means authentication is required. Target discovery neither opens an index nor reserves a conflict class, so a later execution can legitimately fail or select a different eligible subset.

### Search a named group

`POST /v1/search` requires `metaIndexId` (at most 64 characters) and a nonblank `query` (at most 16,384 characters). Optional `defaultField` is at most 96 characters. `offset` is zero-based and defaults to 0; `limit` defaults to 10 and the OpenAPI ceiling is 100. Effective HTTP and search-service limits may be lower, including a bound on `offset + limit`. Optional `pageToken` is an opaque string of at most 64 characters. The handler rejects unsupported request fields: clients cannot supply physical member IDs, weights, ACLs, document-server tokens, or a direct-search delegation flag here.

```http
POST /v1/search HTTP/1.1
Authorization: Bearer <REDACTED_SEARCH_API_KEY>
Content-Type: application/json

{"metaIndexId":"research","query":"blue oak","offset":0,"limit":10}
```

This is an **illustrative request template**. Success is `200` with `requestId`, `correlationId`, `metaIndexId`, `label`, `offset`, `limit`, `returnedCount`, `totalCountDisclosure`, `paginationMode`, `postcommitAuditWarning`, and `hits`. `totalCountDisclosure` is always `NOT_DISCLOSED` on this route; a missing total is not zero. Each hit has an absolute, one-based `rank`, finite weighted `score`, safe `fallbackText`, and `displayMetadata`. `documentKeyMarker: "DOCUMENT_KEY_PRESENT"` may be present; it is a presence marker, not the key. Physical source IDs, hidden members, per-source counts, and raw document bodies are absent.

For source \(i\), let \(s_i(h)\) be a local candidate score for hit \(h\) and \(w_i\) its configured positive weight. The merge orders candidates by

\[
  S_i(h) = \operatorname{double}(w_i)\,s_i(h).
\]

The multiplication must produce a finite `double`; otherwise the entire selected search fails. Equal weighted scores are ordered by physical source ID and then local candidate rank, giving a deterministic order for a fixed set of source batches. The server retains a bounded top window, not all matches. Weighting adjusts ranking **among authorized selected branches**; it does not grant access or normalize unrelated scoring distributions. A failed selected branch invalidates the entire response rather than publishing a partial merge. The selected physical indexes each contribute their own captured source generation; this is not a single atomic cross-index snapshot.

```mermaid
stateDiagram-v2
    [*] --> First: search without token
    First --> Independent: no cache admission
    First --> Cached: browser cache admitted
    Independent --> First: next offset is a new search
    Cached --> Cached: same query and validated window
    Cached --> Expanded: page beyond retained window
    Expanded --> Cached: same sources, new token
    Expanded --> Stale: changed source or failed expansion
    Cached --> Stale: expired, changed, or evicted token
    Stale --> First: restart at offset 0
```

*Figure 2. Federated pagination states.* `CACHED` is available only when an initial `offset: 0` browser-session search admits detached candidate evidence. Admission is bounded by one entry per browser binding, 128 entries and 32 MiB for the server cache, 256 KiB estimated per entry, and an absolute two-minute lifetime capped by browser-session expiry. It stores no open reader or materialized document data. API-key searches and searches without a browser binding use `INDEPENDENT` pagination. A later `INDEPENDENT` offset is a new search, so index changes can move results between pages.

For a `CACHED` response, submit the returned `pageToken` with the **same** group ID, query text, and default field in the same browser session. The server revalidates current authorization, group membership, physical source identity, and source generations before disclosure. If the requested page exceeds the prefetched candidate window, it may execute a larger search and issue a **replacement token** after checking that the selected sources and generations still match. Use the latest returned token; an older token may be stale. Changes, expiry, eviction, or a mismatched request produce `409 STALE_SEARCH_WINDOW` for an authenticated request, without partial hits. A revoked browser session fails authentication first and normally receives `401 UNAUTHENTICATED`. Restart at offset 0 after a stale-window response; do not attempt to decode or share the token. `prefetchPages` controls the initial retained window, bounded by the effective public maximum; it is not a promise that every later page will be cached without expansion.

## Failure handling and audit

- `400`: malformed JSON or unsupported request shape.
- `401`: missing or invalid authentication.
- `404 META_INDEX_UNAVAILABLE`: unknown, hidden, or currently unusable search group; administrative calls also collapse stale and denied edits here.
- `409 STALE_SEARCH_WINDOW`: cached token cannot safely continue. Restart the query at offset 0.
- `422 SEARCH_WINDOW_INVALID` or another closed query error: request outside supported window or query contract. Reduce the window or correct the query; do not retry unchanged.
- `500 SEARCH_FAILED`: a selected branch, deadline, audit prerequisite, response-size guard, or final disclosure check prevented a complete safe page. No partial hits are released.

Federated search requires a durable audit sink before execution. The response is byte-bounded to 256 KiB. `postcommitAuditWarning: true` means a postcommit audit append failed after the result was constructed; the client should preserve request and correlation IDs for an operator, without logging raw query text or credentials. A successful response is still subject to the final authority and generation check immediately before transport release. Audit and authority stores have no shared transaction with the network, so an assessor must include this residual race in the deployment's risk evaluation.

**Implementation trail:** bundled `egothor-t16-openapi.yaml`; `EgothorHttpApi`, `MetaIndexAdministrationHttpFacade`, `MetaIndexSearchHttpFacade`, `MetaIndexAdministrationService`, `MetaIndexSelectionService`, `FederatedSearchCoordinator`, `WeightedFederatedMerge`, and `FederatedCandidateCache`. The request examples above are source-checked templates; they are not claimed as a performed multi-subject service run.

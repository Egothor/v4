# Pipeline registry and binding HTTP routes

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--reference">API reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-shield-account-outline:</span> Administrators</span>
</div>

The pipeline registry is a **global control-plane catalog**. A template is a versioned descriptor assembled from registered component IDs, not uploaded Java code. An index binds an **index-local snapshot** of a specific active template version. Global template state changes do not rewrite an existing bound snapshot, and binding does not reindex documents. The routes below are registered in the current HTTP server; they require authenticated transport credentials. They are separate from physical-index creation and from the public Java analyzer API.

## Authority and execution boundary

Global discovery and simulation are available to subjects with one of the server identity permissions `SERVER_ADMIN`, `SECURITY_ADMIN`, `PIPELINE_MANAGE`, `INDEX_CREATE`, or `INDEX_CONFIGURE_PIPELINE`. Creation, draft update, state transitions, and component simulation-policy changes require `SERVER_ADMIN` or `PIPELINE_MANAGE`. These are **identity permissions** for the global registry. Binding also requires current target-index `INDEX_CONFIGURE_PIPELINE` authorization under index security policy; a global pipeline permission alone cannot authorize an index mutation. A protected target can additionally require a valid browser conflict binding and reservation. The route checks target authority **before** exposing template details.

```mermaid
flowchart TB
    M[Global pipeline manager] --> T[Versioned template registry]
    T -->|ACTIVE version and matching fingerprint| B[Index binding request]
    I[Index configuration authority] --> B
    B --> V[Compatibility validation]
    V --> S[Index-local snapshot publication]
    S --> K[Later indexing and query binding]
```

*Figure 1. Global catalog and index-local configuration have separate authority and publication boundaries.* A client cannot bind a template merely by knowing its ID. The server requires the named version and descriptor fingerprint, verifies current usability, checks the index target, and validates kernel compatibility before publishing index-local configuration. A template change does not retroactively alter the snapshot already stored in the index.

## Discover supported components and templates

### Component inventory

`GET /v1/pipelines/components` returns `200` with `status: "SUCCESS"` and `components`. A component summary includes `componentId`, `kind`, `behaviorVersion`, `allowedOptionIds`, `descriptorFingerprint`, `deprecated`, `disabled`, and `simulationPolicy` (`ALLOWED` or `PROHIBITED`). The current default registry has the `plain-text` tokenizer and `lowercase` token filter. Do not infer the presence of character filters, normalizers, stemmers, arbitrary options, or external providers from the descriptor schema: use the **returned inventory** as the admission list.

### Template inventory and detail

`GET /v1/pipelines/templates` returns `200` with `status: "SUCCESS"` and `templates`. Each summary includes `templateId`, `displayName`, `description`, latest `version`, `state`, `descriptorFingerprint`, `analyzerId`, `componentIds`, and `usableForNewBinding`. Inventory summaries omit the descriptor. `GET /v1/pipelines/templates/{templateId}` returns `200` with a `template` detail for the **latest** version. Its `descriptor` is a safe projection containing `analyzerName`, `tokenizerComponentId`, `tokenFilterComponentIds`, `languageTag`, `caseFolding`, and `stemming`; it is not a full round-trip copy of every stored descriptor field. The `descriptorFingerprint` identifies the full canonical descriptor. An unknown or denied detail is a closed `404`.

The built-in `plain-text-default` template is a useful starting point for the standard plain-text preset. Read its current version and fingerprint from the deployed server before binding; never hard-code a fingerprint from another installation or documentation example.

## Create and evolve a template

### Create a draft

`POST /v1/pipelines/templates` accepts `templateId`, `displayName`, optional `description`, and a `descriptor` object. Success is `201` with `status: "CREATED"` and a template detail in state `DRAFT`, version 1. `templateId` is 3–64 characters, starts with a lowercase ASCII letter, and thereafter uses lowercase letters, digits, or hyphens. The transport caps `displayName` at 256 characters and `description` at 512. The registry admits at most 256 templates and persists bounded descriptor data.

The descriptor requires `analyzerName` and `tokenizerComponentId`. Optional ordered lists are `charFilterComponentIds`, `tokenFilterComponentIds`, and `normalizerComponentIds`. Other accepted descriptor fields include `languageTag` (default `und`), `caseFolding` and `stemming` (both default `NONE`), logical `stopwordsRef`, `synonymsRef`, `charMapRef`, and string-valued `componentOptions`. Each component ID must exist in the current registry with the correct kind. The current built-in public analyzer path supports `plain-text` and the optional `lowercase` token filter. A `caseFolding` or `stemming` string, or a logical resource reference, **does not by itself activate a runtime transformation**. Verify the actual registered component and index projection behavior before claiming a linguistic effect. The reported `analyzerId` is derived from the supported public analyzer profile; the separate `descriptorFingerprint` covers the canonical full descriptor. Use the latter when binding the exact version.

```http
POST /v1/pipelines/templates HTTP/1.1
Authorization: Bearer <REDACTED_PIPELINE_ADMIN_KEY>
Content-Type: application/json

{"templateId":"research-text","displayName":"Research text","descriptor":{"analyzerName":"research-text","tokenizerComponentId":"plain-text","tokenFilterComponentIds":["lowercase"],"languageTag":"und"}}
```

This is a **request template**, not a captured live transcript. A successful response reports `DRAFT`; it is not yet usable for a new index binding. The server rejects duplicate JSON keys, malformed descriptors, unsupported components and options, and execution-bearing fields such as `className`, `script`, `jar`, `serviceLoader`, URLs, or filesystem paths. Logical references must be bounded and cannot be absolute paths, URLs, traversal paths, or secret material. A request cannot install code through this API.

### Update the draft

`POST /v1/pipelines/templates:update` requires `templateId`, positive `version`, and a replacement `descriptor`. It updates **only a DRAFT version** and returns `200` with `status: "UPDATED"`, its new descriptor fingerprint, and detail. The current HTTP surface has no route to create a further draft version of an existing template or to delete a draft; do not assume that the internal registry service's wider operations are public HTTP capabilities. Read the resulting fingerprint before activation or binding.

### Transition its state

`POST /v1/pipelines/templates:activate`, `POST /v1/pipelines/templates:deprecate`, and `POST /v1/pipelines/templates:disable` each accept `{"templateId":"research-text","version":1}`. Success is `200` with `status: "UPDATED"` and a template detail. The implemented transition graph is:

```mermaid
stateDiagram-v2
    [*] --> DRAFT: create
    DRAFT --> ACTIVE: activate
    ACTIVE --> DEPRECATED: deprecate
    ACTIVE --> DISABLED: disable
    DEPRECATED --> DISABLED: disable
```

*Figure 2. Supported template-version state transitions.* Only `ACTIVE` can be newly bound. `DEPRECATED` remains a recorded version but is not accepted for a new binding; `DISABLED` is also rejected. Existing index-local snapshots are not automatically removed by deprecation or disablement. A rejected transition returns a closed `422` response rather than silently changing the state.

## Bind an active version to an index

`POST /v1/indexes/{indexId}/pipeline:bind-template` requires JSON `templateId`, positive `version`, and the exact `descriptorFingerprint` returned for that version. It succeeds with `200`, `status: "BOUND_PIPELINE"`, `indexId`, and the resulting index `state`. The route checks physical-index configuration authority first, including its conflict gate; then it checks global template-use permission, version, fingerprint, and `ACTIVE` state. It publishes a detached snapshot in index-local configuration while preserving the index's current field descriptors. The lifecycle service rejects a change that would alter the resident kernel's compatibility metadata instead of silently reinterpreting existing postings. Its `PIPELINE_REQUIRES_REINDEX` validation/audit marker is **not** an HTTP error code; the route returns a closed `404 PIPELINE_BINDING_UNAVAILABLE` for that compatibility failure.

The current HTTP index-creation route supports the `STANDARD_PLAIN_TEXT_V1` preset, whose `body` field is bound to the `plain-text-default` analyzer snapshot. The `research-text` template created above has a different `analyzerName` and therefore a different analyzer identity. **Do not attempt to bind that illustrative custom template to a standard-preset index**: the compatibility check rejects it. For the supported HTTP-created index, read the active `plain-text-default` detail and use its current version and fingerprint. A custom template can be managed and previewed through HTTP, but this chapter does not claim that the standard-preset index can be switched to its analyzer through this binding route.

```http
POST /v1/indexes/idx-research-a/pipeline:bind-template HTTP/1.1
Authorization: Bearer <REDACTED_INDEX_ADMIN_KEY>
Content-Type: application/json

{"templateId":"plain-text-default","version":1,"descriptorFingerprint":"<FINGERPRINT_FROM_PLAIN_TEXT_DEFAULT_DETAIL>"}
```

This is a **request template** for an index created with the standard HTTP preset. Replace the placeholder with the actual `sha256:` fingerprint of the active built-in version. A syntactically valid request can still fail because the target is hidden, the subject lacks index configuration authority, the template is not active, the fingerprint is stale, or the index-local configuration would be incompatible. A hidden target yields `404 INDEX_UNAVAILABLE`; denied or missing template information is not disclosed through that denial. An accepted binding is a configuration publication, not evidence that old documents were reprocessed. An intended analyzer change requires a compatible creation and controlled reindex path; the current standard HTTP preset does not provide a generic custom-analyzer creation route.

## Preview bounded caller input

`POST /v1/pipelines/templates/{templateId}:simulate` accepts `{"input":"Alpha BETA"}` and chooses the template's **latest** version, provided it is not disabled; DRAFT and DEPRECATED versions can still be previewed. `POST /v1/pipelines/descriptors:simulate` accepts `input` plus a code-free `descriptor` object, without creating a template. Both return `200` with `status: "SIMULATED"`, `descriptorFingerprint`, `tokenCount`, `truncated`, `diagnosticCount`, `tokens`, and `diagnostics`. Each preview token has `token`, `startOffset`, `endOffset`, and `kind: "TERM"`. Transport input is limited to 4,096 characters, and the simulator also limits its trimmed input to 4,096 UTF-8 bytes. The result retains at most 100 token previews; the response schema allows at most 16 diagnostics, while the current simulator emits at most one. Offsets are UTF-16 indices in the **trimmed** sample string.

**Interpret this endpoint narrowly.** Its current implementation validates the descriptor, splits the sample at Java whitespace boundaries, and lowercases a preview token only when the descriptor lists `lowercase`. It does **not** run the complete production extraction, tokenizer, field projection, or persistent indexing path. In particular, it is not an index/query compatibility test and cannot prove that a bound index will emit identical terms or positions. For such evidence, use an actual small indexing and reopen query with the intended field schema and analyzer identity.

For `"Alpha BETA"` and a descriptor containing `lowercase`, the current preview algorithm yields `alpha` at offsets `[0,5)` and `beta` at `[6,10)`, with `tokenCount: 2` and `truncated: false`. This is a **calculated simulator example**, not a captured HTTP response or a promise about the production tokenizer.

`POST /v1/pipelines/components:update-simulation-policy` accepts `componentId` and `simulationPolicy` (`ALLOWED` or `PROHIBITED`) and returns `200` with `status: "UPDATED"` and the component summary. A descriptor using a prohibited component receives a closed `422` simulation outcome with no token preview. This policy gates **preview disclosure**; it does not turn the component into executable code or automatically unbind an existing index snapshot. The audit event records safe identifiers, fingerprint, counts, and outcome; it does not record the sample input text or preview tokens.

## Failures and operating sequence

An unauthenticated request receives `401`. A denied global registry operation or hidden template receives a non-disclosing `404`; invalid or rejected template lifecycle and simulation requests produce `422`. Malformed JSON or forbidden descriptor fields can produce `400`. For binding, a denied physical target is hidden as `404 INDEX_UNAVAILABLE`; a hidden or missing template is `404 HIDDEN`; an existing but non-`ACTIVE` version or fingerprint mismatch is `422 DESCRIPTOR_REJECTED`; and an index-local compatibility failure is closed `404 PIPELINE_BINDING_UNAVAILABLE`. Preserve the response's `requestId` and `correlationId` for audit diagnosis, but do not log bearer credentials, simulation input, or descriptor references that contain sensitive business names.

For **template administration**, list components; prepare a descriptor using only admitted IDs; create a draft; optionally run a bounded preview and verify its limits; activate the validated version; then GET its detail and record the returned fingerprint. For **binding a current HTTP-created standard index**, GET the active `plain-text-default` detail, authorize the target index, bind that exact compatible version, and verify behavior with representative indexed documents. Re-read state after each mutation rather than assuming a previous response remains current. A different analyzer identity requires a separate compatible index-creation and reindex path; the current standard HTTP preset and binding route do not migrate postings or provide that general path.

**Implementation trail:** `EgothorHttpApi` pipeline route registration, `ServiceBackedHttpApplicationFacade`, `PipelineAdministrationService`, `PipelineAuthorizationService`, `PipelineRegistryService`, `PipelineComponentRegistry`, `PipelineDescriptor`, `IndexLifecycleService`, bundled OpenAPI, and pipeline HTTP tests. Request blocks above are source-checked templates; a live multi-subject operating transcript remains a separate D4 deliverable.

# Source-object security and disclosure

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The document server protects a **source object or version** identified by domain and source key. The search backend protects a **target index** and its query/mutation operations. A caller may be allowed to read one while denied the other. The source server verifies a short-lived domain/operation-scoped token against public verification material exported by the backend, then evaluates durable object labels and audit requirements. The backend separately evaluates index policy before indexing or search. A kernel posting cursor has no user clearance and performs neither decision.

```mermaid
flowchart LR
    C[Caller] -->|backend credential| B[Backend index authorization]
    C -->|source token| D[Document server token validation]
    D --> O[Source-object BLP/Biba and audit]
    O --> P[(Sealed source payload)]
    B --> K[(Target kernel index)]
    B -->|internal source request| D
```

*Figure 1 — Two protected objects and two decision points.* A successful source read does not grant target-index mutation. A successful target-index permission does not permit arbitrary source retrieval. The diagram does not depict every authentication or network check.

## The shared evaluator's rules

Let \(C_s\) and \(C_o\) be resolved confidentiality ranks of subject and object, \(I_s\) and \(I_o\) resolved integrity ranks, and \(C_m\) the validated classification rank of source material presented for a write. Let \(A_s\) be the subject's active compartments and \(R_o\) the object's required compartments. Enabled `REQUIRE_ALL` compartments require \(R_o\subseteq A_s\). An unresolved required label or malformed context denies. Disabled policies do not impose their rank rule; a deployment must not infer that a policy is enabled merely because its enum has a default value.

| Policy rule when enabled | Allow condition | Typical denial |
| --- | --- | --- |
| BLP `NO_READ_UP` | \(C_s\ge C_o\) and required compartments present | Subject cannot read a higher classified object. |
| BLP `SAME_LEVEL_READ` | \(C_s=C_o\) and required compartments present | Different confidentiality rank. |
| BLP `NO_WRITE_DOWN` | \(C_m\) exists and \(C_m\le C_o\), with resolved labels and compartments | Unclassified source evidence or source classified above target object. |
| BLP `SAME_LEVEL_WRITE` | \(C_s=C_o\), with compartments | Different confidentiality rank. |
| Biba `NO_READ_DOWN` | \(I_s\le I_o\) | Higher-integrity subject reads lower-integrity object. |
| Biba `SAME_LEVEL_READ` | \(I_s=I_o\) | Different integrity rank. |
| Biba `NO_WRITE_UP` | \(I_s\ge I_o\) | Lower-integrity subject writes higher-integrity object. |
| Biba `SAME_LEVEL_WRITE` | \(I_s=I_o\) | Different integrity rank. |

`READ_DISABLED`, `WRITE_DISABLED`, `TRUSTED_WRITE_ONLY`, and `READ_UNRESTRICTED` are explicit variants with their named behavior. A Biba write policy can additionally require a trusted ingest context and at least one configured ingest trust profile. A `NO_WRITE_DOWN` check uses **source-material classification** \(C_m\), not simply the session's maximum clearance; treating those as identical would misstate the implemented evaluator. The evaluator's Boolean rules are necessary for the policy decision, but source-token scope, object existence, lifecycle state, and audit outcome also matter at the document-server route.

## The current source-key route profile

The rules above describe the evaluator's vocabulary. The present `KappaSourceKeyDocumentServerRuntimeBridge` selects a **specific** regulated policy for the source-key HTTP routes:

| Policy axis | Selected route rule | Consequence |
| --- | --- | --- |
| Confidentiality read | BLP `NO_READ_UP` | The subject's active clearance rank must be at least the stored object's classification rank. |
| Confidentiality write | BLP `SAME_LEVEL_WRITE` | The accepted source classification and target object must pass the same-level write decision. |
| Compartments | `REQUIRE_ALL` | The subject must possess every compartment required by the stored object. |
| Integrity read | Biba `SAME_LEVEL_READ` | Subject and object integrity ranks must match; this is stricter than the alternative `NO_READ_DOWN` rule for unequal ranks. |
| Integrity write | Biba `SAME_LEVEL_WRITE` | Subject and object integrity ranks must match. |
| Index-from-source source decision | Read rule; the bridge's additional source-side mutation check is disabled | The document server authorizes source disclosure. The backend separately authorizes and publishes the target-index mutation. |

The current route derives a new object's durable item, item-version and file-version labels from verified token claims when storing. It does not accept a client-supplied JSON security label as object truth. A later version must retain the existing item's label; the storage path rejects an attempt to mutate that label as a side effect of version creation. The bridge constructs its stored label with conflict domain `NONE`; the source-key authorizer's subject context and shared evaluator perform the stated BLP/Biba checks, **not an independent conflict-of-interest decision at this source route**. A backend target index may have separate conflict policy.

### Which stored labels are evaluated?

`KappaDocumentServerOperationAuthorizer` checks durable labels by the operation's semantic target. When labels are required, a missing or malformed required label denies the operation; a client-provided source key, MIME type or result-card field cannot fill that gap.

| Source operation | Stored label scopes evaluated | Permission boundary |
| --- | --- | --- |
| Store a new item or create a version | Prospective item, item-version and every file-version target; existing item label must agree for a new version. | `DOCUMENT_STORE`, followed by write policy on each target before publication. |
| Read current or historical file | Selected item, item version and file version. | `DOCUMENT_READ_CURRENT` or `DOCUMENT_READ_HISTORICAL`, followed by read policy before payload transfer. |
| List versions | Item and **each** retained item version; no file-version label is required for listing. | `DOCUMENT_LIST_VERSIONS`, then per-version read policy. Disallowed versions can be omitted from an otherwise successful list. |
| Read safe metadata | Item label. | `DOCUMENT_READ_METADATA`; metadata has no authority to override the label. |
| Request a snippet or index current source | Selected item, item version and file version. | `DOCUMENT_READ_SNIPPET` or `DOCUMENT_INDEX_FROM_SOURCE`; the latter is source disclosure, not target-index write authority. |
| Materialize a result card | The selected stored target and the nested metadata and snippet paths. | `DOCUMENT_MATERIALIZE_RESULT`, `DOCUMENT_READ_METADATA` and `DOCUMENT_READ_SNIPPET` are all needed for the current materialization flow. |

Version listing is especially sensitive: the implementation first loads the retained version IDs and checks the item/version labels **for each version**. A denied version can be omitted; if no version is authorized and at least one was denied, the route hides the source with `404`. A structural label failure closes the list instead of returning a partial list. The configured response cap is applied **after** this authorization work, so it bounds returned IDs but not the time or intermediate memory spent on a large retained history. See [source identity and versions](source-identity-and-versions.md#work-and-storage-implications).

## Example decision trace

Suppose an enabled BLP object has rank 3 and requires compartment `A`. A session with clearance rank 4 and active `A` satisfies `NO_READ_UP`; the same session without `A` is denied even though its rank is high enough. For a `NO_WRITE_DOWN` write to that object, source-material rank 2 satisfies the rank rule, rank 4 fails, and absent source rank fails. Separately, if the object's integrity rank is 3 and the subject's is 2, `NO_WRITE_UP` denies the write. These are synthetic mathematical examples, not a recommended real label registry or proof that all configured routes permit the operation.

The route integration test gives a **concrete result for the selected profile**. It stores a synthetic source labeled `TOP_SECRET` rank 4, compartments `finance` and `legal`, and `HIGH` integrity rank 3. It then sends current-read requests with otherwise valid tokens:

| Read subject in the test | Deciding boundary | Observed HTTP result |
| --- | --- | ---: |
| `SECRET` rank 3, both compartments, `HIGH` integrity | BLP `NO_READ_UP` | `404` |
| `TOP_SECRET` rank 4, only `finance`, `HIGH` integrity | Required `legal` compartment absent | `404` |
| `TOP_SECRET` rank 4, both compartments, `STANDARD` integrity rank 2 | Biba `SAME_LEVEL_READ` | `404` |
| `TOP_SECRET` rank 4, both compartments, `HIGH` integrity, but only `DOCUMENT_READ_METADATA` permission | Token lacks `DOCUMENT_READ_CURRENT` | `401` |

The first three are object-policy denials: the response hides source existence and does not include source bytes or the source key. The last is a token-operation denial, before a successful source read. The in-process route tests exercise these decisions. An [isolated five-volume rehearsal](recovery-acceptance.md#observed-results-for-the-classified-witness) confirmed matching and denied subjects for both current and historical reads with fresh backend-issued tokens, before and after restoring the service.

## Audit and disclosure order

```mermaid
sequenceDiagram
    participant C as Route caller
    participant T as Token verifier
    participant K as Source-store operation
    participant A as Source audit JSONL
    participant S as Catalog and segment
    C->>T: Bearer token and bounded JSON
    T-->>K: Verified subject and operation scopes
    K->>S: Resolve source and existing labels for reads
    Note over K,S: New stores build prospective labels from verified claims
    K->>K: Evaluate operation permission and BLP/Biba
    alt Store or payload disclosure allowed
        K->>A: Record AUTHORIZED before mutation/disclosure
        A-->>K: Append result
        K->>S: Publish version or read selected payload
        K->>A: Record SUCCEEDED outcome
        K-->>C: Bounded result, if required audit succeeded
    else Denied source-object policy
        K->>A: Attempt safe DENIED audit
        K-->>C: Closed denial with path-specific audit outcome
    end
```

*Figure 2 — The store/read audit boundary.* The sequence is the source-key store/current-read pattern; version listing and metadata have operation-specific event paths. A new store constructs prospective labels from verified claims, whereas a read selects existing durable item/version/file labels. A missing or invalid bearer can be rejected at token verification before a source-object audit event exists. A denied store attempts a safe denial append but may still return `DENIED` if that append fails; do not assume every denied or malformed request produced a source audit record.

For source-key store, the operation records `AUTHORIZED` **before** writing a sealed segment and publishing the catalog. An unavailable precommit audit returns `503` without accepting the mutation; the route test confirms this when the audit parent is an ordinary file. After publication, a failed terminal success append is reported as `COMMITTED_WITH_AUDIT_WARNING` and HTTP `202`: the client must not blindly retry the store as if no version had been committed. For current/historical payload reads, a successful pre-disclosure audit precedes the payload read, and the operation withholds the payload when its required audit cannot be recorded. A hidden object-policy denial also attempts a safe denial event; audit failure can turn that into `503`.

The current source audit sink appends UTF-8 **JSON Lines** under a process-local lock. Its event schema includes operation, outcome and reason; actor and security-domain IDs; domain ID; optional opaque item/version/file IDs; byte and version counts; policy fingerprint; request ID; and correlation ID. It omits raw source keys, payload bytes and bearer tokens. The source JSONL file has **no previous-hash field or built-in tamper-evident chain verifier**. The backend audit has its own verifier; it does not authenticate this source log. The [external backup evidence procedure](backup-evidence.md) shows how a separate custodian can authenticate one captured prefix. The append operation does not itself call an explicit file or directory force after each event, so site-level durability, retention and integrity controls must be selected and tested for the target filesystem. These are material operating limits for regulated deployments, not evidence that the kernel or the document server has been certified.

Source keys, raw payload bytes, version IDs, object labels, and failure timing can themselves reveal information. A safe denial should not return the source bytes or storage path. Read and snippet operations need disclosure audit, and audit failure should fail closed where strict audit is required. Result cards are a separately authorized projection: `MATERIALIZED` denotes fields produced under that route's authority, while `NO_PROJECTION`, `DENIED`, and `UNAVAILABLE` must remain status information. The browser may show a fallback; it must not use a hidden source key to fetch more than its session permits.

## Administration checks

Before enabling a domain policy, record the label registry, subject binding, trusted token issuer, operation scopes, token lifetime, compartment normalization, strict-audit path, and fail-closed behavior. Use separate synthetic subjects to test each denied edge: missing compartment, unresolved rank, higher source classification on write, lower integrity on write, expired token, wrong domain, and unavailable verification material. Then verify backend target-index policy independently. The [operations guide](operations.md) provides the default-domain smoke path; it does not claim that these adversarial tests were all exercised in this documentation run.

**Evidence trail:** public `DocumentSecurityPolicyEvaluator`, BLP/Biba policy/value types, source-store operation authorizer, document-server route handlers and tests, backend token-issue/export services, and current implementation.

# Qualify a regulated deployment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-clipboard-check-outline:</span> Assessors</span>
</div>

The server's product controls are meaningful only in a **named profile**: executable and configuration digest, active index and source domains, session attributes, selected BLP/Biba rules, trusted proxy, provider bindings, key custody, audit failure policy, and filesystem. The reusable kernel does not make an index-policy decision. An assessor should record the actual protected object and operation for every test.

## Acceptance sequence

| Gate | Exercise on an isolated installation | Record and stop condition |
| --- | --- | --- |
| Installation | Build and install the current repository state using the documented configuration. | Record the actual commands and check that the services start and expose the expected API. |
| Network boundary | Verify TLS/certificate policy at the operator proxy; attempt direct backend access and forged `X-Egothor-*` identity headers. | Direct/forged requests must not yield an authenticated session. Record proxy and backend correlation. |
| Bootstrap and readiness | Start from an empty intended state root, initialize authority once, restart using the same keyring custody, inspect liveness and readiness. | A ready gateway alone is insufficient; record backend and document-server readiness separately. |
| Ingest/search | Create an authorized synthetic source and target index, index it, search after restart, and inspect its source result-card state. | Record exact HTTP status, closed result state, query, field/analyzer profile and generation. |
| Administration | Make one permitted label/ACL change and one denied change under separate subjects. | Record the resulting catalog state and audit outcome. UI confirmation alone is insufficient. |
| Denial and leakage | Apply the decision matrix below, including hidden existence and absent source-label cases. | Stop if a denied response reveals an index name, raw query, source key, parser text, or policy details outside the selected disclosure contract. |
| Audit failure | Fill or deny the dedicated audit target in a disposable test instance and exercise an operation requiring strict audit. | Record the closed operation outcome; do not corrupt a production audit path. |
| Recovery | Execute [source-store recovery](../document-store/backup-and-restore.md) and index/config/key restoration on a non-production copy. | Stop if query, source access, labels, or audit continuity differ from the inventory. |
| Load | Measure representative ingest, extraction, search, source materialization and gateway latency under a disclosed workload. | Set site-specific p95/p99, throughput, memory, disk, file-descriptor and RTO/RPO budgets from measured data. |

These are **acceptance tests to execute**, not claims that this documentation run completed them. The current local smoke only establishes its bounded default-domain path.

## Policy decision worksheet

Let \(c_s,c_o,c_x\) be active subject, index and source confidentiality ranks, and \(i_s,i_o\) the subject and index integrity ranks. Compartment checks, authentication, conflict state and ACL are **additional** gates. The table assumes the named rule is enabled; a passing row is not a complete authorization grant.

| Request | Selected rule and fixture | Expected policy-level result | Separate evidence to retain |
| --- | --- | --- | --- |
| Search a higher-classification index | `NO_READ_UP`, \(c_s<c_o\) | Deny before index disclosure. | HTTP status/body, index-hidden behavior, backend audit event. |
| Search same rank without required compartment | `REQUIRE_ALL`, \(C_o\nsubseteq C_s\) | Deny. | Active session compartment set and index policy fingerprint. |
| Index a higher-classification source into a lower-classification target using a separately integrated trusted context | `NO_WRITE_DOWN`, \(c_x>c_o\) | Deny. | Trusted source-label provenance and mutation/audit outcome. |
| Submit an ordinary HTTP ingest or source-to-index request | `NO_WRITE_DOWN`, no trusted \(c_x\) in the shipped handoff | Deny at target admission. | Request result and audit evidence for the missing trusted classification. |
| Read lower-integrity index from higher-integrity session | `NO_READ_DOWN`, \(i_s>i_o\) | Deny. | Active integrity and index label. |
| Write to higher-integrity index from lower-integrity session | `NO_WRITE_UP`, \(i_s<i_o\) | Deny. | Ingest trust/profile and mutation/audit outcome. |
| Read source object with wrong token scope or domain | Source-store permission policy | Deny independently of index search permission. | Document-server audit or closed denial state; no raw payload. |
| Attempt a second conflicting group | Enabled conflict class with prior different group assignment | Deny after label checks. | Session conflict state and backend audit without protected names. |

The [multi-subject policy witness](multi-subject-policy-witness.md) records executed read and write cases with three authenticated subjects. It covers BLP, Biba, conflict assignment, the absent-index control, rejection of unlabeled writes and search readback after accepted and denied writes.

The precise HTTP denial code can be `403` or a policy-selected hidden `404`; record the configured route contract rather than assuming one global value. A trusted write context or accepted authentication method can still deny a request that passes the rank inequalities. The [label-policy setup](label-policy-setup.md) gives route-specific configuration; this worksheet does not replace its schema or an executed multi-subject transcript.

```mermaid
sequenceDiagram
    participant C as Test client
    participant P as Trusted proxy
    participant B as Backend index policy
    participant D as Document server
    participant A as Separate audit stores
    C->>P: Authenticated search or mutation
    P->>B: Validated session evidence
    B->>B: State, authentication, BLP, Biba, conflict, grant
    B-->>C: Closed denial if any gate fails
    B->>D: Scoped source operation only if required
    D->>D: Domain, token and object policy
    B->>A: Backend outcome
    D->>A: Source disclosure outcome
```

*Figure 1 — Evidence-producing decision points.* The source-store operation is conditional. The two audit owners must not be collapsed into one apparent event; correlation identifies a workflow but does not erase their independent decisions.

For provider callback, local session, index access and revocation checks, use the [external sign-in acceptance guide](external-provider-acceptance.md).

## Record residual risk and sign-off

An acceptance record should list each control, implementation version, configuration, test fixture, expected result, observed result, reviewer, and unresolved deviation. Include term/frequency and access-pattern leakage, timing variation, host administrator access, backup/key exposure, audit-chain limitations, provider/session logout, and non-default-domain behavior as explicit residual-risk entries. A local audit hash chain is not external attestation; a protected term hash does not encrypt postings or prevent frequency inference. Documented mechanisms are not accreditation or evidence of any legal compliance regime.

**Evidence trail:** backend `IndexAuthorizationService`, policy types, route tests, document-server authorization, deployment templates, the documented security model, and the isolated deployment smoke test. **Owner and review point:** installation security owner and release owner; repeat after security policy, trusted proxy, identity provider, or storage changes.

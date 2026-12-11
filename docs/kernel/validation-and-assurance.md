# Validate a persistent index and interpret the evidence

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--security">Security &amp; assurance</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

## The validation layers answer different questions

The persisted index is a graph, not one independently valid file. `CURRENT` selects one manifest; that manifest names active barrels, their generation-owned live state, and any required sidecars. A reader must reject an invalid selected path. An older valid-looking manifest or an unpointed newer file is not an implicit fallback. A checksum on an individual file cannot prove that the *combination* of files belongs to the same generation.

```mermaid
flowchart TB
    C["1 · CURRENT<br/>format, target, CRC"] --> M["2 · Selected manifest<br/>format, entries, references"]
    M --> A["3 · Referenced artifacts<br/>barrels, liveDocs, required sidecars"]
    A --> Q["4 · Query traversal<br/>live filter and demanded evidence"]
    classDef pointer fill:#e6f4f1,stroke:#23756f,color:#143e3b
    classDef data fill:#eee9ff,stroke:#6750a4,color:#32215b
    class C,M pointer
    class A,Q data
```

*Figure 1 — Validation follows the selected reference graph.* The sidecar arrow applies to **declared required** artifacts. Optional sidecars can have different fallback behavior. A valid structure does not prove that the input corpus was complete or that a scoring model is appropriate.

| Layer | Concrete checks in the current implementation | What passing this layer does **not** establish |
| --- | --- | --- |
| `CURRENT` | Magic/version, little-endian marker, fixed size, footer CRC32C, canonical manifest filename, referenced length/checksum/generation. | The target's every barrel and later query evidence are sound; power-loss durability on a particular filesystem. |
| Manifest | Header/footer and checksum, versioned record widths, compatibility metadata, sorted unique barrel entries, identity and path constraints, declared artifact lengths/checksums. | An unreferenced file should be activated; old generations can be selected automatically after an invalid `CURRENT`. |
| G5 primary `.gdbb` | Header/region bounds, page and term ownership, supported codec/mode IDs, lane offsets and lengths, posting counts, local-ID order and `maxDoc` bounds, CRC32C and resource limits. | Every application-level source value was extracted correctly, or every optional query path has been exercised. |
| Live state `.gdbld` | Generation/barrel binding, representation kind, count/cardinality, deleted IDs or bitset bounds and tail bits, checksum. | Dead posting bytes have been reclaimed; a delete changes physical field statistics immediately. |
| Positional and auxiliary evidence | Declared owner, generation, length, checksum and structural constraints; mandatory referenced artifacts must exist. | Every optional sidecar is mandatory. Some semantic position-record defects are detected when that record is actually demanded by a query or replacement path. |
| Publication and snapshots | Writer lock, expected base generation, staged-file/read-back checks, `CURRENT` replacement, post-pointer reopen; old readers retain their pinned view when required files remain. | A hardware power-failure guarantee independent of the filesystem, or safe cleanup of files still needed by readers in other processes. |

The G5 page map illustrates why the validator checks **relationships**, not just bytes in isolation: a 112-byte logical-page descriptor names its term, physical page, local document bounds, and three payload lanes. Each lane interval must fit its page; the page must fit its physical-page budget; posting and frequency counts must agree; the codec must be legal for the file version. A malformed but checksum-correct byte stream can still violate those constraints. Conversely, CRC32C detects accidental corruption but is **not** a cryptographic message authentication code: an adversary able to rewrite data and checksums is outside its assurance claim.

## Source-backed rejection matrix

The tests below mutate fixtures and check **rejection or preservation of the old visible state**. They are evidence for the implementation under test, not a proof of every possible corrupt byte pattern or a simulated physical power loss.

| Fault or boundary | Representative deterministic test coverage | Expected safety decision |
| --- | --- | --- |
| Wrong version, byte order, region overlap, noncanonical name | `ResidentPersistentFormatTest` | Reject before treating the bytes as a supported layout or path. |
| Corrupt `CURRENT`, target length/checksum mismatch, missing target | `ResidentPersistentManifestPublicationTest.rejectsCurrentHeaderChecksumAndTruncationMatrix`, `rejectsCurrentManifestTargetLengthAndChecksumMismatch`, `rejectsCurrentPointingToMissingOrCorruptManifest` | Fail open; do not guess another active manifest. |
| Unreferenced staging or newer files | `ResidentPersistentManifestPublicationTest.ignoresUnreferencedTempFilesAndNewerUnpointedManifest`, `ignoresUnreferencedNewerBarrelLiveDocsAndTempFiles` | Continue from the generation selected by valid `CURRENT`. |
| G5 ownership, page bounds, codec, malformed delta/bitmap/contiguous and value lanes | `ResidentPersistentG5PrimaryMalformedLayoutTest` | Reject structurally inconsistent page evidence instead of returning plausible partial hits. |
| LiveDocs representation, malformed Pack7, count/cardinality, truncation | `ResidentPersistentManifestPublicationTest` live-state cases | Reject invalid live-state evidence; never infer that absent or corrupt state means all documents are live. |
| Missing or wrong-owner **required** positions artifact | `ResidentPersistentManifestPublicationTest.structuralReopenRejectsMissingOrWrongOwnerG5PositionsArtifact` | Reject the active generation or affected reopen path. |
| Optional full-hash lookup sidecar absent or wrong owner | `ResidentPersistentOpenTest` and `ResidentPersistentManifestPublicationTest` fallback cases | Use the documented safe lookup fallback; optional acceleration must not become a correctness dependency. |
| Lock held, stale generation, or failure before `CURRENT` | `ResidentPersistentOpenTest` publication and fault-window cases | Preserve the previous selected generation for new readers; retain or retry staged artifacts only under the writer protocol. |
| Failure after `CURRENT` replacement | `ResidentPersistentOpenTest` post-current facade cases | Treat publication outcome as uncertain to the caller; close the failed instance and inspect a new open instead of assuming rollback. |
| Cleanup of obsolete and unknown files | `ResidentPersistentOpenTest` cleanup cases | Preserve current/retained references and unknown files; report failed deletes for retry. |

The distinction between **required** and **optional** sidecars matters. A manifest-declared positional artifact is part of the selected index state. The full-hash lookup sidecar is a derived accelerator with an authoritative sorted-term fallback. Whole-root checks report its confirmed absence as informational, including in strict CLI mode. They warn if the entry cannot be inspected as a regular file or fails validation. A targeted `fsck gdbftk` CLI check warns on absence because that command explicitly requests inspection of the accelerator. Failure of an authoritative check remains an error.

## Use the read-only public check

`ResidentTankerKernel.fsckPersistent(Path storageRoot, int findingLimit)` examines the selected active `CURRENT` → manifest graph and returns `ResidentPersistentFsckResult`. It does **not** repair, publish, delete, clean up, or return individual file paths or document identifiers. The result exposes aggregate `status`, OK/info/warning/error counts, retained and truncated internal finding counts, and checked manifest, barrel, and artifact counts. `findingLimit` bounds retained internal details, **not** the number of checks attempted; a result with truncated findings still needs interpretation. An I/O failure can throw `IOException` instead of returning a normal result.

```java
ResidentPersistentFsckResult check =
        ResidentTankerKernel.fsckPersistent(offlineRoot, 64);
if (check.errorCount() != 0 || check.status() == ResidentPersistentFsckStatus.ERROR) {
    throw new IllegalStateException("Persistent index validation failed");
}
// Review warningCount, checked-object counts, and compatibility before use.
```

Here `offlineRoot` is a `Path` chosen by the application, ideally a coherent **copy** of a closed root for diagnosis. The aggregate intentionally avoids sensitive path and term details. It is not a substitute for opening with the exact schema/analyzer/hash and storage profile, replaying representative queries, and comparing source-data checkpoints. `WARNING` with `errorCount() == 0` is neither an unconditional pass nor a command to rewrite files.

The following focused tests passed in the repository verification run:

```bash
./gradlew --no-daemon -q :kernel-resident:test \
  --tests org.egothor.kernel.resident.internal.persistence.ResidentPersistentFormatTest \
  --tests org.egothor.kernel.resident.internal.persistence.ResidentPersistentG5PrimaryMalformedLayoutTest \
  --tests org.egothor.kernel.resident.internal.persistence.ResidentPersistentManifestPublicationTest
```

The command tests format and fault handling using temporary fixtures. It does not execute a storage-device crash experiment. Broader product verification and the deployment's own filesystem profile still matter.

## Decide what to do when a check fails

| Observation | Immediate interpretation | Safe next action |
| --- | --- | --- |
| Valid `CURRENT`, referenced artifact fails validation | Selected active state is unusable for the rejecting reader. | Preserve a diagnostic copy; stop new writes to the affected root; restore a coherent verified backup to a **new** root or rebuild from authoritative sources. |
| `CURRENT` invalid or missing in a nonempty root | No validated active generation has been selected. | Do not pick the highest manifest name, edit `CURRENT`, or mark all docs live; investigate backup and source-data recovery. |
| Publication exception before pointer replacement | Old pointer remains the intended selected state, subject to storage-specific durability. | Reopen and verify generation and representative queries before retrying with a fresh expected base. |
| Publication exception after pointer replacement | New generation may already be visible. | Discard the failed in-memory instance; reopen and compare the selected generation before deciding on retry. |
| Cleanup deletion failure | Maintenance incomplete; logical publication is unaffected. | Keep the result and retry after resolving open handles, permissions, or retention policy. |
| Valid structure but wrong search results | Format validation alone cannot establish semantic correctness. | Check analyzer identity, query binding, source projection, liveDocs, statistics, and the relevant query tests; compare against an authoritative sample corpus. |

Do not invoke `destroyPersistent` as a repair tool: it recursively removes a closed root owned by the caller and performs **no** format inspection or rollback. The [backup and recovery procedure](persistence.md#backup-restore-and-cleanup-procedure) describes cold-copy conditions and generation retention. A successful copy plus fsck still requires source checkpoint and storage-platform qualification for a production recovery objective.

## The assurance boundary

The strongest statement supported by these deterministic tests is that the **tested invalid fixtures** are rejected or isolated at their intended boundaries, while tested pinned readers and generation swaps retain their specified semantics. This is separate from availability under arbitrary device faults, resistance to malicious rewriting, data encryption, retrieval relevance, and product-level Bell–LaPadula/Biba enforcement. Security policy is applied by the server and source-store layers at their own protected-object boundaries; the reusable kernel's checks protect index structure and snapshot consistency.

For release evidence, bind every result to a commit and profile, retain the exact test report and fault-point coverage, and run a controlled restore and query replay on the deployment's filesystem and backup mechanism. That final step is an operational experiment, not a theorem derived from CRC32C or unit tests.

**Evidence trail:** `ResidentPersistentFormatTest`, `ResidentPersistentG5PrimaryMalformedLayoutTest`, `ResidentPersistentManifestPublicationTest`, `ResidentPersistentOpenTest`, public `ResidentTankerKernel` and `ResidentPersistentFsckResult` Javadocs, current `ResidentPersistentOperatorDiagnostics`, and the named G5/persistence chapters. No binary layout described here is an external stable serialization API.

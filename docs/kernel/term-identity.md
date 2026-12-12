# Term identity and numeric exact lookup

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

## The identity chain

Suppose the same analyzer emits `bank` in both `title` and `body`. The two terms have the same hash because the analyzer identity and normalized bytes are the same. Their lookup keys still differ because each key includes its field ID.

Now give `body` a different analyzer configuration that still emits `bank`. Its analyzer ID changes, so the hash function receives different input even though the term bytes stay the same. A query for `body` forms its key using the analyzer ID recorded for the indexed field.

The analyzer plan has a deterministic 32-byte `AnalyzerId`: the SHA-256 digest of its canonical descriptor encoding. Its four public 64-bit words represent those bytes in big-endian order. A **name** such as “English” is diagnostic; it is not sufficient to prove two analyzer plans emit the same canonical bytes. Model fingerprints, filters, normalization, and position policy may change the descriptor identity. A field definition binds an analyzer and a stable numeric `fieldId`.

For canonical normalized term bytes \(x\) emitted under the field's indexed analyzer identity \(a\), the structural key is

\[
h=H_{128}(a\parallel x),\qquad
K=(\operatorname{fieldId},h_{\rm high},h_{\rm low}).
\tag{1}
\]

\(H_{128}\) denotes the configured deterministic term-hash function, not an automatic cryptographic guarantee. The actual `TermHashFunction` API receives the full `AnalyzerId` and a byte slice; `FieldTermKey` stores the numeric field ID and two 64-bit hash words. The query path normalizes its input compatibly, hashes **with the target field's indexed analyzer identity**, forms \(K\), and probes each active barrel's term directory. A query normalizer may have its own descriptor; its identity must not silently replace the target indexed identity in equation (1).

<div class="eg-tech-diagram" markdown="1">

![Analyzer descriptor and normalized term bytes form a numeric FieldTermKey, which locates a term-owned page range in each barrel; the optional lexicon serves prefix enumeration separately.](assets/images/term-identity-flow.svg){ width="100%" }

</div>

*Figure 1 — Exact lookup follows the numeric key and page range. The lexicon is an optional enumeration path, not a prerequisite for equation (1). The diagram omits manifest pinning and `liveDocs` checks, both mandatory at query execution.*

The persistent G5 term table stores `fieldId:u32`, a reserved word, both hash words, first logical-page index, page count, posting count, and a reserved word in each 40-byte record. That record identifies the owning **range** in the logical-page directory. A physical page may hold logical slices for several keys, but each slice belongs to exactly one key. The reader can navigate fixed-width term/page descriptors without scanning unrelated payloads. [The G5 byte map](g5-file-format.md) shows the exact offsets and codecs.

## Baseline hash and the security boundary

`Fnv1aTermHashFunction` is the supplied deterministic, **unkeyed and noncryptographic** baseline. It mixes all 32 analyzer-ID bytes into two 64-bit FNV-style accumulators, then processes the normalized term-byte slice and returns two words. Its compatibility descriptor identifies function `fnv1a-128`, version 0, configuration fingerprint `fnv1a-default`. It is useful for repeatable tests, examples, and baseline profiles. Its 128-bit *output width* does not establish adversarial collision resistance or secret term protection. A high-assurance deployment must make a separate hash-function and collision-policy decision; changing the function for an existing index is a persistent compatibility change.

For an **ideal uniformly distributed** 128-bit function and \(n\) distinct input terms, the union-bound estimate of at least one pair collision is at most

\[
\Pr[\text{collision}]\le
\binom{n}{2}2^{-128}
=\frac{n(n-1)}{2^{129}}.
\tag{2}
\]

Equation (2) is a teaching model with a stated randomness assumption. It is **not** a measured or proven collision bound for FNV-1a, a keyed derivation, or hostile inputs. It also says nothing about guessing common terms from an unkeyed hash. A collision within the same field would make two different canonical byte sequences share the same physical key. Where canonical term bytes are retained in a local lexicon or evidence region, the persistent validator rejects same-key entries with different analyzer scope or bytes; a numeric-only exact lookup cannot recover the distinction after such a collision. Missing canonical evidence must not be described as if it provided that collision check.

## Lookup work and the lexicon boundary

Let \(B\) be active barrels, \(T_b\) term rows in barrel \(b\), \(m\) normalized term bytes, and \(p_b\) postings actually traversed for this key in barrel \(b\). After normalization, hashing the input is \(O(32+m)=O(m)\) time and constant accumulator state; the 32-byte analyzer-ID prefix is fixed. With the guaranteed sorted numeric term-table fallback, each barrel visit and lookup is \(O(1+\log(T_b+1))\) work, including a barrel with no term rows. The baseline fan-out accounting is therefore

\[
O\!\left(m+\sum_{b=1}^{B}\bigl[1+\log(T_b+1)\bigr]+\sum_{b=1}^{B}p_b\right)
\tag{3}
\]

before scoring, positional verification, result collection, and I/O. The first sum is still paid for active barrels that lack the term; the second depends on the query and the reader's skip strategy. Optional lookup accelerators and a validated full-hash sidecar can change the lookup constant or path, but sorted metadata remains a numeric fallback where the selected trust mode allows it. Equation (3) is a fallback upper accounting, not an assertion that every open profile performs a binary search.

The optional barrel-local lexicon answers a **different** question: “Which canonical terms begin with this prefix?” Its enumeration can expand into exact numeric lookups, as described in [prefix enumeration](prefix-enumeration.md). This separation keeps exact lookup independent of a global term dictionary while allowing enumeration features where their storage and failure policy justify them. No global compact term ordinal is required for persistent identity.

## Compatibility, corruption, and lifecycle

A persistent index must retain a compatible term-hash descriptor and analyzer identities across build, reopen, query, and replacement. If the analyzer changes the canonical bytes, the same source word can acquire a different \(K\); silently using the old hash would produce false negatives or false matches. The 32-byte analyzer IDs are persisted in the canonical term evidence and local-lexicon formats when those artifacts are present, with validated table bounds and analyzer ordinals. Older development formats are not a promise of transparent migration.

The hash key does **not** carry physical document routing. Posting payloads contain barrel-local IDs; `liveDocs` is checked for visibility; reader snapshots pin the manifest generation. Replacement may assign new local IDs while retaining the same logical field/term identity under a compatible analyzer and hash function. A global `globalId`-to-barrel map is neither needed nor a substitute for these ownership rules.

**Source trail:** `AnalyzerId`, `FieldTermKey`, `TermHashFunction`, `Fnv1aTermHashFunction`, `ResidentEncodedPostingIndex.lookupTermBinding/binarySearchTermIndex`, `ResidentPersistentTermHashCollisionValidator`, and tests of analyzer identity and term-hash collision handling. This chapter states the present numeric lookup contract; any stronger cryptographic or protected-hash claim needs its own selected implementation and evidence.

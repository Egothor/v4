# SPI control plane and explicit resident injection

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--developer">Developer guide</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

The SPI package defines a **control-plane lifecycle**: register providers, validate descriptions and typed settings, construct components, and retain the resolved set for the owning runtime. It does not imply that every declared component family is selectable by the current resident facade. In particular, `ResidentPersistentOpenOptions` accepts a `TermHashFunction` directly; `ResidentTankerKernel.openPersistent` does not accept a `PluginRegistry` and does not call `PluginResolver`. An application that wants to use this SPI path resolves the function itself and supplies it to the options.

## Run the supported injection path

The [complete Java example](examples/SpiTermHashExample.java) wraps the built-in FNV-1a term hash in a small `TermHashFunctionProvider`. It uses explicit registration; there is no automatic provider discovery in this path. Use JDK 25 and a Unix-like shell. From the repository root, run the [companion script](examples/run-spi.sh) with a root that does not exist:

```bash
sh docs/kernel/examples/run-spi.sh \
  build/docs-kernel-spi-manual-1
```

The observed run returned exit status `0` and printed:

```text
resolved: id=docs.term-hash.fnv1a created=1
index: generation=1 hits=1
reopen: generation=1 hits=1
rejected: unknown-parameter created=1
```

*Observed locally with a fresh index root under `build/`.* The script compiles the required exported project classes and the downloadable source. The root must be new on each run; the example refuses an existing path. The fixture uses one ASCII `body` document and deliberately small capacities. FNV-1a is a deterministic **noncryptographic** baseline and is unsuitable as evidence of adversarial collision resistance or a regulated production hash profile.

![Application-owned SPI admission and provider resolution, followed by term-hash injection into resident options; invalid configuration branches to rejection.](assets/images/spi-resident-injection.svg)

*Figure 1 — Explicit control-plane resolution and resident injection.* The application owns the registry and resolved set. The example keeps the resolved set open across both kernel instances and closes the kernels before the set. The invalid-parameter branch occurs **after** the successful fixture run and shows that an unknown parameter is rejected without a second provider creation. The diagram does not represent resident-side registry discovery, automatic hot-path specialization, or a plugin-defined persistent codec.

## What the public contracts validate

The example's provider returns one immutable `PluginDescriptor`. Its `pluginId` is a unique **registry identifier**; `componentType=TERM_HASH_FUNCTION` must match the provider's `TermHashFunction` interface. `PluginRegistries.of` rejects duplicate IDs and a provider whose declared `componentInterface()` is not a Java interface. `PluginResolver` validates the descriptor's component family against that interface, checks the requested configuration against the descriptor's schema, invokes `create(context, effectiveConfiguration)`, and checks that the result is non-null and implements the declared interface.

The example declares an empty configuration schema. `PluginConfiguration.empty(...)` is therefore valid. Supplying `unknown=value` raises `ConfigurationValidationException` **before** `create` runs; the observed `created=1` remains unchanged. For a nonempty schema, the current resolver also applies declared defaults, requires missing required fields, checks typed values and enum-like allow-lists, and applies inclusive numeric bounds. The schema types are `STRING`, `BOOLEAN`, `INTEGER`, `DECIMAL`, `ENUM`, and `STRING_LIST`; the provider sees the resulting effective typed configuration rather than raw deployment text.

The descriptor also carries `implementationVersion`, `persistentFormatVersion`, `requiredKernelFeatureSet`, `compatibilityRange`, and capability strings. Their constructors validate basic shape, but the current `PluginResolver` does **not** evaluate feature expressions or version ranges. It also does **not** enforce `SpiConfiguration.allowExternalPlugins` or `enabledPluginIds` supplied inside the creation context. The example explicitly checks those application-owned admission settings **before** constructing the registry. The provider leaves `persistentFormatVersion` empty because it does not encode a distinct on-disk format. These descriptive fields must not be mistaken for an enforced resident compatibility negotiation. A caller that needs feature or version admission checks must implement and test them at its own bootstrap boundary.

The `PluginComponentType` enum names more families than the resolver currently maps to component interfaces. The resolver recognizes posting codecs, posting layout planners, dynamization strategies, barrel placement policies, scoring kernels, storage backends, and term-hash functions. An enum value alone does not provide a provider contract or a working resident replacement path. In the current resident implementation, no registry is passed into `openPersistent`; the example demonstrates the concrete, exported **term-hash injection** path. Do not treat the public `PostingCodecProvider` or `StorageBackendProvider` interface as proof that the resident G5 writer or reader will load a third-party format.

## Keep plugin identity separate from index identity

Three identities serve different purposes:

1. **Registry identity:** `docs.term-hash.fnv1a` selects the provider during setup. It is not a `FieldTermKey` and is not the term-hash compatibility ID persisted by the resident options.
2. **Term identity:** the resolved function hashes the full 32-byte `AnalyzerId` followed by the normalized term-byte slice. The returned 128-bit hash combines with numeric field ID `2` to form the query's `FieldTermKey`. Indexing and querying must use the same semantics.
3. **Persistent compatibility identity:** `Fnv1aTermHashFunction.compatibilityDescriptor()` supplies the stable function ID, version, and configuration fingerprint to `ResidentPersistentOpenOptions.derivedDefaults(...)`; a separate projection fingerprint identifies routing and token-emission semantics. The resident facade compares derived metadata at reopen. It does not inspect the Java provider object to prove its behavior.

Thus, renaming the SPI plugin need not change term bytes, while changing the hash implementation under an unchanged compatibility descriptor can make existing postings unreachable. The example wraps the **same built-in implementation** for both indexing and query hashing and verifies a hit after reopening a new resident instance in the same process, with the same resolved function and options. This proves the fixture's stored/query term identity, not cross-process provider discovery. For a genuine external or keyed hash, prefer the typed external compatibility descriptor: that overload requires a stable, non-secret external-context fingerprint. The older string-token overload still accepts caller-declared compatibility without checking the hash kind. Select a collision policy appropriate to the threat model and plan a controlled rebuild or cutover when semantics change. The [compatibility chapter](compatibility-and-upgrade.md) explains the reopen decision; the [term-identity chapter](term-identity.md) explains the hash preimage.

## Ownership, failure, and cost

`ResolvedPluginSet` owns the created instances. Its `close()` is idempotent and closes `AutoCloseable` components in reverse creation order. If resolution throws one of its handled runtime failures after earlier components were created, the resolver closes those earlier components and attaches close failures to the resolution failure. The built-in FNV component in this fixture owns no external resource, but the same lifecycle rule matters for real providers. The application must keep a component alive while a kernel still uses it; close the kernel first.

- **Duplicate provider ID:** registry construction fails before any kernel opens. Choose distinct stable IDs; never silently select one duplicate by classpath order.
- **Unknown or mistyped setting:** resolution fails before **that provider's** `create` call. Earlier providers in a multi-provider request may already have been created and are then closed. Correct the deployment configuration; do not weaken the provider's schema.
- **Provider creation or instance-type failure:** resolution raises `PluginResolutionException`; partially resolved closeable components are released. Do not proceed with an incomplete set.
- **Persistent reopen mismatch:** stop and compare the actual analyzer, hash, and projection semantics with the stored compatibility metadata. Changing only a fingerprint string to force open does not repair term identity.
- **Different query hash:** an exact query can return zero despite stored evidence. Use the same resolved function and analyzer identity at ingestion and query construction.

For control-plane sizing, let \(P\) be registered providers, \(R\) requested configurations, \(S_i\) the schema fields of configuration \(i\), \(V_i\) the scalar values to validate in that configuration (counting members of a string list separately), \(A_i\) the largest allowed-value list scanned for one value, \(C_i\) the total length of textual defaults parsed, and \(F_i\) the cost of constructing its component. Registry construction uses \(O(P)\) provider references and map entries. The current resolver scans the provider list to identify each requested component interface, so its work is bounded by

\[
O\!\left(P + RP + \sum_{i=1}^{R}(S_i + C_i + V_i A_i + F_i)\right).
\]

This assumes ordinary expected constant-time hash-map operations and counts string lengths when parsing defaults. Provider-defined work is represented only by \(F_i\); the cost of hashing or comparing very long supplied strings needs an additional byte-length term. The retained control-plane memory is \(O(P + R + \sum_i(S_i+V_i))\), plus the components' own memory. Resolution occurs at setup, not once per posting. The **resolved term-hash interface call still runs when a term is hashed**; the contract's `hashInto(..., long[])` method avoids a per-term result object when the implementation uses the caller-owned two-word buffer. The worked example calls `hashInto` for its query term. This statement concerns dispatch location and allocation shape, **not** a measured throughput advantage.

**Evidence trail:** `PluginRegistries`, `PluginResolver`, `ResolvedPluginSet`, `TermHashFunctionProvider`, `ResidentPersistentOpenOptions`, `ResidentTankerKernel`, and their current module descriptors and tests. The example's successful index/reopen and invalid-parameter output was executed; no production Java or JUnit source was changed.

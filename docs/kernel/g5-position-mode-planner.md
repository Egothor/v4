# G5 positional mode planning: inline bytes and sidecar records

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--storage">Storage reference</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-school-outline:</span> Students</span>
</div>

A G5 logical page has independent document-ID, occurrence-count, and position lanes. The position lane is not the position list by definition: in external mode it holds references to `.gdbpos`, while in mixed mode it holds an inline selector and either complete inline records or fixed-width external references. The 112-byte descriptor in `.gdbb` identifies these lanes. The published barrel's position-storage mode determines which records the companion `.gdbpos` must contain.

## The implemented decision, in order

For each candidate posting, `PositionLaneSizer.append` first calculates the byte length of an **external-only** reference lane. Its first reference on a logical page is a Pack7 absolute file offset; subsequent references are positive Pack7 offset deltas. It also calculates a **mixed** lane if the profile enables that mode. The mixed lane begins with \(\lceil n/8\rceil\) selector bytes for \(n\) postings. Each eligible inline record contributes its complete Pack7 record length; every other posting contributes a four-byte little-endian external offset. Selector bit \(i\) is one when posting ordinal \(i\) is inline.

For record \(i\), let \(r_i\) be its encoded position-record length, \(f_i\) its position count, \(M\) the maximum inline count, and \(I\) the remaining inline-byte budget. Its choice is

\[
\text{inline}_i=(f_i\le M)\land(r_i\le I).
\]

The default values are \(M=16\) and \(I_0=\lfloor4096\cdot2000/10000\rfloor=819\) bytes **per logical page**. On an inline choice, the writer subtracts \(r_i\) from the remaining budget. A record with 17 positions is wholly external, even if its first 16 values are short. A later posting may be stored externally because earlier inline records exhausted \(I\); under the default profile, the page still uses mixed mode. The page target is a charged descriptor-plus-payload budget, not an aligned disk block.

For the accepted posting prefix, the current selector is:

| Enabled modes and storage setting | Position mode selected for the accepted logical page |
| --- | --- |
| External only | External. No inline selector is written. |
| Mixed only | Mixed, subject to the page fitting the physical-page budget. |
| Mixed and external, **optimized** mixed storage (the default) | Mixed whenever feasible. The choice does **not** require the mixed position lane to be shorter than the external lane. |
| Mixed and external, **mirrored** mixed storage | Mixed when its position lane is no larger than the external reference lane; otherwise external. |

The writer combines the chosen position-lane length with the occurrence-count lane, then tests each enabled document-ID codec against the remaining physical-page budget. It accepts the next posting while at least one complete page candidate fits. A failed next posting starts a new logical page, or a new physical page if the remaining budget cannot hold a single posting. The accepted page's **document codec** is chosen independently by document-lane bytes and deterministic tie-breaks. Thus neither the position mode nor the document codec is a whole-term property.

This procedure uses bounded length counters during preview. The writer materializes selector bits, inline records, and four-byte slots only for the finalized page. It patches mixed external slots after the position artifact's actual offsets are known. In optimized storage, the sidecar contains only records selected external; in mirrored storage it retains the complete stream, including records also copied inline. An all-inline optimized barrel can therefore omit `.gdbpos` entirely.

## Worked page: one short record and one long record

Use a **calculated teaching fixture**, not a captured production barrel: one positional term occurs in local documents 0 and 1, with position lists \([3]\) and \([5,7,9,\ldots,43]\). The second list has 20 positions. Both postings are in one logical page, and the default document-codec profile chooses contiguous document IDs, so the document lane is empty. The occurrence-count lane is `01 14` (one and twenty). The first complete position record is `01 03`, two bytes. The second is `14 05` followed by nineteen `02` bytes, twenty-one bytes.

![Two document postings with an empty contiguous document lane, a two-byte occurrence lane, a mixed position selector and inline/external payload, and the companion positions artifact.](assets/images/g5-position-mode-example.svg){ width="100%" }

*Figure 1 — Calculated default optimized-mixed page.* All displayed intervals are relative to the logical page's compact `PAYLOAD` start, except the `.gdbpos` offset 128. The descriptor itself is in the separate `SLICE_DIRECTORY` region.

[Open the byte diagram at full size](assets/images/g5-position-mode-example.svg).

| Component | Default optimized mixed | External-only profile |
| --- | --- | --- |
| `.gdbb` document lane | Empty; contiguous codec ID 3 | Empty; contiguous codec ID 3 |
| `.gdbb` occurrence lane | `01 14`, 2 bytes | `01 14`, 2 bytes |
| `.gdbb` position lane | `01` selector, `01 03` inline record, `80 00 00 00` external offset; 7 bytes | `80 01` first absolute offset 128, `02` next-record delta; 3 bytes |
| Logical page payload; charged size | 9 bytes; \(112+9=121\) bytes | 5 bytes; \(112+5=117\) bytes |
| `.gdbpos` payload | One 21-byte long record | Two records, \(2+21=23\) bytes |
| `.gdbpos` file with 128-byte header and 32-byte footer | \(128+21+32=181\) bytes | \(128+23+32=183\) bytes |

The default mixed selector is `01`: ordinal zero is inline and ordinal one is external. Optimized `.gdbpos` starts its first and only record at file offset 128, encoded in the mixed lane as the fixed-width little-endian `80 00 00 00`. Under external-only storage, the short record occupies offsets 128–129 and the long one starts at 130; the external lane therefore stores the Pack7 first offset `80 01` and delta `02`.

Here the mixed page charges **four more primary bytes** and saves **two sidecar bytes** compared with external-only storage. Across those named components it uses two more bytes; other `.gdbb` regions are common to both calculations. The default's mixed choice is therefore a **locality policy**, not a claim that every barrel is smaller. A positional query that needs the short first record can decode its two inline bytes without dereferencing `.gdbpos`; a query needing the long second record follows the four-byte offset. The calculation establishes byte placement, not a particular operating-system read count or latency benefit. The normal resident-open mode may decode evidence eagerly, further separating this on-disk calculation from query-time I/O.

## Publish the same phrases with two position profiles

This example changes the **writer's positional profile** while keeping the documents, analyzer, schema, term-hash function, and document codec profile constant. It uses buffered ingestion to put all three documents in one barrel. It then closes each writer, opens each root in compact G5 mode, and checks result identities and total hits. The reader is configured with the opposite positional profile for **future writes**. Its queries still interpret the persisted modes in the page descriptors.

| Document | Body pattern | Position list for `alpha` | Position of `beta` |
| --- | --- | --- | ---: |
| `adjacent` | `alpha beta` | \([0]\) | 1 |
| `gap` | `alpha x beta` | \([0]\) | 2 |
| `long` | 17 consecutive `alpha` tokens, then `beta` | \([0,1,\ldots,16]\) | 17 |

The long `alpha` record has 17 positions, so it exceeds the default inline threshold by one. The `beta` and `x` lists exercise the short-record path. The exact phrase `"alpha beta"` matches `adjacent` and `long`. Ordered proximity `[alpha 1 beta]` adds `gap` because that document has exactly one intervening token. These are assertions on the complete returned hit sets.

### Build, query and inspect the fixture

Run from the repository root with JDK 25, Bash, and Python 3. Create `build/docs-g5-comparison/` and save the two listings there as `CompareG5Positions.java` and `inspect.py`. The Java program uses exported APIs. The Python program inspects only the two small artifacts produced by that program. The kernel performs format validation during reopen. Use the inspection code to interpret these fixtures with the [G5 field guide](g5-file-format.md).

??? example "Complete Java fixture"

    ```java title="CompareG5Positions.java"
    import java.io.IOException;
    import java.nio.charset.StandardCharsets;
    import java.nio.file.Files;
    import java.nio.file.Path;
    import java.util.ArrayList;
    import java.util.List;
    import java.util.Map;
    import org.egothor.kernel.analysis.CompiledAnalyzerPlan;
    import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
    import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
    import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
    import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
    import org.egothor.kernel.api.doc.DocumentMetadata;
    import org.egothor.kernel.api.indexing.AddDocument;
    import org.egothor.kernel.api.indexing.DocumentField;
    import org.egothor.kernel.api.indexing.DocumentInput;
    import org.egothor.kernel.api.query.QueryStringSearchOptions;
    import org.egothor.kernel.api.query.SearchHit;
    import org.egothor.kernel.api.query.SearchOptions;
    import org.egothor.kernel.api.query.SearchResult;
    import org.egothor.kernel.api.schema.FieldCapability;
    import org.egothor.kernel.api.schema.FieldDefinition;
    import org.egothor.kernel.api.schema.FieldId;
    import org.egothor.kernel.api.schema.FieldStatisticsProfile;
    import org.egothor.kernel.api.schema.SchemaSnapshot;
    import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
    import org.egothor.kernel.ingest.FieldProjection;
    import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
    import org.egothor.kernel.ingest.IdentityVariantProducer;
    import org.egothor.kernel.ingest.IngestProfile;
    import org.egothor.kernel.ingest.ResidentBarrelConfig;
    import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
    import org.egothor.kernel.resident.ResidentG5PositionProfile;
    import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
    import org.egothor.kernel.resident.ResidentTankerKernel;
    import org.egothor.kernel.resident.ResidentTankerKernelBuilder;

    /** Compares two persistent layouts with a single-threaded, synthetic query fixture. */
    public final class CompareG5Positions {
        private static final String FIELD = "body";
        private static final int FIELD_ID = 2;

        private CompareG5Positions() {
        }

        /**
         * Publishes and reopens two layouts and checks the same queries in each.
         *
         * @param args exactly one existing scratch directory with no mixed or external child
         * @throws IOException if a scratch or persistent index operation fails
         */
        public static void main(final String[] args) throws IOException {
            if (args.length != 1) {
                throw new IllegalArgumentException("Expected one scratch directory.");
            }
            final Path root = Path.of(args[0]);
            final ResidentPersistentOpenOptions base = options();
            final ResidentG5PositionProfile mixed = ResidentG5PositionProfile.defaults();
            final ResidentG5PositionProfile external = ResidentG5PositionProfile.externalOnly();
            run(root.resolve("mixed"), base, mixed, external);
            run(root.resolve("external"), base, external, mixed);
        }

        private static void run(
                final Path root, final ResidentPersistentOpenOptions base,
                final ResidentG5PositionProfile writeProfile, final ResidentG5PositionProfile nextProfile)
                throws IOException {
            Files.createDirectory(root);
            try (ResidentTankerKernel writer = ResidentTankerKernelBuilder
                    .persistent(root, base.withG5PositionProfile(writeProfile))
                    .withAddMutationBuffering(true)
                    .build()) {
                final long added = writer.applyMutations(List.of(
                        new AddDocument(document("adjacent", "alpha beta")),
                        new AddDocument(document("gap", "alpha x beta")),
                        new AddDocument(document("long", "alpha ".repeat(17) + "beta"))))
                        .addedDocuments();
                require(added == 3 && writer.commit() == 1, "Expected generation 1 with three documents.");
            }

            final ResidentPersistentOpenOptions reopenedOptions = base
                    .withG5PositionProfile(nextProfile)
                    .withCompactG5PostingEvidence(true);
            try (ResidentTankerKernel reader = ResidentTankerKernel.openPersistent(root, reopenedOptions)) {
                require(reader.commit() == 1, "Reopen selected an unexpected generation.");
                System.out.println(root.getFileName() + ": generation=" + reader.commit());
                check(reader, "\"alpha beta\"", List.of("adjacent", "long"));
                check(reader, "[alpha 1 beta]", List.of("adjacent", "gap", "long"));
            }
        }

        private static void check(
                final ResidentTankerKernel reader, final String query, final List<String> expected) {
            final SearchOptions searchOptions = SearchOptions.defaults()
                    .withQueryStringOptions(QueryStringSearchOptions.strictDefaultField(FIELD));
            final SearchResult result = reader.search(query, 10, searchOptions);
            final ArrayList<String> labels = new ArrayList<>(result.hits().size());
            for (SearchHit hit : result.hits()) {
                labels.add(hit.metadata().utf8Text());
            }
            labels.sort(String::compareTo);
            require(result.totalHits() == expected.size() && labels.equals(expected), "Unexpected result set.");
            System.out.println(query + " -> " + labels);
        }

        private static ResidentPersistentOpenOptions options() {
            final AnalyzerProfileDescriptor analyzer = new AnalyzerProfileDescriptor(
                    "g5-position-comparison",
                    FormatTokenizerDescriptor.plainText("1", Map.of(
                            CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES, "64",
                            CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY, "delimiter",
                            CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY, "delimiter",
                            CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY, "delimiter")),
                    List.of(), AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                    AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
            final SchemaSnapshot schema = new SchemaSnapshot(
                    1L, List.of(new FieldDefinition(new FieldId(FIELD_ID), FIELD, analyzer.analyzerId(),
                            List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH,
                                    FieldCapability.POSITIONAL_SEARCH),
                            FieldStatisticsProfile.measuredInt32FieldLength())), List.of(), List.of(analyzer));
            final StaticFieldProjectionPlan projection = new StaticFieldProjectionPlan(List.of(
                    new FieldProjection(FIELD, FIELD_ID, analyzer.analyzerId(), 0,
                            AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE)));
            return ResidentPersistentOpenOptions.derivedDefaults(
                    projection, new Fnv1aTermHashFunction(), IngestProfile.defaultProfile(),
                    new ResidentBarrelConfig(16, 1024, 64), schema,
                    "fnv1a-default", 0, "fnv1a-default", "g5-position-comparison-v1");
        }

        private static DocumentInput document(final String label, final String text) {
            return DocumentInput.withDocumentMetadata(label,
                    List.of(new DocumentField(FIELD, text.getBytes(StandardCharsets.UTF_8))),
                    DocumentMetadata.utf8(label));
        }

        private static void require(final boolean condition, final String message) {
            if (!condition) {
                throw new IllegalStateException(message);
            }
        }
    }
    ```

??? example "Fixture inspection program"

    ```python title="inspect.py"
    from pathlib import Path
    import struct
    import sys

    fixture = Path(sys.argv[1])
    for profile in ("mixed", "external"):
        directory = fixture / profile
        primary, = directory.glob("*.gdbb")
        positions, = directory.glob("*.gdbpos")
        barrel = primary.read_bytes()
        sidecar = positions.read_bytes()
        magic, major, minor = struct.unpack_from("<III", barrel)
        assert (magic, major, minor) == (0x47444242, 0, 5)
        region_offset, region_count = struct.unpack_from("<QI", barrel, 64)
        regions = {}
        for index in range(region_count):
            kind, reserved, start, size = struct.unpack_from("<IIQQ", barrel, region_offset + index * 24)
            assert reserved == 0 and start + size <= len(barrel)
            regions[kind] = (start, size)
        descriptor_start, descriptor_bytes = regions[5]
        payload_start, payload_size = regions[7]
        assert descriptor_bytes % 112 == 0
        print(f"{profile}: primary={len(barrel)} sidecar={len(sidecar)} combined={len(barrel) + len(sidecar)}")
        lane_bytes = 0
        for offset in range(descriptor_start, descriptor_start + descriptor_bytes, 112):
            payload_offset, = struct.unpack_from("<I", barrel, offset + 8)
            mode, _, count = struct.unpack_from("<III", barrel, offset + 36)
            value_offset, value_length, position_offset, position_length = struct.unpack_from("<IIII", barrel, offset + 72)
            assert payload_offset + max(value_offset + value_length, position_offset + position_length) <= payload_size
            page = payload_start + payload_offset
            values = barrel[page + value_offset:page + value_offset + value_length]
            lane = barrel[page + position_offset:page + position_offset + position_length]
            lane_bytes += len(lane)
            print(f"  mode={mode} postings={count} freq={values.hex(' ')} positions={lane.hex(' ')}")
        print(f"  total position lane bytes={lane_bytes}")
        records, values, start, length, footer = struct.unpack_from("<QQQQQ", sidecar, 80)
        assert (start, footer) == (128, start + length)
        print(f"  sidecar records={records} values={values} payload={sidecar[start:footer].hex(' ')}")
    ```

```bash
set -e
./gradlew --no-daemon -q :kernel-resident:jmhJar
classes=build/docs-g5-comparison
jar=kernel-resident/build/libs/kernel-resident-0.1.0-jmh.jar
javac -cp "$jar" -d "$classes" "$classes/CompareG5Positions.java"
work=$(mktemp -d build/g5-position-profiles.XXXXXX)
java -cp "$classes:$jar" CompareG5Positions "$work"
python3 "$classes/inspect.py" "$work"
```

The assembled JMH jar supplies the repository-local classpath. This invocation runs the Java fixture and byte inspection. Use a fresh scratch directory for each run, as the command does automatically.

### Read the observed results

Both compact reopens selected generation 1 and returned the same document identities. The printed labels are sorted for comparison, so the trace verifies membership independently of ranking order. The commands exited with status `0`.

```console
mixed: generation=1
"alpha beta" -> [adjacent, long]
[alpha 1 beta] -> [adjacent, gap, long]
external: generation=1
"alpha beta" -> [adjacent, long]
[alpha 1 beta] -> [adjacent, gap, long]
```

The inspector prints lanes in directory order. In this fixture, the occurrence-count pattern `01 01 11` uniquely identifies the `alpha` logical page. Each profile produced one primary barrel and one companion positions artifact.

| Observed evidence | Default optimized mixed | External only |
| --- | --- | --- |
| `alpha` position mode | 3, mixed | 2, external |
| `alpha` position lane | `03 01 00 01 00 80 00 00 00` | `82 01 02 02` |
| All position lanes in the primary barrel | 19 bytes | 10 bytes |
| Sidecar records and values | 1 record, 17 positions | 7 records, 23 positions |
| `.gdbb` bytes | 1,236 | 1,227 |
| `.gdbpos` bytes | 178 | 190 |
| Combined size of those two files | 1,414 bytes | 1,417 bytes |

![Observed alpha position lane bytes. Mixed mode retains documents 0 and 1 inline and sends document 2 to its sidecar at offset 128. External mode references offsets 130, 132, and 134.](assets/images/g5-observed-alpha-lanes.svg)

*Figure 2. Two encodings of the same three position records. Box widths group instructions and fields; they do not represent byte lengths. The image shows the position lane within the G5 payload and offsets within the separate companion artifact.*

The mixed selector `03` enables inline positions for the first two document ordinals. Each is followed by `01 00`, a count of one and absolute position zero. The third ordinal refers to offset 128 in `.gdbpos`. In the external profile, `82 01` starts the `alpha` sequence at file offset 130. The two `02` deltas reach offsets 132 and 134. A two-byte record for `x` occupies offsets 128–129 before those `alpha` records in that artifact.

The default mixed layout moves six short two-byte records out of the sidecar and adds nine bytes to the primary file across all position lanes. The combined size falls by three bytes in this corpus. The earlier calculated example has the opposite result. The net byte change depends on the distribution of record lengths, reference sizes, and page boundaries. The manifest, live-document data, and optional sidecars are outside this two-file comparison.

These observations verify byte placement and equivalent result sets for the fixture. Compact reopen retains encoded G5 evidence after validation. The [G5 position-storage profile comparison](measured-positional-queries.md) uses the same two writer settings to compare matched phrase and proximity queries over a larger corpus.

## Cost and failure model

Let \(n\) be postings on one logical page, \(a\) the number selected inline, \(R_i\) the encoded length of each inline record, and \(E_i\) the Pack7 length of each external-only reference value. The competing position-lane sizes are

\[
L_{\mathrm{mixed}}=\left\lceil\frac n8\right\rceil
+\sum_{i\,\mathrm{inline}}R_i+4(n-a),
\qquad
L_{\mathrm{external}}=\sum_{i=1}^{n}E_i.
\]

These are **primary-file lane lengths**. Total retained bytes also include the sidecar header/footer and the records required by the selected storage mode; a smaller lane can still retain more duplicate position bytes. The writer's preview processes each accepted posting once and maintains counters, giving \(O(n)\) planning work for the page beyond source position-record preparation, with \(O(1)\) incremental counter state. Final payload emission and validation must visit the encoded position evidence; their work is linear in the bytes or position values actually processed. Splitting a list adds another 112-byte descriptor and page-navigation metadata, so a lane-only comparison is not a full barrel-size comparison.

The source position count must agree with the occurrence-count lane. Strict reopen validation checks mode and lane bounds, selector/record agreement, external references against exact `.gdbpos` record starts, owner binding, and checksum. Structural-reference reads may defer full payload validation until access; they must not treat unchecked bytes as trusted. Missing required sidecar evidence or a corrupt inline or external record fails closed when validated or accessed. A profile change applies to **newly written** immutable barrels; it does not reinterpret existing descriptors or rewrite a pinned generation. See [position evidence](position-evidence.md) for record decoding and [persistent publication](persistence.md) for manifest visibility.

**Implementation trail:** `ResidentPersistentG5PrimaryLayout.PositionLaneSizer`, `previewPage`, `PageBuilder.writePagePayload`, and `patchMixedExternalReferences`; `ResidentPersistentBarrelWriter` sidecar selection; `ResidentG5PositionProfile`; `ResidentPersistentG5PrimaryPositionReferenceTest` (mixed selector, optimized one-record sidecar, mirrored two-record sidecar, all-inline omission). The fixture's bytes are derived from those rules and are labeled as a calculation rather than observed benchmark output.

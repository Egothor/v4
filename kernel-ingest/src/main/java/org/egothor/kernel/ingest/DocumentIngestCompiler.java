/* *****************************************************************************
 * BSD 4-Clause License
 *
 * Copyright (c) 2026, Leo Galambos <leo.galambos@gmail.com>
 * LinkedIn: https://www.linkedin.com/in/leo-galambos/
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. All advertising materials mentioning features or use of this software must
 *    display the following acknowledgement:
 *    This product includes software developed by Leo Galambos.
 *
 * 4. Neither the name of the copyright holder nor the names of contributors may
 *    be used to endorse or promote products derived from this software without
 *    specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDER AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *****************************************************************************/

package org.egothor.kernel.ingest;

import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.term.TermHashFunction;

/**
 * Compiles field-oriented document input into immutable primitive lexical evidence.
 *
 * <p>The compiler resolves source fields through a {@link FieldProjectionPlan}, tokenizes each
 * projected byte field using the built-in whitespace tokenizer, applies the configured
 * {@link TokenAdmissionPolicy}, produces lexical variants, hashes each accepted variant, and writes
 * compact evidence to a reusable {@link IngestWorkspace}.</p>
 *
 * <p>The current tokenizer treats bytes less than or equal to {@code 0x20} as separators. It is a
 * baseline implementation for the first ingest module and can be replaced later by a tokenizer SPI
 * without changing the resident barrel representation.</p>
 *
 * <p><strong>Thread safety:</strong> instances are not thread-safe. A compiler owns one mutable
 * workspace and should be assigned to exactly one ingestion worker.</p>
 */
public final class DocumentIngestCompiler implements LexicalVariantSink {

    private static final int KIND_COUNT = LexicalVariantKind.values().length;
    private static final int SEMANTIC_COUNT = WeightSemantics.values().length;

    private final FieldProjectionPlan plan;
    private final TermHashFunction hashFunction;
    private final IngestProfile profile;
    private final IngestWorkspace workspace;

    private int targetFieldId;
    private AnalyzerId analyzerId;
    private int position;
    private int groupId;
    private int emitted;
    private CanonicalTermEvidenceMode canonicalTermEvidenceMode;
    private final PreparedDocumentBuilder activeBuilder;
    private boolean compilationActive;

    /**
     * Creates a compiler using the supplied reusable workspace.
     *
     * @param plan resolved field projection plan
     * @param hashFunction deterministic term hash function
     * @param profile ingestion profile
     * @param workspace reusable workspace owned by this compiler
     * @throws NullPointerException if any argument is {@code null}
     */
    public DocumentIngestCompiler(
            final FieldProjectionPlan plan,
            final TermHashFunction hashFunction,
            final IngestProfile profile,
            final IngestWorkspace workspace) {
        this.plan = Objects.requireNonNull(plan, "plan");
        this.hashFunction = Objects.requireNonNull(hashFunction, "hashFunction");
        this.profile = Objects.requireNonNull(profile, "profile");
        this.workspace = Objects.requireNonNull(workspace, "workspace");
        this.activeBuilder = this.workspace.builder;
    }

    /**
     * Creates a compiler and a new reusable workspace sized from the supplied profile.
     *
     * @param plan resolved field projection plan
     * @param hashFunction deterministic term hash function
     * @param profile ingestion profile
     * @return compiler owning a new workspace
     * @throws NullPointerException if any argument is {@code null}
     */
    public static DocumentIngestCompiler create(
            final FieldProjectionPlan plan,
            final TermHashFunction hashFunction,
            final IngestProfile profile) {
        return new DocumentIngestCompiler(plan, hashFunction, profile, new IngestWorkspace(profile));
    }

    /**
     * Compiles one document into immutable numeric lexical evidence.
     *
     * @param document input document to compile
     * @return immutable prepared document
     * @throws NullPointerException if {@code document} is {@code null}
     * @throws IllegalArgumentException if an accepted token produces no variants or a producer emits
     *         invalid evidence
     */
    @SuppressWarnings("PMD.ForLoopCanBeForeach")
    public PreparedIngestDocument compile(final DocumentInput document) {
        Objects.requireNonNull(document, "document");
        this.workspace.resetForDocument();
        this.compilationActive = true;
        try {
            int nextGroup = 0;
            final List<DocumentField> fields = document.fields();
            for (int fieldIndex = 0; fieldIndex < fields.size(); fieldIndex++) {
                final DocumentField field = fields.get(fieldIndex);
                final int routes = this.plan.routeCount(field.fieldName());
                if (routes == 0) {
                    continue;
                }
                final byte[] value = field.value();
                for (int route = 0; route < routes; route++) {
                    final FieldProjection projection = this.plan.route(field.fieldName(), route);
                    final CanonicalTermEvidenceMode evidenceMode = Objects.requireNonNull(
                            this.plan.canonicalTermEvidenceMode(
                                    projection.targetFieldId(),
                                    projection.analyzerId()),
                            "canonicalTermEvidenceMode");
                    this.workspace.fields.begin(projection.targetFieldId(), projection.fieldBoundaryGap());
                    nextGroup = tokenize(value, projection, evidenceMode, nextGroup);
                }
            }

            for (int index = 0; index < this.workspace.fields.count(); index++) {
                this.activeBuilder.addLength(this.workspace.fields.idAt(index), this.workspace.fields.lengthAt(index));
            }
            return this.activeBuilder.build(
                    document.externalId(),
                    document.hasDocumentKey() ? document.documentKey() : null,
                    document.hasMetadata() ? document.metadata() : null);
        } finally {
            this.compilationActive = false;
        }
    }

    /**
     * Accepts one lexical variant produced for the current projected token.
     *
     * @param bytes byte array containing normalized term bytes
     * @param offset first byte of the variant
     * @param length number of bytes in the variant; must be positive
     * @param variantKind ordinal of {@link LexicalVariantKind}
     * @param evidenceWeight compact integer evidence weight
     * @param weightSemantics ordinal of {@link WeightSemantics}
     * @throws NullPointerException if {@code bytes} is {@code null}
     * @throws IllegalStateException if no document compilation is active
     * @throws IndexOutOfBoundsException if the supplied byte slice is invalid
     * @throws IllegalArgumentException if ordinal or evidence values are invalid
     */
    @Override
    public void acceptVariant(
            final byte[] bytes,
            final int offset,
            final int length,
            final int variantKind,
            final int evidenceWeight,
            final int weightSemantics) {
        Objects.requireNonNull(bytes, "bytes");
        if (!this.compilationActive) {
            throw new IllegalStateException("No active document compilation is in progress.");
        }
        if (offset < 0 || length <= 0 || offset > bytes.length - length) {
            throw new IndexOutOfBoundsException("Variant byte slice is outside the supplied byte array or empty.");
        }
        if (variantKind < 0 || variantKind >= KIND_COUNT) {
            throw new IllegalArgumentException("variantKind is invalid: " + variantKind);
        }
        if (evidenceWeight <= 0 || evidenceWeight > this.profile.maxEvidenceWeight()) {
            throw new IllegalArgumentException(
                    "evidenceWeight must be in range 1.." + this.profile.maxEvidenceWeight() + ": "
                            + evidenceWeight);
        }
        if (weightSemantics < 0 || weightSemantics >= SEMANTIC_COUNT) {
            throw new IllegalArgumentException("weightSemantics is invalid: " + weightSemantics);
        }
        this.hashFunction.hashInto(this.analyzerId, bytes, offset, length, this.workspace.hashScratch);
        final boolean added = this.activeBuilder.add(
                this.targetFieldId,
                this.position,
                1,
                this.workspace.hashScratch[0],
                this.workspace.hashScratch[1],
                variantKind,
                this.groupId,
                0,
                1,
                evidenceWeight,
                weightSemantics);
        if (this.canonicalTermEvidenceMode == CanonicalTermEvidenceMode.PREFIX_LAZY_REBUILDABLE) {
            this.activeBuilder.addCanonicalTermEvidence(
                    this.targetFieldId,
                    this.analyzerId,
                    this.workspace.hashScratch[0],
                    this.workspace.hashScratch[1],
                    bytes,
                    offset,
                    length);
        }
        if (added) {
            this.emitted++;
        }
    }

    private int tokenize(
            final byte[] bytes,
            final FieldProjection projection,
            final CanonicalTermEvidenceMode evidenceMode,
            final int firstGroup) {
        int group = firstGroup;
        int index = 0;
        while (index < bytes.length) {
            while (index < bytes.length && separator(bytes[index])) {
                index++;
            }
            if (index >= bytes.length) {
                break;
            }
            final int start = index;
            while (index < bytes.length && !separator(bytes[index])) {
                index++;
            }
            process(bytes, start, index - start, projection, evidenceMode, group);
            group++;
        }
        return group;
    }

    private void process(
            final byte[] bytes,
            final int offset,
            final int length,
            final FieldProjection projection,
            final CanonicalTermEvidenceMode evidenceMode,
            final int group) {
        if (!projection.admissionPolicy().accept(bytes, offset, length)) {
            this.workspace.fields.dropped(
                    projection.targetFieldId(),
                    this.profile.droppedTokenPolicy(),
                    this.profile.fieldLengthPolicy());
            return;
        }
        this.targetFieldId = projection.targetFieldId();
        this.analyzerId = projection.analyzerId();
        this.position = this.workspace.fields.position(this.targetFieldId);
        this.groupId = group;
        this.emitted = 0;
        this.canonicalTermEvidenceMode = evidenceMode;
        projection.variantProducer().produceVariants(
                this.workspace,
                bytes,
                offset,
                length,
                this.profile.maxEvidenceWeight(),
                this);
        if (this.emitted <= 0) {
            throw new IllegalArgumentException("Accepted token produced no lexical variants.");
        }
        this.workspace.fields.accepted(this.targetFieldId, this.profile.fieldLengthPolicy(), this.emitted);
    }

    private static boolean separator(final byte value) {
        return (value & 0xff) <= 0x20;
    }
}

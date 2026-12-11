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

package org.egothor.docs.kernel;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.configuration.BarrelProfile;
import org.egothor.kernel.api.configuration.ChecksumPolicy;
import org.egothor.kernel.api.configuration.CodecPolicy;
import org.egothor.kernel.api.configuration.CpuProfile;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.configuration.QueryProfile;
import org.egothor.kernel.api.configuration.SpiConfiguration;
import org.egothor.kernel.api.configuration.StorageProfile;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.exception.ConfigurationValidationException;
import org.egothor.kernel.api.indexing.AddDocument;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.posting.PostingCodecKind;
import org.egothor.kernel.api.query.ExactTermQuery;
import org.egothor.kernel.api.query.SearchRequest;
import org.egothor.kernel.api.schema.FieldCapability;
import org.egothor.kernel.api.schema.FieldDefinition;
import org.egothor.kernel.api.schema.FieldGroup;
import org.egothor.kernel.api.schema.FieldId;
import org.egothor.kernel.api.schema.FieldStatisticsProfile;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.spi.PluginComponentType;
import org.egothor.kernel.api.spi.PluginConfiguration;
import org.egothor.kernel.api.spi.PluginCreationContext;
import org.egothor.kernel.api.spi.PluginDescriptor;
import org.egothor.kernel.api.spi.PluginRegistries;
import org.egothor.kernel.api.spi.PluginRegistry;
import org.egothor.kernel.api.spi.PluginResolver;
import org.egothor.kernel.api.spi.ResolvedPluginSet;
import org.egothor.kernel.api.spi.StringConfigurationValue;
import org.egothor.kernel.api.spi.TermHashFunctionProvider;
import org.egothor.kernel.api.term.FieldTermKey;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.Fnv1aTermHashFunction;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentPersistentOpenOptions;
import org.egothor.kernel.resident.ResidentTankerKernel;

/**
 * Resolves a term-hash provider before injecting its result into a persistent resident kernel.
 *
 * <p>The provider wraps the built-in FNV-1a hash solely to demonstrate the exported SPI lifecycle.
 * FNV-1a is not an adversarially resistant choice for a regulated deployment. The resolver does not
 * automatically register the provider with the resident facade; this example explicitly supplies
 * the resolved component and its matching persistent compatibility descriptor.</p>
 */
public final class SpiTermHashExample {

    private static final String PLUGIN_ID = "docs.term-hash.fnv1a";
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerProfileDescriptor ANALYZER = new AnalyzerProfileDescriptor(
            "docs-spi-term-hash-v1",
            FormatTokenizerDescriptor.plainText("identity-config-v1", Map.of()),
            List.of(),
            AnalyzerUnicodePolicy.STABLE_LANGUAGE_AWARE_UNICODE,
            AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);

    private SpiTermHashExample() {
    }

    /**
     * Resolves one provider, indexes one document, reopens it, and rejects an unknown parameter.
     *
     * @param args exactly one path naming an index root that does not yet exist
     * @throws IOException if a filesystem or persistent index operation fails
     */
    public static void main(final String[] args) throws IOException {
        if (args.length != 1) {
            throw new IllegalArgumentException("Expected one new index-root path.");
        }
        final Path root = Path.of(args[0]);
        try {
            Files.createDirectory(root);
        } catch (FileAlreadyExistsException exception) {
            throw new IllegalArgumentException("The index root already exists; choose a new path.", exception);
        }

        final SchemaSnapshot schema = schema();
        final ExampleProvider provider = new ExampleProvider();
        final PluginCreationContext context = PluginCreationContext.current(
                controlPlaneConfiguration(), schema, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
        final SpiConfiguration admission = context.kernelConfiguration().spiConfiguration();
        require(admission.allowExternalPlugins() && admission.enabledPluginIds().contains(PLUGIN_ID),
                "The application did not admit this provider.");
        final PluginRegistry registry = PluginRegistries.of(List.of(provider));
        final PluginResolver resolver = new PluginResolver();

        try (ResolvedPluginSet resolved = resolver.resolve(
                registry, context, List.of(PluginConfiguration.empty(PLUGIN_ID)))) {
            final TermHashFunction hash = resolved.require(TermHashFunction.class, PLUGIN_ID);
            final ResidentPersistentOpenOptions options = openOptions(schema, hash);
            final byte[] term = "cedar".getBytes(StandardCharsets.UTF_8);
            final long[] hashWords = new long[2];
            hash.hashInto(ANALYZER.analyzerId(), term, 0, term.length, hashWords);
            final ExactTermQuery query = new ExactTermQuery(
                    FieldTermKey.of(BODY_FIELD_ID, new TermHash(hashWords[0], hashWords[1])));
            System.out.println("resolved: id=" + PLUGIN_ID + " created=" + provider.created());

            try (ResidentTankerKernel kernel = ResidentTankerKernel.openPersistent(root, options)) {
                final DocumentInput document = DocumentInput.withDocumentMetadata(
                        "doc-cedar",
                        List.of(new DocumentField("body", "cedar bright".getBytes(StandardCharsets.UTF_8))),
                        DocumentMetadata.utf8("source=docs-spi-example"));
                final long added = kernel.applyMutations(List.of(new AddDocument(document))).addedDocuments();
                final int hits = kernel.search(new SearchRequest(query, 10)).hits().size();
                require(added == 1L && hits == 1, "The injected hash did not produce the expected hit.");
                System.out.println("index: generation=" + kernel.commit() + " hits=" + hits);
            }

            try (ResidentTankerKernel reopened = ResidentTankerKernel.openPersistent(root, options)) {
                final int hits = reopened.search(new SearchRequest(query, 10)).hits().size();
                require(hits == 1, "Reopen did not preserve the exact term identity.");
                System.out.println("reopen: generation=" + reopened.commit() + " hits=" + hits);
            }
        }

        try {
            resolver.resolve(registry, context, List.of(new PluginConfiguration(
                    PLUGIN_ID, Map.of("unknown", new StringConfigurationValue("value"))))).close();
            throw new IllegalStateException("Unknown plugin parameter was accepted.");
        } catch (ConfigurationValidationException expected) {
            require(provider.created() == 1, "Invalid configuration invoked the provider.");
            System.out.println("rejected: unknown-parameter created=" + provider.created());
        }
    }

    private static ResidentPersistentOpenOptions openOptions(
            final SchemaSnapshot schema, final TermHashFunction hash) {
        final AnalyzerId analyzerId = ANALYZER.analyzerId();
        final StaticFieldProjectionPlan projection = new StaticFieldProjectionPlan(List.of(
                new FieldProjection("body", BODY_FIELD_ID, analyzerId, 0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE, IdentityVariantProducer.INSTANCE)));
        return ResidentPersistentOpenOptions.derivedDefaults(
                projection, hash, IngestProfile.defaultProfile(), new ResidentBarrelConfig(16, 1024, 64),
                schema, Fnv1aTermHashFunction.compatibilityDescriptor(), "docs-spi-body-identity-v1");
    }

    private static SchemaSnapshot schema() {
        final AnalyzerId analyzerId = ANALYZER.analyzerId();
        return new SchemaSnapshot(
                1L,
                List.of(new FieldDefinition(new FieldId(BODY_FIELD_ID), "body", analyzerId,
                        List.of(FieldCapability.EXACT_TERM_SEARCH, FieldCapability.FULL_TEXT_SEARCH),
                        FieldStatisticsProfile.measuredInt32FieldLength())),
                List.of(new FieldGroup("_text", List.of(new FieldId(BODY_FIELD_ID)))),
                List.of(ANALYZER));
    }

    private static KernelConfiguration controlPlaneConfiguration() {
        return new KernelConfiguration(
                new StorageProfile(16_384, 4_096, true, 4_096, ChecksumPolicy.PAGE_AND_FOOTER),
                new CpuProfile(false, "AUTO", 64, true),
                new BarrelProfile("DOCS", 0.70D, 0.92D, 0.25D),
                new CodecPolicy(List.of(PostingCodecKind.INLINE_SMALL), 1, 0.08D),
                new QueryProfile(true, true, false, false),
                new SpiConfiguration(true, List.of(PLUGIN_ID)));
    }

    private static void require(final boolean condition, final String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private static final class ExampleProvider implements TermHashFunctionProvider {
        private final PluginDescriptor descriptor = new PluginDescriptor(
                PLUGIN_ID, PluginComponentType.TERM_HASH_FUNCTION, "1.0.0", "",
                "kernel-api", "0.9.x", Map.of("deterministic", "true"), List.of());
        private int created;

        @Override
        public PluginDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public TermHashFunction create(
                final PluginCreationContext context, final PluginConfiguration configuration) {
            if (!PLUGIN_ID.equals(configuration.pluginId())) {
                throw new IllegalArgumentException("Unexpected plugin configuration.");
            }
            created++;
            return new Fnv1aTermHashFunction();
        }

        private int created() {
            return created;
        }
    }
}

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

package org.egothor.kernel.analysis;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.egothor.kernel.api.analysis.AnalyzerLanguage;
import org.egothor.kernel.api.analysis.AnalyzerProfileDescriptor;
import org.egothor.kernel.api.analysis.AnalyzerUnicodePolicy;
import org.egothor.kernel.api.analysis.AnalyzerWeightPolicy;
import org.egothor.kernel.api.analysis.FormatTokenizerDescriptor;
import org.egothor.kernel.api.analysis.TokenFilterDescriptor;
import org.junit.jupiter.api.Test;

final class RadixorBundledModelRepositoryTest {

    private static final int EXPECTED_VERIFIER_ARGUMENTS = 1;

    @Test
    void repositoryFindGetAndLoadSemanticsAreBoundedAndExplicit() {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(1);

        assertTrue(repository.findCached(RadixorBundledModel.YI).isEmpty());

        final RadixorModelHandle cached = repository.getOrLoadCached(RadixorBundledModel.YI);
        final Optional<RadixorModelHandle> found = repository.findCached(RadixorBundledModel.YI);
        final RadixorModelHandle repeated = repository.getOrLoadCached(RadixorBundledModel.YI);
        final RadixorModelHandle uncached = repository.loadUncached(RadixorBundledModel.DA_DK);

        assertTrue(found.isPresent());
        assertSame(cached, found.orElseThrow());
        assertSame(cached, repeated);
        assertEquals(1, repository.cachedModelCount());
        assertEquals(1, repository.maxCachedModelCount());
        assertTrue(repository.findCached(RadixorBundledModel.DA_DK).isEmpty());
        assertEquals(RadixorBundledModel.DA_DK.modelFingerprint(), uncached.modelFingerprint());
        assertThrows(IllegalStateException.class, () -> repository.getOrLoadCached(RadixorBundledModel.DA_DK));
        assertEquals(1, repository.cachedModelCount());
    }

    @Test
    void fullRepositoryCacheRejectsNewDescriptorManagedCompileWithoutEviction() {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(1);
        final AnalyzerProfileDescriptor yiddish = descriptor(repository.toTokenFilterDescriptor(
                RadixorBundledModel.YI,
                "1",
                2));
        final AnalyzerProfileDescriptor danish = descriptor(repository.toTokenFilterDescriptor(
                RadixorBundledModel.DA_DK,
                "1",
                2));

        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(yiddish, repository.asRegistry()));
        final RadixorModelHandle yiddishHandle = repository.findCached(RadixorBundledModel.YI).orElseThrow();
        assertThrows(IllegalStateException.class, () -> CompiledAnalyzerPlan.compile(danish, repository.asRegistry()));
        assertSame(yiddishHandle, repository.findCached(RadixorBundledModel.YI).orElseThrow());
        assertTrue(repository.findCached(RadixorBundledModel.DA_DK).isEmpty());
        assertEquals(1, repository.cachedModelCount());
    }

    @Test
    void loadUncachedHandleCanBeUsedWithoutPopulatingRepositoryCache() {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(1);
        final RadixorModelHandle handle = repository.loadUncached(RadixorBundledModel.YI);
        final RadixorModelRegistry registry = RadixorModelRegistry.create(0);
        final AnalyzerProfileDescriptor descriptor = descriptor(handle.toTokenFilterDescriptor("1", 2));

        registry.registerPreloadedModel(handle);

        assertEquals(0, repository.cachedModelCount());
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor, registry));
        assertTrue(repository.findCached(RadixorBundledModel.YI).isEmpty());
    }

    @Test
    void zeroCapacityRepositoryRejectsCachedLoadButSupportsUncachedLoadAndCompile() {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(0);
        final AnalyzerProfileDescriptor descriptor = descriptor(repository.toTokenFilterDescriptor(
                RadixorBundledModel.YI,
                "1",
                2));

        assertThrows(IllegalStateException.class, () -> repository.getOrLoadCached(RadixorBundledModel.YI));
        assertEquals(0, repository.cachedModelCount());
        assertDoesNotThrow(() -> repository.loadUncached(RadixorBundledModel.YI));
        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor, repository.asRegistry()));
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void concurrentCachedLoadReturnsOneStableHandle() throws Exception {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(1);
        final ExecutorService executor = Executors.newFixedThreadPool(4);
        final CountDownLatch start = new CountDownLatch(1);
        final List<Future<RadixorModelHandle>> futures = new ArrayList<>();
        try {
            for (int index = 0; index < 4; index++) {
                futures.add(executor.submit(new RepositoryLoadTask(repository, start)));
            }
            start.countDown();
            final RadixorModelHandle first = futures.get(0).get();
            for (Future<RadixorModelHandle> future : futures) {
                assertSame(first, future.get());
            }
            assertEquals(1, repository.cachedModelCount());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void presetDescriptorMatchesExplicitDescriptorAndIdentity() {
        final RadixorBundledModel model = RadixorBundledModel.YI;
        final TokenFilterDescriptor preset = model.toTokenFilterDescriptor("1", 4);
        final TokenFilterDescriptor explicit = TokenFilterDescriptor.radixorStemBundledLanguage(
                "1",
                model.analyzerLanguage(),
                model.modelFingerprint(),
                model.modelIdentifier(),
                model.modelResource(),
                4,
                model.reductionMode());

        assertEquals(explicit, preset);
        assertEquals(descriptor(explicit).analyzerId(), descriptor(preset).analyzerId());
        assertEquals(TokenFilterDescriptor.RADIXOR_MODEL_KIND_BUNDLED_LANGUAGE,
                preset.options().get(TokenFilterDescriptor.RADIXOR_MODEL_KIND_OPTION));
        assertEquals(model.modelIdentifier(),
                preset.options().get(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION));
        assertEquals(model.modelResource(),
                preset.options().get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION));
        assertEquals(model.modelFingerprint(), preset.fingerprint());
    }

    @Test
    void everyBundledModelCatalogEntryLoadsCompilesAndMatchesDescriptorIdentity() throws Exception {
        for (RadixorBundledModel model : RadixorBundledModel.values()) {
            verifyBundledModelCatalogEntryInWorker(model);
        }
    }

    @Test
    void bundledModelIdentityDoesNotDependOnRepositoryOrHandleObjectIdentity() {
        final RadixorBundledModelRepository firstRepository = RadixorBundledModelRepository.create(1);
        final RadixorBundledModelRepository secondRepository = RadixorBundledModelRepository.create(1);
        final RadixorModelHandle firstHandle = firstRepository.getOrLoadCached(RadixorBundledModel.YI);
        final RadixorModelHandle secondHandle = secondRepository.getOrLoadCached(RadixorBundledModel.YI);
        final AnalyzerProfileDescriptor firstDescriptor = descriptor(firstRepository.toTokenFilterDescriptor(
                RadixorBundledModel.YI,
                "1",
                4));
        final AnalyzerProfileDescriptor secondDescriptor = descriptor(secondRepository.toTokenFilterDescriptor(
                RadixorBundledModel.YI,
                "1",
                4));

        assertNotSame(firstHandle, secondHandle);
        assertEquals(firstHandle.modelFingerprint(), secondHandle.modelFingerprint());
        assertEquals(RadixorBundledModel.YI.modelFingerprint(), firstHandle.modelFingerprint());
        assertEquals(firstDescriptor.analyzerId(), secondDescriptor.analyzerId());
    }

    @Test
    void differentBundledModelsProduceDifferentAnalyzerIdentity() {
        final AnalyzerProfileDescriptor yiddish = descriptor(RadixorBundledModel.YI.toTokenFilterDescriptor("1", 4));
        final AnalyzerProfileDescriptor danish = descriptor(RadixorBundledModel.DA_DK.toTokenFilterDescriptor("1", 4));

        assertNotEquals(yiddish.analyzerId(), danish.analyzerId());
    }

    @Test
    void invalidBundledModelIdentifierFailsFast() {
        assertEquals(RadixorBundledModel.YI, RadixorBundledModel.forModelIdentifier("YI"));
        assertThrows(IllegalArgumentException.class, () -> RadixorBundledModel.forModelIdentifier("UNKNOWN"));
    }

    private static AnalyzerProfileDescriptor descriptor(final TokenFilterDescriptor radixor) {
        return new AnalyzerProfileDescriptor(
                "repository-test",
                FormatTokenizerDescriptor.plainText("1", Map.of(
                        CompiledAnalyzerPlan.OPTION_MAX_TOKEN_UTF8_BYTES, "64",
                        CompiledAnalyzerPlan.OPTION_APOSTROPHE_POLICY, "internal_between_letters",
                        CompiledAnalyzerPlan.OPTION_HYPHEN_POLICY, "internal_between_alnum",
                        CompiledAnalyzerPlan.OPTION_UNDERSCORE_POLICY, "token")),
                List.of(
                        TokenFilterDescriptor.lowercase("1", AnalyzerLanguage.UNDEFINED),
                        radixor),
                AnalyzerUnicodePolicy.STABLE_ROOT_UNICODE,
                AnalyzerWeightPolicy.PRESERVE_DECLARED_WEIGHTS);
    }

    private static void verifyBundledModelCatalogEntry(final RadixorBundledModel model) {
        final RadixorBundledModelRepository repository = RadixorBundledModelRepository.create(1);
        final TokenFilterDescriptor descriptor = repository.toTokenFilterDescriptor(model, "1", 2);

        assertSame(model, RadixorBundledModel.forModelIdentifier(model.modelIdentifier()));
        assertEquals(model.analyzerLanguage(), descriptor.language());
        assertEquals(model.modelFingerprint(), descriptor.fingerprint());
        assertEquals(model.modelIdentifier(),
                descriptor.options().get(TokenFilterDescriptor.RADIXOR_MODEL_IDENTIFIER_OPTION));
        assertEquals(model.modelResource(),
                descriptor.options().get(TokenFilterDescriptor.RADIXOR_MODEL_RESOURCE_OPTION));
        assertEquals(model.reductionMode(),
                descriptor.options().get(TokenFilterDescriptor.RADIXOR_REDUCTION_MODE_OPTION));
        assertEquals(0, repository.cachedModelCount());

        assertDoesNotThrow(() -> CompiledAnalyzerPlan.compile(descriptor(descriptor), repository.asRegistry()));
        final RadixorModelHandle cached = repository.findCached(model).orElseThrow();
        assertEquals(model.analyzerLanguage(), cached.language());
        assertEquals(model.modelIdentifier(), cached.modelIdentifier());
        assertEquals(model.modelResource(), cached.modelResource());
        assertEquals(model.modelFingerprint(), cached.modelFingerprint());
        assertEquals(1, repository.cachedModelCount());
    }

    private static void verifyBundledModelCatalogEntryInWorker(final RadixorBundledModel model)
            throws IOException, InterruptedException {
        final String javaExecutableName = System.getProperty("os.name").startsWith("Windows")
                ? "java.exe"
                : "java";
        final Path javaExecutable = Path.of(System.getProperty("java.home"), "bin", javaExecutableName);
        final Process process = new ProcessBuilder(
                javaExecutable.toString(),
                "-cp",
                System.getProperty("java.class.path"),
                CatalogEntryVerifier.class.getName(),
                model.name())
                .redirectErrorStream(true)
                .start();
        final byte[] outputBytes = process.getInputStream().readAllBytes();
        final int exitCode = process.waitFor();
        final String output = new String(outputBytes, StandardCharsets.UTF_8);
        assertEquals(0, exitCode, "Catalog verifier failed for " + model.modelIdentifier() + ": " + output);
    }

    /**
     * Isolated test worker used to verify each large bundled trie in its own JVM.
     */
    public static final class CatalogEntryVerifier {

        private CatalogEntryVerifier() {
        }

        /**
         * Verifies one bundled model catalog entry.
         *
         * @param args single enum constant name
         */
        public static void main(final String[] args) {
            if (args.length != EXPECTED_VERIFIER_ARGUMENTS) {
                throw new IllegalArgumentException("Expected one bundled model name argument.");
            }
            verifyBundledModelCatalogEntry(RadixorBundledModel.valueOf(args[0]));
        }
    }

    private record RepositoryLoadTask(
            RadixorBundledModelRepository repository,
            CountDownLatch start) implements Callable<RadixorModelHandle> {

        @Override
        public RadixorModelHandle call() throws Exception {
            this.start.await();
            return this.repository.getOrLoadCached(RadixorBundledModel.YI);
        }
    }
}

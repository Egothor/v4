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

package org.egothor.kernel.api.spi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.egothor.kernel.api.configuration.BarrelProfile;
import org.egothor.kernel.api.configuration.ChecksumPolicy;
import org.egothor.kernel.api.configuration.CodecPolicy;
import org.egothor.kernel.api.configuration.CpuProfile;
import org.egothor.kernel.api.configuration.KernelConfiguration;
import org.egothor.kernel.api.configuration.QueryProfile;
import org.egothor.kernel.api.configuration.SpiConfiguration;
import org.egothor.kernel.api.configuration.StorageProfile;
import org.egothor.kernel.api.exception.ConfigurationValidationException;
import org.egothor.kernel.api.exception.PluginResolutionException;
import org.egothor.kernel.api.posting.PostingCodec;
import org.egothor.kernel.api.posting.PostingCodecCapabilities;
import org.egothor.kernel.api.posting.PostingCodecDescriptor;
import org.egothor.kernel.api.posting.PostingCodecKind;
import org.egothor.kernel.api.posting.PostingDecodeInput;
import org.egothor.kernel.api.posting.PostingDecodeResult;
import org.egothor.kernel.api.posting.PostingEncodeInput;
import org.egothor.kernel.api.posting.PostingEncodeResult;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.junit.jupiter.api.Test;

final class PluginResolverTest {

    @Test
    void resolvesPluginAndAppliesDefaultValuesBeforeFactoryInvocation() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.default",
                List.of(integerParameter("pageBytes", false, "4096", "1", "65536")));
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();

        ResolvedPluginSet resolvedPluginSet = resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.default")));

        TestPostingCodec codec = assertInstanceOf(TestPostingCodec.class,
                resolvedPluginSet.require(PostingCodec.class, "test.codec.default"));
        IntegerConfigurationValue pageBytes = assertInstanceOf(IntegerConfigurationValue.class,
                codec.configuration.values().get("pageBytes"));
        assertEquals(4096L, pageBytes.value());
    }

    @Test
    void rejectsUnknownConfigurationParameter() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.unknown", List.of());
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        PluginConfiguration configuration = new PluginConfiguration("test.codec.unknown",
                Map.of("unexpected", new StringConfigurationValue("value")));

        assertThrows(ConfigurationValidationException.class,
                () -> resolver.resolve(registry, creationContext(), List.of(configuration)));
    }

    @Test
    void rejectsMissingRequiredConfigurationParameter() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.required",
                List.of(integerParameter("pageBytes", true, "", "1", "65536")));
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();

        assertThrows(ConfigurationValidationException.class, () -> resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.required"))));
    }

    @Test
    void rejectsConfigurationTypeMismatch() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.type",
                List.of(new ConfigurationParameterDescriptor("enabled", ConfigurationParameterType.BOOLEAN, true, "",
                        "", "", List.of(), "Whether the plugin is enabled.")));
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        PluginConfiguration configuration = new PluginConfiguration("test.codec.type",
                Map.of("enabled", new StringConfigurationValue("true")));

        assertThrows(ConfigurationValidationException.class,
                () -> resolver.resolve(registry, creationContext(), List.of(configuration)));
    }

    @Test
    void acceptsInclusiveNumericBoundsAndRejectsValuesOutsideBounds() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.bounds",
                List.of(integerParameter("pageBytes", true, "", "4", "64")));
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        PluginConfiguration minimumConfiguration = new PluginConfiguration("test.codec.bounds",
                Map.of("pageBytes", new IntegerConfigurationValue(4L)));
        PluginConfiguration maximumConfiguration = new PluginConfiguration("test.codec.bounds",
                Map.of("pageBytes", new IntegerConfigurationValue(64L)));
        PluginConfiguration tooSmallConfiguration = new PluginConfiguration("test.codec.bounds",
                Map.of("pageBytes", new IntegerConfigurationValue(3L)));
        PluginConfiguration tooLargeConfiguration = new PluginConfiguration("test.codec.bounds",
                Map.of("pageBytes", new IntegerConfigurationValue(65L)));

        resolver.resolve(registry, creationContext(), List.of(minimumConfiguration)).close();
        resolver.resolve(registry, creationContext(), List.of(maximumConfiguration)).close();
        assertThrows(ConfigurationValidationException.class,
                () -> resolver.resolve(registry, creationContext(), List.of(tooSmallConfiguration)));
        assertThrows(ConfigurationValidationException.class,
                () -> resolver.resolve(registry, creationContext(), List.of(tooLargeConfiguration)));
    }

    @Test
    void rejectsEnumValueOutsideAllowedSet() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.enum",
                List.of(new ConfigurationParameterDescriptor("mode", ConfigurationParameterType.ENUM, true, "", "", "",
                        List.of("FAST", "STRICT"), "Collision handling mode.")));
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        PluginConfiguration configuration = new PluginConfiguration("test.codec.enum",
                Map.of("mode", new EnumConfigurationValue("AUDITABLE")));

        assertThrows(ConfigurationValidationException.class,
                () -> resolver.resolve(registry, creationContext(), List.of(configuration)));
    }

    @Test
    void rejectsDuplicateProviderIdsDuringRegistryCreation() {
        TestPostingCodecProvider firstProvider = new TestPostingCodecProvider("test.codec.duplicate", List.of());
        TestPostingCodecProvider secondProvider = new TestPostingCodecProvider("test.codec.duplicate", List.of());

        assertThrows(PluginResolutionException.class,
                () -> PluginRegistries.of(List.of(firstProvider, secondProvider)));
    }

    @Test
    void rejectsDescriptorComponentTypeThatDoesNotMatchProviderInterface() {
        PluginDescriptor descriptor = descriptor("test.codec.mismatch", PluginComponentType.SCORING_MODEL, List.of());
        TestPostingCodecProvider provider = new TestPostingCodecProvider(descriptor);
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();

        assertThrows(PluginResolutionException.class, () -> resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.mismatch"))));
    }

    @Test
    void closesResolvedPluginsInReverseCreationOrderAndOnlyOnce() {
        ArrayList<String> closeOrder = new ArrayList<>();
        TestPostingCodecProvider firstProvider = new TestPostingCodecProvider("test.codec.first", List.of(),
                closeOrder);
        TestPostingCodecProvider secondProvider = new TestPostingCodecProvider("test.codec.second", List.of(),
                closeOrder);
        PluginRegistry registry = PluginRegistries.of(List.of(firstProvider, secondProvider));
        PluginResolver resolver = new PluginResolver();
        ResolvedPluginSet resolvedPluginSet = resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.first"), PluginConfiguration.empty("test.codec.second")));

        resolvedPluginSet.close();
        resolvedPluginSet.close();

        assertEquals(List.of("test.codec.second", "test.codec.first"), closeOrder);
    }

    @Test
    void reportsCloseFailuresThroughPluginResolutionException() {
        TestPostingCodecProvider provider = new TestPostingCodecProvider("test.codec.close-failure", List.of(),
                new ArrayList<>(), true);
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        ResolvedPluginSet resolvedPluginSet = resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.close-failure")));

        assertThrows(PluginResolutionException.class, resolvedPluginSet::close);
    }

    @Test
    void persistentPluginReferenceRejectsBlankFields() {
        assertThrows(IllegalArgumentException.class, () -> new PersistentPluginReference("test.codec", "", "hash"));
    }

    @Test
    void closesPartiallyResolvedPluginsWhenLaterProviderCreationFails() {
        ArrayList<String> closeOrder = new ArrayList<>();
        TestPostingCodecProvider firstProvider = new TestPostingCodecProvider("test.codec.partial-first", List.of(),
                closeOrder);
        TestPostingCodecProvider secondProvider = TestPostingCodecProvider.failingCreate("test.codec.partial-second",
                closeOrder);
        PluginRegistry registry = PluginRegistries.of(List.of(firstProvider, secondProvider));
        PluginResolver resolver = new PluginResolver();

        assertThrows(PluginResolutionException.class,
                () -> resolver.resolve(registry, creationContext(),
                        List.of(PluginConfiguration.empty("test.codec.partial-first"),
                                PluginConfiguration.empty("test.codec.partial-second"))));

        assertEquals(List.of("test.codec.partial-first"), closeOrder);
    }

    @Test
    @SuppressWarnings("PMD.DoNotUseThreads")
    void restoresInterruptStatusWhenPluginCloseIsInterrupted() {
        Thread.interrupted();
        assertFalse(Thread.currentThread().isInterrupted());
        TestPostingCodecProvider provider = TestPostingCodecProvider.interruptingClose("test.codec.interrupt",
                new ArrayList<>());
        PluginRegistry registry = PluginRegistries.of(List.of(provider));
        PluginResolver resolver = new PluginResolver();
        ResolvedPluginSet resolvedPluginSet = resolver.resolve(registry, creationContext(),
                List.of(PluginConfiguration.empty("test.codec.interrupt")));

        assertThrows(PluginResolutionException.class, resolvedPluginSet::close);
        assertTrue(Thread.currentThread().isInterrupted());
        Thread.interrupted();
    }

    private static ConfigurationParameterDescriptor integerParameter(final String name, final boolean required,
            final String defaultValue, final String minimumValue, final String maximumValue) {
        return new ConfigurationParameterDescriptor(name, ConfigurationParameterType.INTEGER, required, defaultValue,
                minimumValue, maximumValue, List.of(), "Integer test parameter.");
    }

    private static PluginCreationContext creationContext() {
        return PluginCreationContext.current(kernelConfiguration(),
                new SchemaSnapshot(1L, List.of(), List.of(), List.of()), Clock.systemUTC());
    }

    private static KernelConfiguration kernelConfiguration() {
        return new KernelConfiguration(new StorageProfile(16_384, 4_096, true, 4_096, ChecksumPolicy.PAGE_AND_FOOTER),
                new CpuProfile(false, "AUTO", 64, true), new BarrelProfile("TEST", 0.70D, 0.92D, 0.25D),
                new CodecPolicy(List.of(PostingCodecKind.INLINE_SMALL), 1, 0.08D),
                new QueryProfile(true, true, false, false), new SpiConfiguration(true, List.of()));
    }

    private static PluginDescriptor descriptor(final String pluginId, final PluginComponentType componentType,
            final List<ConfigurationParameterDescriptor> schema) {
        return new PluginDescriptor(pluginId, componentType, "1.0.0", "1", "kernel-api", "[0.1,1.0)",
                Map.of("test", "true"), schema);
    }

    private static final class TestPostingCodecProvider implements PostingCodecProvider {
        private final PluginDescriptor descriptor;
        private final List<String> closeOrder;
        private final boolean failOnClose;
        private final boolean failOnCreate;
        private final boolean interruptOnClose;

        private TestPostingCodecProvider(final String pluginId,
                final List<ConfigurationParameterDescriptor> configurationSchema) {
            this(pluginId, configurationSchema, new ArrayList<>(), false);
        }

        private TestPostingCodecProvider(final String pluginId,
                final List<ConfigurationParameterDescriptor> configurationSchema, final List<String> closeOrder) {
            this(pluginId, configurationSchema, closeOrder, false);
        }

        private TestPostingCodecProvider(final String pluginId,
                final List<ConfigurationParameterDescriptor> configurationSchema, final List<String> closeOrder,
                final boolean failOnClose) {
            this(PluginResolverTest.descriptor(pluginId, PluginComponentType.POSTING_CODEC, configurationSchema),
                    closeOrder, failOnClose, false, false);
        }

        private static TestPostingCodecProvider failingCreate(final String pluginId, final List<String> closeOrder) {
            return new TestPostingCodecProvider(
                    PluginResolverTest.descriptor(pluginId, PluginComponentType.POSTING_CODEC, List.of()), closeOrder,
                    false, true, false);
        }

        private static TestPostingCodecProvider interruptingClose(final String pluginId,
                final List<String> closeOrder) {
            return new TestPostingCodecProvider(
                    PluginResolverTest.descriptor(pluginId, PluginComponentType.POSTING_CODEC, List.of()), closeOrder,
                    false, false, true);
        }

        private TestPostingCodecProvider(final PluginDescriptor descriptor) {
            this(descriptor, new ArrayList<>(), false, false, false);
        }

        private TestPostingCodecProvider(final PluginDescriptor descriptor, final List<String> closeOrder,
                final boolean failOnClose, final boolean failOnCreate, final boolean interruptOnClose) {
            this.descriptor = descriptor;
            this.closeOrder = closeOrder;
            this.failOnClose = failOnClose;
            this.failOnCreate = failOnCreate;
            this.interruptOnClose = interruptOnClose;
        }

        @Override
        public PluginDescriptor descriptor() {
            return descriptor;
        }

        @Override
        public PostingCodec create(final PluginCreationContext context, final PluginConfiguration configuration) {
            if (failOnCreate) {
                throw new IllegalStateException("create failure");
            }
            return new TestPostingCodec(descriptor, configuration, closeOrder, failOnClose, interruptOnClose);
        }
    }

    @SuppressWarnings("try")
    private static final class TestPostingCodec implements PostingCodec, AutoCloseable {
        private final PluginDescriptor descriptor;
        private final PluginConfiguration configuration;
        private final List<String> closeOrder;
        private final boolean failOnClose;
        private final boolean interruptOnClose;

        private TestPostingCodec(final PluginDescriptor descriptor, final PluginConfiguration configuration,
                final List<String> closeOrder, final boolean failOnClose, final boolean interruptOnClose) {
            this.descriptor = descriptor;
            this.configuration = configuration;
            this.closeOrder = closeOrder;
            this.failOnClose = failOnClose;
            this.interruptOnClose = interruptOnClose;
        }

        @Override
        public PostingCodecDescriptor descriptor() {
            return new PostingCodecDescriptor(PostingCodecKind.INLINE_SMALL, descriptor,
                    new PostingCodecCapabilities(false, false, false, false));
        }

        @Override
        public PostingEncodeResult encode(final PostingEncodeInput input) {
            throw new UnsupportedOperationException("Test codec does not encode postings.");
        }

        @Override
        public PostingDecodeResult decode(final PostingDecodeInput input, final int[] localDocIdsOut,
                final int[] frequenciesOut) {
            return new PostingDecodeResult(0, true);
        }

        @Override
        public void close() throws InterruptedException {
            closeOrder.add(descriptor.pluginId());
            if (interruptOnClose) {
                throw new InterruptedException("interrupted close");
            }
            if (failOnClose) {
                throw new IllegalStateException("close failure");
            }
        }
    }
}

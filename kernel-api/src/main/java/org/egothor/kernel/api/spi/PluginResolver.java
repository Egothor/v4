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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.dynamization.BarrelPlacementStrategy;
import org.egothor.kernel.api.dynamization.DynamizationStrategy;
import org.egothor.kernel.api.exception.ConfigurationValidationException;
import org.egothor.kernel.api.exception.PluginResolutionException;
import org.egothor.kernel.api.posting.PostingCodec;
import org.egothor.kernel.api.posting.PostingLayoutPlanner;
import org.egothor.kernel.api.scoring.ScoringKernel;
import org.egothor.kernel.api.storage.StorageBackend;
import org.egothor.kernel.api.term.TermHashFunction;

/**
 * Validates plugin descriptors and configuration, instantiates providers, and returns a resolved plugin set.
 *
 * <p>The resolver is deliberately part of the SPI control plane. It performs schema validation,
 * provider/component compatibility checks, and instance type checks before readers or executors are
 * constructed. The resulting {@link ResolvedPluginSet} contains concrete instances; query execution
 * should use those instances directly and must not call the resolver or registry in posting/scoring
 * hot loops.
 *
 * <p><strong>Thread safety:</strong> this resolver is immutable and thread-safe.
 */
public final class PluginResolver {

    /**
     * Creates a plugin resolver instance.
     */
    public PluginResolver() {
    }

    /**
     * Resolves configured plugin instances from the supplied registry.
     *
     * @param registry discovered provider registry
     * @param context immutable creation context
     * @param configurations plugin configurations in deterministic resolution order
     * @return resolved plugin set owning created instances
     * @throws NullPointerException if any argument or list item is {@code null}
     * @throws ConfigurationValidationException if configuration violates the provider schema
     * @throws PluginResolutionException if provider metadata is inconsistent or instance creation fails
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public ResolvedPluginSet resolve(final PluginRegistry registry, final PluginCreationContext context,
                                     final List<PluginConfiguration> configurations) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(context, "context");
        ArrayList<PluginConfiguration> requestedConfigurations = copyAndValidateConfigurations(configurations);
        ArrayList<ResolvedPlugin<?>> resolvedPlugins = new ArrayList<>(requestedConfigurations.size());
        try {
            for (PluginConfiguration configuration : requestedConfigurations) {
                PluginProvider<?> provider = registry.requireProvider(
                        resolveComponentInterface(registry, configuration.pluginId()), configuration.pluginId());
                ResolvedPlugin<?> resolvedPlugin = resolveOne(provider, context, configuration);
                resolvedPlugins.add(resolvedPlugin);
            }
            return new ResolvedPluginSet(resolvedPlugins);
        } catch (ConfigurationValidationException | PluginResolutionException exception) {
            closePartiallyResolvedPlugins(resolvedPlugins, exception);
            throw exception;
        } catch (RuntimeException exception) {
            PluginResolutionException resolutionException = new PluginResolutionException(
                    "Failed to resolve plugin set from validated configuration.", exception);
            closePartiallyResolvedPlugins(resolvedPlugins, resolutionException);
            throw resolutionException;
        }
    }

    private static ArrayList<PluginConfiguration> copyAndValidateConfigurations(
            final List<PluginConfiguration> configurations) {
        Objects.requireNonNull(configurations, "configurations");
        HashMap<String, Boolean> configuredPluginIds = new HashMap<>(Math.max(16, configurations.size() * 2));
        ArrayList<PluginConfiguration> copiedConfigurations = new ArrayList<>(configurations.size());
        for (int index = 0; index < configurations.size(); index++) {
            PluginConfiguration configuration = Objects.requireNonNull(configurations.get(index),
                    "configurations[" + index + "]");
            if (configuredPluginIds.putIfAbsent(configuration.pluginId(), Boolean.TRUE) != null) {
                throw new ConfigurationValidationException("Duplicate plugin configuration for plugin id: "
                        + configuration.pluginId());
            }
            copiedConfigurations.add(configuration);
        }
        return copiedConfigurations;
    }

    private static void closePartiallyResolvedPlugins(final List<ResolvedPlugin<?>> resolvedPlugins,
                                                      final RuntimeException resolutionFailure) {
        if (resolvedPlugins.isEmpty()) {
            return;
        }
        try {
            new ResolvedPluginSet(resolvedPlugins).close();
        } catch (PluginResolutionException closeFailure) {
            resolutionFailure.addSuppressed(closeFailure);
        }
    }

    private static Class<?> resolveComponentInterface(final PluginRegistry registry, final String pluginId) {
        for (PluginProvider<?> provider : registry.providers()) {
            PluginDescriptor descriptor = Objects.requireNonNull(provider.descriptor(), "provider descriptor");
            if (descriptor.pluginId().equals(pluginId)) {
                return Objects.requireNonNull(provider.componentInterface(), "provider componentInterface");
            }
        }
        throw new PluginResolutionException("No plugin provider is registered for plugin id: " + pluginId);
    }

    private static <T> ResolvedPlugin<T> resolveOne(final PluginProvider<T> provider,
                                                    final PluginCreationContext context,
                                                    final PluginConfiguration requestedConfiguration) {
        Objects.requireNonNull(provider, "provider");
        PluginDescriptor descriptor = Objects.requireNonNull(provider.descriptor(), "provider descriptor");
        Class<T> componentInterface = Objects.requireNonNull(provider.componentInterface(), "provider componentInterface");
        validateComponentType(componentInterface, descriptor);
        PluginConfiguration effectiveConfiguration = validateAndApplyDefaults(descriptor, requestedConfiguration);
        T instance = createPluginInstance(provider, context, effectiveConfiguration, descriptor);
        if (instance == null) {
            throw new PluginResolutionException("Plugin provider returned null instance for plugin id: "
                    + descriptor.pluginId());
        }
        if (!componentInterface.isInstance(instance)) {
            throw new PluginResolutionException("Plugin provider returned instance of " + instance.getClass().getName()
                    + " which does not implement " + componentInterface.getName() + " for plugin id: "
                    + descriptor.pluginId());
        }
        return new ResolvedPlugin<>(descriptor, effectiveConfiguration, provider, componentInterface, instance);
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private static <T> T createPluginInstance(final PluginProvider<T> provider,
                                              final PluginCreationContext context,
                                              final PluginConfiguration effectiveConfiguration,
                                              final PluginDescriptor descriptor) {
        try {
            return provider.create(context, effectiveConfiguration);
        } catch (RuntimeException exception) {
            throw new PluginResolutionException("Plugin provider failed to create instance for plugin id: "
                    + descriptor.pluginId(), exception);
        }
    }

    private static void validateComponentType(final Class<?> componentInterface, final PluginDescriptor descriptor) {
        PluginComponentType expectedComponentType = expectedComponentType(componentInterface);
        if (expectedComponentType != descriptor.componentType()) {
            throw new PluginResolutionException("Plugin descriptor componentType " + descriptor.componentType()
                    + " does not match provider component interface " + componentInterface.getName()
                    + "; expected " + expectedComponentType + " for plugin id: " + descriptor.pluginId());
        }
    }

    private static PluginComponentType expectedComponentType(final Class<?> componentInterface) {
        if (componentInterface.equals(PostingCodec.class)) {
            return PluginComponentType.POSTING_CODEC;
        }
        if (componentInterface.equals(PostingLayoutPlanner.class)) {
            return PluginComponentType.POSTING_LAYOUT_PLANNER;
        }
        if (componentInterface.equals(DynamizationStrategy.class)) {
            return PluginComponentType.DYNAMIZATION_STRATEGY;
        }
        if (componentInterface.equals(BarrelPlacementStrategy.class)) {
            return PluginComponentType.BARREL_PLACEMENT_POLICY;
        }
        if (componentInterface.equals(ScoringKernel.class)) {
            return PluginComponentType.SCORING_MODEL;
        }
        if (componentInterface.equals(StorageBackend.class)) {
            return PluginComponentType.STORAGE_BACKEND;
        }
        if (componentInterface.equals(TermHashFunction.class)) {
            return PluginComponentType.TERM_HASH_FUNCTION;
        }
        throw new PluginResolutionException("Unsupported plugin component interface: " + componentInterface.getName());
    }

    private static PluginConfiguration validateAndApplyDefaults(final PluginDescriptor descriptor,
                                                                final PluginConfiguration configuration) {
        if (!descriptor.pluginId().equals(configuration.pluginId())) {
            throw new ConfigurationValidationException("Configuration pluginId " + configuration.pluginId()
                    + " does not match descriptor pluginId: " + descriptor.pluginId());
        }
        HashMap<String, ConfigurationParameterDescriptor> schemaByName = new HashMap<>(
                Math.max(16, descriptor.configurationSchema().size() * 2));
        for (ConfigurationParameterDescriptor parameter : descriptor.configurationSchema()) {
            ConfigurationParameterDescriptor previous = schemaByName.putIfAbsent(parameter.name(), parameter);
            if (previous != null) {
                throw new ConfigurationValidationException("Duplicate configuration parameter in plugin schema: "
                        + parameter.name() + " for plugin id: " + descriptor.pluginId());
            }
        }
        for (String configuredName : configuration.values().keySet()) {
            if (!schemaByName.containsKey(configuredName)) {
                throw new ConfigurationValidationException("Unknown configuration parameter '" + configuredName
                        + "' for plugin id: " + descriptor.pluginId());
            }
        }
        HashMap<String, PluginConfigurationValue> effectiveValues = new HashMap<>(schemaByName.size());
        for (ConfigurationParameterDescriptor parameter : descriptor.configurationSchema()) {
            PluginConfigurationValue value = configuration.values().get(parameter.name());
            if (value == null) {
                if (!parameter.defaultValue().isBlank()) {
                    value = parseDefaultValue(parameter);
                } else if (parameter.required()) {
                    throw new ConfigurationValidationException("Missing required configuration parameter '"
                            + parameter.name() + "' for plugin id: " + descriptor.pluginId());
                }
            }
            if (value != null) {
                validateValue(descriptor, parameter, value);
                effectiveValues.put(parameter.name(), value);
            }
        }
        return new PluginConfiguration(configuration.pluginId(), effectiveValues);
    }

    private static PluginConfigurationValue parseDefaultValue(final ConfigurationParameterDescriptor parameter) {
        return switch (parameter.type()) {
            case STRING -> new StringConfigurationValue(parameter.defaultValue());
            case BOOLEAN -> parseBooleanDefault(parameter);
            case INTEGER -> parseIntegerDefault(parameter);
            case DECIMAL -> parseDecimalDefault(parameter);
            case ENUM -> new EnumConfigurationValue(parameter.defaultValue());
            case STRING_LIST -> new StringListConfigurationValue(parseStringList(parameter.defaultValue()));
        };
    }

    private static BooleanConfigurationValue parseBooleanDefault(final ConfigurationParameterDescriptor parameter) {
        String value = parameter.defaultValue();
        if ("true".equals(value)) {
            return new BooleanConfigurationValue(true);
        }
        if ("false".equals(value)) {
            return new BooleanConfigurationValue(false);
        }
        throw new ConfigurationValidationException("Invalid boolean default value for configuration parameter '"
                + parameter.name() + "': " + value);
    }

    private static IntegerConfigurationValue parseIntegerDefault(final ConfigurationParameterDescriptor parameter) {
        String value = parameter.defaultValue();
        try {
            return new IntegerConfigurationValue(Long.parseLong(value));
        } catch (NumberFormatException exception) {
            throw new ConfigurationValidationException("Invalid integer default value for configuration parameter '"
                    + parameter.name() + "': " + value, exception);
        }
    }

    private static DecimalConfigurationValue parseDecimalDefault(final ConfigurationParameterDescriptor parameter) {
        String value = parameter.defaultValue();
        try {
            return new DecimalConfigurationValue(new BigDecimal(value));
        } catch (NumberFormatException exception) {
            throw new ConfigurationValidationException("Invalid decimal default value for configuration parameter '"
                    + parameter.name() + "': " + value, exception);
        }
    }

    private static List<String> parseStringList(final String value) {
        if (value.isEmpty()) {
            return List.of();
        }
        int itemCount = 1;
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) == ',') {
                itemCount++;
            }
        }
        ArrayList<String> items = new ArrayList<>(itemCount);
        int itemStartIndex = 0;
        for (int index = 0; index < value.length(); index++) {
            if (value.charAt(index) == ',') {
                items.add(value.substring(itemStartIndex, index));
                itemStartIndex = index + 1;
            }
        }
        items.add(value.substring(itemStartIndex));
        return items;
    }

    private static void validateValue(final PluginDescriptor descriptor,
                                      final ConfigurationParameterDescriptor parameter,
                                      final PluginConfigurationValue value) {
        if (value.type() != parameter.type()) {
            throw new ConfigurationValidationException("Configuration parameter '" + parameter.name()
                    + "' for plugin id " + descriptor.pluginId() + " has type " + value.type()
                    + " but schema requires " + parameter.type());
        }
        if (!parameter.allowedValues().isEmpty()) {
            validateAllowedValue(descriptor, parameter, value);
        }
        validateNumericBounds(descriptor, parameter, value);
    }

    private static void validateAllowedValue(final PluginDescriptor descriptor,
                                             final ConfigurationParameterDescriptor parameter,
                                             final PluginConfigurationValue value) {
        if (value instanceof StringListConfigurationValue stringListValue) {
            for (String item : stringListValue.values()) {
                if (!parameter.allowedValues().contains(item)) {
                    throw new ConfigurationValidationException("Configuration parameter '" + parameter.name()
                            + "' for plugin id " + descriptor.pluginId() + " contains disallowed value: " + item);
                }
            }
            return;
        }
        if (!parameter.allowedValues().contains(value.asText())) {
            throw new ConfigurationValidationException("Configuration parameter '" + parameter.name()
                    + "' for plugin id " + descriptor.pluginId() + " has disallowed value: " + value.asText());
        }
    }

    private static void validateNumericBounds(final PluginDescriptor descriptor,
                                              final ConfigurationParameterDescriptor parameter,
                                              final PluginConfigurationValue value) {
        if (parameter.type() != ConfigurationParameterType.INTEGER && parameter.type() != ConfigurationParameterType.DECIMAL) {
            return;
        }
        BigDecimal numericValue = numericValue(value);
        if (!parameter.minimumValue().isBlank()) {
            BigDecimal minimumValue = parseBound(parameter, parameter.minimumValue(), "minimumValue");
            if (numericValue.compareTo(minimumValue) < 0) {
                throw new ConfigurationValidationException("Configuration parameter '" + parameter.name()
                        + "' for plugin id " + descriptor.pluginId() + " is below minimum " + parameter.minimumValue()
                        + ": " + value.asText());
            }
        }
        if (!parameter.maximumValue().isBlank()) {
            BigDecimal maximumValue = parseBound(parameter, parameter.maximumValue(), "maximumValue");
            if (numericValue.compareTo(maximumValue) > 0) {
                throw new ConfigurationValidationException("Configuration parameter '" + parameter.name()
                        + "' for plugin id " + descriptor.pluginId() + " is above maximum " + parameter.maximumValue()
                        + ": " + value.asText());
            }
        }
    }

    private static BigDecimal numericValue(final PluginConfigurationValue value) {
        if (value instanceof IntegerConfigurationValue integerValue) {
            return BigDecimal.valueOf(integerValue.value());
        }
        if (value instanceof DecimalConfigurationValue decimalValue) {
            return decimalValue.value();
        }
        throw new ConfigurationValidationException("Configuration value type " + value.type()
                + " cannot be validated as a numeric value.");
    }

    private static BigDecimal parseBound(final ConfigurationParameterDescriptor parameter, final String bound,
                                         final String boundName) {
        try {
            return new BigDecimal(bound);
        } catch (NumberFormatException exception) {
            throw new ConfigurationValidationException("Invalid " + boundName + " for configuration parameter '"
                    + parameter.name() + "': " + bound, exception);
        }
    }
}

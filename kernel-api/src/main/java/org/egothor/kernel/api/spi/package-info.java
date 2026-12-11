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

/**
 * SPI discovery, validation, instantiation, resolution, and lifecycle contracts.
 *
 * <p>The SPI package is the control-plane bridge between public API contracts and replaceable
 * implementation modules. A plugin provider exposes immutable metadata through
 * {@link org.egothor.kernel.api.spi.PluginDescriptor}, declares the component interface it creates,
 * and constructs a concrete instance from a validated
 * {@link org.egothor.kernel.api.spi.PluginConfiguration}. The kernel resolves providers before
 * readers, writers, scorers, or executors enter the data plane.
 *
 * <p>The intended lifecycle is:</p>
 *
 * <ol>
 *   <li>discover providers, for example through JPMS {@code provides}/ {@code uses} declarations
 *       or explicit built-in registration;</li>
 *   <li>create an immutable {@link org.egothor.kernel.api.spi.PluginRegistry};</li>
 *   <li>validate enabled plugin configuration through
 *       {@link org.egothor.kernel.api.spi.PluginResolver};</li>
 *   <li>instantiate concrete plugin components and store them in a
 *       {@link org.egothor.kernel.api.spi.ResolvedPluginSet};</li>
 *   <li>inject direct component references into readers, writers, planners, scorers, storage
 *       backends, and specialized executors;</li>
 *   <li>close the resolved set when its owning kernel runtime or manifest snapshot is retired.</li>
 * </ol>
 *
 * <p>Data-plane code must not perform registry lookup, reflection, {@code ServiceLoader} discovery,
 * or string-based plugin dispatch inside posting decode, scoring, or top-K collection loops. When a
 * persistent structure is produced by a plugin, it should record a
 * {@link org.egothor.kernel.api.spi.PersistentPluginReference}; reader opening resolves that
 * reference once and then uses direct object references.
 */
package org.egothor.kernel.api.spi;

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

package org.egothor.server.internal.lifecycle;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Deterministic internal service lifecycle registry.
 *
 * <p>The registry is constructed explicitly by code. It performs no classpath scanning, reflection,
 * {@link java.util.ServiceLoader} discovery, or dynamic plugin lookup.</p>
 */
public final class InternalServiceRegistry {

    private final List<InternalServerService> services;

    /**
     * Creates a registry from an explicit service list.
     *
     * @param services services to manage; must not be {@code null}
     * @throws IllegalArgumentException if a service is {@code null}, has a blank name, or duplicates
     *         another service name
     */
    public InternalServiceRegistry(final List<InternalServerService> services) {
        Objects.requireNonNull(services, "services");
        this.services = List.copyOf(services);
        validateServices(this.services);
    }

    /**
     * Starts all services in list order.
     *
     * @param context runtime context; must not be {@code null}
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void startAll(final ServerRuntimeContext context) {
        Objects.requireNonNull(context, "context");
        int startedCount = 0;
        try {
            for (final InternalServerService service : services) {
                service.start(context);
                startedCount++;
            }
        } catch (final RuntimeException exception) {
            final RuntimeException stopFailure = stopStarted(startedCount);
            if (stopFailure != null) {
                exception.addSuppressed(stopFailure);
            }
            throw exception;
        }
    }

    /**
     * Stops all services in reverse list order.
     */
    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    public void stopAll() {
        RuntimeException firstFailure = null;
        for (int index = services.size() - 1; index >= 0; index--) {
            try {
                services.get(index).stop();
            } catch (final RuntimeException exception) {
                if (firstFailure == null) {
                    firstFailure = exception;
                } else {
                    firstFailure.addSuppressed(exception);
                }
            }
        }
        if (firstFailure != null) {
            throw firstFailure;
        }
    }

    @SuppressWarnings("PMD.AvoidCatchingGenericException")
    private RuntimeException stopStarted(final int startedCount) {
        RuntimeException firstFailure = null;
        for (int index = startedCount - 1; index >= 0; index--) {
            try {
                services.get(index).stop();
            } catch (final RuntimeException exception) {
                if (firstFailure == null) {
                    firstFailure = exception;
                } else {
                    firstFailure.addSuppressed(exception);
                }
            }
        }
        return firstFailure;
    }

    private static void validateServices(final List<InternalServerService> services) {
        final Set<String> names = new HashSet<>();
        for (final InternalServerService service : services) {
            Objects.requireNonNull(service, "services contains null");
            final String name = service.name();
            if (name == null || name.isBlank()) {
                throw new IllegalArgumentException("Internal service name must not be blank.");
            }
            if (!names.add(name)) {
                throw new IllegalArgumentException("Duplicate internal service name: " + name);
            }
        }
    }
}

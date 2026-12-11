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

package org.egothor.server.internal.route;

import java.util.Objects;

/**
 * Descriptor-only declaration of a future HTTP route attachment point.
 *
 * <p>This type contains no handler, request model, response model, router, endpoint execution,
 * OpenAPI generation, or network binding. It is internal to the server module and exists only to
 * reserve a deterministic descriptor shape for later Theta milestones.</p>
 *
 * @param method HTTP method token
 * @param pathTemplate URI path template beginning with {@code /}
 * @param serviceName internal contributing service name
 * @param authenticationRequired whether future execution would require authentication
 * @param description short safe description
 */
public record RouteDescriptor(
        String method,
        String pathTemplate,
        String serviceName,
        boolean authenticationRequired,
        String description) {

    /**
     * Creates a route descriptor.
     *
     * @param method HTTP method token; must contain only {@code A..Z}
     * @param pathTemplate URI path template beginning with {@code /}
     * @param serviceName internal contributing service name; must not be blank
     * @param authenticationRequired authentication requirement flag
     * @param description short safe description; must not be blank
     */
    public RouteDescriptor {
        method = requireUpperMethod(method);
        pathTemplate = requirePath(pathTemplate);
        serviceName = requireText(serviceName, "serviceName");
        description = requireText(description, "description");
    }

    private static String requireUpperMethod(final String value) {
        final String methodValue = requireText(value, "method");
        for (int index = 0; index < methodValue.length(); index++) {
            final char ch = methodValue.charAt(index);
            if (ch < 'A' || ch > 'Z') {
                throw new IllegalArgumentException("Route method must contain only uppercase ASCII letters.");
            }
        }
        return methodValue;
    }

    private static String requirePath(final String value) {
        final String path = requireText(value, "pathTemplate");
        if (!path.startsWith("/")) {
            throw new IllegalArgumentException("Route pathTemplate must begin with '/'.");
        }
        return path;
    }

    private static String requireText(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        return value.trim();
    }
}

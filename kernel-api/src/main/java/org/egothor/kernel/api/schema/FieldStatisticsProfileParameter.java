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

package org.egothor.kernel.api.schema;

import java.util.Objects;

/**
 * Immutable configured parameter for a field statistics profile.
 *
 * <p>Parameters are semantic compatibility inputs. Names and values are intentionally strings so
 * public schema metadata does not expose resident binary layout structures. Built-in profiles use a
 * small fixed set of validated parameter names.</p>
 *
 * @param name stable non-blank parameter name
 * @param value stable non-blank parameter value
 */
public record FieldStatisticsProfileParameter(String name, String value) implements Comparable<FieldStatisticsProfileParameter> {

    /**
     * Creates a validated profile parameter.
     *
     * @param name stable non-blank parameter name
     * @param value stable non-blank parameter value
     * @throws NullPointerException if a value is {@code null}
     * @throws IllegalArgumentException if a value is blank
     */
    public FieldStatisticsProfileParameter {
        name = Objects.requireNonNull(name, "name");
        value = Objects.requireNonNull(value, "value");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank.");
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException("value must not be blank.");
        }
    }

    @Override
    public int compareTo(final FieldStatisticsProfileParameter other) {
        Objects.requireNonNull(other, "other");
        final int nameComparison = this.name.compareTo(other.name);
        if (nameComparison != 0) {
            return nameComparison;
        }
        return this.value.compareTo(other.value);
    }
}

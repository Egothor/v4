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

package org.egothor.server.internal.index;

import org.egothor.kernel.api.term.TermHashCompatibilityDescriptor;

/**
 * Secret-free product-owned term-hash compatibility binding.
 *
 * @param functionKind built-in or external/custom kernel compatibility kind
 * @param functionId technical function id
 * @param functionVersion technical function version
 * @param configFingerprint non-secret kernel-visible function configuration fingerprint
 * @param externalContextFingerprint non-secret external function/context fingerprint, empty for built-ins
 * @param outputBits term hash output width
 * @param compatibilityFingerprint derived descriptor compatibility fingerprint
 */
record IndexTermHashBinding(
        String functionKind,
        String functionId,
        int functionVersion,
        String configFingerprint,
        String externalContextFingerprint,
        int outputBits,
        String compatibilityFingerprint) {

    IndexTermHashBinding {
        functionKind = IndexValidation.validateReference(functionKind, "functionKind");
        functionId = IndexValidation.validateReference(functionId, "functionId");
        functionVersion = IndexValidation.validatePositiveInt(functionVersion + 1, "functionVersion") - 1;
        configFingerprint = IndexValidation.validateReference(configFingerprint, "configFingerprint");
        externalContextFingerprint = IndexValidation.validateOptionalReference(
                externalContextFingerprint,
                "externalContextFingerprint");
        outputBits = IndexValidation.validatePositiveInt(outputBits, "outputBits");
        compatibilityFingerprint = IndexValidation.validateReference(
                compatibilityFingerprint,
                "compatibilityFingerprint");
    }

    static IndexTermHashBinding from(final TermHashCompatibilityDescriptor descriptor) {
        return new IndexTermHashBinding(
                descriptor.functionKind().name(),
                descriptor.functionId(),
                descriptor.functionVersion(),
                descriptor.configFingerprint(),
                descriptor.externalContextFingerprint(),
                descriptor.outputBits(),
                descriptor.compatibilityFingerprint());
    }

    boolean matches(final TermHashCompatibilityDescriptor descriptor) {
        return functionKind.equals(descriptor.functionKind().name())
                && functionId.equals(descriptor.functionId())
                && functionVersion == descriptor.functionVersion()
                && configFingerprint.equals(descriptor.configFingerprint())
                && externalContextFingerprint.equals(descriptor.externalContextFingerprint())
                && outputBits == descriptor.outputBits()
                && compatibilityFingerprint.equals(descriptor.compatibilityFingerprint());
    }
}

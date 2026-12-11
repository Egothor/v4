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

package org.egothor.kernel.analysis.document;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

final class DocumentText {

    private static final int MAX_STABLE_TEXT_CHARS = 128;
    private static final int MAX_MESSAGE_CHARS = 256;
    private static final char[] CONTROL_REPLACEMENTS = {' ', '\t', '\r', '\n'};

    private DocumentText() {
    }

    static String requireStableText(final String text, final String name) {
        return requireBoundedText(text, name, MAX_STABLE_TEXT_CHARS);
    }

    static String requireMessageText(final String text, final String name) {
        return requireBoundedText(text, name, MAX_MESSAGE_CHARS);
    }

    static String requireBoundedText(final String text, final String name, final int maxChars) {
        if (text == null) {
            throw new NullPointerException(name);
        }
        if (text.isBlank()) {
            throw new IllegalArgumentException(name + " must not be blank.");
        }
        if (text.length() > maxChars) {
            throw new IllegalArgumentException(name + " exceeds the maximum length.");
        }
        if (text.indexOf('/') >= 0 || text.indexOf('\\') >= 0) {
            throw new IllegalArgumentException(name + " must not contain path separators.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char current = text.charAt(index);
            if (Character.isISOControl(current) && !isAllowedControl(current)) {
                throw new IllegalArgumentException(name + " contains an unsupported control character.");
            }
        }
        return text;
    }

    static String safeMessage(final String message) {
        return requireMessageText(message, "message");
    }

    static String sha256(final byte[] bytes) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return "sha256:" + HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    static String sha256(final String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    static String safeTextPreviewFree(final ExtractionDiagnosticCode code) {
        return switch (code) {
            case DECLARED_ACTUAL_FORMAT_MISMATCH -> "Declared source format does not match source bytes.";
            case UNSUPPORTED_FORMAT -> "The source format is not supported by this extractor.";
            case RESOURCE_LIMIT_EXCEEDED -> "A configured extraction resource limit was exceeded.";
            case MALFORMED_INPUT -> "The source could not be parsed as a well-formed document.";
            case ENCRYPTED_OR_PASSWORD_PROTECTED -> "Encrypted or password-protected documents are rejected.";
            case ACTIVE_CONTENT_REJECTED -> "Active document content was rejected.";
            case EXTERNAL_RESOURCE_REJECTED -> "An external resource reference was rejected.";
            case OUTPUT_TRUNCATED -> "Extracted text was truncated to configured limits.";
            case CANCELLED -> "Extraction was cancelled.";
            case DEADLINE_EXPIRED -> "Extraction deadline expired.";
            case PARSER_FAILURE -> "The parser failed and the failure was isolated.";
        };
    }

    private static boolean isAllowedControl(final char current) {
        for (char allowed : CONTROL_REPLACEMENTS) {
            if (current == allowed) {
                return true;
            }
        }
        return false;
    }
}

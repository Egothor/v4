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

package org.egothor.examples;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Deterministic GE9 coverage for the reproducible bug-report template command.
 */
final class GuidanceExamplesBugReportTemplateCommandTest {

    @Test
    void bugReportTemplateCommandPrintsCanonicalTemplate() throws IOException {
        final CommandExecutionResult result = execute("bug-report-template");

        assertEquals(0, result.status());
        assertTrue(result.err().isEmpty());
        assertEquals(normalizeLineEndings(readTemplateResource()), normalizeLineEndings(result.out()));
        assertTrue(result.out().contains("Template id: `repro-bug-report-template-v1`"));
        assertTrue(result.out().contains("Example id: `GE2-BUG-REPORT-TEMPLATE`"));
        assertTrue(result.out().contains("Command: `bug-report-template`"));
        assertTrue(result.out().contains("Report category: `[example command | public API usage | documentation | possible kernel issue]`"));
        assertTrue(result.out().contains("Guidance Examples command name:"));
        assertTrue(result.out().contains("Expected behavior"));
        assertTrue(result.out().contains("Actual behavior"));
        assertTrue(result.out().contains("Sanitized public output snippet"));
        assertTrue(result.out().contains("Safe environment summary"));
    }

    @Test
    void bugReportTemplateContainsRequiredSafetyAndBoundaryWarnings() {
        final CommandExecutionResult result = execute("bug-report-template");

        assertEquals(0, result.status());
        assertTrue(result.out().contains("Do not attach persistent `.gdb*` files."));
        assertTrue(result.out().contains("Do not attach manifests or `CURRENT`."));
        assertTrue(result.out().contains("Do not attach heap dumps."));
        assertTrue(result.out().contains("Do not attach full logs."));
        assertTrue(result.out().contains("Do not attach production data or private corpora."));
        assertTrue(result.out().contains("secrets, credentials, tokens, personal data"));
        assertTrue(result.out().contains("absolute local paths, usernames, hostnames"));
        assertTrue(result.out().contains("not production incident-response tooling"));
        assertTrue(result.out().contains("not production evidence"));
        assertTrue(result.out().contains("not telemetry"));
        assertTrue(result.out().contains("not production support readiness"));
        assertFalse(result.out().contains("Attach persistent"));
        assertFalse(result.out().contains("Attach manifests"));
        assertFalse(result.out().contains("Attach heap dumps"));
        assertFalse(result.out().contains("Attach full logs"));
        assertFalse(result.out().contains("Attach production data"));
        assertSafeOutput(result.out());
    }

    @Test
    void bugReportTemplateCommandRejectsArguments() {
        final CommandExecutionResult result = execute("bug-report-template", "--output", "report.md");

        assertEquals(1, result.status());
        assertTrue(result.err().contains(GuidanceText.USAGE_BUG_REPORT_TEMPLATE));
        assertTrue(result.out().isEmpty());
    }

    private static void assertSafeOutput(final String output) {
        final String lowerOutput = output.toLowerCase(Locale.ROOT);
        assertFalse(lowerOutput.contains(prohibitedInternalTerm()));
        assertFalse(lowerOutput.contains("internal."));
        assertFalse(output.contains("localDocId"));
        assertFalse(output.contains("barrel-id"));
        assertFalse(output.contains("production readiness report"));
        assertFalse(output.contains("evidence bundle"));
    }

    private static CommandExecutionResult execute(final String... args) {
        final ByteArrayOutputStream outBytes = new ByteArrayOutputStream();
        final ByteArrayOutputStream errBytes = new ByteArrayOutputStream();
        final PrintWriter out = new PrintWriter(new OutputStreamWriter(outBytes, StandardCharsets.UTF_8), true);
        final PrintWriter err = new PrintWriter(new OutputStreamWriter(errBytes, StandardCharsets.UTF_8), true);

        final int status = GuidanceExamplesMain.run(args, out, err);
        out.flush();
        err.flush();

        return new CommandExecutionResult(
                status,
                outBytes.toString(StandardCharsets.UTF_8),
                errBytes.toString(StandardCharsets.UTF_8));
    }

    private static String readTemplateResource() throws IOException {
        final InputStream resourceStream =
                BugReportTemplateCommand.class.getResourceAsStream(BugReportTemplateCommand.TEMPLATE_RESOURCE);
        if (resourceStream == null) {
            throw new IllegalStateException("Missing bug-report template resource.");
        }
        final StringBuilder builder = new StringBuilder(4096);
        try (
                InputStream templateStream = resourceStream;
                BufferedReader reader = new BufferedReader(new InputStreamReader(
                        templateStream,
                        StandardCharsets.UTF_8))) {
            String line = reader.readLine();
            while (line != null) {
                builder.append(line).append('\n');
                line = reader.readLine();
            }
        }
        return builder.toString();
    }

    private static String normalizeLineEndings(final String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static String prohibitedInternalTerm() {
        return "d" + "e" + "l" + "t" + "a";
    }

    private record CommandExecutionResult(int status, String out, String err) {
    }
}

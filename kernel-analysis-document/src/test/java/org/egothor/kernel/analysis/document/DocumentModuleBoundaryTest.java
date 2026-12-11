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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class DocumentModuleBoundaryTest {

    @Test
    void moduleExportsOnlyDocumentContractsAndDoesNotRequireServerOrKernelRuntimeModules() throws IOException {
        final String moduleInfo = moduleInfo();

        assertTrue(moduleInfo.contains("module org.egothor.kernel.analysis.document"));
        assertTrue(moduleInfo.contains("exports org.egothor.kernel.analysis.document"));
        assertTrue(moduleInfo.contains("requires org.apache.pdfbox;"));
        assertTrue(moduleInfo.contains("requires org.apache.poi.scratchpad;"));
        assertFalse(moduleInfo.contains("requires org.egothor.server"));
        assertFalse(moduleInfo.contains("requires org.egothor.kernel.api;"));
        assertFalse(moduleInfo.contains("requires org.egothor.kernel.ingest;"));
        assertFalse(moduleInfo.contains("requires org.egothor.kernel.resident;"));
        assertFalse(moduleInfo.contains("requires org.egothor.kernel.query"));
    }

    @Test
    void buildFileScopesParserDependenciesToAnalysisDocumentOnly() throws IOException {
        final String buildFile = buildFile();

        assertTrue(buildFile.contains("org.egothor.java-library-conventions"));
        assertTrue(buildFile.contains("org.apache.pdfbox:pdfbox:3.0.5"));
        assertTrue(buildFile.contains("org.apache.poi:poi-scratchpad:5.4.1"));
        assertFalse(buildFile.contains("tika"));
        assertFalse(buildFile.contains("odftoolkit"));
        assertFalse(buildFile.contains("egothor-server"));
    }

    private static String moduleInfo() throws IOException {
        final Path projectRelativePath = Path.of("src/main/java/module-info.java");
        if (Files.exists(projectRelativePath)) {
            return Files.readString(projectRelativePath, StandardCharsets.UTF_8);
        }
        return Files.readString(
                Path.of("kernel-analysis-document/src/main/java/module-info.java"),
                StandardCharsets.UTF_8);
    }

    private static String buildFile() throws IOException {
        final Path projectRelativePath = Path.of("build.gradle");
        if (Files.exists(projectRelativePath)) {
            return Files.readString(projectRelativePath, StandardCharsets.UTF_8);
        }
        return Files.readString(
                Path.of("kernel-analysis-document/build.gradle"),
                StandardCharsets.UTF_8);
    }
}

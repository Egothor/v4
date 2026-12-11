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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Deterministic catalog and fixture checks for Guidance Examples skeleton assets.
 */
final class GuidanceExamplesCatalogTest {

    private static final List<String> CONSOLIDATED_MUTATION_PLAN_IDS = List.of(
            "GE2-DELETE-BY-KEY",
            "GE2-UPDATE-BY-KEY");
    private static final List<String> CONSOLIDATED_SEARCH_PLAN_IDS = List.of(
            "GE2-QUERY-STRING-SEARCH",
            "GE2-PREFIX-QUERY",
            "GE2-PHRASE-QUERY",
            "GE2-PROXIMITY-QUERY");
    private static final List<String> IMPLEMENTED_SEARCH_IDS = List.of(
            "GE-SEARCH-QUERY-001",
            "GE-SEARCH-PREFIX-001",
            "GE-SEARCH-PHRASE-001",
            "GE-SEARCH-PROXIMITY-001",
            "GE-SEARCH-SCORING-001",
            "GE-SEARCH-FAILURE-DIAGNOSTICS-001");
    private static final List<String> CONSOLIDATED_EXACT_PLAN_IDS = List.of(
            "GE2-CREATE-PERSISTENT-INDEX",
            "GE2-INDEX-KEYED-DOCUMENTS",
            "GE2-INDEX-METADATA-DOCS",
            "GE2-REOPEN-EXACT-SEARCH");
    private static final String GE3_ID = "GE-INDEX-KEYED-EXACT-001";
    private static final String GE4_ID = "GE-INDEX-METADATA-EXACT-001";
    private static final String GE4_USER_DATA_ID = "GE-USER-DATA-INPUT-001";
    private static final String GE6_DOCUMENT_KEY_ID = "GE-DOCUMENT-KEY-LIFECYCLE-001";
    private static final String GE7_CLEANUP_ID = "GE-CLEANUP-DRY-RUN-001";
    private static final String GE7_CLEANUP_EXECUTE_ID = "GE-CLEANUP-EXECUTE-001";
    private static final String GE7_STORAGE_REPORT_ID = "GE-STORAGE-REPORT-001";
    private static final String GE7_OPERATOR_DIAGNOSTICS_ID = "GE-OPERATOR-DIAGNOSTICS-001";
    private static final String GE8_FAILURE_DIAGNOSTICS_ID = "GE-FAILURE-DIAGNOSTICS-001";
    private static final String GE9_BUG_REPORT_TEMPLATE_ID = "GE2-BUG-REPORT-TEMPLATE";
    private static final String GE_DOCS_ID = "GE-DOCS-CORPUS-EXACT-001";
    private static final String GE5_SEARCH_DOC_PATH = "guidance-examples/docs/examples/search-examples.md";
    private static final String GE3_DOC_PATH = "guidance-examples/docs/examples/index-keyed-exact.md";
    private static final String GE4_DOC_PATH = "guidance-examples/docs/examples/index-metadata-exact.md";
    private static final String GE4_USER_DATA_DOC_PATH = "guidance-examples/docs/examples/index-user-data.md";
    private static final String GE6_DOCUMENT_KEY_DOC_PATH =
            "guidance-examples/docs/examples/document-key-lifecycle.md";
    private static final String GE7_CLEANUP_DOC_PATH = "guidance-examples/docs/examples/cleanup-dry-run.md";
    private static final String GE7_CLEANUP_STORAGE_DOC_PATH =
            "guidance-examples/docs/examples/cleanup-storage-diagnostics.md";
    private static final String GE8_FAILURE_DIAGNOSTICS_DOC_PATH =
            "guidance-examples/docs/examples/failure-diagnostics.md";
    private static final String GE_DOCS_DOC_PATH = "guidance-examples/docs/examples/index-docs-corpus.md";

    private static final List<String> FIXTURE_RESOURCES = List.of(
            "org/egothor/examples/fixtures/ge2-keyed-documents.md",
            "org/egothor/examples/fixtures/ge2-metadata-documents.md",
            "org/egothor/examples/fixtures/ge4-user-data-records.tsv",
            "org/egothor/examples/templates/bug-report-template.md",
            "org/egothor/examples/fixtures/reports/repro-bug-report-template.md");

    @Test
    void catalogResourceExistsAndIsUtf8Readable() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        assertFalse(catalogContent.isEmpty());
    }

    @Test
    void catalogContainsNoInternalWordOrInternalPackageNames() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md").toLowerCase(Locale.ROOT);
        final String blockedTerm = prohibitedInternalTerm();

        assertFalse(catalogContent.contains(blockedTerm));
        assertFalse(catalogContent.contains("internal."));
        assertFalse(catalogContent.contains("org.egothor"));
    }

    @Test
    void catalogImplementedGe3EntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE3_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE3_ID);
        assertFalse(row.contains(deprecatedStatusWord()));
        assertTrue(row.contains("Implemented"));
    }

    @Test
    void catalogGe1ScaffoldEntryIncludesCatalogCommandAndCurrentScope() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| GE1-CLI-SCAFFOLD |");

        assertFalse(row.isEmpty(), "Missing catalog row for GE1-CLI-SCAFFOLD");
        assertTrue(row.contains("`help`, `version`, `catalog`"));
        assertTrue(row.contains("no-argument help"));
        assertTrue(row.contains("unknown-command diagnostics"));
        assertTrue(row.contains("Later examples are separate milestone work."));
        assertFalse(row.contains("GE1 scaffold scope"));
        assertFalse(row.contains("only help and version are supported"));
    }

    @Test
    void catalogStatesDemonstrationOnlyProductionEvidenceBoundary() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String singleLineCatalogContent = singleLine(catalogContent);

        assertTrue(singleLineCatalogContent.contains("Production evidence status:"));
        assertTrue(singleLineCatalogContent.contains("demonstration-only"));
        assertTrue(singleLineCatalogContent.contains("programmer documentation"));
        assertTrue(singleLineCatalogContent.contains("post-beta evidence task must explicitly adopt"));
        assertTrue(singleLineCatalogContent.contains("production benchmark evidence"));
        assertTrue(singleLineCatalogContent.contains("production qualification evidence"));
        assertTrue(singleLineCatalogContent.contains("release-readiness evidence"));
        assertTrue(singleLineCatalogContent.contains("capacity-planning proof"));
        assertTrue(singleLineCatalogContent.contains("p95/p99 threshold evidence"));
        assertTrue(singleLineCatalogContent.contains("true-cold-cache evidence"));
        assertTrue(singleLineCatalogContent.contains("broad soak evidence"));
        assertTrue(singleLineCatalogContent.contains("retained-heap qualification"));
        assertTrue(singleLineCatalogContent.contains("Lucene comparison evidence"));
        assertTrue(singleLineCatalogContent.contains("all-platform portability evidence"));
        assertTrue(singleLineCatalogContent.contains("storage/cache portability evidence"));
    }

    @Test
    void catalogImplementedGe4EntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE4_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE4_ID);
        assertFalse(row.contains(deprecatedStatusWord()));
        assertTrue(row.contains("Implemented"));
    }

    @Test
    void catalogImplementedGe4UserDataEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE4_USER_DATA_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE4_USER_DATA_ID);
        assertTrue(row.contains("index-user-data --index <path> [--input <path>]"));
        assertTrue(row.contains("GuidanceExamplesIndexUserDataCommandTest"));
        assertTrue(row.contains(GE4_USER_DATA_DOC_PATH));
        assertTrue(row.contains("ge4-user-data-records-v1"));
        assertTrue(row.contains("Implemented"));
        assertFalse(row.contains(deprecatedStatusWord()));
        assertFalse(row.contains("query-string"));
    }

    @Test
    void catalogImplementedGe6DocumentKeyEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE6_DOCUMENT_KEY_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE6_DOCUMENT_KEY_ID);
        assertFalse(row.contains(deprecatedStatusWord()));
        assertTrue(row.contains("Implemented"));
        assertTrue(row.contains("Implemented in DocumentKey mutation scope"));
        assertTrue(row.contains("addOrUpdateDocumentsByDocumentKey"));
        assertTrue(row.contains("add-or-update"));
        assertFalse(row.contains("Implemented in GE"));
    }

    @Test
    void catalogImplementedGe7CleanupEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE7_CLEANUP_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE7_CLEANUP_ID);
        assertFalse(row.contains(deprecatedStatusWord()));
        assertTrue(row.contains("Implemented"));
        assertTrue(row.contains("Implemented in cleanup scope"));
        assertFalse(row.contains("Implemented in GE"));
    }

    @Test
    void catalogImplementedGe7OperatorEntriesAreMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final List<String> ge7OperatorIds = List.of(
                GE7_CLEANUP_EXECUTE_ID,
                GE7_STORAGE_REPORT_ID,
                GE7_OPERATOR_DIAGNOSTICS_ID);

        for (final String exampleId : ge7OperatorIds) {
            final String row = findRow(catalogContent, "| " + exampleId + " |");
            assertFalse(row.isEmpty(), "Missing catalog row for " + exampleId);
            assertTrue(row.contains("Implemented"), "GE7 operator row should be implemented: " + exampleId);
            assertTrue(row.contains("GuidanceExamplesCleanupDryRunCommandTest"));
            assertTrue(row.contains(GE7_CLEANUP_STORAGE_DOC_PATH));
            assertFalse(row.contains(deprecatedStatusWord()));
        }
    }

    @Test
    void catalogImplementedGe8FailureDiagnosticsEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE8_FAILURE_DIAGNOSTICS_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE8_FAILURE_DIAGNOSTICS_ID);
        assertTrue(row.contains("failure-diagnostics --index <path>"));
        assertTrue(row.contains("GuidanceExamplesFailureDiagnosticsCommandTest"));
        assertTrue(row.contains(GE8_FAILURE_DIAGNOSTICS_DOC_PATH));
        assertTrue(row.contains("ge8-failure-diagnostics-v1"));
        assertTrue(row.contains("Implemented"));
        assertTrue(row.contains("Implemented in failure diagnostics scope"));
        assertFalse(row.contains(deprecatedStatusWord()));
    }

    @Test
    void catalogImplementedGe9BugReportTemplateEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE9_BUG_REPORT_TEMPLATE_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE9_BUG_REPORT_TEMPLATE_ID);
        assertTrue(row.contains("bug-report-template"));
        assertTrue(row.contains("GuidanceExamplesBugReportTemplateCommandTest"));
        assertTrue(row.contains("repro-bug-report-template-v1"));
        assertTrue(row.contains("Implemented"));
        assertTrue(row.contains("Implemented in bug-report template scope"));
        assertTrue(row.contains("not telemetry"));
        assertFalse(row.contains(deprecatedStatusWord()));
    }

    @Test
    void catalogImplementedDocsCorpusEntryIsMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String row = findRow(catalogContent, "| " + GE_DOCS_ID + " |");

        assertFalse(row.isEmpty(), "Missing catalog row for " + GE_DOCS_ID);
        assertFalse(row.contains(deprecatedStatusWord()));
        assertTrue(row.contains("Implemented"));
    }

    @Test
    void catalogConsolidatesExactSearchPlanningRowsIntoImplementedExamples() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        for (final String exampleId : CONSOLIDATED_EXACT_PLAN_IDS) {
            final String marker = "| " + exampleId + " |";
            final String row = findRow(catalogContent, marker);
            assertFalse(row.isEmpty(), "Missing catalog row for " + exampleId);
            assertTrue(row.contains("Consolidated"), "Expected consolidated status for " + exampleId);
            assertFalse(row.contains(deprecatedRunnableStatus()), "Exact row should not remain deferred: " + exampleId);
        }

        assertTrue(findRow(catalogContent, "| GE2-CREATE-PERSISTENT-INDEX |")
                .contains("index-keyed-exact"));
        assertTrue(findRow(catalogContent, "| GE2-CREATE-PERSISTENT-INDEX |")
                .contains("index-metadata-exact"));
        assertTrue(findRow(catalogContent, "| GE2-CREATE-PERSISTENT-INDEX |")
                .contains("index-docs-corpus"));
        assertTrue(findRow(catalogContent, "| GE2-REOPEN-EXACT-SEARCH |")
                .contains("no standalone `search exact` command is runnable"));
    }

    @Test
    void catalogImplementedExactSearchEntriesRemainDistinctFromLaterSearchVariants() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final List<String> exactIds = List.of(GE3_ID, GE4_ID, GE_DOCS_ID);

        for (final String exampleId : exactIds) {
            final String row = findRow(catalogContent, "| " + exampleId + " |");
            assertFalse(row.isEmpty(), "Missing exact-search row for " + exampleId);
            assertTrue(row.contains("exact"), "Exact-search row should identify exact behavior: " + exampleId);
            assertTrue(row.contains("Implemented"), "Exact-search row should be implemented: " + exampleId);
            assertFalse(row.contains("query-string"));
            assertFalse(row.contains("prefix"));
            assertFalse(row.contains("phrase"));
            assertFalse(row.contains("proximity"));
        }
    }

    @Test
    void catalogImplementedSearchEntriesAreMarkedImplemented() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        for (final String exampleId : IMPLEMENTED_SEARCH_IDS) {
            final String row = findRow(catalogContent, "| " + exampleId + " |");
            assertFalse(row.isEmpty(), "Missing search row for " + exampleId);
            assertTrue(row.contains("Implemented"), "Search row should be implemented: " + exampleId);
            assertTrue(row.contains("ge5-search-documents-v1"));
            assertTrue(row.contains("GuidanceExamplesSearchCommandTest"));
            assertTrue(row.contains(GE5_SEARCH_DOC_PATH));
            assertFalse(row.contains(deprecatedRunnableStatus()));
        }
    }

    @Test
    void catalogConsolidatesEarlierSearchPlanningRowsIntoImplementedExamples() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        for (final String exampleId : CONSOLIDATED_SEARCH_PLAN_IDS) {
            final String row = findRow(catalogContent, "| " + exampleId + " |");
            assertFalse(row.isEmpty(), "Missing consolidated search planning row for " + exampleId);
            assertTrue(row.contains("Consolidated"));
            assertFalse(row.contains(deprecatedRunnableStatus()));
        }
        assertTrue(findRow(catalogContent, "| GE2-QUERY-STRING-SEARCH |").contains("search-query"));
        assertTrue(findRow(catalogContent, "| GE2-PREFIX-QUERY |").contains("search-prefix"));
        assertTrue(findRow(catalogContent, "| GE2-PHRASE-QUERY |").contains("search-phrase"));
        assertTrue(findRow(catalogContent, "| GE2-PROXIMITY-QUERY |").contains("search-proximity"));
    }

    @Test
    void catalogContainsNoDeferredRunnableRows() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        assertFalse(catalogContent.contains("Deferred"));
        assertFalse(catalogContent.contains(deprecatedUnavailablePhrase()));
        assertFalse(catalogContent.contains(deprecatedStabilizationTerm()));
        assertFalse(catalogContent.contains(deprecatedStatusHeading()));
    }

    @Test
    void catalogConsolidatesEarlierMutationPlanningRowsIntoDocumentKeyLifecycleExample() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");

        for (final String exampleId : CONSOLIDATED_MUTATION_PLAN_IDS) {
            final String marker = "| " + exampleId + " |";
            final String line = findRow(catalogContent, marker);
            assertFalse(line.isEmpty(), "Missing catalog row for " + exampleId);
            assertTrue(line.contains("Consolidated"));
            assertTrue(line.contains("document-key-lifecycle"));
            assertFalse(line.contains(deprecatedRunnableStatus()));
        }
    }

    @Test
    void fixtureResourcesExistAndAreUtf8ReadableWithoutSecrets() throws IOException {
        for (final String fixture : FIXTURE_RESOURCES) {
            final String fixtureContent = readUtf8Text(fixture);
            assertFalse(fixtureContent.isEmpty());

            final String lowerContent = fixtureContent.toLowerCase(Locale.ROOT);
            assertFalse(lowerContent.contains("password="));
            assertFalse(lowerContent.contains("secret="));
            assertFalse(lowerContent.contains("token="));
            assertFalse(lowerContent.contains("api_key="));
        }
    }

    @Test
    void catalogLinksImplementedExamplesToExistingDocumentationPages() throws IOException {
        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        final String ge3Row = findRow(catalogContent, "| " + GE3_ID + " |");
        final String ge4Row = findRow(catalogContent, "| " + GE4_ID + " |");
        final String ge4UserDataRow = findRow(catalogContent, "| " + GE4_USER_DATA_ID + " |");
        final String ge6Row = findRow(catalogContent, "| " + GE6_DOCUMENT_KEY_ID + " |");
        final String ge7Row = findRow(catalogContent, "| " + GE7_CLEANUP_ID + " |");
        final String ge7CleanupExecuteRow = findRow(catalogContent, "| " + GE7_CLEANUP_EXECUTE_ID + " |");
        final String ge7StorageReportRow = findRow(catalogContent, "| " + GE7_STORAGE_REPORT_ID + " |");
        final String ge7DiagnosticsRow = findRow(catalogContent, "| " + GE7_OPERATOR_DIAGNOSTICS_ID + " |");
        final String ge8FailureDiagnosticsRow = findRow(catalogContent, "| " + GE8_FAILURE_DIAGNOSTICS_ID + " |");
        final String geDocsRow = findRow(catalogContent, "| " + GE_DOCS_ID + " |");

        assertTrue(ge3Row.contains(GE3_DOC_PATH));
        assertTrue(ge4Row.contains(GE4_DOC_PATH));
        assertTrue(ge4UserDataRow.contains(GE4_USER_DATA_DOC_PATH));
        assertTrue(ge6Row.contains(GE6_DOCUMENT_KEY_DOC_PATH));
        assertTrue(ge7Row.contains(GE7_CLEANUP_DOC_PATH));
        assertTrue(ge7CleanupExecuteRow.contains(GE7_CLEANUP_STORAGE_DOC_PATH));
        assertTrue(ge7StorageReportRow.contains(GE7_CLEANUP_STORAGE_DOC_PATH));
        assertTrue(ge7DiagnosticsRow.contains(GE7_CLEANUP_STORAGE_DOC_PATH));
        assertTrue(ge8FailureDiagnosticsRow.contains(GE8_FAILURE_DIAGNOSTICS_DOC_PATH));
        assertTrue(geDocsRow.contains(GE_DOCS_DOC_PATH));
        for (final String exampleId : IMPLEMENTED_SEARCH_IDS) {
            assertTrue(findRow(catalogContent, "| " + exampleId + " |").contains(GE5_SEARCH_DOC_PATH));
        }
        assertTrue(Files.exists(resolvePath(GE3_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE4_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE4_USER_DATA_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE6_DOCUMENT_KEY_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE7_CLEANUP_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE7_CLEANUP_STORAGE_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE8_FAILURE_DIAGNOSTICS_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE_DOCS_DOC_PATH)));
        assertTrue(Files.exists(resolvePath(GE5_SEARCH_DOC_PATH)));
    }

    @Test
    void sourceFilesAndDocumentationDoNotExposeInternalRoadmapNamingOrInternalPackageNames() throws IOException {
        final Path sourceRoot = resolvePath("src/main/java/org/egothor/examples");
        try (final Stream<Path> javaSources = Files.walk(sourceRoot)) {
            final List<Path> sortedSources = javaSources
                    .filter(path -> path.toString().endsWith(".java"))
                    .sorted(Comparator.comparing(Path::toString))
                    .toList();
            for (final Path javaSource : sortedSources) {
                final String sourceContent = Files.readString(javaSource, StandardCharsets.UTF_8);
                final String lowerContent = sourceContent.toLowerCase(Locale.ROOT);
                final String blockedTerm = prohibitedInternalTerm();
                assertFalse(lowerContent.contains(blockedTerm));
                assertFalse(lowerContent.contains("internal."));
            }
        }

        final String catalogContent = readUtf8Text("org/egothor/examples/example-catalog.md");
        assertFalse(catalogContent.toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE3_DOC_PATH)).toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE4_DOC_PATH)).toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE4_USER_DATA_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE6_DOCUMENT_KEY_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE7_CLEANUP_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE7_CLEANUP_STORAGE_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE8_FAILURE_DIAGNOSTICS_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE_DOCS_DOC_PATH)).toLowerCase(Locale.ROOT).contains("internal."));
        assertFalse(readDocumentContent(resolvePath(GE5_SEARCH_DOC_PATH))
                .toLowerCase(Locale.ROOT)
                .contains("internal."));
    }

    private static String readDocumentContent(final Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Path resolvePath(final String relative) {
        final String normalizedRelative = normalizeForModuleOrRepository(relative);
        final Path modulePath = Path.of(normalizedRelative);
        if (Files.exists(modulePath)) {
            return modulePath;
        }
        return Path.of("guidance-examples", normalizedRelative);
    }

    private static String normalizeForModuleOrRepository(final String relative) {
        final String modulePrefix = "guidance-examples/";
        if (relative.startsWith(modulePrefix)) {
            return relative.substring(modulePrefix.length());
        }
        return relative;
    }

    private static String findRow(final String catalogContent, final String marker) {
        final int rowStart = catalogContent.indexOf(marker);
        if (rowStart < 0) {
            return "";
        }
        final int lineStart = catalogContent.lastIndexOf('\n', rowStart - 1) + 1;
        int lineEnd = catalogContent.indexOf('\n', rowStart);
        if (lineEnd < 0) {
            lineEnd = catalogContent.length();
        }
        return catalogContent.substring(lineStart, lineEnd);
    }

    private static String readUtf8Text(final String resourcePath) throws IOException {
        final ClassLoader contextClassLoader = Thread.currentThread().getContextClassLoader();
        final URL resourceUrl = contextClassLoader.getResource(resourcePath);
        if (resourceUrl == null) {
            throw new IllegalArgumentException("Missing resource: " + resourcePath);
        }
        final Path path = toPath(resourceUrl);
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static String prohibitedInternalTerm() {
        return new String(new char[] {'d', 'e', 'l', 't', 'a'});
    }

    private static String deprecatedStatusHeading() {
        return deprecatedStatusWord() + " (" + deprecatedUnavailablePhrase() + ")";
    }

    private static String deprecatedStabilizationTerm() {
        return "GE-" + new String(new char[] {'S', 'T', 'A', 'B'});
    }

    private static String deprecatedRunnableStatus() {
        return deprecatedStatusWord() + " and " + deprecatedUnavailablePhrase();
    }

    private static String deprecatedStatusWord() {
        return new String(new char[] {'P', 'l', 'a', 'n', 'n', 'e', 'd'});
    }

    private static String deprecatedUnavailablePhrase() {
        return new String(new char[] {
                'n', 'o', 't', ' ', 'i', 'm', 'p', 'l', 'e', 'm', 'e', 'n', 't', 'e', 'd'});
    }

    private static String singleLine(final String text) {
        return text.replace('\n', ' ').replace('\r', ' ');
    }

    private static Path toPath(final URL resourceUrl) {
        try {
            return Path.of(resourceUrl.toURI());
        } catch (URISyntaxException uriException) {
            throw new IllegalStateException("Resource URI is malformed: " + resourceUrl, uriException);
        }
    }
}

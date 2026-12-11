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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * Verifies the structured documentation set for guidance-examples without requiring
 * MkDocs runtime tooling.
 */
final class GuidanceExamplesDocumentationStructureTest {

    private static final Path MODULE_DIR = resolveModuleDirectory();
    private static final Path DOCS_DIR = MODULE_DIR.resolve("docs");
    private static final Path README_PATH = MODULE_DIR.resolve("README.md");
    private static final Path MKDOCS_PATH = MODULE_DIR.resolve("mkdocs.yml");
    private static final Path SITE_DIR = MODULE_DIR.resolve("site");
    private static final Path GITIGNORE_PATH = MODULE_DIR.resolve(".gitignore");

    private static final List<String> REQUIRED_PAGES = List.of(
            "docs/index.md",
            "docs/getting-started.md",
            "docs/onboarding/index.md",
            "docs/onboarding/first-run.md",
            "docs/onboarding/read-the-first-test.md",
            "docs/onboarding/understand-the-first-output.md",
            "docs/onboarding/modify-a-copy-safely.md",
            "docs/onboarding/next-paths.md",
            "docs/concepts/persistent-index-lifecycle.md",
            "docs/concepts/data-model-overview.md",
            "docs/concepts/documents-keys-and-metadata.md",
            "docs/concepts/identity-vs-evidence-vs-materialization.md",
            "docs/concepts/logical-state-and-storage-surfaces.md",
            "docs/concepts/storage-variant-overview.md",
            "docs/concepts/search-and-result-materialization.md",
            "docs/concepts/document-key-mutations.md",
            "docs/concepts/cleanup-and-storage-maintenance.md",
            "docs/examples/index-keyed-exact.md",
            "docs/examples/index-metadata-exact.md",
            "docs/examples/index-user-data.md",
            "docs/examples/document-key-lifecycle.md",
            "docs/examples/cleanup-dry-run.md",
            "docs/examples/cleanup-storage-diagnostics.md",
            "docs/examples/failure-diagnostics.md",
            "docs/examples/index-docs-corpus.md",
            "docs/examples/document-server-docs-demo.md",
            "docs/examples/search-examples.md",
            "docs/testing/reproducible-bug-reports.md",
            "docs/decision-guides/index.md",
            "docs/decision-guides/choosing-document-identity.md",
            "docs/decision-guides/choosing-search-entry-point.md",
            "docs/decision-guides/choosing-mutation-pattern.md",
            "docs/decision-guides/choosing-cleanup-usage.md",
            "docs/cookbook/index.md",
            "docs/cookbook/create-or-open-persistent-index.md",
            "docs/cookbook/load-markdown-documentation-corpus.md",
            "docs/cookbook/index-source-markdown-corpus.md",
            "docs/cookbook/index-keyed-documents.md",
            "docs/cookbook/index-metadata-only-documents.md",
            "docs/cookbook/run-exact-search.md",
            "docs/cookbook/render-search-results.md",
            "docs/cookbook/delete-and-update-by-document-key.md",
            "docs/cookbook/run-cleanup-dry-run.md",
            "docs/cookbook/write-a-junit-reproducer.md",
            "docs/troubleshooting/index.md",
            "docs/troubleshooting/persistent-open-or-reopen-fails.md",
            "docs/troubleshooting/search-result-is-missing.md",
            "docs/troubleshooting/metadata-is-not-rendered.md",
            "docs/troubleshooting/document-key-mutation-does-not-match.md",
            "docs/troubleshooting/cleanup-dry-run-is-misunderstood.md",
            "docs/troubleshooting/output-contains-sensitive-or-local-data.md",
            "docs/reference/command-reference.md",
            "docs/reference/example-catalog.md",
            "docs/reference/public-api-boundaries.md",
            "docs/reference/public-contract-vs-implementation-detail.md",
            "docs/reference/diagram-index.md",
            "docs/reference/documentation-style-guide.md",
            "docs/reference/adding-a-new-example.md",
            "docs/reference/example-page-template.md",
            "docs/reference/cookbook-page-template.md",
            "docs/reference/troubleshooting-page-template.md",
            "docs/reference/non-goals-and-limits.md",
            "docs/reference/source-map.md",
            "docs/reference/glossary.md",
            "docs/reference/terminology-index.md");

    private static final Set<String> REQUIRED_NAV_REFERENCE_PAGES = Set.of(
            "reference/glossary.md",
            "reference/terminology-index.md",
            "reference/documentation-style-guide.md",
            "reference/adding-a-new-example.md",
            "reference/example-page-template.md",
            "reference/cookbook-page-template.md",
            "reference/troubleshooting-page-template.md");

    private static final Set<String> REQUIRED_NAV_DECISION_PAGES = Set.of(
            "decision-guides/index.md",
            "decision-guides/choosing-document-identity.md",
            "decision-guides/choosing-search-entry-point.md",
            "decision-guides/choosing-mutation-pattern.md",
            "decision-guides/choosing-cleanup-usage.md");

    private static final String PAGE_STYLE_GUIDE = "docs/reference/documentation-style-guide.md";
    private static final String PAGE_ADDING_A_NEW_EXAMPLE = "docs/reference/adding-a-new-example.md";
    private static final String PAGE_EXAMPLE_TEMPLATE = "docs/reference/example-page-template.md";
    private static final String PAGE_COOKBOOK_TEMPLATE = "docs/reference/cookbook-page-template.md";
    private static final String PAGE_TROUBLESHOOTING_TEMPLATE = "docs/reference/troubleshooting-page-template.md";

    private static final List<String> REQUIRED_STYLE_GUIDE_TERMS = List.of(
            "public/facade API",
            "no `internal apis`",
            "no monolithic",
            "production benchmark evidence");

    private static final Set<String> REQUIRED_NAV_ONBOARDING_PAGES = Set.of(
            "onboarding/index.md",
            "onboarding/first-run.md",
            "onboarding/read-the-first-test.md",
            "onboarding/understand-the-first-output.md",
            "onboarding/modify-a-copy-safely.md",
            "onboarding/next-paths.md");

    private static final List<String> REQUIRED_GLOSSARY_TERMS = List.of(
            "guidance-examples",
            "public/facade API",
            "internal API",
            "persistent index",
            "index path",
            "open/create",
            "commit/publication",
            "close/reopen",
            "document",
            "DocumentInput",
            "DocumentKey",
            "DocumentMetadata",
            "key-only document",
            "metadata-only document",
            "key-plus-metadata document",
            "exact search",
            "query-string search",
            "prefix search",
            "phrase search",
            "proximity search",
            "SearchRequest",
            "SearchHit",
            "result materialization",
            "score",
            "diagnostics",
            "failure diagnostics",
            "bug-report template",
            "command output marker",
            "fixture",
            "JUnit reproducer",
            "@TempDir",
            "delete by DocumentKey",
            "update by DocumentKey",
            "delete plus add",
            "live/deleted logical state",
            "cleanup",
            "cleanup dry-run",
            "storage maintenance",
            "production qualification",
            "benchmark evidence",
            "B9 production qualification",
            "public API gap",
            "source map",
            "Mermaid diagram",
            "MkDocs site");

    private static final List<String> REQUIRED_TERM_INDEX_QUESTIONS = List.of(
            "I want to identify documents.",
            "I want to return metadata.",
            "I want to search.",
            "I want to delete or update.",
            "I want to understand cleanup.",
            "I want to report a bug.",
            "I want to know what is public API.");

    private static final List<String> REQUIRED_TERM_INDEX_SECTIONS = List.of(
            "@",
            "A",
            "B",
            "C",
            "D",
            "F",
            "G",
            "I",
            "J",
            "K",
            "L",
            "M",
            "O",
            "P",
            "Q",
            "R",
            "S",
            "U");

    private static final List<String> REQUIRED_IMPLEMENTED_COMMANDS = List.of(
            "help",
            "version",
            "catalog",
            "index-keyed-exact",
            "index-metadata-exact",
            "index-docs-corpus",
            "document-server-docs-demo",
            "index-user-data",
            "search-query",
            "search-prefix",
            "search-phrase",
            "search-proximity",
            "search-scoring",
            "search-failure-diagnostics",
            "document-key-lifecycle",
            "cleanup-dry-run",
            "cleanup-execute",
            "storage-report",
            "diagnostics",
            "failure-diagnostics",
            "bug-report-template");

    private static final List<String> REQUIRED_SOURCE_MAP_CLASSES = List.of(
            "GuidanceExamplesMain",
            "GuidanceExamplesCli",
            "HelpCommand",
            "VersionCommand",
            "CatalogCommand",
            "IndexKeyedExactCommand",
            "IndexMetadataExactCommand",
            "IndexDocumentationCorpusCommand",
            "DocumentServerDocumentationDemoCommand",
            "IndexUserDataCommand",
            "SearchExampleCommand",
            "SearchExampleDocuments",
            "DocumentKeyLifecycleCommand",
            "CleanupDryRunCommand",
            "CleanupExecuteCommand",
            "StorageReportCommand",
            "DiagnosticsCommand",
            "FailureDiagnosticsCommand",
            "BugReportTemplateCommand");

    private static final List<String> REQUIRED_MKDOCS_NAV_SECTIONS = List.of(
            "Home",
            "Getting started",
            "Onboarding",
            "Concepts",
            "Decision guides",
            "Examples",
            "Cookbook",
            "Troubleshooting",
            "Testing and bug reports",
            "Reference");

    private static final Pattern MARKDOWN_LINK_PATH_PATTERN = Pattern.compile("^\\s*-\\s*([^:#\\n]+):\\s*([^:#\\n]+\\.md)\\s*(#.*)?$");
    private static final Pattern MARKDOWN_SECTION_PATTERN = Pattern.compile("^\\s*#{2,}\\s+(.+)$");
    private static final Pattern MARKDOWN_LINK_PATTERN = Pattern.compile("\\[[^\\]]+\\]\\(([^)]+\\.md(?:#[^)]+)?)\\)");
    private static final Pattern INTERNAL_PACKAGE_PATTERN = Pattern.compile("\\binternal\\.[a-z_]\\w*");
    private static final Pattern NAV_TOP_LEVEL_ITEM_PATTERN = Pattern.compile("^\\s{2}-\\s*([^:]+):\\s*.*$");
    private static final Pattern PROHIBITED_CLAIM_PATTERN = Pattern.compile(
            "(?i)\\b(offer|offers|offered|provide|provides|provided|support|supports|supported|claim|claims|claimed|guarantee|guarantees|guaranteed|achieve|achieved)\\b[^\\n]*\\b(production benchmark|b9|b9 qualification|p95|p99|regression threshold|storage-overhead|storage overhead|qualif|qualifications)\\b");

    /**
     * Confirms required documentation pages exist and are rendered as repository assets.
     */
    @Test
    void requiredDocumentationPagesExist() {
        for (final String relativePath : REQUIRED_PAGES) {
            assertTrue(Files.exists(MODULE_DIR.resolve(relativePath)), relativePath);
        }
    }

    /**
     * Verifies MkDocs navigation references existing pages and includes required top-level sections.
     */
    @Test
    void mkdocsNavigationReferencesExistingFilesAndSections() throws IOException {
        assertTrue(Files.exists(MKDOCS_PATH), "mkdocs.yml must exist");
        final String mkdocsContent = readUtf8(MKDOCS_PATH);
        assertFalse(mkdocsContent.contains("preserve-tabs"), "mkdocs.yml must not contain unsupported preserve-tabs key");
        assertTrue(mkdocsContent.contains("preserve_tabs"), "mkdocs.yml should use preserve_tabs in superfences config");
        assertTrue(mkdocsContent.contains("custom_fences"), "mkdocs.yml should include custom_fences for mermaid");
        assertTrue(mkdocsContent.contains("name: mermaid"), "mkdocs.yml custom_fence should include mermaid name");

        final List<String> navSections = extractNavSections(mkdocsContent);
        assertTrue(!navSections.isEmpty(), "mkdocs.yml should include nav sections");
        for (final String section : REQUIRED_MKDOCS_NAV_SECTIONS) {
            assertTrue(containsIgnoreCase(navSections, section), "Missing nav section: " + section);
        }

        final Set<String> navTargets = extractNavTargets(mkdocsContent);
        assertTrue(!navTargets.isEmpty(), "mkdocs.yml nav should reference documentation pages");
        for (final String target : navTargets) {
            assertTrue(Files.exists(DOCS_DIR.resolve(target)), "mkdocs.yml nav target missing: " + target);
        }

        assertTrue(navTargets.containsAll(REQUIRED_NAV_REFERENCE_PAGES), "Missing required reference pages in nav: " + REQUIRED_NAV_REFERENCE_PAGES);
        assertTrue(navTargets.containsAll(REQUIRED_NAV_ONBOARDING_PAGES), "Missing required onboarding pages in nav: " + REQUIRED_NAV_ONBOARDING_PAGES);
        assertTrue(navTargets.containsAll(REQUIRED_NAV_DECISION_PAGES), "Missing required decision pages in nav: " + REQUIRED_NAV_DECISION_PAGES);
        for (final String requiredPage : REQUIRED_PAGES) {
            final String navTarget = requiredPage.substring("docs/".length());
            assertTrue(navTargets.contains(navTarget), "Required guide page is missing from MkDocs nav: " + navTarget);
        }
    }

    /**
     * Confirms README and docs remain a concise entry map and not a full reference replacement.
     */
    @Test
    void readmeActsAsConciseEntryPoint() throws IOException {
        final String readme = readUtf8(README_PATH).toLowerCase(Locale.ROOT);
        assertTrue(readme.contains("docs/index.md"));
        assertTrue(readme.contains("suggested order"));
        assertFalse(readme.contains("## purpose"));
    }

    /**
     * Ensures reference documentation stays aligned with catalog status vocabulary.
     */
    @Test
    void catalogReferenceDocumentsConsolidatedStatusVocabulary() throws IOException {
        final String canonicalCatalog = readUtf8(MODULE_DIR.resolve("src/main/resources/org/egothor/examples/example-catalog.md"));
        final String catalogReference = readUtf8(MODULE_DIR.resolve("docs/reference/example-catalog.md"));
        final String commandReference = readUtf8(MODULE_DIR.resolve("docs/reference/command-reference.md"));

        assertTrue(canonicalCatalog.contains("**Consolidated**"));
        assertTrue(catalogReference.contains("`Implemented` or `Consolidated`"));
        assertTrue(catalogReference.contains("No catalog row remains deferred or proposed"));
        assertTrue(commandReference.contains("implemented and consolidated example catalog plus status vocabulary"));
        assertTrue(commandReference.contains("no deferred row is runnable"));
    }

    /**
     * Ensures the formal guide covers every implemented command in the command reference and README.
     */
    @Test
    void implementedCommandsAreDocumentedInCommandReferenceAndReadme() throws IOException {
        final GuidanceExamplesCli cli = new GuidanceExamplesCli();
        final List<String> knownCommands = cli.knownCommands();
        assertTrue(knownCommands.containsAll(REQUIRED_IMPLEMENTED_COMMANDS), "CLI command list is missing a required command");
        assertTrue(REQUIRED_IMPLEMENTED_COMMANDS.containsAll(knownCommands), "CLI command list contains an undocumented command");

        final String commandReference = readUtf8(MODULE_DIR.resolve("docs/reference/command-reference.md"));
        final String readme = readUtf8(README_PATH);
        for (final String command : REQUIRED_IMPLEMENTED_COMMANDS) {
            assertTrue(commandReference.contains("`" + command + "`"), "command reference missing command: " + command);
            assertTrue(readme.contains("`" + command + "`"), "README missing command: " + command);
        }
    }

    /**
     * Verifies the source map names the current command and fixture families.
     */
    @Test
    void sourceMapCoversCurrentCommandSurface() throws IOException {
        final String sourceMap = readUtf8(MODULE_DIR.resolve("docs/reference/source-map.md"));
        for (final String className : REQUIRED_SOURCE_MAP_CLASSES) {
            assertTrue(sourceMap.contains(className), "source map missing class: " + className);
        }
    }

    /**
     * Validates documentation quality constraints that should remain stable regardless of command behavior.
     */
    @Test
    void documentationQualityGates() throws IOException {
            final List<Path> markdownFiles = collectMarkdownFiles(DOCS_DIR);
        assertFalse(markdownFiles.isEmpty());
        assertTrue(Files.exists(GITIGNORE_PATH) && Files.readString(GITIGNORE_PATH, StandardCharsets.UTF_8).contains("site/"));

        for (final Path page : markdownFiles) {
            final String content = readUtf8(page);
            final String lower = content.toLowerCase(Locale.ROOT);
            assertFalse(lower.contains("delta"), "internal roadmap naming must not appear: " + relativeFromModule(page));
            assertFalse(INTERNAL_PACKAGE_PATTERN.matcher(lower).find(), "internal package reference found: " + relativeFromModule(page));
            assertFalse(PROHIBITED_CLAIM_PATTERN.matcher(lower).find(), "possible unsupported production-claim language: " + relativeFromModule(page));

            final List<String> headings = extractHeadings(content);
            if ("index.md".equals(page.getFileName().toString())
                    || "concepts".equals(page.getParent().getFileName().toString())) {
                assertTrue(containsIgnoreCase(headings, "purpose"));
            }

            final String pageRelative = relativeFromModule(page).replace("\\", "/");
            if ("docs/index.md".equals(pageRelative)) {
                assertTrue(containsAnyIgnoreCase(headings, List.of("what this guide covers", "recommended reading order")));
            }

            if (pageRelative.startsWith("docs/onboarding/")) {
                assertOnboardingHeadings(headings, content, pageRelative);
            } else if (pageRelative.startsWith("docs/examples/") && !pageRelative.endsWith("/index.md")) {
                assertExamplePageHeadings(headings, pageRelative);
            } else if (pageRelative.startsWith("docs/decision-guides/") && !pageRelative.endsWith("/index.md")) {
                assertDecisionGuideHeadings(headings, pageRelative);
            } else if (pageRelative.startsWith("docs/cookbook/") && !pageRelative.endsWith("/index.md")) {
                assertCookbookHeadings(headings, pageRelative);
            } else if (pageRelative.startsWith("docs/troubleshooting/") && !pageRelative.endsWith("/index.md")) {
                assertTroubleshootingHeadings(headings, pageRelative);
            } else if (pageRelative.startsWith("docs/reference/")) {
                assertReferencePageHeadings(headings, pageRelative);
            }
        }

        assertFalse(Files.exists(SITE_DIR), "generated docs site directory should not be present");

        final String glossaryContent = readUtf8(MODULE_DIR.resolve("docs/reference/glossary.md"));
        assertGlossaryEntries(glossaryContent);

        final String terminologyContent = readUtf8(MODULE_DIR.resolve("docs/reference/terminology-index.md"));
        assertTerminologyIndexCoverage(terminologyContent);
    }

    /**
     * Ensures documentation maintenance guides remain present and structurally complete.
     */
    @Test
    void documentationStyleAndTemplateGuidanceIsConsistent() throws IOException {
        final String styleGuide = readUtf8(MODULE_DIR.resolve(PAGE_STYLE_GUIDE)).toLowerCase(Locale.ROOT);
        for (final String required : REQUIRED_STYLE_GUIDE_TERMS) {
            assertTrue(styleGuide.contains(required.toLowerCase(Locale.ROOT)), "missing style-guide guidance: " + required);
        }
        assertFalse(styleGuide.contains("delta"), "internal roadmap naming must not appear: documentation style guide");
        assertFalse(INTERNAL_PACKAGE_PATTERN.matcher(styleGuide).find(), "internal package references should not appear: documentation style guide");

        final String addingGuide = readUtf8(MODULE_DIR.resolve(PAGE_ADDING_A_NEW_EXAMPLE)).toLowerCase(Locale.ROOT);
        assertTrue(addingGuide.contains("public api gap"), "adding-a-new-example should mention public API gap handling");
        assertFalse(addingGuide.contains("delta"), "internal roadmap naming must not appear: adding-a-new-example");
        assertFalse(INTERNAL_PACKAGE_PATTERN.matcher(addingGuide).find(), "internal package references should not appear: adding-a-new-example");

        assertTemplateHeadings(readUtf8(MODULE_DIR.resolve(PAGE_EXAMPLE_TEMPLATE)), PAGE_EXAMPLE_TEMPLATE,
                List.of(
                        "title",
                        "purpose",
                        "what this example demonstrates",
                        "prerequisites",
                        "command",
                        "expected output shape",
                        "source code map",
                        "matching junit test",
                        "step-by-step flow",
                        "what this proves",
                        "what this does not prove",
                        "common mistakes",
                        "related reading"));

        assertTemplateHeadings(readUtf8(MODULE_DIR.resolve(PAGE_COOKBOOK_TEMPLATE)), PAGE_COOKBOOK_TEMPLATE,
                List.of(
                        "purpose",
                        "when to use this recipe",
                        "public/facade apis or guidance classes involved",
                        "steps",
                        "related command",
                        "related junit test",
                        "pitfalls",
                        "what this recipe does not cover",
                        "related reading"));

        assertTemplateHeadings(readUtf8(MODULE_DIR.resolve(PAGE_TROUBLESHOOTING_TEMPLATE)), PAGE_TROUBLESHOOTING_TEMPLATE,
                List.of(
                        "symptom",
                        "likely causes",
                        "what to inspect first",
                        "related command/test",
                        "related concept page",
                        "safe information to include in a bug report",
                        "what not to include",
                        "related reading"));
    }

    private static void assertExamplePageHeadings(final List<String> headings, final String page) {
        assertTrue(containsIgnoreCase(headings, "purpose"), page + " should include purpose");
        assertTrue(containsAnyIgnoreCase(
                        headings,
                        List.of("exact gradle command", "command", "gradle command")),
                page + " should include command invocation");
        assertTrue(containsAnyIgnoreCase(
                        headings,
                        List.of("source code map", "implementation mapping", "implementation map")),
                page + " should include source code mapping");
        assertTrue(containsAnyIgnoreCase(headings, List.of("matching test")),
                page + " should include matching test section");
        assertTrue(containsAnyIgnoreCase(
                        headings,
                        List.of("intentionally not covered", "not covered", "intentionally not demonstrated")),
                page + " should include intentional coverage boundary");
    }

    private static void assertDecisionGuideHeadings(final List<String> headings, final String page) {
        assertTrue(containsIgnoreCase(headings, "purpose"), page + " should include purpose");
        assertTrue(containsAnyIgnoreCase(headings, List.of("when", "what the reader will learn")),
                page + " should include when-to-use guidance");
        assertTrue(containsAnyIgnoreCase(headings, List.of("pitfall", "common pitfalls")),
                page + " should include pitfalls guidance");
        assertTrue(containsAnyIgnoreCase(headings, List.of("related", "next reading")),
                page + " should include related/next steps");
    }

    private static void assertCookbookHeadings(final List<String> headings, final String page) {
        assertTrue(containsIgnoreCase(headings, "purpose"), page + " should include purpose");
        assertTrue(containsAnyIgnoreCase(headings, List.of("when to use", "when this recipe", "when to use this recipe")),
                page + " should include when-to-use guidance");
        assertTrue(containsAnyIgnoreCase(headings, List.of("step-by-step", "step by step", "steps")),
                page + " should include recipe steps");
        assertTrue(containsAnyIgnoreCase(headings, List.of("pitfall", "common pitfalls")),
                page + " should include common pitfalls");
        assertTrue(containsAnyIgnoreCase(headings, List.of("not cover", "not covered", "not this recipe")),
                page + " should include limitations");
    }

    private static void assertTroubleshootingHeadings(final List<String> headings, final String page) {
        assertTrue(containsIgnoreCase(headings, "purpose"), page + " should include purpose");
        assertTrue(containsAnyIgnoreCase(headings, List.of("symptom")),
                page + " should include symptom");
        assertTrue(containsAnyIgnoreCase(headings, List.of("likely causes", "what to inspect")),
                page + " should include likely causes and checks");
        assertTrue(containsAnyIgnoreCase(headings, List.of("related command", "related command and test")),
                page + " should include related command/test");
        assertTrue(containsAnyIgnoreCase(
                        headings,
                        List.of("safe bug-report", "safe bug-report checklist")),
                page + " should include safe bug-report information");
    }

    private static void assertTemplateHeadings(final String pageContent, final String page, final List<String> required) {
        final List<String> headings = extractHeadings(pageContent);
        for (final String requiredHeading : required) {
            assertTrue(containsIgnoreCase(headings, requiredHeading), "template missing heading: " + requiredHeading + " in " + page);
        }
    }

    private static void assertOnboardingHeadings(final List<String> headings, final String content, final String page) {
        assertTrue(containsIgnoreCase(headings, "purpose"), page + " should include purpose");
        assertTrue(containsAnyIgnoreCase(
                        headings,
                        List.of("what", "prerequisites", "related", "next")),
                page + " should include guidance intent or next-step anchors");
        final List<String> markdownLinks = extractMarkdownLinks(content);
        assertFalse(markdownLinks.isEmpty(), page + " should contain links to related guidance");
        boolean hasExistingDocLink = false;
        for (final String rawLink : markdownLinks) {
            if (rawLink.startsWith("http://") || rawLink.startsWith("https://")) {
                continue;
            }
            final int fragmentIndex = rawLink.indexOf('#');
            final String linkWithoutFragment = fragmentIndex < 0 ? rawLink : rawLink.substring(0, fragmentIndex);
            if (linkWithoutFragment.endsWith(".md")) {
                hasExistingDocLink = true;
                break;
            }
        }
        assertTrue(hasExistingDocLink, page + " should link to existing documentation pages");
    }

    private static void assertReferencePageHeadings(final List<String> headings, final String page) {
        if ("docs/reference/glossary.md".equals(page) || "docs/reference/terminology-index.md".equals(page)) {
            return;
        }
        assertTrue(headings.size() <= 30, page + " should stay reference-sized");
    }

    private static void assertGlossaryEntries(final String glossaryContent) {
        final String lower = glossaryContent.toLowerCase(Locale.ROOT);
        for (final String term : REQUIRED_GLOSSARY_TERMS) {
            final String normalizedTerm = term.toLowerCase(Locale.ROOT);
            assertTrue(lower.contains("### " + normalizedTerm), "missing glossary term: " + term);
        }

        assertFalse(Pattern.compile("(?i)\\bclaim\\b[^\\n]*\\b(b9 production qualification|production qualification|benchmark evidence)\\b")
                        .matcher(lower)
                        .find(),
                "glossary should not make unsupported readiness or benchmark claims");
    }

    private static void assertTerminologyIndexCoverage(final String terminologyContent) {
        final List<String> headingNames = extractHeadings(terminologyContent);
        final String lower = terminologyContent.toLowerCase(Locale.ROOT);
        for (final String required : REQUIRED_TERM_INDEX_QUESTIONS) {
            final String needle = "[" + required.toLowerCase(Locale.ROOT) + "]";
            assertTrue(lower.contains(needle), "missing terminology start-here question link: " + required);
        }

        final List<String> normalizedHeadings = headingNames.stream()
                .map(String::toLowerCase)
                .toList();
        for (final String section : REQUIRED_TERM_INDEX_SECTIONS) {
            assertTrue(containsIgnoreCase(normalizedHeadings, section.toLowerCase(Locale.ROOT)),
                    "missing terminology alphabetical section: " + section);
        }

        assertFalse(terminologyContent.toLowerCase(Locale.ROOT).contains("delta"),
                "internal roadmap naming should not appear in terminology index");
    }

    private static List<Path> collectMarkdownFiles(final Path docsRoot) throws IOException {
        if (!Files.exists(docsRoot)) {
            return List.of();
        }
        try (Stream<Path> stream = Files.walk(docsRoot)) {
            return stream.filter(path -> Files.isRegularFile(path))
                    .filter(path -> path.toString().endsWith(".md"))
                    .sorted()
                    .toList();
        }
    }

    private static List<String> extractHeadings(final String content) {
        final List<String> headings = new ArrayList<>();
        final String[] lines = content.split("\\R", -1);
        for (final String line : lines) {
            final Matcher matcher = MARKDOWN_SECTION_PATTERN.matcher(line);
            if (matcher.find()) {
                headings.add(matcher.group(1).toLowerCase(Locale.ROOT));
            }
        }
        return headings;
    }

    private static List<String> extractMarkdownLinks(final String content) {
        final List<String> links = new ArrayList<>();
        final Matcher matcher = MARKDOWN_LINK_PATTERN.matcher(content);
        while (matcher.find()) {
            links.add(matcher.group(1));
        }
        return links;
    }

    private static List<String> extractNavSections(final String mkdocsContent) {
        final List<String> navSections = new ArrayList<>();
        boolean inNav = false;
        for (final String rawLine : mkdocsContent.split("\\R", -1)) {
            final String trimmed = rawLine.trim();
            if ("nav:".equals(trimmed)) {
                inNav = true;
                continue;
            }
            if (!inNav) {
                continue;
            }
            if (!rawLine.startsWith(" ") && rawLine.contains(":") && !rawLine.startsWith("  -")) {
                break;
            }
            if (!trimmed.startsWith("-")) {
                continue;
            }
            if (!rawLine.startsWith("    ")) {
                final Matcher topLevelItem = NAV_TOP_LEVEL_ITEM_PATTERN.matcher(rawLine);
                if (topLevelItem.find()) {
                    navSections.add(topLevelItem.group(1).trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        return navSections;
    }

    private static Set<String> extractNavTargets(final String mkdocsContent) {
        final Set<String> targetPaths = new LinkedHashSet<>();
        boolean inNav = false;
        for (final String rawLine : mkdocsContent.split("\\R", -1)) {
            final String trimmed = rawLine.trim();
            if ("nav:".equals(trimmed)) {
                inNav = true;
                continue;
            }
            if (!inNav) {
                continue;
            }
            if (!rawLine.startsWith(" ") && rawLine.contains(":") && !rawLine.startsWith("  -")) {
                break;
            }
            if (!trimmed.startsWith("-")) {
                continue;
            }
            final Matcher pageMatcher = MARKDOWN_LINK_PATH_PATTERN.matcher(trimmed);
            if (!pageMatcher.find()) {
                continue;
            }
            if (pageMatcher.group(2).endsWith(".md")) {
                final String pathValue = unquote(pageMatcher.group(2).trim());
                if (pathValue.contains("://") || pathValue.startsWith("http")) {
                    continue;
                }
                targetPaths.add(pathValue);
            }
        }
        return targetPaths;
    }

    private static String unquote(final String input) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        if ((input.startsWith("\"") && input.endsWith("\"")) || (input.startsWith("'") && input.endsWith("'"))) {
            return input.substring(1, input.length() - 1);
        }
        return input;
    }

    private static boolean containsIgnoreCase(final List<String> values, final String expected) {
        return values.stream().anyMatch(value -> value.contains(expected.toLowerCase(Locale.ROOT)));
    }

    private static boolean containsAnyIgnoreCase(final List<String> values, final List<String> candidates) {
        for (final String candidate : candidates) {
            if (containsIgnoreCase(values, candidate)) {
                return true;
            }
        }
        return false;
    }

    private static String relativeFromModule(final Path path) {
        return MODULE_DIR.relativize(path).toString();
    }

    private static String readUtf8(final Path path) throws IOException {
        return Files.readString(path, StandardCharsets.UTF_8);
    }

    private static Path resolveModuleDirectory() {
        final Path candidateFromCurrent = Path.of("guidance-examples");
        if (Files.isDirectory(candidateFromCurrent.resolve("docs"))) {
            return candidateFromCurrent;
        }
        if (Files.isDirectory(Path.of("docs"))) {
            return Path.of(".");
        }
        return candidateFromCurrent;
    }
}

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

package org.egothor.kernel.resident.internal.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.egothor.kernel.api.analysis.AnalyzerId;
import org.egothor.kernel.api.doc.DocumentMetadata;
import org.egothor.kernel.api.indexing.DocumentField;
import org.egothor.kernel.api.indexing.DocumentInput;
import org.egothor.kernel.api.schema.SchemaSnapshot;
import org.egothor.kernel.api.term.TermHash;
import org.egothor.kernel.api.term.TermHashFunction;
import org.egothor.kernel.ingest.AcceptAllTokenAdmissionPolicy;
import org.egothor.kernel.ingest.DocumentIngestCompiler;
import org.egothor.kernel.ingest.FieldProjection;
import org.egothor.kernel.ingest.IdentityVariantProducer;
import org.egothor.kernel.ingest.IngestProfile;
import org.egothor.kernel.ingest.ResidentBarrelConfig;
import org.egothor.kernel.ingest.StaticFieldProjectionPlan;
import org.egothor.kernel.resident.ResidentG5DocIdCodecProfile;
import org.egothor.kernel.resident.ResidentG5PositionProfile;
import org.egothor.kernel.resident.ResidentPersistentCompatibilityMetadata;
import org.egothor.kernel.resident.ResidentSkipDirectoryProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class ResidentPersistentOperatorDiagnosticsCliTest {

    private static final String TITLE_FIELD = "title";
    private static final String BODY_FIELD = "body";
    private static final int TITLE_FIELD_ID = 1;
    private static final int BODY_FIELD_ID = 2;
    private static final AnalyzerId ANALYZER_ID = new AnalyzerId(0L, 0L, 0L, 3L);
    private static final long NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT = 0x1234_5678_9abc_def0L;

    @TempDir
    private Path tempDir;

    @Test
    void invalidArgumentsReturnNonZeroStatus() {
        final StringBuilder output = new StringBuilder();
        final StringBuilder errors = new StringBuilder();

        final int status = ResidentPersistentOperatorDiagnosticsCli.execute(
                new String[] {"dump", "manifest"},
                output,
                errors);

        assertEquals(2, status);
        assertTrue(errors.toString().contains("--root is required"));
    }

    @Test
    void fsckInvalidArgumentsReturnNonZeroStatus() {
        final StringBuilder output = new StringBuilder();
        final StringBuilder errors = new StringBuilder();

        final int status = ResidentPersistentOperatorDiagnosticsCli.execute(
                new String[] {"fsck", "barrel", "--root", this.tempDir.toString()},
                output,
                errors);

        assertEquals(2, status);
        assertTrue(errors.toString().contains("--barrel-id is required"));
    }

    @Test
    void fsckRejectsDumpOnlyOptions() {
        final CommandResult result = execute(
                "fsck", "gdbftk",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--bucket", "0");

        assertEquals(2, result.status());
        assertTrue(result.errors().contains("fsck accepts only"));
    }

    @Test
    void fsckBarrelRejectsFieldTermPolicyFingerprintOption() {
        final CommandResult result = execute(
                "fsck", "barrel",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--field-term-policy-fingerprint", "1");

        assertEquals(2, result.status());
        assertTrue(result.errors().contains("fsck, fsck gdbftk, and dump gdbftk"));
    }

    @Test
    void manifestAndBarrelSummariesAreReadOnlyAndBounded() throws IOException {
        publishSmallIndex();
        final List<String> before = directoryEntries();

        final String manifestOutput = run("dump", "manifest", "--root", this.tempDir.toString());
        final String barrelOutput = run("dump", "barrel", "--root", this.tempDir.toString(), "--barrel-id", "0");
        final String storageOutput = run("dump", "storage", "--root", this.tempDir.toString(), "--limit", "8");

        assertTrue(manifestOutput.contains("resident persistent manifest"));
        assertTrue(manifestOutput.contains("activeBarrelCount: 1"));
        assertTrue(manifestOutput.contains("fieldTermFullHashSidecarsPresent: 1"));
        assertTrue(barrelOutput.contains("resident persistent barrel"));
        assertTrue(barrelOutput.contains("barrelId: 0"));
        assertTrue(barrelOutput.contains("termCount: 2"));
        assertTrue(barrelOutput.contains("liveDocsRepresentation: ALL_LIVE"));
        assertTrue(storageOutput.contains("resident persistent storage accounting"));
        assertTrue(storageOutput.contains("family=FIELD_TERM_LOOKUP_GDBFTK"));
        assertTrue(storageOutput.contains("optionalSidecarBytes:"));
        assertTrue(storageOutput.contains("retained heap and runtime descriptor bytes are not included"));
        assertTrue(storageOutput.contains("activeStateSource: ACTIVE_STATE_FROM_CURRENT_MANIFEST"));
        assertTrue(storageOutput.contains("directoryScanRole: DIRECTORY_SCAN_ACCOUNTING_ONLY"));
        assertTrue(storageOutput.contains("storageByteScope: STORAGE_BYTES_ONLY"));
        assertTrue(storageOutput.contains("runtimeAccountingScope: RETAINED_RUNTIME_ACCOUNTING_SEPARATE"));
        assertTrue(storageOutput.contains("normalReopenValidationDepth: SHALLOW_REOPEN_VALIDATION"));
        assertTrue(storageOutput.contains("explicitFsckValidationDepth: EXPLICIT_FSCK_VALIDATION_AVAILABLE"));
        assertTrue(storageOutput.contains("deepValidationState: DEEP_VALIDATION_NOT_RUN"));
        assertTrue(storageOutput.contains("fieldTermLookupSidecarRole: OPTIONAL_DERIVED_OWNER_BOUND"));
        assertTrue(storageOutput.contains("fieldTermLookupByteScope: STORAGE_BYTES_ONLY"));
        assertFalse(storageOutput.contains(this.tempDir.toAbsolutePath().toString()));
        assertEquals(before, directoryEntries());
    }

    @Test
    void manifestSummaryCapsActiveBarrelRowsByLimit() throws IOException {
        publishIndex("alpha", "beta", "alpha beta");

        final String output = run("dump", "manifest", "--root", this.tempDir.toString(), "--limit", "2");

        assertTrue(output.contains("activeBarrelCount: 3"));
        assertTrue(output.contains("activeBarrelRowsEmitted: 2"));
        assertTrue(output.contains("activeBarrelRowsTruncated: 1"));
        assertTrue(output.contains("barrelId=0"));
        assertTrue(output.contains("barrelId=1"));
        assertFalse(output.contains("barrelId=2"));
    }

    @Test
    void fullHashHeaderBucketRangeAndBoundedDefaultDumpWork() throws IOException {
        publishSmallIndex();

        final String header = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0",
                "--header");
        final String bucket = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0",
                "--bucket", "0");
        final String range = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0",
                "--range", "0:3", "--limit", "3");
        final String boundedDefault = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertTrue(header.contains("baseBucketCount: 3"));
        assertTrue(header.contains("physicalBucketCount: 3"));
        assertTrue(header.contains("shallowActivatable: true"));
        assertTrue(bucket.contains("bucket=0"));
        assertTrue(range.contains("recordsEmitted:"));
        assertTrue(boundedDefault.contains("recordsEmitted:"));
        assertFalse(boundedDefault.contains("bucket=16"));
    }

    @Test
    void fullHashRangeCannotBypassLimit() throws IOException {
        publishSmallIndex();
        final StringBuilder output = new StringBuilder();
        final StringBuilder errors = new StringBuilder();

        final int status = ResidentPersistentOperatorDiagnosticsCli.execute(
                new String[] {
                        "dump", "gdbftk",
                        "--root", this.tempDir.toString(),
                        "--barrel-id", "0",
                        "--range", "0:3",
                        "--limit", "2"
                },
                output,
                errors);

        assertEquals(2, status);
        assertTrue(errors.toString().contains("--range count exceeds --limit"));
    }

    @Test
    void fullHashTailDumpReportsDerivedTailRecord() throws IOException {
        publishSmallIndex();
        overwriteSidecarWithDerivedTailFixture();

        final String output = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0",
                "--tail", "--limit", "8");

        assertTrue(output.contains("baseBucketCount: 2"));
        assertTrue(output.contains("derivedTailCount: 1"));
        assertTrue(output.contains("region=tail"));
    }

    @Test
    void lookupTraceReportsHitMissAndPostingReference() throws IOException {
        publishSmallIndex();

        final String hitTrace = run(
                "dump", "lookup-field-term",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--field-id", Integer.toString(BODY_FIELD_ID),
                "--term-hash-high", "10",
                "--term-hash-low", "10");
        final String missTrace = run(
                "dump", "lookup-field-term",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--field-id", Integer.toString(BODY_FIELD_ID),
                "--term-hash-high", "10",
                "--term-hash-low", "40");
        final String postingReference = run(
                "dump", "posting-ref",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--field-id", Integer.toString(BODY_FIELD_ID),
                "--term-hash-high", "10",
                "--term-hash-low", "10");

        assertTrue(hitTrace.contains("fullHashHomeBucket:"));
        assertTrue(hitTrace.contains("state=match"));
        assertTrue(hitTrace.contains("finalBinding: found"));
        assertTrue(missTrace.contains("finalBinding: missing"));
        assertTrue(postingReference.contains("termIndex:"));
        assertTrue(postingReference.contains("postingCount: 1"));
        assertTrue(postingReference.contains("firstSliceIndex:"));
        assertTrue(postingReference.contains("sliceCount:"));
    }

    @Test
    void lookupTraceCapsProbeRowsByLimit() throws IOException {
        publishSmallIndex();
        overwriteSidecarWithDerivedTailFixture();
        final long missingLow = lowForBucket(2, 1, 100L);

        final String output = run(
                "dump", "lookup-field-term",
                "--root", this.tempDir.toString(),
                "--barrel-id", "0",
                "--field-id", Integer.toString(BODY_FIELD_ID),
                "--term-hash-high", "0",
                "--term-hash-low", Long.toString(missingLow),
                "--limit", "1");

        assertTrue(output.contains("fullHashProbeRowsEmitted: 1"));
        assertTrue(output.contains("fullHashProbeRowsTruncated: true"));
        assertFalse(output.contains("probe=1"));
    }

    @Test
    void fsckValidPersistentIndexReportsOkAndDoesNotMutateStorage() throws IOException {
        publishSmallIndex();
        final List<String> before = directoryEntries();

        final String output = run("fsck", "--root", this.tempDir.toString());

        assertTrue(output.contains("resident persistent fsck"));
        assertTrue(output.contains("checkedManifests: 1"));
        assertTrue(output.contains("checkedBarrels: 1"));
        assertTrue(output.contains("errorCount: 0"));
        assertTrue(output.contains("FSCK OK"), output);
        assertEquals(before, directoryEntries());
    }

    @Test
    void fsckGdbftkValidSidecarReportsOk() throws IOException {
        publishSmallIndex();

        final String output = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertTrue(output.contains("check=gdbftk.deep"));
        assertTrue(output.contains("severity=OK"));
        assertTrue(output.contains("FSCK OK"), output);
    }

    @Test
    void fsckCorruptGdbftkRecordBodyReportsWarningAndStrictError() throws IOException {
        publishSmallIndex();
        final Path sidecar = sidecarPath();
        final byte[] bytes = Files.readAllBytes(sidecar);
        final int bucket = bucketFor(BODY_FIELD_ID, 10L, 10L, 3);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                .putInt(ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES
                        + bucket * ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES
                        + 24, 0);
        Files.write(sidecar, bytes);

        final String warningOutput = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");
        final CommandResult strictResult = execute(
                "fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0", "--strict");

        assertTrue(warningOutput.contains("severity=WARNING"));
        assertTrue(warningOutput.contains("check=gdbftk.deep"));
        assertTrue(warningOutput.contains("action=\"rebuild optional sidecar\""));
        assertTrue(warningOutput.contains("FSCK WARNINGS"));
        assertEquals(1, strictResult.status());
        assertTrue(strictResult.output().contains("severity=ERROR"));
        assertTrue(strictResult.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckMissingOptionalGdbftkReportsWarning() throws IOException {
        publishSmallIndex();
        Files.delete(sidecarPath());

        final String output = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertTrue(output.contains("check=gdbftk.optional"));
        assertTrue(output.contains("severity=WARNING"));
        assertTrue(output.contains("FSCK WARNINGS"));
    }

    @Test
    void rootFsckDistinguishesAnAbsentAcceleratorFromAnInvalidEntry() throws IOException {
        publishSmallIndex();
        final Path sidecar = sidecarPath();
        Files.delete(sidecar);

        final CommandResult absent = execute("fsck", "root", "--root", this.tempDir.toString(), "--strict");
        assertEquals(0, absent.status());
        assertTrue(absent.output().contains("severity=INFO check=gdbftk.optional"));
        assertTrue(absent.output().contains("FSCK OK"));

        Files.createDirectory(sidecar);
        final CommandResult invalid = execute("fsck", "root", "--root", this.tempDir.toString(), "--strict");
        assertEquals(1, invalid.status());
        assertTrue(invalid.output().contains("severity=ERROR check=gdbftk.deep"));
    }

    @Test
    void fsckWrongOwnerOrPolicyGdbftkReportsRebuildWarning() throws IOException {
        publishSmallIndex();
        final Path sidecar = sidecarPath();
        final byte[] bytes = Files.readAllBytes(sidecar);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(72, 99L);
        Files.write(sidecar, bytes);

        final String output = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");
        final CommandResult strictResult = execute(
                "fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0", "--strict");

        assertTrue(output.contains("check=gdbftk.deep"));
        assertTrue(output.contains("severity=WARNING"));
        assertTrue(output.contains("action=\"rebuild optional sidecar\""));
        assertEquals(1, strictResult.status());
        assertTrue(strictResult.output().contains("severity=ERROR"));
        assertTrue(strictResult.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckWrongPolicyGdbftkReportsRebuildWarningAndStrictError() throws IOException {
        publishSmallIndex();
        final Path sidecar = sidecarPath();
        final byte[] bytes = Files.readAllBytes(sidecar);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(104, 99L);
        Files.write(sidecar, bytes);

        final String output = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");
        final CommandResult strictResult = execute(
                "fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0", "--strict");

        assertTrue(output.contains("check=gdbftk.deep"));
        assertTrue(output.contains("severity=WARNING"));
        assertTrue(output.contains("action=\"rebuild optional sidecar\""));
        assertEquals(1, strictResult.status());
        assertTrue(strictResult.output().contains("severity=ERROR"));
        assertTrue(strictResult.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckGdbftkUsesExplicitExpectedPolicyFingerprint() throws IOException {
        publishSmallIndex();
        overwriteSidecarWithPolicyFingerprintFixture(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT);

        final String defaultOutput = run("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");
        final String explicitOutput = run(
                "fsck",
                "gdbftk",
                "--root",
                this.tempDir.toString(),
                "--barrel-id",
                "0",
                "--field-term-policy-fingerprint",
                Long.toString(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT));

        assertTrue(defaultOutput.contains("fieldTermPolicyFingerprint: "
                + hex64(ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.policyFingerprint())));
        assertTrue(defaultOutput.contains("severity=WARNING"));
        assertTrue(defaultOutput.contains("FSCK WARNINGS"));
        assertTrue(explicitOutput.contains("fieldTermPolicyFingerprint: "
                + hex64(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT)));
        assertTrue(explicitOutput.contains("expectedPolicyFingerprint="
                + hex64(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT)));
        assertTrue(explicitOutput.contains("severity=OK"));
        assertTrue(explicitOutput.contains("FSCK OK"), explicitOutput);
    }

    @Test
    void dumpGdbftkUsesExplicitExpectedPolicyFingerprintForShallowActivatable() throws IOException {
        publishSmallIndex();
        overwriteSidecarWithPolicyFingerprintFixture(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT);

        final String defaultOutput = run("dump", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0",
                "--header");
        final String explicitOutput = run(
                "dump",
                "gdbftk",
                "--root",
                this.tempDir.toString(),
                "--barrel-id",
                "0",
                "--header",
                "--field-term-policy-fingerprint",
                Long.toString(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT));

        assertTrue(defaultOutput.contains("expectedPolicyFingerprint: "
                + hex64(ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.policyFingerprint())));
        assertTrue(defaultOutput.contains("shallowActivatable: false"));
        assertTrue(explicitOutput.contains("expectedPolicyFingerprint: "
                + hex64(NON_DEFAULT_FIELD_TERM_POLICY_FINGERPRINT)));
        assertTrue(explicitOutput.contains("shallowActivatable: true"));
    }

    @Test
    void fsckCorruptAuthoritativeBarrelReportsError() throws IOException {
        publishSmallIndex();
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L));
        final byte[] bytes = Files.readAllBytes(barrelFile);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(0, 0);
        Files.write(barrelFile, bytes);

        final CommandResult result = execute("fsck", "barrel", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertEquals(1, result.status());
        assertTrue(result.output().contains("check=barrel.deep"));
        assertTrue(result.output().contains("severity=ERROR"));
        assertTrue(result.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckGdbftkReportsErrorWhenAuthoritativeMetadataCannotBeRead() throws IOException {
        publishSmallIndex();
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L));
        final byte[] bytes = Files.readAllBytes(barrelFile);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(0, 0);
        Files.write(barrelFile, bytes);

        final CommandResult result = execute("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertEquals(1, result.status());
        assertTrue(result.output().contains("check=gdbftk.metadata"));
        assertTrue(result.output().contains("severity=ERROR"));
        assertTrue(result.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckGdbftkReportsErrorWhenAuthoritativeBarrelChecksumIsWrong() throws IOException {
        publishSmallIndex();
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L));
        final byte[] bytes = Files.readAllBytes(barrelFile);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putLong(200, 123L);
        Files.write(barrelFile, bytes);

        final CommandResult result = execute("fsck", "gdbftk", "--root", this.tempDir.toString(), "--barrel-id", "0");

        assertEquals(1, result.status());
        assertTrue(result.output().contains("check=gdbftk.metadata"));
        assertTrue(result.output().contains("severity=ERROR"));
        assertTrue(result.output().contains("FSCK ERRORS"));
    }

    @Test
    void fsckLimitTruncatesFindingRows() throws IOException {
        publishSmallIndex();

        final String output = run("fsck", "--root", this.tempDir.toString(), "--limit", "0");

        assertTrue(output.contains("findingRowsLimit: 0"));
        assertTrue(output.contains("findingRowsEmitted: 0"));
        assertTrue(output.contains("findingRowsTruncated:"));
    }

    @Test
    void malformedBarrelRegionCountDoesNotDriveAllocation() throws IOException {
        publishSmallIndex();
        final Path barrelFile = this.tempDir.resolve(ResidentPersistentFormat.barrelFileName(0L, 0L));
        final byte[] bytes = Files.readAllBytes(barrelFile);
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).putInt(72, Integer.MAX_VALUE);
        Files.write(barrelFile, bytes);
        final StringBuilder output = new StringBuilder();
        final StringBuilder errors = new StringBuilder();

        final int status = ResidentPersistentOperatorDiagnosticsCli.execute(
                new String[] {
                        "dump", "posting-ref",
                        "--root", this.tempDir.toString(),
                        "--barrel-id", "0",
                        "--field-id", Integer.toString(BODY_FIELD_ID),
                        "--term-hash-high", "10",
                        "--term-hash-low", "10"
                },
                output,
                errors);

        assertEquals(1, status);
        assertTrue(errors.toString().contains("region count is not supported"));
    }

    private String run(final String... args) {
        final CommandResult result = execute(args);
        assertEquals(0, result.status(), result.errors());
        return result.output();
    }

    private CommandResult execute(final String... args) {
        final StringBuilder output = new StringBuilder();
        final StringBuilder errors = new StringBuilder();
        final int status = ResidentPersistentOperatorDiagnosticsCli.execute(args, output, errors);
        return new CommandResult(status, output.toString(), errors.toString());
    }

    private record CommandResult(int status, String output, String errors) {
    }

    private void publishSmallIndex() throws IOException {
        publishIndex("alpha beta");
        overwriteSidecarWithDefaultFingerprintFixture();
    }

    private void publishIndex(final String... bodies) throws IOException {
        final ResidentPersistentManifest seedManifest = new ResidentPersistentManifest(
                0L,
                ResidentPersistentManifest.NO_BASE_GENERATION,
                0L,
                List.of(),
                ResidentPersistentManifestCompatibility.fromPublic(compatibility()));
        final Path seedManifestPath = ResidentPersistentManifestWriter.write(
                this.tempDir,
                seedManifest,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        final ResidentPersistentManifestFile seedManifestFile =
                ResidentPersistentManifestReader.read(seedManifestPath, this.tempDir);
        ResidentPersistentCurrentPointerWriter.write(
                this.tempDir,
                new ResidentPersistentCurrentPointer(
                        seedManifestFile.manifest().manifestGeneration(),
                        ResidentPersistentFormat.manifestFileName(seedManifestFile.manifest().manifestGeneration()),
                        seedManifestFile.fileLength(),
                        seedManifestFile.fileChecksumCrc32c()),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST);
        ResidentPersistentManifestPublication.publishAdditions(
                this.tempDir,
                0L,
                documents(bodies),
                projectionPlan(),
                new FixedTermHashFunction(),
                IngestProfile.defaultProfile(),
                new ResidentBarrelConfig(64, 512, 128),
                emptySchema(),
                compatibility(),
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                bounds(),
                ResidentPersistentPublicationFaultHook.NO_OP,
                true,
                ResidentG5DocIdCodecProfile.defaults(),
                ResidentSkipDirectoryProfile.disabled(),
                ResidentG5PositionProfile.defaults(),
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, Integer.MAX_VALUE, 0, 0));
    }

    private static List<DocumentInput> documents(final String... bodies) {
        final ArrayList<DocumentInput> documents = new ArrayList<>(bodies.length);
        for (int index = 0; index < bodies.length; index++) {
            documents.add(document("doc-" + index, "", bodies[index]));
        }
        return documents;
    }

    private void overwriteSidecarWithDefaultFingerprintFixture() throws IOException {
        overwriteSidecarWithPolicyFingerprintFixture(
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.policyFingerprint());
    }

    private void overwriteSidecarWithPolicyFingerprintFixture(final long policyFingerprint) throws IOException {
        final ResidentPersistentManifestFile manifestFile = ResidentPersistentManifestReader.read(
                this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L)),
                this.tempDir);
        final ResidentPersistentManifestEntry entry = manifestFile.manifest().entries().getFirst();
        final Path sidecar = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                entry.barrelId(),
                entry.barrelGeneration()));
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        entry.barrelFileLength(),
                        entry.barrelChecksumCrc32c());
        ResidentPersistentFieldTermFullHashSidecar.write(
                sidecar,
                owner,
                3,
                3,
                policyFingerprint,
                new ResidentPersistentFieldTermFullHashSidecar.LookupRecord[] {
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord(
                                BODY_FIELD_ID,
                                10L,
                                10L,
                                1,
                                0,
                                1,
                                ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_LAYOUT_FLAGS,
                                ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_CODEC_FLAGS,
                                0,
                                0,
                                0),
                        new ResidentPersistentFieldTermFullHashSidecar.LookupRecord(
                                BODY_FIELD_ID,
                                10L,
                                20L,
                                1,
                                1,
                                1,
                                ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_LAYOUT_FLAGS,
                                ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_CODEC_FLAGS,
                                1,
                                0,
                                0)
                });
    }

    private static String hex64(final long value) {
        return "0x" + Long.toHexString(value);
    }

    private Path sidecarPath() throws IOException {
        final ResidentPersistentManifestFile manifestFile = ResidentPersistentManifestReader.read(
                this.tempDir.resolve(ResidentPersistentFormat.manifestFileName(1L)),
                this.tempDir);
        final ResidentPersistentManifestEntry entry = manifestFile.manifest().entries().getFirst();
        return this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                entry.barrelId(),
                entry.barrelGeneration()));
    }

    private void overwriteSidecarWithDerivedTailFixture() throws IOException {
        final ResidentPersistentReopenResult reopened = ResidentPersistentManifestPublication.reopen(
                this.tempDir,
                bounds(),
                compatibility(),
                new ResidentPersistentFieldTermLookupSelectionPolicy(1, Integer.MAX_VALUE, 0, 0));
        final ResidentPersistentManifestEntry entry = reopened.manifestFile().manifest().entries().getFirst();
        final Path sidecar = this.tempDir.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                entry.barrelId(),
                entry.barrelGeneration()));
        final long firstLow = lowForBucket(2, 1, 0L);
        final long secondLow = lowForBucket(2, 1, firstLow + 1L);
        final ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata metadata =
                new ResidentPersistentFieldTermFullHashSidecar.ResidentPersistentFieldTermMetadata(
                        new int[] {BODY_FIELD_ID, BODY_FIELD_ID},
                        new long[] {0L, 0L},
                        new long[] {firstLow, secondLow},
                        new int[] {1, 1},
                        new int[] {0, 1},
                        new int[] {1, 1},
                        0,
                        0);
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        entry.barrelFileLength(),
                        entry.barrelChecksumCrc32c());
        ResidentPersistentFieldTermFullHashSidecar.writeFromSortedTermMetadata(
                sidecar,
                owner,
                2,
                2,
                ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.policyFingerprint(),
                metadata,
                ResidentManifestPublicationPolicy.DEFAULT_ROBUST,
                1);
    }

    private long lowForBucket(final int bucketCount, final int expectedBucket, final long startInclusive) {
        long low = startInclusive;
        while (bucketFor(BODY_FIELD_ID, 0L, low, bucketCount) != expectedBucket) {
            low++;
        }
        return low;
    }

    private static int bucketFor(
            final int fieldId,
            final long termHashHigh,
            final long termHashLow,
            final int bucketCount) {
        long value = termHashLow ^ Long.rotateLeft(termHashHigh, 29) ^ ((long) fieldId * 0x9E37_79B9_7F4A_7C15L);
        value ^= value >>> 33;
        value *= 0xff51_afd7_ed55_8ccdL;
        value ^= value >>> 33;
        value *= 0xc4ce_b9fe_1a85_ec53L;
        value ^= value >>> 33;
        return (int) Long.remainderUnsigned(value, (long) bucketCount);
    }

    private List<String> directoryEntries() throws IOException {
        final ArrayList<String> entries = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(this.tempDir)) {
            for (final Path child : stream) {
                entries.add(child.getFileName().toString());
            }
        }
        entries.sort(String::compareTo);
        return entries;
    }

    private static ResidentPersistentResourceBounds bounds() {
        return new ResidentPersistentResourceBounds(
                16,
                1024,
                1024,
                1024,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                Long.MAX_VALUE,
                16);
    }

    private static ResidentPersistentCompatibilityMetadata compatibility() {
        return ResidentPersistentCompatibilityMetadata.of(
                "schema-empty-v1",
                "analyzer-baseline-v1",
                "fnv1a-128",
                0,
                "fnv1a-default",
                "projection-body-field-2-analyzer-3-v1",
                "ingest-default-v1",
                "barrel-16-128-64");
    }

    private static SchemaSnapshot emptySchema() {
        return new SchemaSnapshot(0L, List.of(), List.of(), List.of());
    }

    private static StaticFieldProjectionPlan projectionPlan() {
        return new StaticFieldProjectionPlan(List.of(
                new FieldProjection(
                        TITLE_FIELD,
                        TITLE_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE),
                new FieldProjection(
                        BODY_FIELD,
                        BODY_FIELD_ID,
                        ANALYZER_ID,
                        0,
                        AcceptAllTokenAdmissionPolicy.INSTANCE,
                        IdentityVariantProducer.INSTANCE)));
    }

    private static DocumentInput document(final String id, final String title, final String body) {
        return DocumentInput.withDocumentMetadata(id, List.of(
                new DocumentField(TITLE_FIELD, title.getBytes(StandardCharsets.UTF_8)),
                new DocumentField(BODY_FIELD, body.getBytes(StandardCharsets.UTF_8))),
                DocumentMetadata.utf8(id));
    }

    private static final class FixedTermHashFunction implements TermHashFunction {

        @Override
        public TermHash hash(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length) {
            if (!analyzerId.equals(ANALYZER_ID)) {
                throw new IllegalArgumentException("Unexpected analyzer id: " + analyzerId);
            }
            final String term = new String(normalizedTermBytes, offset, length, StandardCharsets.UTF_8);
            return new TermHash(high(term), low(term));
        }

        @Override
        public void hashInto(
                final AnalyzerId analyzerId,
                final byte[] normalizedTermBytes,
                final int offset,
                final int length,
                final long[] destination) {
            final TermHash hash = hash(analyzerId, normalizedTermBytes, offset, length);
            destination[0] = hash.high();
            destination[1] = hash.low();
        }

        private static long high(final String term) {
            return switch (term) {
                case "alpha", "beta", "missing" -> 10L;
                default -> throw new IllegalArgumentException("Unexpected test term: " + term);
            };
        }

        private static long low(final String term) {
            return switch (term) {
                case "alpha" -> 10L;
                case "beta" -> 20L;
                case "missing" -> 40L;
                default -> throw new IllegalArgumentException("Unexpected test term: " + term);
            };
        }
    }
}

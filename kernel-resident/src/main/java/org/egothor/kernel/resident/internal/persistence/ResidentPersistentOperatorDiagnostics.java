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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.egothor.kernel.api.exception.CorruptBarrelException;
import org.egothor.kernel.resident.ResidentPersistentFsckResult;
import org.egothor.kernel.resident.ResidentPersistentFsckStatus;

/**
 * Package-private read-only operator diagnostics for resident persistent storage.
 */
final class ResidentPersistentOperatorDiagnostics {

    private static final int DEFAULT_RECORD_LIMIT = 16;
    private static final int MAX_RECORD_LIMIT = 1024;
    private static final long DEFAULT_FIELD_TERM_POLICY_FINGERPRINT =
            ResidentPersistentFieldTermLookupSelectionPolicy.DEFAULT.policyFingerprint();

    private ResidentPersistentOperatorDiagnostics() {
    }

    static int run(final Command command, final Appendable output) throws IOException {
        Objects.requireNonNull(command, "command");
        Objects.requireNonNull(output, "output");
        if ("dump".equals(command.family())) {
            switch (command.verb()) {
                case "manifest" -> dumpManifest(command, output);
                case "barrel" -> dumpBarrel(command, output);
                case "storage" -> dumpStorage(command, output);
                case "gdbftk" -> dumpFieldTermFullHash(command, output);
                case "lookup-field-term" -> dumpLookupTrace(command, output);
                case "posting-ref" -> dumpPostingReference(command, output);
                default -> throw new UsageException("unknown dump command: " + command.verb());
            }
            return 0;
        }
        if ("fsck".equals(command.family())) {
            return runFsck(command, output);
        }
        throw new UsageException("unknown command family: " + command.family());
    }

    static String usage() {
        return "usage: dump <manifest|barrel|storage|lookup-field-term|posting-ref> --root <path> "
                + "[--barrel-id <id>] [--field-id <id>] [--term-hash-high <long>] [--term-hash-low <long>] "
                + "[--limit <n>]\n"
                + "usage: dump gdbftk --root <path> --barrel-id <id> "
                + "[--header] [--bucket <n>] [--range <start>:<count>] [--tail] [--non-empty-only] [--limit <n>] "
                + "[--field-term-policy-fingerprint <long>]\n"
                + "usage: fsck --root <path> [--limit <n>] [--strict] "
                + "[--field-term-policy-fingerprint <long>]\n"
                + "usage: fsck barrel --root <path> --barrel-id <id> [--limit <n>] [--strict]\n"
                + "usage: fsck gdbftk --root <path> --barrel-id <id> [--limit <n>] [--strict] "
                + "[--field-term-policy-fingerprint <long>]";
    }

    static ResidentPersistentFsckResult fsckSummary(
            final Path root,
            final int limit,
            final boolean strict) throws IOException {
        if (limit < 0 || limit > MAX_RECORD_LIMIT) {
            throw new IllegalArgumentException("limit must be in the range 0.." + MAX_RECORD_LIMIT);
        }
        return fsckSummary(new Command(
                "fsck",
                "root",
                Objects.requireNonNull(root, "root"),
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                false,
                false,
                strict,
                limit,
                DEFAULT_FIELD_TERM_POLICY_FINGERPRINT));
    }

    private static void dumpManifest(final Command command, final Appendable output) throws IOException {
        command.requireNoFieldTermKey();
        final ActiveState active = ActiveState.open(command.root());
        final ResidentPersistentManifest manifest = active.manifestFile().manifest();
        line(output, "resident persistent manifest");
        value(output, "root", active.root().toString());
        value(output, "currentGeneration", active.current().manifestGeneration());
        value(output, "manifestFile", active.current().manifestFileName());
        value(output, "manifestFileLength", active.manifestFile().fileLength());
        value(output, "manifestChecksumCrc32c", hex32(active.manifestFile().fileChecksumCrc32c()));
        value(output, "baseGeneration", manifest.baseGeneration());
        value(output, "nextBarrelId", manifest.nextBarrelId());
        value(output, "activeBarrelCount", manifest.entries().size());
        long barrelBytes = 0L;
        long liveDocsBytes = 0L;
        long documentKeyBytes = 0L;
        long localLexiconBytes = 0L;
        long positionsBytes = 0L;
        int fullHashSidecarPresent = 0;
        for (final ResidentPersistentManifestEntry entry : manifest.entries()) {
            barrelBytes = Math.addExact(barrelBytes, entry.barrelFileLength());
            liveDocsBytes = Math.addExact(liveDocsBytes, entry.liveDocsFileLength());
            documentKeyBytes = Math.addExact(documentKeyBytes, entry.documentKeyIndexFileLength());
            localLexiconBytes = Math.addExact(localLexiconBytes, entry.localLexiconFileLength());
            positionsBytes = Math.addExact(positionsBytes, entry.positionsFileLength());
            if (Files.isRegularFile(active.fieldTermLookupPath(entry), LinkOption.NOFOLLOW_LINKS)) {
                fullHashSidecarPresent++;
            }
        }
        value(output, "barrelBytes", barrelBytes);
        value(output, "liveDocsBytes", liveDocsBytes);
        value(output, "documentKeyIndexBytes", documentKeyBytes);
        value(output, "localLexiconBytes", localLexiconBytes);
        value(output, "positionsBytes", positionsBytes);
        value(output, "fieldTermFullHashSidecarsPresent", fullHashSidecarPresent);
        value(output, "compatibilityPresent", manifest.compatibility().present());
        value(output, "activeBarrelRowsLimit", command.limit());
        line(output, "active barrels");
        final int emittedBarrelRows = Math.min(command.limit(), manifest.entries().size());
        for (int index = 0; index < emittedBarrelRows; index++) {
            final ResidentPersistentManifestEntry entry = manifest.entries().get(index);
            line(output, "  barrelId=" + entry.barrelId()
                    + " generation=" + entry.barrelGeneration()
                    + " maxDoc=" + entry.maxDoc()
                    + " liveCount=" + entry.liveCount()
                    + " deletedCount=" + entry.deletedCount()
                    + " gdbb=" + entry.barrelFileName()
                    + " gdbld=" + entry.liveDocsFileName()
                    + " gdbftk=" + sidecarStatus(active.fieldTermLookupPath(entry)));
        }
        value(output, "activeBarrelRowsEmitted", emittedBarrelRows);
        value(output, "activeBarrelRowsTruncated", manifest.entries().size() - emittedBarrelRows);
    }

    private static void dumpStorage(final Command command, final Appendable output) throws IOException {
        command.requireNoFieldTermKey();
        final ResidentPersistentStorageReport report = ResidentPersistentStorageAccounting.account(command.root());
        final ResidentPersistentStorageDiagnosticSummary interpretation =
                ResidentPersistentStorageDiagnosticSummary.from(report);
        line(output, "resident persistent storage accounting");
        value(output, "root", "OPERATOR_SUPPLIED_PATH_REDACTED");
        value(output, "currentGeneration", report.currentGeneration());
        value(output, "retainedManifestGenerations", report.retainedManifestGenerations().toString());
        value(output, "totalFileCount", report.totalFileCount());
        value(output, "totalBytes", report.totalBytes());
        value(output, "activeManifestReferencedBytes", report.activeBytes());
        value(output, "retainedManifestReferencedBytes", report.retainedBytes());
        value(output, "ownerBoundAuxiliaryBytes", report.auxiliaryBytes());
        value(output, "optionalSidecarBytes", optionalSidecarBytes(report));
        value(output, "temporaryOrStagingBytes", report.temporaryOrStagingBytes());
        value(output, "unknownBytes", report.unknownBytes());
        value(output, "suspiciousUnknownBytes", report.suspiciousUnknownBytes());
        value(output, "skippedUnreadableFileCount", report.skippedUnreadableFileCount());
        line(output, "note: persistent file bytes only; retained heap and runtime descriptor bytes are not included.");
        line(output, "note: active state is resolved through CURRENT -> manifest; directory names are not active state.");
        renderStorageInterpretation(output, interpretation);
        line(output, "families");
        for (final ResidentPersistentFileFamily family : ResidentPersistentFileFamily.values()) {
            final ResidentPersistentStorageFamilySummary summary = familySummary(report, family);
            if (summary.fileCount() > 0) {
                line(output, "  family=" + family.name()
                        + " count=" + summary.fileCount()
                        + " bytes=" + summary.bytes());
            }
        }
        line(output, "classifications");
        for (final ResidentPersistentFileClassification classification : ResidentPersistentFileClassification.values()) {
            final ResidentPersistentStorageFamilySummary summary = classificationSummary(report, classification);
            if (summary.fileCount() > 0) {
                line(output, "  classification=" + classification.name()
                        + " count=" + summary.fileCount()
                        + " bytes=" + summary.bytes());
            }
        }
        final int emittedRows = Math.min(command.limit(), report.fileEntries().size());
        value(output, "fileRowsLimit", command.limit());
        value(output, "fileRowsEmitted", emittedRows);
        value(output, "fileRowsTruncated", report.totalFileCount() - emittedRows);
        for (int index = 0; index < emittedRows; index++) {
            final ResidentPersistentStorageFileEntry entry = report.fileEntries().get(index);
            line(output, "  file=" + entry.fileName()
                    + " family=" + entry.family().name()
                    + " classification=" + entry.classification().name()
                    + " bytes=" + entry.bytes()
                    + " diagnostic=" + entry.diagnosticCode());
        }
    }

    private static void renderStorageInterpretation(
            final Appendable output,
            final ResidentPersistentStorageDiagnosticSummary interpretation) throws IOException {
        line(output, "interpretation");
        value(output, "activeStateSource", interpretation.activeStateSource().name());
        value(output, "directoryScanRole", interpretation.directoryScanRole().name());
        value(output, "manifestReferencedRole", interpretation.manifestReferencedRole().name());
        value(output, "authoritativeBarrelRole", interpretation.authoritativeBarrelRole().name());
        value(output, "storageByteScope", interpretation.storageByteScope().name());
        value(output, "runtimeAccountingScope", interpretation.runtimeAccountingScope().name());
        value(output, "normalReopenValidationDepth", interpretation.normalReopenValidationDepth().name());
        value(output, "storageAccountingValidationDepth", interpretation.storageAccountingValidationDepth().name());
        value(output, "explicitFsckValidationDepth", interpretation.explicitFsckValidationDepth().name());
        value(output, "deepValidationState", interpretation.deepValidationState().name());
        value(output, "fieldTermLookupSidecarRole", interpretation.fieldTermLookupSidecarRole().name());
        value(output, "fieldTermLookupByteScope", interpretation.fieldTermLookupByteScope().name());
        value(output, "unknownHandling", interpretation.unknownHandling().name());
        value(output, "suspiciousHandling", interpretation.suspiciousHandling().name());
        value(output, "temporaryHandling", interpretation.temporaryHandling().name());
        value(output, "activeManifestReferencedFileCount", interpretation.activeManifestReferencedFileCount());
        value(output, "activeManifestReferencedBytes", interpretation.activeManifestReferencedBytes());
        value(output, "retainedManifestReferencedFileCount", interpretation.retainedManifestReferencedFileCount());
        value(output, "retainedManifestReferencedBytes", interpretation.retainedManifestReferencedBytes());
        value(output, "authoritativeBarrelFileCount", interpretation.authoritativeBarrelFileCount());
        value(output, "authoritativeBarrelBytes", interpretation.authoritativeBarrelBytes());
        value(output, "fieldTermLookupSidecarFileCount", interpretation.fieldTermLookupSidecarFileCount());
        value(output, "fieldTermLookupSidecarBytes", interpretation.fieldTermLookupSidecarBytes());
        value(output, "temporaryOrStagingFileCount", interpretation.temporaryOrStagingFileCount());
        value(output, "temporaryOrStagingBytes", interpretation.temporaryOrStagingBytes());
        value(output, "unknownFileCount", interpretation.unknownFileCount());
        value(output, "unknownBytes", interpretation.unknownBytes());
        value(output, "suspiciousFileCount", interpretation.suspiciousFileCount());
        value(output, "suspiciousBytes", interpretation.suspiciousBytes());
        value(output, "fileEntryRowsTruncatedByAccountingReport", interpretation.fileEntryRowsTruncated());
    }

    private static void dumpBarrel(final Command command, final Appendable output) throws IOException {
        final ActiveState active = ActiveState.open(command.root());
        final ResidentPersistentManifestEntry entry = active.requireBarrel(command.requireBarrelId());
        final BarrelHeader header = BarrelHeader.read(active.root().resolve(entry.barrelFileName()));
        final LiveDocsHeader liveDocs = LiveDocsHeader.read(
                active.root().resolve(entry.liveDocsFileName()),
                active.manifestFile().manifest().manifestGeneration(),
                entry);
        line(output, "resident persistent barrel");
        value(output, "barrelId", entry.barrelId());
        value(output, "barrelGeneration", entry.barrelGeneration());
        value(output, "barrelFile", entry.barrelFileName());
        value(output, "barrelFileLength", entry.barrelFileLength());
        value(output, "barrelChecksumCrc32c", hex32(entry.barrelChecksumCrc32c()));
        value(output, "maxDoc", entry.maxDoc());
        value(output, "liveCount", entry.liveCount());
        value(output, "deletedCount", entry.deletedCount());
        value(output, "termCount", header.termCount());
        value(output, "physicalPageCount", header.physicalPageCount());
        value(output, "sliceCount", header.sliceCount());
        value(output, "payloadLength", header.payloadLength());
        value(output, "layoutFormatId", header.layoutFormatId());
        value(output, "pageTargetBytes", header.pageTargetBytes());
        value(output, "liveDocsFile", entry.liveDocsFileName());
        value(output, "liveDocsRepresentation", liveDocs.representation().name());
        value(output, "liveDocsPayloadLength", liveDocs.payloadLength());
        value(output, "documentKeyIndex", optionalFile(entry.documentKeyIndexFileName()));
        value(output, "localLexicon", optionalFile(entry.localLexiconFileName()));
        value(output, "positions", optionalFile(entry.positionsFileName()));
        value(output, "fieldTermFullHashSidecar", sidecarStatus(active.fieldTermLookupPath(entry)));
        value(output, "staticAttributesPresent", entry.staticAttributes().hasAttributes());
    }

    private static void dumpFieldTermFullHash(final Command command, final Appendable output) throws IOException {
        final ActiveState active = ActiveState.open(command.root());
        final ResidentPersistentManifestEntry entry = active.requireBarrel(command.requireBarrelId());
        final Path sidecar = active.fieldTermLookupPath(entry);
        line(output, "resident field-term full-hash sidecar");
        value(output, "file", sidecar.getFileName().toString());
        if (!Files.isRegularFile(sidecar, LinkOption.NOFOLLOW_LINKS)) {
            value(output, "status", "absent");
            return;
        }
        try (SidecarReader reader = SidecarReader.open(sidecar)) {
            final SidecarHeader header = reader.header();
            renderHeader(output, header);
            value(output, "expectedPolicyFingerprint", hex64(command.fieldTermPolicyFingerprint()));
            value(output, "shallowActivatable", shallowActivatable(sidecar, entry, command.fieldTermPolicyFingerprint()));
            if (command.bucket() != null) {
                renderRecord(output, reader, command.bucket().intValue());
            } else if (command.rangeStart() != null) {
                if (command.rangeCount().intValue() > command.limit()) {
                    throw new UsageException("--range count exceeds --limit");
                }
                renderRange(output, reader, command.rangeStart().intValue(), command.rangeCount().intValue(),
                        command.nonEmptyOnly());
            } else if (command.tail()) {
                final int tailCount = Math.max(0, header.physicalBucketCount() - header.baseBucketCount());
                renderRange(output, reader, header.baseBucketCount(), Math.min(tailCount, command.limit()),
                        command.nonEmptyOnly());
            } else if (!command.headerOnly()) {
                renderRange(output, reader, 0, Math.min(header.physicalBucketCount(), command.limit()), true);
            }
        }
    }

    private static void dumpLookupTrace(final Command command, final Appendable output) throws IOException {
        final ActiveState active = ActiveState.open(command.root());
        final ResidentPersistentManifestEntry entry = active.requireBarrel(command.requireBarrelId());
        final FieldTermKeyInput key = command.requireFieldTermKey();
        final Path sidecar = active.fieldTermLookupPath(entry);
        line(output, "resident field-term lookup trace");
        value(output, "fieldId", key.fieldId());
        value(output, "termHashHigh", key.termHashHigh());
        value(output, "termHashLow", key.termHashLow());
        line(output, "note: sorted term metadata is authoritative; full-hash is an optional locator accelerator.");
        if (!Files.isRegularFile(sidecar, LinkOption.NOFOLLOW_LINKS)) {
            value(output, "fullHashStatus", "absent");
        } else {
            try (SidecarReader reader = SidecarReader.open(sidecar)) {
                final SidecarHeader header = reader.header();
                value(output, "fullHashStatus", "present");
                final int homeBucket = bucketFor(key.fieldId(), key.termHashHigh(), key.termHashLow(),
                        header.baseBucketCount());
                value(output, "fullHashHomeBucket", homeBucket);
                int bucket = homeBucket;
                final int probeLimit = Math.min(header.maximumProbeCount(), command.limit());
                int probesEmitted = 0;
                boolean truncated = false;
                boolean terminalStateReached = false;
                for (int probe = 0; probe < probeLimit && bucket < header.physicalBucketCount(); probe++) {
                    final SidecarRecord record = reader.readRecord(bucket);
                    final String state = record.kind() == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY
                            ? "EMPTY"
                            : record.matches(key) ? "match" : "mismatch";
                    line(output, "  probe=" + probe + " bucket=" + bucket + " state=" + state);
                    probesEmitted++;
                    if (record.kind() == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY
                            || record.matches(key)) {
                        terminalStateReached = true;
                        break;
                    }
                    bucket++;
                }
                if (!terminalStateReached && probesEmitted == probeLimit && probeLimit < header.maximumProbeCount()
                        && bucket < header.physicalBucketCount()) {
                    truncated = true;
                }
                value(output, "fullHashProbeRowsEmitted", probesEmitted);
                value(output, "fullHashProbeRowsTruncated", truncated);
            } catch (final IOException | IllegalArgumentException exception) {
                value(output, "fullHashStatus", "unavailable");
                value(output, "fallbackReason", exception.getClass().getSimpleName());
            }
        }
        try (TermTableLookup terms = TermTableLookup.open(active.root().resolve(entry.barrelFileName()))) {
            renderFinalBinding(output, terms.find(key.fieldId(), key.termHashHigh(), key.termHashLow()));
        }
    }

    private static void dumpPostingReference(final Command command, final Appendable output) throws IOException {
        final ActiveState active = ActiveState.open(command.root());
        final ResidentPersistentManifestEntry entry = active.requireBarrel(command.requireBarrelId());
        final FieldTermKeyInput key = command.requireFieldTermKey();
        line(output, "resident posting reference");
        value(output, "barrelId", entry.barrelId());
        value(output, "barrelGeneration", entry.barrelGeneration());
        try (TermTableLookup terms = TermTableLookup.open(active.root().resolve(entry.barrelFileName()))) {
            renderFinalBinding(output, terms.find(key.fieldId(), key.termHashHigh(), key.termHashLow()));
        }
    }

    private static int runFsck(final Command command, final Appendable output) throws IOException {
        final FsckCollector collector = new FsckCollector(command.limit(), command.strict());
        line(output, "resident persistent fsck");
        value(output, "root", command.root().toAbsolutePath().normalize().toString());
        value(output, "scope", command.verb());
        value(output, "strict", command.strict());
        value(output, "fieldTermPolicyFingerprint", hex64(command.fieldTermPolicyFingerprint()));
        line(output, "note: fsck is explicit report-only operator validation; it does not repair, publish, or cleanup.");
        if ("barrel".equals(command.verb()) || "gdbftk".equals(command.verb())) {
            command.requireBarrelId();
        }
        final ActiveState active;
        try {
            active = ActiveState.open(command.root());
            collector.checkedManifest();
            collector.add(FsckSeverity.OK, "current.manifest", "manifest", null,
                    active.current().manifestFileName(), "CURRENT points to a checksum-matched manifest.",
                    Long.toString(active.current().manifestGeneration()),
                    Long.toString(active.manifestFile().manifest().manifestGeneration()),
                    "ignore");
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.ERROR, "current.manifest", "root", null, null,
                    "CURRENT or referenced manifest could not be validated.", "readable CURRENT -> manifest",
                    exception.getClass().getSimpleName(), "investigate storage corruption");
            renderFsck(output, collector);
            return collector.hasErrors() ? 1 : 0;
        }
        if ("root".equals(command.verb())) {
            fsckRoot(active, command.fieldTermPolicyFingerprint(), collector);
        } else if ("barrel".equals(command.verb())) {
            fsckBarrel(active, active.requireBarrel(command.requireBarrelId()), collector);
        } else if ("gdbftk".equals(command.verb())) {
            fsckFieldTermFullHash(active, active.requireBarrel(command.requireBarrelId()),
                    command.fieldTermPolicyFingerprint(), FsckSeverity.WARNING, collector);
        } else {
            throw new UsageException("unknown fsck command: " + command.verb());
        }
        renderFsck(output, collector);
        return collector.hasErrors() ? 1 : 0;
    }

    private static ResidentPersistentFsckResult fsckSummary(final Command command) throws IOException {
        final FsckCollector collector = new FsckCollector(command.limit(), command.strict());
        final ActiveState active;
        try {
            active = ActiveState.open(command.root());
            collector.checkedManifest();
            collector.add(FsckSeverity.OK, "current.manifest", "manifest", null,
                    active.current().manifestFileName(), "CURRENT points to a checksum-matched manifest.",
                    Long.toString(active.current().manifestGeneration()),
                    Long.toString(active.manifestFile().manifest().manifestGeneration()),
                    "ignore");
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.ERROR, "current.manifest", "root", null, null,
                    "CURRENT or referenced manifest could not be validated.", "readable CURRENT -> manifest",
                    exception.getClass().getSimpleName(), "investigate storage corruption");
            return aggregateFsck(collector);
        }
        fsckRoot(active, command.fieldTermPolicyFingerprint(), collector);
        return aggregateFsck(collector);
    }

    private static ResidentPersistentFsckResult aggregateFsck(final FsckCollector collector) {
        final ResidentPersistentFsckStatus status;
        if (collector.count(FsckSeverity.ERROR) > 0) {
            status = ResidentPersistentFsckStatus.ERROR;
        } else if (collector.count(FsckSeverity.WARNING) > 0) {
            status = ResidentPersistentFsckStatus.WARNING;
        } else {
            status = ResidentPersistentFsckStatus.OK;
        }
        return new ResidentPersistentFsckResult(
                status,
                collector.count(FsckSeverity.OK),
                collector.count(FsckSeverity.INFO),
                collector.count(FsckSeverity.WARNING),
                collector.count(FsckSeverity.ERROR),
                collector.details().size(),
                collector.truncated(),
                collector.checkedManifests(),
                collector.checkedBarrels(),
                collector.checkedArtifacts());
    }

    private static void fsckRoot(
            final ActiveState active,
            final long expectedFieldTermPolicyFingerprint,
            final FsckCollector collector) {
        final ResidentPersistentManifest manifest = active.manifestFile().manifest();
        collector.add(FsckSeverity.INFO, "manifest.entries", "manifest", null,
                active.current().manifestFileName(), "Active manifest entry count.",
                null, Integer.toString(manifest.entries().size()), "ignore");
        for (final ResidentPersistentManifestEntry entry : manifest.entries()) {
            fsckBarrel(active, entry, collector);
            fsckFieldTermFullHash(active, entry, expectedFieldTermPolicyFingerprint, FsckSeverity.INFO, collector);
        }
    }

    private static void fsckBarrel(
            final ActiveState active,
            final ResidentPersistentManifestEntry entry,
            final FsckCollector collector) {
        collector.checkedBarrel();
        checkReferencedFile(
                active.root().resolve(entry.barrelFileName()),
                entry.barrelFileName(),
                entry.barrelFileLength(),
                "barrel.reference",
                "barrel",
                entry,
                FsckSeverity.ERROR,
                "fail closed",
                collector);
        try {
            final Path barrelFile = active.root().resolve(entry.barrelFileName());
            final ResidentPersistentEncodedBarrel barrel = ResidentPersistentBarrelReader.read(
                    barrelFile,
                    entry.barrelFileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal());
            collector.add(FsckSeverity.OK, "barrel.deep", "barrel", entry, entry.barrelFileName(),
                    "Persistent barrel checksum, regions, term table, directories, and payload validated.",
                    "valid .gdbb", "maxDoc=" + barrel.postingIndex().maxDoc()
                    + ", termCount=" + barrel.postingIndex().termCount(),
                    "ignore");
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.ERROR, "barrel.deep", "barrel", entry, entry.barrelFileName(),
                    "Persistent barrel failed authoritative validation.", "valid .gdbb",
                    exception.getClass().getSimpleName(), "fail closed");
        }
        checkReferencedFile(
                active.root().resolve(entry.liveDocsFileName()),
                entry.liveDocsFileName(),
                entry.liveDocsFileLength(),
                "livedocs.reference",
                "livedocs",
                entry,
                FsckSeverity.ERROR,
                "fail closed",
                collector);
        try {
            final ResidentPersistentLiveDocsFile liveDocsFile = ResidentPersistentLiveDocsReader.read(
                    active.root().resolve(entry.liveDocsFileName()),
                    entry.liveDocsFileReference(active.manifestFile().manifest().manifestGeneration()),
                    ResidentPersistentResourceBounds.unboundedInternal());
            collector.add(FsckSeverity.OK, "livedocs.deep", "livedocs", entry, entry.liveDocsFileName(),
                    "Persistent liveDocs checksum, header, footer, and representation validated.",
                    "valid .gdbld",
                    "representation=" + liveDocsFile.liveDocs().representation().name(),
                    "ignore");
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.ERROR, "livedocs.deep", "livedocs", entry, entry.liveDocsFileName(),
                    "Persistent liveDocs failed authoritative validation.", "valid .gdbld",
                    exception.getClass().getSimpleName(), "fail closed");
        }
        fsckReferencedAuxiliaryFiles(active, entry, collector);
    }

    private static void fsckReferencedAuxiliaryFiles(
            final ActiveState active,
            final ResidentPersistentManifestEntry entry,
            final FsckCollector collector) {
        if (entry.hasDocumentKeyIndexFileReference()) {
            final ResidentPersistentDocumentKeyIndexFileReference reference = entry.documentKeyIndexFileReference();
            checkReferencedFile(
                    active.root().resolve(reference.fileName()),
                    reference.fileName(),
                    reference.fileLength(),
                    "document-key.reference",
                    "document-key",
                    entry,
                    FsckSeverity.ERROR,
                    "investigate storage corruption",
                    collector);
            collector.add(FsckSeverity.INFO, "document-key.deep.deferred", "document-key", entry,
                    reference.fileName(), "Detailed document-key payload fsck is deferred from the S2 first slice.",
                    null, "presence-and-length checked", "ignore");
        }
        if (entry.hasMandatoryLocalLexiconFileReference()) {
            final ResidentPersistentLocalLexiconFileReference reference = entry.mandatoryLocalLexiconFileReference();
            checkReferencedFile(
                    active.root().resolve(reference.fileName()),
                    reference.fileName(),
                    reference.fileLength(),
                    "lexicon.reference",
                    "lexicon",
                    entry,
                    FsckSeverity.ERROR,
                    "investigate storage corruption",
                    collector);
            collector.add(FsckSeverity.INFO, "lexicon.deep.deferred", "lexicon", entry,
                    reference.fileName(), "Detailed local-lexicon payload fsck is deferred from the S2 first slice.",
                    null, "presence-and-length checked", "ignore");
        }
        if (entry.hasPositionsFileReference()) {
            final ResidentPersistentPositionsFileReference reference = entry.positionsFileReference();
            checkReferencedFile(
                    active.root().resolve(reference.fileName()),
                    reference.fileName(),
                    reference.fileLength(),
                    "positions.reference",
                    "posting",
                    entry,
                    FsckSeverity.ERROR,
                    "investigate storage corruption",
                    collector);
            collector.add(FsckSeverity.INFO, "positions.deep.deferred", "posting", entry,
                    reference.fileName(), "Detailed positions payload fsck is deferred from the S2 first slice.",
                    null, "presence-and-length checked", "ignore");
        }
    }

    private static void checkReferencedFile(
            final Path file,
            final String artifact,
            final long expectedLength,
            final String checkId,
            final String scope,
            final ResidentPersistentManifestEntry entry,
            final FsckSeverity missingSeverity,
            final String suggestedAction,
            final FsckCollector collector) {
        collector.checkedArtifact();
        try {
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
                collector.add(missingSeverity, checkId, scope, entry, artifact,
                        "Referenced artifact is missing.", "regular file", "missing", suggestedAction);
                return;
            }
            final long actualLength = Files.size(file);
            if (actualLength != expectedLength) {
                collector.add(missingSeverity, checkId, scope, entry, artifact,
                        "Referenced artifact length does not match manifest.", Long.toString(expectedLength),
                        Long.toString(actualLength), suggestedAction);
                return;
            }
            collector.add(FsckSeverity.OK, checkId, scope, entry, artifact,
                    "Referenced artifact exists with the expected length.", Long.toString(expectedLength),
                    Long.toString(actualLength), "ignore");
        } catch (final IOException
                | IllegalArgumentException
                | ArithmeticException
                | SecurityException
                | UncheckedIOException exception) {
            collector.add(missingSeverity, checkId, scope, entry, artifact,
                    "Referenced artifact could not be inspected.", "readable regular file",
                    exception.getClass().getSimpleName(), suggestedAction);
        }
    }

    private static void fsckFieldTermFullHash(
            final ActiveState active,
            final ResidentPersistentManifestEntry entry,
            final long expectedFieldTermPolicyFingerprint,
            final FsckSeverity absentSeverity,
            final FsckCollector collector) {
        collector.checkedArtifact();
        final Path sidecar = active.fieldTermLookupPath(entry);
        final String artifact = sidecar.getFileName().toString();
        if (Files.notExists(sidecar, LinkOption.NOFOLLOW_LINKS)) {
            collector.add(absentSeverity, "gdbftk.optional", "gdbftk", entry, artifact,
                    "Optional full-hash sidecar is absent.", "optional derived accelerator", "absent",
                    "ignore");
            return;
        }
        if (!Files.isRegularFile(sidecar, LinkOption.NOFOLLOW_LINKS)) {
            collector.add(FsckSeverity.WARNING, "gdbftk.deep", "gdbftk", entry, artifact,
                    "Optional full-hash sidecar could not be inspected as a regular file.",
                    "readable regular file", null, "investigate optional sidecar");
            return;
        }
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        entry.barrelFileLength(),
                        entry.barrelChecksumCrc32c());
        final TermTableMetadataSource metadata;
        try {
            final Path barrelFile = active.root().resolve(entry.barrelFileName());
            ResidentPersistentBarrelReader.read(
                    barrelFile,
                    entry.barrelFileReference(),
                    ResidentPersistentResourceBounds.unboundedInternal());
            metadata = TermTableMetadataSource.open(barrelFile);
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.ERROR, "gdbftk.metadata", "barrel", entry, entry.barrelFileName(),
                    "Authoritative sorted term metadata could not be read for full-hash validation.",
                    "readable authoritative .gdbb term metadata",
                    exception.getClass().getSimpleName(),
                    "investigate storage corruption");
            return;
        }
        try (metadata) {
            ResidentPersistentFieldTermFullHashSidecar.validateFileAgainstMetadata(
                    sidecar,
                    owner,
                    expectedFieldTermPolicyFingerprint,
                    metadata);
            collector.add(FsckSeverity.OK, "gdbftk.deep", "gdbftk", entry, artifact,
                    "Full-hash sidecar checksum, records, derived-tail reachability, and metadata coverage validated.",
                    "valid optional accelerator",
                    "termCount=" + metadata.termCount()
                            + ", expectedPolicyFingerprint=" + hex64(expectedFieldTermPolicyFingerprint),
                    "ignore");
        } catch (final IOException
                | CorruptBarrelException
                | IllegalArgumentException
                | ArithmeticException
                | UncheckedIOException exception) {
            collector.add(FsckSeverity.WARNING, "gdbftk.deep", "gdbftk", entry, artifact,
                    "Optional full-hash sidecar failed deep validation.", "valid optional accelerator",
                    exception.getClass().getSimpleName(), "rebuild optional sidecar");
        }
    }

    private static void renderFsck(final Appendable output, final FsckCollector collector) throws IOException {
        value(output, "checkedManifests", collector.checkedManifests());
        value(output, "checkedBarrels", collector.checkedBarrels());
        value(output, "checkedArtifacts", collector.checkedArtifacts());
        value(output, "okCount", collector.count(FsckSeverity.OK));
        value(output, "infoCount", collector.count(FsckSeverity.INFO));
        value(output, "warningCount", collector.count(FsckSeverity.WARNING));
        value(output, "errorCount", collector.count(FsckSeverity.ERROR));
        value(output, "findingRowsLimit", collector.limit());
        value(output, "findingRowsEmitted", collector.details().size());
        value(output, "findingRowsTruncated", collector.truncated());
        line(output, "findings");
        for (final FsckFinding finding : collector.details()) {
            line(output, "  severity=" + finding.severity().name()
                    + " check=" + finding.checkId()
                    + " scope=" + finding.scope()
                    + finding.barrelText()
                    + finding.artifactText()
                    + " message=\"" + finding.message() + '"'
                    + finding.expectedText()
                    + finding.actualText()
                    + finding.actionText());
        }
        if (collector.count(FsckSeverity.ERROR) > 0) {
            line(output, "FSCK ERRORS");
        } else if (collector.count(FsckSeverity.WARNING) > 0) {
            line(output, "FSCK WARNINGS");
        } else {
            line(output, "FSCK OK");
        }
    }

    private static void renderHeader(final Appendable output, final SidecarHeader header) throws IOException {
        value(output, "magic", hex32(header.magic()));
        value(output, "version", header.majorVersion() + "." + header.minorVersion());
        value(output, "geometryKind", header.geometryKind());
        value(output, "hashPolicy", header.hashPolicy());
        value(output, "probePolicy", header.probePolicy());
        value(output, "maximumProbeCount", header.maximumProbeCount());
        value(output, "baseBucketCount", header.baseBucketCount());
        value(output, "physicalBucketCount", header.physicalBucketCount());
        value(output, "derivedTailCount", header.physicalBucketCount() - header.baseBucketCount());
        value(output, "recordSize", header.recordBytes());
        value(output, "termCount", header.termCount());
        value(output, "occupiedCount", header.occupiedCount());
        value(output, "ownerBarrelId", header.ownerBarrelId());
        value(output, "ownerBarrelGeneration", header.ownerBarrelGeneration());
        value(output, "ownerGdbbLength", header.ownerGdbbLength());
        value(output, "ownerGdbbChecksumCrc32c", hex32(header.ownerGdbbChecksum()));
        value(output, "policyFingerprint", hex64(header.policyFingerprint()));
        value(output, "recordsOffset", header.recordsOffset());
        value(output, "footerOffset", header.footerOffset());
        value(output, "totalLength", header.totalLength());
        value(output, "footerMagic", hex32(header.footerMagic()));
        value(output, "checksumKind", header.footerChecksumKind());
        value(output, "checksumCoverageStart", header.checksumCoverageStart());
        value(output, "checksumCoverageLength", header.checksumCoverageLength());
        value(output, "checksumCrc32c", hex32(header.checksum()));
    }

    private static void renderRange(
            final Appendable output,
            final SidecarReader reader,
            final int start,
            final int count,
            final boolean nonEmptyOnly) throws IOException {
        final SidecarHeader header = reader.header();
        if (start < 0 || count < 0 || start > header.physicalBucketCount() - count) {
            throw new UsageException("bucket range is outside the physical bucket region");
        }
        int emitted = 0;
        for (int index = 0; index < count; index++) {
            final SidecarRecord record = reader.readRecord(start + index);
            if (!nonEmptyOnly || record.kind() != ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
                renderRecord(output, header, record);
                emitted++;
            }
        }
        value(output, "recordsEmitted", emitted);
    }

    private static void renderRecord(final Appendable output, final SidecarReader reader, final int bucket)
            throws IOException {
        if (bucket < 0 || bucket >= reader.header().physicalBucketCount()) {
            throw new UsageException("bucket is outside the physical bucket region: " + bucket);
        }
        renderRecord(output, reader.header(), reader.readRecord(bucket));
    }

    private static void renderRecord(final Appendable output, final SidecarHeader header, final SidecarRecord record)
            throws IOException {
        final String region = record.bucket() < header.baseBucketCount() ? "base" : "tail";
        if (record.kind() == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_EMPTY) {
            line(output, "bucket=" + record.bucket() + " region=" + region + " EMPTY");
            return;
        }
        final int homeBucket = bucketFor(record.fieldId(), record.termHashHigh(), record.termHashLow(),
                header.baseBucketCount());
        line(output, "bucket=" + record.bucket()
                + " region=" + region
                + " homeBucket=" + homeBucket
                + " probeDistance=" + (record.bucket() - homeBucket)
                + " fieldId=" + record.fieldId()
                + " termHashHigh=" + record.termHashHigh()
                + " termHashLow=" + record.termHashLow()
                + " termIndex=" + record.termIndex()
                + " postingCount=" + record.postingCount()
                + " firstSliceIndex=" + record.firstSliceIndex()
                + " sliceCount=" + record.sliceCount()
                + " layoutFlags=" + record.layoutFlags()
                + " codecFlags=" + record.codecFlags());
    }

    private static void renderFinalBinding(final Appendable output, final TermBinding binding) throws IOException {
        if (binding.found()) {
            value(output, "finalBinding", "found");
            value(output, "termIndex", binding.termIndex());
            value(output, "postingCount", binding.postingCount());
            value(output, "firstSliceIndex", binding.firstSliceIndex());
            value(output, "sliceCount", binding.sliceCount());
        } else {
            value(output, "finalBinding", "missing");
        }
    }

    private static String shallowActivatable(
            final Path sidecar,
            final ResidentPersistentManifestEntry entry,
            final long expectedFieldTermPolicyFingerprint) {
        final ResidentPersistentFieldTermFullHashSidecar.OwnerBinding owner =
                new ResidentPersistentFieldTermFullHashSidecar.OwnerBinding(
                        entry.barrelId(),
                        entry.barrelGeneration(),
                        entry.barrelFileLength(),
                        entry.barrelChecksumCrc32c());
        try (ResidentPersistentFieldTermFullHashSidecar.Descriptor descriptor =
                ResidentPersistentFieldTermFullHashSidecar.readIfPresent(
                        sidecar,
                        owner,
                        expectedFieldTermPolicyFingerprint)) {
            return descriptor == null ? "false" : "true";
        } catch (final IOException exception) {
            return "false";
        }
    }

    private static String sidecarStatus(final Path path) {
        return Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) ? "present" : "absent";
    }

    private static long optionalSidecarBytes(final ResidentPersistentStorageReport report) {
        return familySummary(report, ResidentPersistentFileFamily.FIELD_TERM_LOOKUP_GDBFTK).bytes()
                + familySummary(report, ResidentPersistentFileFamily.SKIP_DIRECTORY_GDBSK).bytes();
    }

    private static ResidentPersistentStorageFamilySummary familySummary(
            final ResidentPersistentStorageReport report,
            final ResidentPersistentFileFamily family) {
        return report.summariesByFamily().getOrDefault(family, new ResidentPersistentStorageFamilySummary(0, 0L));
    }

    private static ResidentPersistentStorageFamilySummary classificationSummary(
            final ResidentPersistentStorageReport report,
            final ResidentPersistentFileClassification classification) {
        return report.summariesByClassification().getOrDefault(
                classification,
                new ResidentPersistentStorageFamilySummary(0, 0L));
    }

    private static String optionalFile(final String fileName) {
        return fileName == null ? "absent" : fileName;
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

    private static void value(final Appendable output, final String key, final long value) throws IOException {
        value(output, key, Long.toString(value));
    }

    private static void value(final Appendable output, final String key, final int value) throws IOException {
        value(output, key, Integer.toString(value));
    }

    private static void value(final Appendable output, final String key, final boolean value) throws IOException {
        value(output, key, Boolean.toString(value));
    }

    private static void value(final Appendable output, final String key, final String value) throws IOException {
        line(output, key + ": " + value);
    }

    private static void line(final Appendable output, final String text) throws IOException {
        output.append(text).append('\n');
    }

    private static String hex32(final long value) {
        return "0x" + Long.toHexString(value & 0xffff_ffffL);
    }

    private static String hex32(final int value) {
        return "0x" + Integer.toHexString(value);
    }

    private static String hex64(final long value) {
        return "0x" + Long.toHexString(value);
    }

    static final class UsageException extends IllegalArgumentException {

        private static final long serialVersionUID = 1L;

        UsageException(final String message) {
            super(message);
        }

        UsageException(final String message, final Throwable cause) {
            super(message, cause);
        }
    }

    record Command(
            String family,
            String verb,
            Path root,
            Long barrelId,
            Integer fieldId,
            Long termHashHigh,
            Long termHashLow,
            boolean headerOnly,
            Integer bucket,
            Integer rangeStart,
            Integer rangeCount,
            boolean tail,
            boolean nonEmptyOnly,
            boolean strict,
            int limit,
            long fieldTermPolicyFingerprint) {

        static Command parse(final String[] args) {
            Objects.requireNonNull(args, "args");
            if (args.length < 1) {
                throw new UsageException("command must start with dump or fsck");
            }
            final String family = args[0];
            final String verb;
            final int firstOptionIndex;
            if ("dump".equals(family)) {
                if (args.length < 2) {
                    throw new UsageException("dump requires a command");
                }
                verb = args[1];
                firstOptionIndex = 2;
            } else if ("fsck".equals(family)) {
                if (args.length >= 2 && !args[1].startsWith("--")) {
                    verb = args[1];
                    firstOptionIndex = 2;
                } else {
                    verb = "root";
                    firstOptionIndex = 1;
                }
            } else {
                throw new UsageException("command must start with dump or fsck");
            }
            Path root = null;
            Long barrelId = null;
            Integer fieldId = null;
            Long termHashHigh = null;
            Long termHashLow = null;
            boolean headerOnly = false;
            Integer bucket = null;
            Integer rangeStart = null;
            Integer rangeCount = null;
            boolean tail = false;
            boolean nonEmptyOnly = false;
            boolean strict = false;
            int limit = DEFAULT_RECORD_LIMIT;
            long fieldTermPolicyFingerprint = DEFAULT_FIELD_TERM_POLICY_FINGERPRINT;
            boolean explicitFieldTermPolicyFingerprint = false;
            int index = firstOptionIndex;
            while (index < args.length) {
                final String option = args[index];
                switch (option) {
                    case "--root" -> {
                        final int valueIndex = index + 1;
                        root = Path.of(requireValue(args, valueIndex, option));
                        index = valueIndex + 1;
                    }
                    case "--barrel-id" -> {
                        final int valueIndex = index + 1;
                        barrelId = parseLong(requireValue(args, valueIndex, option), option);
                        index = valueIndex + 1;
                    }
                    case "--field-id" -> {
                        final int valueIndex = index + 1;
                        fieldId = parseInt(requireValue(args, valueIndex, option), option);
                        index = valueIndex + 1;
                    }
                    case "--term-hash-high" -> {
                        final int valueIndex = index + 1;
                        termHashHigh = parseLong(requireValue(args, valueIndex, option), option);
                        index = valueIndex + 1;
                    }
                    case "--term-hash-low" -> {
                        final int valueIndex = index + 1;
                        termHashLow = parseLong(requireValue(args, valueIndex, option), option);
                        index = valueIndex + 1;
                    }
                    case "--header" -> {
                        headerOnly = true;
                        index++;
                    }
                    case "--bucket" -> {
                        final int valueIndex = index + 1;
                        bucket = parseInt(requireValue(args, valueIndex, option), option);
                        index = valueIndex + 1;
                    }
                    case "--range" -> {
                        final int valueIndex = index + 1;
                        final int[] range = parseRange(requireValue(args, valueIndex, option));
                        rangeStart = range[0];
                        rangeCount = range[1];
                        index = valueIndex + 1;
                    }
                    case "--tail" -> {
                        tail = true;
                        index++;
                    }
                    case "--non-empty-only" -> {
                        nonEmptyOnly = true;
                        index++;
                    }
                    case "--strict" -> {
                        strict = true;
                        index++;
                    }
                    case "--limit" -> {
                        final int valueIndex = index + 1;
                        limit = parseInt(requireValue(args, valueIndex, option), option);
                        if (limit < 0 || limit > MAX_RECORD_LIMIT) {
                            throw new UsageException("--limit must be in the range 0.." + MAX_RECORD_LIMIT);
                        }
                        index = valueIndex + 1;
                    }
                    case "--field-term-policy-fingerprint" -> {
                        final int valueIndex = index + 1;
                        fieldTermPolicyFingerprint = parseLong(requireValue(args, valueIndex, option), option);
                        explicitFieldTermPolicyFingerprint = true;
                        index = valueIndex + 1;
                    }
                    default -> throw new UsageException("unknown option: " + option);
                }
            }
            if (root == null) {
                throw new UsageException("--root is required");
            }
            validateFamilyOptions(
                    family,
                    verb,
                    fieldId,
                    termHashHigh,
                    termHashLow,
                    headerOnly,
                    bucket,
                    rangeStart,
                    rangeCount,
                    tail,
                    nonEmptyOnly,
                    strict,
                    explicitFieldTermPolicyFingerprint);
            return new Command(
                    family,
                    verb,
                    root,
                    barrelId,
                    fieldId,
                    termHashHigh,
                    termHashLow,
                    headerOnly,
                    bucket,
                    rangeStart,
                    rangeCount,
                    tail,
                    nonEmptyOnly,
                    strict,
                    limit,
                    fieldTermPolicyFingerprint);
        }

        private static void validateFamilyOptions(
                final String family,
                final String verb,
                final Integer fieldId,
                final Long termHashHigh,
                final Long termHashLow,
                final boolean headerOnly,
                final Integer bucket,
                final Integer rangeStart,
                final Integer rangeCount,
                final boolean tail,
                final boolean nonEmptyOnly,
                final boolean strict,
                final boolean explicitFieldTermPolicyFingerprint) {
            if ("fsck".equals(family)) {
                if (fieldId != null || termHashHigh != null || termHashLow != null) {
                    throw new UsageException("fsck does not accept FieldTermKey options");
                }
                if (headerOnly || bucket != null || rangeStart != null || rangeCount != null || tail || nonEmptyOnly) {
                    throw new UsageException(
                            "fsck accepts only --root, --barrel-id, --limit, --strict, "
                                    + "and --field-term-policy-fingerprint");
                }
                if (explicitFieldTermPolicyFingerprint && "barrel".equals(verb)) {
                    throw new UsageException(
                            "--field-term-policy-fingerprint is only supported by fsck, fsck gdbftk, and dump gdbftk");
                }
            } else if (explicitFieldTermPolicyFingerprint && !"gdbftk".equals(verb)) {
                throw new UsageException("--field-term-policy-fingerprint is only supported by dump gdbftk and fsck");
            } else if (strict) {
                throw new UsageException("dump does not accept --strict");
            }
        }

        long requireBarrelId() {
            if (this.barrelId == null) {
                throw new UsageException("--barrel-id is required");
            }
            return this.barrelId.longValue();
        }

        FieldTermKeyInput requireFieldTermKey() {
            if (this.fieldId == null || this.termHashHigh == null || this.termHashLow == null) {
                throw new UsageException("--field-id, --term-hash-high, and --term-hash-low are required");
            }
            return new FieldTermKeyInput(this.fieldId.intValue(), this.termHashHigh.longValue(),
                    this.termHashLow.longValue());
        }

        void requireNoFieldTermKey() {
            if (this.fieldId != null || this.termHashHigh != null || this.termHashLow != null) {
                throw new UsageException("manifest command does not accept FieldTermKey options");
            }
        }

        private static String requireValue(final String[] args, final int index, final String option) {
            if (index >= args.length) {
                throw new UsageException(option + " requires a value");
            }
            return args[index];
        }

        private static int parseInt(final String value, final String option) {
            try {
                return Integer.parseInt(value);
            } catch (final NumberFormatException exception) {
                throw new UsageException(option + " requires an integer value", exception);
            }
        }

        private static long parseLong(final String value, final String option) {
            try {
                return Long.decode(value);
            } catch (final NumberFormatException exception) {
                throw new UsageException(option + " requires a long value", exception);
            }
        }

        private static int[] parseRange(final String value) {
            final int separator = value.indexOf(':');
            if (separator <= 0 || separator == value.length() - 1) {
                throw new UsageException("--range must use <start>:<count>");
            }
            return new int[] {
                    parseInt(value.substring(0, separator), "--range start"),
                    parseInt(value.substring(separator + 1), "--range count")
            };
        }
    }

    private record ActiveState(
            Path root,
            ResidentPersistentCurrentPointer current,
            ResidentPersistentManifestFile manifestFile) {

        static ActiveState open(final Path root) throws IOException {
            final Path normalizedRoot = Objects.requireNonNull(root, "root").toAbsolutePath().normalize();
            final ResidentPersistentCurrentPointer current = ResidentPersistentCurrentPointerReader.read(normalizedRoot);
            final Path manifestPath = normalizedRoot.resolve(current.manifestFileName());
            final ResidentPersistentManifestFile manifestFile =
                    ResidentPersistentManifestReader.readManifestOnly(
                            manifestPath,
                            normalizedRoot,
                            ResidentPersistentResourceBounds.unboundedInternal());
            if (manifestFile.manifest().manifestGeneration() != current.manifestGeneration()
                    || manifestFile.fileLength() != current.manifestFileLength()
                    || manifestFile.fileChecksumCrc32c() != current.manifestChecksumCrc32c()) {
                throw new IllegalArgumentException("CURRENT does not match the referenced manifest envelope.");
            }
            return new ActiveState(normalizedRoot, current, manifestFile);
        }

        ResidentPersistentManifestEntry requireBarrel(final long barrelId) {
            final List<ResidentPersistentManifestEntry> entries = this.manifestFile.manifest().entries();
            for (final ResidentPersistentManifestEntry entry : entries) {
                if (entry.barrelId() == barrelId) {
                    return entry;
                }
            }
            throw new UsageException("barrel id is not active in CURRENT manifest: " + barrelId);
        }

        Path fieldTermLookupPath(final ResidentPersistentManifestEntry entry) {
            return this.root.resolve(ResidentPersistentFieldTermLookupSidecarReference.fileName(
                    entry.barrelId(),
                    entry.barrelGeneration()));
        }
    }

    private record FieldTermKeyInput(int fieldId, long termHashHigh, long termHashLow) {
    }

    private record TermBinding(
            boolean found,
            int termIndex,
            int postingCount,
            int firstSliceIndex,
            int sliceCount) {

        static TermBinding missing() {
            return new TermBinding(false, -1, 0, -1, 0);
        }
    }

    private enum FsckSeverity {
        OK,
        INFO,
        WARNING,
        ERROR
    }

    private record FsckFinding(
            FsckSeverity severity,
            String checkId,
            String scope,
            Long barrelId,
            Long barrelGeneration,
            String artifact,
            String message,
            String expected,
            String actual,
            String suggestedAction) {

        String barrelText() {
            if (this.barrelId == null) {
                return "";
            }
            return " barrelId=" + this.barrelId + " barrelGeneration=" + this.barrelGeneration;
        }

        String artifactText() {
            return this.artifact == null ? "" : " artifact=" + this.artifact;
        }

        String expectedText() {
            return this.expected == null ? "" : " expected=\"" + this.expected + '"';
        }

        String actualText() {
            return this.actual == null ? "" : " actual=\"" + this.actual + '"';
        }

        String actionText() {
            return this.suggestedAction == null ? "" : " action=\"" + this.suggestedAction + '"';
        }
    }

    private static final class FsckCollector {

        private final int limit;
        private final boolean strict;
        private final int[] counts;
        private final ArrayList<FsckFinding> details;
        private int truncated;
        private int checkedManifests;
        private int checkedBarrels;
        private int checkedArtifacts;

        FsckCollector(final int limit, final boolean strict) {
            this.limit = limit;
            this.strict = strict;
            this.counts = new int[FsckSeverity.values().length];
            this.details = new ArrayList<>(Math.min(limit, DEFAULT_RECORD_LIMIT));
        }

        void checkedManifest() {
            this.checkedManifests++;
        }

        void checkedBarrel() {
            this.checkedBarrels++;
        }

        void checkedArtifact() {
            this.checkedArtifacts++;
        }

        void add(
                final FsckSeverity requestedSeverity,
                final String checkId,
                final String scope,
                final ResidentPersistentManifestEntry entry,
                final String artifact,
                final String message,
                final String expected,
                final String actual,
                final String suggestedAction) {
            final FsckSeverity severity = this.strict && requestedSeverity == FsckSeverity.WARNING
                    ? FsckSeverity.ERROR
                    : requestedSeverity;
            this.counts[severity.ordinal()]++;
            if (this.details.size() < this.limit) {
                final Long barrelId = entry == null ? null : Long.valueOf(entry.barrelId());
                final Long barrelGeneration = entry == null ? null : Long.valueOf(entry.barrelGeneration());
                this.details.add(new FsckFinding(
                        severity,
                        checkId,
                        scope,
                        barrelId,
                        barrelGeneration,
                        artifact,
                        message,
                        expected,
                        actual,
                        suggestedAction));
            } else {
                this.truncated++;
            }
        }

        boolean hasErrors() {
            return this.counts[FsckSeverity.ERROR.ordinal()] > 0;
        }

        int count(final FsckSeverity severity) {
            return this.counts[severity.ordinal()];
        }

        int limit() {
            return this.limit;
        }

        List<FsckFinding> details() {
            return this.details;
        }

        int truncated() {
            return this.truncated;
        }

        int checkedManifests() {
            return this.checkedManifests;
        }

        int checkedBarrels() {
            return this.checkedBarrels;
        }

        int checkedArtifacts() {
            return this.checkedArtifacts;
        }
    }

    private static final class TermTableLookup implements AutoCloseable {

        private final FileChannel channel;
        private final ResidentPersistentRegion termRegion;
        private final int termCount;
        private final ByteBuffer recordBuffer;

        private TermTableLookup(
                final FileChannel channel,
                final ResidentPersistentRegion termRegion,
                final int termCount) {
            this.channel = Objects.requireNonNull(channel, "channel");
            this.termRegion = Objects.requireNonNull(termRegion, "termRegion");
            this.termCount = termCount;
            this.recordBuffer = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
        }

        static TermTableLookup open(final Path barrelFile) throws IOException {
            try (TermTableChannelLease lease = new TermTableChannelLease(
                    FileChannel.open(barrelFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
                final BarrelHeader header = BarrelHeader.read(lease.channel(), Files.size(barrelFile));
                final ResidentPersistentRegion termRegion =
                        BarrelRegions.read(lease.channel(), header).region(ResidentPersistentRegionKind.TERM_TABLE);
                final long expectedTermRegionLength = Math.multiplyExact(
                        (long) header.termCount(),
                        (long) ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
                if (termRegion.length() != expectedTermRegionLength) {
                    throw new IllegalArgumentException("Persistent barrel term table region length is invalid.");
                }
                final TermTableLookup lookup = new TermTableLookup(lease.channel(), termRegion, header.termCount());
                lease.transferOwnership();
                return lookup;
            }
        }

        TermBinding find(final int fieldId, final long termHashHigh, final long termHashLow) throws IOException {
            int low = 0;
            int high = this.termCount - 1;
            while (low <= high) {
                final int mid = (low + high) >>> 1;
                readTermRecord(mid);
                final int midFieldId = this.recordBuffer.getInt(0);
                final long midHigh = this.recordBuffer.getLong(8);
                final long midLow = this.recordBuffer.getLong(16);
                final int comparison = compare(
                        midFieldId,
                        midHigh,
                        midLow,
                        fieldId,
                        termHashHigh,
                        termHashLow);
                if (comparison < 0) {
                    low = mid + 1;
                } else if (comparison > 0) {
                    high = mid - 1;
                } else {
                    return new TermBinding(
                            true,
                            mid,
                            this.recordBuffer.getInt(32),
                            this.recordBuffer.getInt(24),
                            this.recordBuffer.getInt(28));
                }
            }
            return TermBinding.missing();
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }

        private void readTermRecord(final int termIndex) throws IOException {
            this.recordBuffer.clear();
            ResidentPersistentIo.readFully(
                    this.channel,
                    this.recordBuffer,
                    Math.addExact(
                            this.termRegion.offset(),
                            Math.multiplyExact(
                                    (long) termIndex,
                                    (long) ResidentPersistentBarrelWriter.TERM_RECORD_BYTES)));
        }

        private static int compare(
                final int leftFieldId,
                final long leftHigh,
                final long leftLow,
                final int rightFieldId,
                final long rightHigh,
                final long rightLow) {
            int comparison = Integer.compare(leftFieldId, rightFieldId);
            if (comparison != 0) {
                return comparison;
            }
            comparison = Long.compare(leftHigh, rightHigh);
            if (comparison != 0) {
                return comparison;
            }
            return Long.compare(leftLow, rightLow);
        }

        private static final class TermTableChannelLease implements AutoCloseable {

            private final FileChannel channel;
            private boolean transferred;

            TermTableChannelLease(final FileChannel channel) {
                this.channel = Objects.requireNonNull(channel, "channel");
            }

            FileChannel channel() {
                return this.channel;
            }

            void transferOwnership() {
                this.transferred = true;
            }

            @Override
            public void close() throws IOException {
                if (!this.transferred) {
                    this.channel.close();
                }
            }
        }
    }

    private static final class TermTableMetadataSource
            implements ResidentPersistentFieldTermFullHashSidecar.FieldTermMetadataSource, AutoCloseable {

        private final FileChannel channel;
        private final ResidentPersistentRegion termRegion;
        private final int termCount;
        private final ByteBuffer recordBuffer;
        private int cachedTermIndex;

        private TermTableMetadataSource(
                final FileChannel channel,
                final ResidentPersistentRegion termRegion,
                final int termCount) {
            this.channel = Objects.requireNonNull(channel, "channel");
            this.termRegion = Objects.requireNonNull(termRegion, "termRegion");
            this.termCount = termCount;
            this.recordBuffer = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
            this.cachedTermIndex = -1;
        }

        static TermTableMetadataSource open(final Path barrelFile) throws IOException {
            try (TermTableMetadataChannelLease lease = new TermTableMetadataChannelLease(
                    FileChannel.open(barrelFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
                final BarrelHeader header = BarrelHeader.read(lease.channel(), Files.size(barrelFile));
                final ResidentPersistentRegion termRegion =
                        BarrelRegions.read(lease.channel(), header).region(ResidentPersistentRegionKind.TERM_TABLE);
                final long expectedTermRegionLength = Math.multiplyExact(
                        (long) header.termCount(),
                        (long) ResidentPersistentBarrelWriter.TERM_RECORD_BYTES);
                if (termRegion.length() != expectedTermRegionLength) {
                    throw new IllegalArgumentException("Persistent barrel term table region length is invalid.");
                }
                final TermTableMetadataSource source =
                        new TermTableMetadataSource(lease.channel(), termRegion, header.termCount());
                lease.transferOwnership();
                return source;
            }
        }

        @Override
        public int termCount() {
            return this.termCount;
        }

        @Override
        public int fieldId(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getInt(0);
        }

        @Override
        public long termHashHigh(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getLong(8);
        }

        @Override
        public long termHashLow(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getLong(16);
        }

        @Override
        public int postingCount(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getInt(32);
        }

        @Override
        public int firstSliceIndex(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getInt(24);
        }

        @Override
        public int sliceCount(final int termIndex) {
            readTermRecord(termIndex);
            return this.recordBuffer.getInt(28);
        }

        @Override
        public int layoutFlags() {
            return ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_LAYOUT_FLAGS;
        }

        @Override
        public int codecFlags() {
            return ResidentPersistentBarrelWriter.FIELD_TERM_LOOKUP_CODEC_FLAGS;
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }

        private void readTermRecord(final int termIndex) {
            if (termIndex == this.cachedTermIndex) {
                return;
            }
            if (termIndex < 0 || termIndex >= this.termCount) {
                throw new IllegalArgumentException("termIndex is outside the term table: " + termIndex);
            }
            try {
                this.recordBuffer.clear();
                ResidentPersistentIo.readFully(
                        this.channel,
                        this.recordBuffer,
                        Math.addExact(
                                this.termRegion.offset(),
                                Math.multiplyExact(
                                        (long) termIndex,
                                        (long) ResidentPersistentBarrelWriter.TERM_RECORD_BYTES)));
                this.cachedTermIndex = termIndex;
            } catch (final IOException exception) {
                throw new UncheckedIOException(exception);
            }
        }

        private static final class TermTableMetadataChannelLease implements AutoCloseable {

            private final FileChannel channel;
            private boolean transferred;

            TermTableMetadataChannelLease(final FileChannel channel) {
                this.channel = Objects.requireNonNull(channel, "channel");
            }

            FileChannel channel() {
                return this.channel;
            }

            void transferOwnership() {
                this.transferred = true;
            }

            @Override
            public void close() throws IOException {
                if (!this.transferred) {
                    this.channel.close();
                }
            }
        }
    }

    private record LiveDocsHeader(
            ResidentPersistentLiveDocsRepresentation representation,
            int payloadLength) {

        static LiveDocsHeader read(
                final Path liveDocsFile,
                final long manifestGeneration,
                final ResidentPersistentManifestEntry entry) throws IOException {
            try (FileChannel channel = FileChannel.open(liveDocsFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                final long actualFileLength = Files.size(liveDocsFile);
                if (actualFileLength != entry.liveDocsFileLength()) {
                    throw new IllegalArgumentException("Persistent liveDocs file length does not match manifest.");
                }
                final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                        ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES);
                ResidentPersistentIo.readFully(channel, buffer, 0L);
                if (buffer.getInt(0) != ResidentPersistentFormat.LIVE_DOCS_MAGIC) {
                    throw new IllegalArgumentException("Persistent liveDocs file has an invalid magic value.");
                }
                ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
                if (buffer.getInt(16) != ResidentPersistentFormat.LIVE_DOCS_HEADER_LENGTH_BYTES) {
                    throw new IllegalArgumentException("Persistent liveDocs header length is invalid.");
                }
                ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
                final ResidentPersistentLiveDocsRepresentation representation =
                        ResidentPersistentLiveDocsRepresentation.fromCode(buffer.getInt(28));
                if (buffer.getLong(32) != actualFileLength
                        || buffer.getLong(40) != manifestGeneration
                        || buffer.getLong(48) != entry.barrelId()
                        || buffer.getInt(56) != entry.maxDoc()
                        || buffer.getInt(60) != entry.liveCount()
                        || buffer.getInt(64) != entry.deletedCount()) {
                    throw new IllegalArgumentException("Persistent liveDocs header does not match manifest.");
                }
                final int payloadLength = buffer.getInt(68);
                if (payloadLength < 0) {
                    throw new IllegalArgumentException("Persistent liveDocs payload length is negative.");
                }
                return new LiveDocsHeader(representation, payloadLength);
            }
        }
    }

    private record BarrelHeader(
            long fileLength,
            long barrelId,
            long barrelGeneration,
            int maxDoc,
            int pageTargetBytes,
            long regionTableOffset,
            int regionCount,
            int termCount,
            int physicalPageCount,
            int sliceCount,
            int payloadLength,
            int layoutFormatId) {

        static BarrelHeader read(final Path barrelFile) throws IOException {
            try (FileChannel channel = FileChannel.open(barrelFile, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
                return read(channel, Files.size(barrelFile));
            }
        }

        static BarrelHeader read(final FileChannel channel, final long actualFileLength) throws IOException {
            if (actualFileLength < ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES
                    + ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
                throw new IllegalArgumentException("Persistent barrel file is truncated before header and footer.");
            }
            final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES);
            ResidentPersistentIo.readFully(channel, buffer, 0L);
            if (buffer.getInt(0) != ResidentPersistentFormat.BARREL_MAGIC) {
                throw new IllegalArgumentException("Persistent barrel file has an invalid magic value.");
            }
            ResidentPersistentFormat.validateVersion(buffer.getInt(4), buffer.getInt(8));
            ResidentPersistentFormat.validateByteOrderMarker(buffer.getInt(12));
            if (buffer.getInt(16) != ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES) {
                throw new IllegalArgumentException("Persistent barrel header length is invalid.");
            }
            ResidentPersistentFormat.validateChecksumKind(buffer.getInt(24));
            final ResidentPersistentLayoutMode layoutMode = ResidentPersistentFormat.validateLayoutMode(buffer.getInt(28));
            if (layoutMode != ResidentPersistentLayoutMode.G5_PRIMARY_PAGE_LANE) {
                throw new IllegalArgumentException("Persistent barrel layout mode is not supported.");
            }
            final long fileLength = buffer.getLong(32);
            if (fileLength != actualFileLength) {
                throw new IllegalArgumentException("Persistent barrel file length does not match header.");
            }
            final int regionCount = buffer.getInt(72);
            validateSupportedRegionCount(regionCount);
            final long regionTableOffset = buffer.getLong(64);
            final long regionTableLength =
                    Math.multiplyExact((long) regionCount, (long) ResidentPersistentBarrelWriter.REGION_RECORD_BYTES);
            if (regionTableOffset < ResidentPersistentFormat.BARREL_HEADER_LENGTH_BYTES
                    || regionTableOffset > fileLength - regionTableLength
                    || regionTableOffset > fileLength - ResidentPersistentFormat.FOOTER_LENGTH_BYTES) {
                throw new IllegalArgumentException("Persistent barrel region table bounds are invalid.");
            }
            return new BarrelHeader(
                    fileLength,
                    buffer.getLong(40),
                    buffer.getLong(48),
                    buffer.getInt(56),
                    buffer.getInt(60),
                    regionTableOffset,
                    regionCount,
                    buffer.getInt(76),
                    buffer.getInt(80),
                    buffer.getInt(84),
                    buffer.getInt(88),
                    buffer.getInt(96));
        }

        private static void validateSupportedRegionCount(final int regionCount) {
            if (regionCount != ResidentPersistentBarrelWriter.BARREL_V0_REGION_COUNT
                    && regionCount != ResidentPersistentBarrelWriter.BARREL_REGION_COUNT
                    && regionCount != ResidentPersistentBarrelWriter.BARREL_WITH_CANONICAL_TERM_EVIDENCE_REGION_COUNT
                    && regionCount != ResidentPersistentBarrelWriter.BARREL_WITH_DOCUMENT_METADATA_REGION_COUNT
                    && regionCount
                    != ResidentPersistentBarrelWriter
                            .BARREL_WITH_DOCUMENT_METADATA_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT
                    && regionCount
                    != ResidentPersistentBarrelWriter
                            .BARREL_WITH_DOCUMENT_METADATA_AND_SCORING_STATISTICS_REGION_COUNT
                    && regionCount
                    != ResidentPersistentBarrelWriter
                            .BARREL_WITH_DOCUMENT_METADATA_SCORING_STATISTICS_AND_CANONICAL_TERM_EVIDENCE_REGION_COUNT) {
                throw new IllegalArgumentException("Persistent barrel region count is not supported.");
            }
        }
    }

    private record BarrelRegions(ResidentPersistentRegion[] regions) {

        static BarrelRegions read(final FileChannel channel, final BarrelHeader header) throws IOException {
            final long regionTableLength =
                    Math.multiplyExact((long) header.regionCount(), (long) ResidentPersistentBarrelWriter.REGION_RECORD_BYTES);
            final ByteBuffer buffer = ResidentPersistentIo.littleEndianBuffer(Math.toIntExact(regionTableLength));
            ResidentPersistentIo.readFully(channel, buffer, header.regionTableOffset());
            final ResidentPersistentRegion[] regions = new ResidentPersistentRegion[header.regionCount()];
            for (int index = 0; index < regions.length; index++) {
                final ResidentPersistentRegionKind kind = ResidentPersistentRegionKind.fromCode(buffer.getInt());
                if (buffer.getInt() != 0) {
                    throw new IllegalArgumentException("Persistent barrel region record has non-zero reserved bits.");
                }
                regions[index] = new ResidentPersistentRegion(kind, buffer.getLong(), buffer.getLong());
            }
            return new BarrelRegions(regions);
        }

        ResidentPersistentRegion region(final ResidentPersistentRegionKind kind) {
            for (final ResidentPersistentRegion region : this.regions) {
                if (region.kind() == kind) {
                    return region;
                }
            }
            throw new IllegalArgumentException("Persistent barrel is missing region: " + kind);
        }
    }

    private record SidecarHeader(
            int magic,
            int majorVersion,
            int minorVersion,
            int recordBytes,
            long totalLength,
            long footerOffset,
            int baseBucketCount,
            int occupiedCount,
            int termCount,
            int geometryKind,
            int hashPolicy,
            int probePolicy,
            int maximumProbeCount,
            long ownerBarrelId,
            long ownerBarrelGeneration,
            long ownerGdbbLength,
            long ownerGdbbChecksum,
            long policyFingerprint,
            long recordsOffset,
            int physicalBucketCount,
            int footerMagic,
            int footerChecksumKind,
            long checksumCoverageStart,
            long checksumCoverageLength,
            long checksum) {
    }

    private record SidecarRecord(
            int bucket,
            int kind,
            int fieldId,
            long termHashHigh,
            long termHashLow,
            int postingCount,
            int firstSliceIndex,
            int sliceCount,
            int layoutFlags,
            int codecFlags,
            int termIndex) {

        boolean matches(final FieldTermKeyInput key) {
            return this.kind == ResidentPersistentFieldTermFullHashSidecar.RECORD_KIND_OCCUPIED
                    && this.fieldId == key.fieldId()
                    && this.termHashHigh == key.termHashHigh()
                    && this.termHashLow == key.termHashLow();
        }
    }

    private static final class SidecarReader implements AutoCloseable {

        private final FileChannel channel;
        private final ByteBuffer recordBuffer;
        private final SidecarHeader header;

        private SidecarReader(final FileChannel channel, final SidecarHeader header) {
            this.channel = channel;
            this.recordBuffer = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES);
            this.header = header;
        }

        static SidecarReader open(final Path sidecar) throws IOException {
            try (SidecarChannelLease lease = new SidecarChannelLease(
                    FileChannel.open(sidecar, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS))) {
                final SidecarHeader header = readHeader(lease.channel(), lease.channel().size());
                final SidecarReader reader = new SidecarReader(lease.channel(), header);
                lease.transferOwnership();
                return reader;
            }
        }

        private static final class SidecarChannelLease implements AutoCloseable {

            private final FileChannel channel;
            private boolean transferred;

            SidecarChannelLease(final FileChannel channel) {
                this.channel = Objects.requireNonNull(channel, "channel");
            }

            FileChannel channel() {
                return this.channel;
            }

            void transferOwnership() {
                this.transferred = true;
            }

            @Override
            public void close() throws IOException {
                if (!this.transferred) {
                    this.channel.close();
                }
            }
        }

        SidecarHeader header() {
            return this.header;
        }

        SidecarRecord readRecord(final int bucket) throws IOException {
            this.recordBuffer.clear();
            ResidentPersistentIo.readFully(
                    this.channel,
                    this.recordBuffer,
                    Math.addExact(
                            this.header.recordsOffset(),
                            Math.multiplyExact((long) bucket, (long) this.header.recordBytes())));
            return new SidecarRecord(
                    bucket,
                    this.recordBuffer.getInt(0),
                    this.recordBuffer.getInt(4),
                    this.recordBuffer.getLong(8),
                    this.recordBuffer.getLong(16),
                    this.recordBuffer.getInt(24),
                    this.recordBuffer.getInt(28),
                    this.recordBuffer.getInt(32),
                    this.recordBuffer.getInt(36),
                    this.recordBuffer.getInt(40),
                    this.recordBuffer.getInt(44));
        }

        @Override
        public void close() throws IOException {
            this.channel.close();
        }

        private static SidecarHeader readHeader(final FileChannel channel, final long size) throws IOException {
            if (size < Math.addExact(
                    (long) ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES,
                    (long) ResidentPersistentFieldTermFullHashSidecar.FOOTER_BYTES)) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar is truncated.");
            }
            final ByteBuffer header = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES);
            ResidentPersistentIo.readFully(channel, header, 0L);
            if (header.getInt(0) != ResidentPersistentFieldTermFullHashSidecar.MAGIC
                    || header.getInt(4) != ResidentPersistentFieldTermFullHashSidecar.MAJOR_VERSION
                    || header.getInt(8) != ResidentPersistentFieldTermFullHashSidecar.MINOR_VERSION) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar header is unsupported.");
            }
            ResidentPersistentFormat.validateByteOrderMarker(header.getInt(12));
            if (header.getInt(16) != ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar header length is invalid.");
            }
            final int recordBytes = header.getInt(20);
            final long totalLength = header.getLong(24);
            final long footerOffset = header.getLong(32);
            final int baseBucketCount = header.getInt(40);
            final int occupiedCount = header.getInt(44);
            final int termCount = header.getInt(48);
            if (baseBucketCount <= 0 || occupiedCount != termCount || termCount <= 0) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar counts are invalid.");
            }
            if (header.getInt(52) != ResidentPersistentFieldTermFullHashSidecar.GEOMETRY_DERIVED_TAIL_OPEN_ADDRESSING
                    || header.getInt(56) != ResidentPersistentFieldTermFullHashSidecar.HASH_POLICY_MIX64_MODULO
                    || header.getInt(60) != ResidentPersistentFieldTermFullHashSidecar.PROBE_POLICY_LINEAR_TAIL
                    || header.getInt(68) != ResidentPersistentFieldTermFullHashSidecar.CHECKSUM_CRC32C) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar policy is unsupported.");
            }
            final int maximumProbeCount = header.getInt(64);
            if (maximumProbeCount <= 0
                    || maximumProbeCount > baseBucketCount
                    || maximumProbeCount > ResidentPersistentFieldTermFullHashSidecar.MAXIMUM_PROBE_COUNT) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar probe bound is invalid.");
            }
            final long recordsOffset = header.getLong(112);
            if (header.getInt(120) != 0 || header.getInt(124) != 0) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar reserved header is invalid.");
            }
            if (totalLength != size || recordBytes != ResidentPersistentFieldTermFullHashSidecar.RECORD_BYTES) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar header is invalid.");
            }
            final long bucketRegionLength = footerOffset - recordsOffset;
            if (recordsOffset != ResidentPersistentFieldTermFullHashSidecar.HEADER_BYTES
                    || bucketRegionLength < 0L
                    || bucketRegionLength % (long) recordBytes != 0L) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar record region is invalid.");
            }
            final int physicalBucketCount = Math.toIntExact(bucketRegionLength / (long) recordBytes);
            if (physicalBucketCount < baseBucketCount || termCount > baseBucketCount
                    || termCount > physicalBucketCount) {
                throw new IllegalArgumentException(
                        "Persistent field-term full-hash sidecar physical bucket count is invalid.");
            }
            final ByteBuffer footer = ResidentPersistentIo.littleEndianBuffer(
                    ResidentPersistentFieldTermFullHashSidecar.FOOTER_BYTES);
            ResidentPersistentIo.readFully(channel, footer, footerOffset);
            if (footer.getInt(0) != ResidentPersistentFieldTermFullHashSidecar.FOOTER_MAGIC
                    || footer.getInt(4) != ResidentPersistentFieldTermFullHashSidecar.CHECKSUM_CRC32C
                    || footer.getLong(8) != 0L
                    || footer.getLong(16) != footerOffset
                    || Math.addExact(footerOffset, (long) ResidentPersistentFieldTermFullHashSidecar.FOOTER_BYTES)
                    != totalLength) {
                throw new IllegalArgumentException("Persistent field-term full-hash sidecar footer is invalid.");
            }
            return new SidecarHeader(
                    header.getInt(0),
                    header.getInt(4),
                    header.getInt(8),
                    recordBytes,
                    totalLength,
                    footerOffset,
                    header.getInt(40),
                    header.getInt(44),
                    header.getInt(48),
                    header.getInt(52),
                    header.getInt(56),
                    header.getInt(60),
                    header.getInt(64),
                    header.getLong(72),
                    header.getLong(80),
                    header.getLong(88),
                    header.getLong(96),
                    header.getLong(104),
                    recordsOffset,
                    physicalBucketCount,
                    footer.getInt(0),
                    footer.getInt(4),
                    footer.getLong(8),
                    footer.getLong(16),
                    footer.getLong(24));
        }
    }
}

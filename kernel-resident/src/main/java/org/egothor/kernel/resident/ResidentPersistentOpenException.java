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

package org.egothor.kernel.resident;

import java.io.IOException;
import java.io.Serializable;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import org.egothor.kernel.api.exception.KernelException;

/**
 * Reports a fail-closed resident persistent open or reopen failure.
 *
 * <p>This exception is thrown by
 * {@link ResidentTankerKernel#openPersistent(Path, ResidentPersistentOpenOptions)}
 * when the resident persistent storage root cannot be opened into a validated in-memory kernel
 * instance. It is a developer-facing diagnostic wrapper over lower-level validation and I/O
 * failures. The original cause is preserved for stack-trace analysis, while the public accessors
 * expose stable diagnostic categories suitable for logs, tests, and deployment checks.</p>
 *
 * <p>The diagnostic categories are advisory. They do not grant access to internal persistent
 * layout structures, mutable buffers, document-key bytes, document contents, or stable physical
 * document identity. File context is limited to safe file roles and relative resident file names
 * where those names are known.</p>
 *
 * <p>B7b diagnostics are not a repair mechanism. A thrown instance means the index was not opened
 * and no repair, cleanup, fallback to an older manifest, directory-state guessing, or file rewrite
 * was attempted by the open operation.</p>
 *
 * <p><strong>Thread safety:</strong> instances are immutable after construction and may be shared
 * between threads for diagnostic inspection.</p>
 */
public final class ResidentPersistentOpenException extends IOException {
    private static final long serialVersionUID = 1L;
    private static final long ABSENT_ID = -1L;
    private static final String EMPTY = "";
    private static final int MAX_DIAGNOSTIC_TOKEN_UTF8_BYTES = 128;
    private static final int MAX_CONTEXT_UTF8_BYTES = 256;

    /**
     * Persistent operation that failed.
     */
    private final Operation operation;

    /**
     * Stable diagnostic detail for the failure.
     */
    private final Diagnostic diagnostic;

    /**
     * Creates a persistent-open exception from stable diagnostic categories.
     *
     * <p>The supplied {@code diagnostic} object is immutable and is retained directly. The
     * resulting message states that the index was not opened and that no repair was attempted.</p>
     *
     * @param operation operation that failed
     * @param diagnostic stable diagnostic detail
     * @param cause lower-level validation, compatibility, resource-limit, or I/O failure
     * @throws NullPointerException if {@code operation} or {@code diagnostic} is {@code null}
     */
    public ResidentPersistentOpenException(
            final Operation operation,
            final Diagnostic diagnostic,
            final Throwable cause) {
        super(buildMessage(operation, diagnostic), cause);
        this.operation = Objects.requireNonNull(operation, "operation");
        this.diagnostic = Objects.requireNonNull(diagnostic, "diagnostic");
    }

    /**
     * Returns the persistent operation that failed.
     *
     * @return failed persistent operation
     */
    public Operation operation() {
        return this.operation;
    }

    /**
     * Returns the diagnostic phase in which open or reopen failed.
     *
     * @return failed validation or materialization phase
     */
    public Phase phase() {
        return this.diagnostic.phase();
    }

    /**
     * Returns the stable reason category diagnosed for the failure.
     *
     * @return failure reason category
     */
    public Reason reason() {
        return this.diagnostic.reason();
    }

    /**
     * Returns the recommended operator or developer action.
     *
     * <p>The returned value is advisory only. It does not perform cleanup, repair, recovery, or
     * fallback.</p>
     *
     * @return advisory next action
     */
    public RecommendedAction recommendedAction() {
        return this.diagnostic.recommendedAction();
    }

    /**
     * Returns the immutable diagnostic detail associated with this failure.
     *
     * @return diagnostic detail
     */
    public Diagnostic diagnostic() {
        return this.diagnostic;
    }

    static ResidentPersistentOpenException forOpenFailure(final Throwable cause) {
        if (cause instanceof ResidentPersistentOpenException openException) {
            return openException;
        }
        final Diagnostic diagnostic = classify(cause);
        return new ResidentPersistentOpenException(Operation.OPEN, diagnostic, cause);
    }

    private static Diagnostic classify(final Throwable cause) {
        if (contains(cause, "EXACT_KEYWORD_QUERY fallback requires")) {
            return diagnostic(
                    Phase.VALIDATE_RESOLVER_PROFILE,
                    Reason.CONFIGURATION_MISMATCH,
                    RecommendedAction.CHECK_CONFIGURATION,
                    "open-options",
                    EMPTY,
                    context());
        }
        if (contains(cause, "not a directory")) {
            return diagnostic(
                    Phase.VALIDATE_STORAGE_ROOT,
                    Reason.NOT_DIRECTORY,
                    RecommendedAction.CHECK_FILESYSTEM_ACCESS,
                    "storage-root",
                    EMPTY,
                    EMPTY);
        }
        if (contains(cause, "non-empty but CURRENT is missing")) {
            return diagnostic(
                    Phase.VALIDATE_CURRENT,
                    Reason.MISSING_CURRENT,
                    RecommendedAction.INSPECT_STORAGE,
                    "CURRENT",
                    "CURRENT",
                    context());
        }
        if (contains(cause, "CURRENT points to a missing manifest file")) {
            return diagnostic(
                    Phase.VALIDATE_MANIFEST,
                    Reason.MISSING_FILE,
                    RecommendedAction.RESTORE_FROM_BACKUP,
                    "manifest",
                    EMPTY,
                    context());
        }
        if (contains(cause, "CURRENT manifest checksum does not match the referenced manifest")) {
            return diagnostic(
                    Phase.VALIDATE_MANIFEST,
                    Reason.BAD_CHECKSUM,
                    RecommendedAction.RESTORE_FROM_BACKUP,
                    "manifest",
                    ".gdbm",
                    context());
        }
        if (contains(cause, "CURRENT manifest file length does not match the referenced manifest")
                || contains(cause, "CURRENT generation does not match the referenced manifest")) {
            return diagnostic(
                    Phase.VALIDATE_MANIFEST,
                    Reason.INCONSISTENT_STATE,
                    RecommendedAction.RESTORE_FROM_BACKUP,
                    "manifest",
                    ".gdbm",
                    context());
        }
        if (contains(cause, "manifest compatibility metadata does not match open options")) {
            return diagnostic(
                    Phase.VALIDATE_COMPATIBILITY,
                    Reason.COMPATIBILITY_MISMATCH,
                    RecommendedAction.REOPEN_WITH_MATCHING_COMPATIBILITY_METADATA,
                    "manifest-compatibility",
                    EMPTY,
                    context());
        }
        if (contains(cause, "Resolver profile requires a manifest-referenced document-key index")) {
            return diagnostic(
                    Phase.VALIDATE_DOCUMENT_KEY_INDEX,
                    Reason.RESOLVER_PROFILE_MISMATCH,
                    RecommendedAction.CHECK_CONFIGURATION,
                    "document-key-index",
                    EMPTY,
                    context());
        }
        if (contains(cause, "exceeds the configured")
                || contains(cause, "exceeds supported")
                || contains(cause, "footprint exceeds")) {
            return resourceLimitDiagnostic(cause);
        }
        if (contains(cause, "document-key index")) {
            return fileDiagnostic(
                    cause,
                    Phase.VALIDATE_DOCUMENT_KEY_INDEX,
                    "document-key-index",
                    ".gdbdk");
        }
        if (contains(cause, "liveDocs")) {
            return fileDiagnostic(
                    cause,
                    Phase.VALIDATE_LIVE_DOCS,
                    "liveDocs",
                    ".gdbld");
        }
        if (contains(cause, "barrel")) {
            return fileDiagnostic(
                    cause,
                    Phase.VALIDATE_BARREL,
                    "barrel",
                    ".gdbb");
        }
        if (contains(cause, "CURRENT")) {
            return fileDiagnostic(
                    cause,
                    Phase.VALIDATE_CURRENT,
                    "CURRENT",
                    "CURRENT");
        }
        if (contains(cause, "manifest")) {
            return fileDiagnostic(
                    cause,
                    Phase.VALIDATE_MANIFEST,
                    "manifest",
                    ".gdbm");
        }
        if (cause instanceof IOException) {
            return diagnostic(
                    Phase.ACCESS_STORAGE,
                    Reason.FILESYSTEM_ACCESS,
                    RecommendedAction.CHECK_FILESYSTEM_ACCESS,
                    "storage-root",
                    EMPTY,
                    EMPTY);
        }
        if (cause instanceof KernelException || cause instanceof IllegalArgumentException) {
            return diagnostic(
                    Phase.MATERIALIZE_READER,
                    Reason.VALIDATION_FAILED,
                    RecommendedAction.INSPECT_STORAGE,
                    "resident-state",
                    EMPTY,
                    context());
        }
        return diagnostic(
                Phase.MATERIALIZE_READER,
                Reason.UNKNOWN,
                RecommendedAction.INSPECT_STORAGE,
                "resident-state",
                EMPTY,
                context());
    }

    private static Diagnostic resourceLimitDiagnostic(final Throwable cause) {
        final Phase phase;
        final String fileKind;
        if (contains(cause, "manifest")) {
            phase = Phase.VALIDATE_MANIFEST;
            fileKind = "manifest";
        } else if (contains(cause, "liveDocs")) {
            phase = Phase.VALIDATE_LIVE_DOCS;
            fileKind = "liveDocs";
        } else if (contains(cause, "document-key index")) {
            phase = Phase.VALIDATE_DOCUMENT_KEY_INDEX;
            fileKind = "document-key-index";
        } else if (contains(cause, "barrel")) {
            phase = Phase.VALIDATE_BARREL;
            fileKind = "barrel";
        } else {
            phase = Phase.VALIDATE_RESOURCE_LIMITS;
            fileKind = "resident-file-set";
        }
        return diagnostic(
                phase,
                Reason.RESOURCE_LIMIT_EXCEEDED,
                RecommendedAction.RETRY_WITH_HIGHER_RESOURCE_LIMITS,
                fileKind,
                EMPTY,
                context());
    }

    private static Diagnostic fileDiagnostic(
            final Throwable cause,
            final Phase phase,
            final String fileKind,
            final String fileName) {
        return diagnostic(
                phase,
                reasonFromMessages(cause),
                actionFromReason(reasonFromMessages(cause)),
                fileKind,
                fileName,
                context());
    }

    private static Reason reasonFromMessages(final Throwable cause) {
        if (contains(cause, "missing")) {
            return Reason.MISSING_FILE;
        }
        if (contains(cause, "CRC32C checksum does not match")
                || contains(cause, "checksum does not match")) {
            return Reason.BAD_CHECKSUM;
        }
        if (contains(cause, "invalid magic")) {
            return Reason.BAD_MAGIC;
        }
        if (contains(cause, "version is not supported")) {
            return Reason.BAD_VERSION;
        }
        if (contains(cause, "byte order")) {
            return Reason.BAD_BYTE_ORDER;
        }
        if (contains(cause, "truncated")) {
            return Reason.TRUNCATED_FILE;
        }
        if (contains(cause, "representation kind is not supported")
                || contains(cause, "not supported")) {
            return Reason.UNSUPPORTED_FORMAT;
        }
        if (contains(cause, "length does not match")
                || contains(cause, "generation does not match")
                || contains(cause, "metadata does not match")
                || contains(cause, "do not match")) {
            return Reason.INCONSISTENT_STATE;
        }
        if (contains(cause, "count") || contains(cause, "cardinality")) {
            return Reason.INVALID_COUNT;
        }
        if (contains(cause, "bounds") || contains(cause, "outside") || contains(cause, "invalid")) {
            return Reason.INVALID_BOUNDS;
        }
        return Reason.MALFORMED_PAYLOAD;
    }

    private static RecommendedAction actionFromReason(final Reason reason) {
        return switch (reason) {
            case COMPATIBILITY_MISMATCH -> RecommendedAction.REOPEN_WITH_MATCHING_COMPATIBILITY_METADATA;
            case RESOURCE_LIMIT_EXCEEDED -> RecommendedAction.RETRY_WITH_HIGHER_RESOURCE_LIMITS;
            case BAD_VERSION, UNSUPPORTED_FORMAT -> RecommendedAction.REPORT_UNSUPPORTED_FORMAT;
            case MISSING_CURRENT, MISSING_FILE, BAD_CHECKSUM, BAD_MAGIC, BAD_BYTE_ORDER, TRUNCATED_FILE,
                    MALFORMED_PAYLOAD, GENERATION_MISMATCH, BARREL_ID_MISMATCH, INVALID_COUNT, INVALID_BOUNDS,
                    INCONSISTENT_STATE -> RecommendedAction.RESTORE_FROM_BACKUP;
            case CONFIGURATION_MISMATCH, RESOLVER_PROFILE_MISMATCH -> RecommendedAction.CHECK_CONFIGURATION;
            case FILESYSTEM_ACCESS, NOT_DIRECTORY -> RecommendedAction.CHECK_FILESYSTEM_ACCESS;
            case VALIDATION_FAILED, UNKNOWN -> RecommendedAction.INSPECT_STORAGE;
        };
    }

    private static Diagnostic diagnostic(
            final Phase phase,
            final Reason reason,
            final RecommendedAction recommendedAction,
            final String fileKind,
            final String fileName,
            final String context) {
        return new Diagnostic(
                phase,
                reason,
                recommendedAction,
                fileKind,
                fileName,
                ABSENT_ID,
                ABSENT_ID,
                context);
    }

    private static boolean contains(final Throwable throwable, final String pattern) {
        Throwable cursor = throwable;
        while (cursor != null) {
            final String message = cursor.getMessage();
            if (message != null && message.contains(pattern)) {
                return true;
            }
            cursor = cursor.getCause();
        }
        return false;
    }

    private static String context() {
        return EMPTY;
    }

    private static String buildMessage(final Operation operation, final Diagnostic diagnostic) {
        Objects.requireNonNull(operation, "operation");
        Objects.requireNonNull(diagnostic, "diagnostic");
        final StringBuilder builder = new StringBuilder(256);
        builder.append("Persistent ")
                .append(operation.name().toLowerCase(Locale.ROOT))
                .append(" failed during ")
                .append(diagnostic.phase())
                .append(" because ")
                .append(diagnostic.reason())
                .append(". ");
        appendContext(builder, diagnostic);
        builder.append("The index was not opened. No repair was attempted. Recommended action: ")
                .append(diagnostic.recommendedAction())
                .append('.');
        return builder.toString();
    }

    private static void appendContext(final StringBuilder builder, final Diagnostic diagnostic) {
        boolean added = false;
        if (!diagnostic.fileKind().isEmpty()) {
            builder.append("Context: fileKind=").append(diagnostic.fileKind());
            added = true;
        }
        if (!diagnostic.fileName().isEmpty()) {
            if (!added) {
                builder.append("Context:");
                added = true;
            }
            builder.append(" fileName=").append(diagnostic.fileName());
        }
        if (diagnostic.manifestGeneration() >= 0L) {
            if (!added) {
                builder.append("Context:");
                added = true;
            }
            builder.append(" manifestGeneration=").append(diagnostic.manifestGeneration());
        }
        if (diagnostic.barrelId() >= 0L) {
            if (!added) {
                builder.append("Context:");
                added = true;
            }
            builder.append(" barrelId=").append(diagnostic.barrelId());
        }
        if (!diagnostic.context().isEmpty()) {
            if (!added) {
                builder.append("Context:");
                added = true;
            }
            builder.append(' ').append(diagnostic.context());
        }
        if (added) {
            builder.append(". ");
        }
    }

    /**
     * Persistent open operation being performed when validation failed.
     */
    public enum Operation {
        /**
         * Public persistent open from a storage root and explicit open options.
         */
        OPEN
    }

    /**
     * Stable persistent-open validation or materialization phase.
     */
    public enum Phase {
        /**
         * Filesystem access to the storage root or resident files failed.
         */
        ACCESS_STORAGE,

        /**
         * Storage-root existence, type, or directory state validation failed.
         */
        VALIDATE_STORAGE_ROOT,

        /**
         * Empty persistent storage initialization failed before an index instance was opened.
         */
        INITIALIZE_EMPTY_STORAGE,

        /**
         * Public resolver-profile configuration validation failed.
         */
        VALIDATE_RESOLVER_PROFILE,

        /**
         * The {@code CURRENT} generation pointer could not be read or validated.
         */
        VALIDATE_CURRENT,

        /**
         * The manifest referenced by {@code CURRENT} could not be read or validated.
         */
        VALIDATE_MANIFEST,

        /**
         * Manifest compatibility metadata did not match the supplied open options.
         */
        VALIDATE_COMPATIBILITY,

        /**
         * A referenced persistent barrel file could not be read or validated.
         */
        VALIDATE_BARREL,

        /**
         * A referenced persistent liveDocs file could not be read or validated.
         */
        VALIDATE_LIVE_DOCS,

        /**
         * A manifest-referenced document-key lookup index could not be read or validated.
         */
        VALIDATE_DOCUMENT_KEY_INDEX,

        /**
         * Configured persistent-open resource limits rejected the active file set or runtime
         * materialization footprint.
         */
        VALIDATE_RESOURCE_LIMITS,

        /**
         * Validated persistent data could not be materialized into the resident reader state.
         */
        MATERIALIZE_READER
    }

    /**
     * Stable reason category for a persistent open failure.
     */
    public enum Reason {
        /**
         * Filesystem access failed before validation could complete.
         */
        FILESYSTEM_ACCESS,

        /**
         * The configured storage root exists but is not a directory.
         */
        NOT_DIRECTORY,

        /**
         * The storage root is non-empty and has no {@code CURRENT} pointer.
         */
        MISSING_CURRENT,

        /**
         * A file referenced by {@code CURRENT} or the active manifest is missing.
         */
        MISSING_FILE,

        /**
         * A persistent file has an invalid magic value.
         */
        BAD_MAGIC,

        /**
         * A persistent file or compatibility record has an unsupported version.
         */
        BAD_VERSION,

        /**
         * A persistent file has an invalid byte-order marker.
         */
        BAD_BYTE_ORDER,

        /**
         * A persistent file checksum did not match its recorded checksum.
         */
        BAD_CHECKSUM,

        /**
         * A persistent file is shorter than the validated structure requires.
         */
        TRUNCATED_FILE,

        /**
         * A persistent payload was malformed or structurally inconsistent.
         */
        MALFORMED_PAYLOAD,

        /**
         * The active persistent state uses a format or representation unsupported by this runtime.
         */
        UNSUPPORTED_FORMAT,

        /**
         * Manifest compatibility metadata did not match the supplied open options.
         */
        COMPATIBILITY_MISMATCH,

        /**
         * Explicit persistent resource limits rejected the active state.
         */
        RESOURCE_LIMIT_EXCEEDED,

        /**
         * A manifest generation value did not match its validated reference.
         */
        GENERATION_MISMATCH,

        /**
         * A barrel identifier did not match its validated reference.
         */
        BARREL_ID_MISMATCH,

        /**
         * A persistent count field was invalid or inconsistent.
         */
        INVALID_COUNT,

        /**
         * A persistent bound, offset, range, or id was invalid.
         */
        INVALID_BOUNDS,

        /**
         * Durable state was stale or inconsistent with the active manifest chain.
         */
        INCONSISTENT_STATE,

        /**
         * Resolver-profile configuration is incompatible with the active persistent state.
         */
        RESOLVER_PROFILE_MISMATCH,

        /**
         * Open options or resolver settings are internally inconsistent.
         */
        CONFIGURATION_MISMATCH,

        /**
         * Validation failed but no more specific stable public reason was diagnosed.
         */
        VALIDATION_FAILED,

        /**
         * The failure was preserved but could not be assigned a stable public category.
         */
        UNKNOWN
    }

    /**
     * Advisory action for an operator or developer after a persistent open failure.
     *
     * <p>Actions are descriptive categories only. They do not execute cleanup, repair, restore, or
     * fallback behavior.</p>
     */
    public enum RecommendedAction {
        /**
         * Inspect open options, resolver profile, schema, analyzer, term-hash, projection, ingest,
         * barrel, or compatibility configuration.
         */
        CHECK_CONFIGURATION,

        /**
         * Reopen with compatibility metadata that matches the metadata recorded in the active
         * manifest.
         */
        REOPEN_WITH_MATCHING_COMPATIBILITY_METADATA,

        /**
         * Inspect the storage root and active resident files without modifying them.
         */
        INSPECT_STORAGE,

        /**
         * Run explicit persistent cleanup in dry-run mode if the operator wants an inventory of
         * retained, obsolete, unknown, and temporary files.
         */
        RUN_EXPLICIT_CLEANUP_DRY_RUN,

        /**
         * Restore the active resident file set from a known-good backup or complete copy.
         */
        RESTORE_FROM_BACKUP,

        /**
         * Report or handle an unsupported persistent format or representation before retrying with
         * an appropriate runtime.
         */
        REPORT_UNSUPPORTED_FORMAT,

        /**
         * Discard the current kernel instance and open a new one against the active
         * {@code CURRENT} state.
         */
        DISCARD_CURRENT_KERNEL_INSTANCE_AND_REOPEN,

        /**
         * Request or run explicit repair tooling outside the open path, after ensuring exclusive
         * uninterrupted access to the complete file set.
         */
        REQUEST_EXPLICIT_REPAIR_TOOLING,

        /**
         * Check filesystem permissions, file availability, locks, storage devices, deployment
         * packaging, or external process interference.
         */
        CHECK_FILESYSTEM_ACCESS,

        /**
         * Retry with larger explicit persistent resource limits if the active file set is trusted.
         */
        RETRY_WITH_HIGHER_RESOURCE_LIMITS
    }

    /**
     * Immutable diagnostic detail for a resident persistent open failure.
     *
     * <p>All string fields are safe bounded diagnostic tokens supplied by the resident open layer.
     * Empty strings mean that the corresponding context is unknown or not applicable. Negative
     * numeric identifiers mean that the identifier is unknown or not applicable. The record never
     * contains raw document keys, document contents, stored fields, internal region tables, mutable
     * arrays, or file contents.</p>
     *
     * <p><strong>Thread safety:</strong> instances are immutable and thread-safe.</p>
     *
     * @param phase validation or materialization phase that failed
     * @param reason stable reason category
     * @param recommendedAction advisory next action
     * @param fileKind safe resident file role, or an empty string when unknown
     * @param fileName safe resident relative file name or suffix, or an empty string when unknown
     * @param manifestGeneration manifest generation, or {@code -1} when unknown or not applicable
     * @param barrelId barrel id, or {@code -1} when unknown or not applicable
     * @param context additional bounded safe scalar context, or an empty string when absent
     */
    public record Diagnostic(
            Phase phase,
            Reason reason,
            RecommendedAction recommendedAction,
            String fileKind,
            String fileName,
            long manifestGeneration,
            long barrelId,
            String context) implements Serializable {
        private static final long serialVersionUID = 1L;

        /**
         * Creates a diagnostic detail object.
         *
         * @throws NullPointerException if {@code phase}, {@code reason}, or
         *         {@code recommendedAction} is {@code null}
         */
        public Diagnostic {
            phase = Objects.requireNonNull(phase, "phase");
            reason = Objects.requireNonNull(reason, "reason");
            recommendedAction = Objects.requireNonNull(recommendedAction, "recommendedAction");
            fileKind = validateDiagnosticToken("fileKind", fileKind, MAX_DIAGNOSTIC_TOKEN_UTF8_BYTES);
            fileName = validateDiagnosticToken("fileName", fileName, MAX_DIAGNOSTIC_TOKEN_UTF8_BYTES);
            context = validateDiagnosticToken("context", context, MAX_CONTEXT_UTF8_BYTES);
        }

        private static String validateDiagnosticToken(
                final String name,
                final String value,
                final int maxUtf8Bytes) {
            if (value == null || value.isEmpty()) {
                return EMPTY;
            }
            if (value.getBytes(StandardCharsets.UTF_8).length > maxUtf8Bytes) {
                throw new IllegalArgumentException(name + " exceeds the diagnostic token length limit.");
            }
            for (int index = 0; index < value.length(); index++) {
                final char character = value.charAt(index);
                final boolean allowed = (character >= 'a' && character <= 'z')
                        || (character >= 'A' && character <= 'Z')
                        || (character >= '0' && character <= '9')
                        || character == '.'
                        || character == '_'
                        || character == '-'
                        || character == '=';
                if (!allowed) {
                    throw new IllegalArgumentException(name + " contains an unsupported diagnostic token character.");
                }
            }
            return value;
        }
    }
}

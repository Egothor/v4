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

package org.egothor.server.internal.documentserver;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.util.Base64;
import java.util.Objects;
import java.util.function.Supplier;
import org.egothor.documentstore.kappa.DocumentServerVerificationMaterialSourceKind;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadiness;
import org.egothor.documentstore.kappa.DocumentServerVerificationReadinessReport;
import org.egothor.server.configuration.EgothorDocumentServerVerificationExportConfiguration;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenPublicVerificationMaterialResult;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenSigningKeyStatus;
import org.egothor.server.internal.documentserver.DocumentServerTokenSigningKeyService.DocumentServerTokenVerificationMaterial;
import org.egothor.server.internal.identity.IdentityRepositorySnapshot;
import org.egothor.server.internal.lifecycle.InternalServerService;
import org.egothor.server.internal.lifecycle.InternalServiceState;
import org.egothor.server.internal.lifecycle.ServerRuntimeContext;
import org.egothor.server.internal.secrets.SecretProvider;

/**
 * Optional writer for K10c-compatible public verification-material descriptors.
 */
public final class DocumentServerVerificationMaterialExportService implements InternalServerService {

    private final EgothorDocumentServerVerificationExportConfiguration configuration;
    private final DocumentServerTokenSigningKeyService signingKeyService;
    private final Supplier<IdentityRepositorySnapshot> snapshotSupplier;
    private final Clock clock;
    private InternalServiceState state;

    /**
     * Creates an export service backed by the configured ZeroEcho provider.
     *
     * @param configuration export configuration
     * @param provider ZeroEcho-capable secret provider
     * @param snapshotSupplier identity snapshot supplier
     * @param clock validation clock
     * @return export service
     */
    public static DocumentServerVerificationMaterialExportService zeroEchoBacked(
            final EgothorDocumentServerVerificationExportConfiguration configuration,
            final SecretProvider provider,
            final Supplier<IdentityRepositorySnapshot> snapshotSupplier,
            final Clock clock) {
        return new DocumentServerVerificationMaterialExportService(
                configuration,
                new DocumentServerTokenSigningKeyService(Objects.requireNonNull(provider, "provider")),
                snapshotSupplier,
                clock);
    }

    /**
     * Creates an export service.
     *
     * @param configuration export configuration
     * @param signingKeyService K10a signing-key service
     * @param snapshotSupplier identity snapshot supplier for authority generation evidence
     * @param clock validation clock
     */
    public DocumentServerVerificationMaterialExportService(
            final EgothorDocumentServerVerificationExportConfiguration configuration,
            final DocumentServerTokenSigningKeyService signingKeyService,
            final Supplier<IdentityRepositorySnapshot> snapshotSupplier,
            final Clock clock) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.signingKeyService = Objects.requireNonNull(signingKeyService, "signingKeyService");
        this.snapshotSupplier = Objects.requireNonNull(snapshotSupplier, "snapshotSupplier");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.state = InternalServiceState.CREATED;
    }

    @Override
    public String name() {
        return "document-server-verification-material-export";
    }

    @Override
    public void start(final ServerRuntimeContext context) {
        Objects.requireNonNull(context, "context");
        if (!configuration.enabled()) {
            state = InternalServiceState.RUNNING;
            return;
        }
        exportConfigured();
        state = InternalServiceState.RUNNING;
    }

    @Override
    public void stop() {
        state = InternalServiceState.STOPPED;
    }

    @Override
    public InternalServiceState state() {
        return state;
    }

    void exportConfigured() {
        final DocumentServerTokenPublicVerificationMaterialResult resolved =
                signingKeyService.resolveVerificationMaterial(
                        DocumentServerTokenSigningKeyService.KEY_PURPOSE,
                        DocumentServerTokenIssuerService.DEFAULT_KEY_ID);
        if (resolved.status() != DocumentServerTokenSigningKeyStatus.SUCCESS
                || resolved.verificationMaterial() == null) {
            throw new IllegalStateException("Document-server verification material export key is unavailable.");
        }
        final IdentityRepositorySnapshot snapshot = snapshotSupplier.get();
        final long authorityGeneration = snapshot.sequence();
        final String policyFingerprint = DocumentServerTokenIssuerService.policyFingerprint(
                DocumentServerTokenIssuerService.DocumentServerTokenIssuerPolicy.defaults(),
                authorityGeneration);
        final String descriptorJson = descriptorJson(
                resolved.verificationMaterial(),
                policyFingerprint,
                authorityGeneration);
        validateDescriptor(descriptorJson);
        writeDescriptor(configuration.exportPath(), descriptorJson);
        validateDescriptor(readDescriptor(configuration.exportPath()));
    }

    static String descriptorJson(
            final DocumentServerTokenVerificationMaterial material,
            final String policyFingerprint,
            final long authorityGeneration) {
        final DocumentServerTokenVerificationMaterial checked = Objects.requireNonNull(material, "material");
        final String encodedPublicKey = Base64.getUrlEncoder()
                .withoutPadding()
                .encodeToString(checked.x509SubjectPublicKeyInfo());
        final StringBuilder builder = new StringBuilder(1024);
        builder.append('{');
        appendString(builder, "kid", checked.keyId());
        builder.append(',');
        appendString(builder, "alg", checked.jwsAlgorithm());
        builder.append(',');
        appendString(builder, "purpose", checked.keyPurpose());
        builder.append(',');
        appendString(builder, "iss", DocumentServerTokenIssuerService.DEFAULT_ISSUER);
        builder.append(',');
        appendString(builder, "aud", DocumentServerTokenIssuerService.DEFAULT_AUDIENCE);
        builder.append(',');
        appendString(builder, "publicKeyX509", encodedPublicKey);
        builder.append(',');
        appendString(builder, "publicKeyFingerprint", checked.publicKeyFingerprint());
        builder.append(',');
        appendString(builder, "providerId", checked.providerId());
        builder.append(',');
        appendString(builder, "providerFingerprint", checked.providerFingerprint());
        builder.append(',');
        appendString(builder, "source", DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED.name());
        builder.append(',');
        appendString(builder, "status", checked.keyStatus());
        builder.append(',');
        appendString(builder, "claimBoundary", checked.claimBoundary());
        builder.append(',');
        appendString(builder, "policyFingerprint", requireSafe(policyFingerprint, "policyFingerprint"));
        builder.append(',');
        appendNumber(builder, "authorityGeneration", authorityGeneration);
        builder.append(',');
        appendString(builder, "keyRealmFingerprint", checked.publicKeyFingerprint());
        builder.append('}');
        return builder.toString();
    }

    private void validateDescriptor(final String descriptorJson) {
        try (DocumentServerVerificationReadiness readiness = DocumentServerVerificationReadiness.fixedDescriptor(
                descriptorJson,
                DocumentServerVerificationMaterialSourceKind.SERVER_EXPORTED,
                DocumentServerTokenIssuerService.DEFAULT_ISSUER,
                DocumentServerTokenIssuerService.DEFAULT_AUDIENCE,
                clock)) {
            final DocumentServerVerificationReadinessReport report = readiness.probe();
            if (!report.ready()) {
                throw new IllegalStateException("Document-server verification material export is invalid.");
            }
        }
    }

    @SuppressWarnings("PMD.PreserveStackTrace")
    private static void writeDescriptor(final Path target, final String descriptorJson) {
        final Path checkedTarget = Objects.requireNonNull(target, "target");
        final Path parent = checkedTarget.getParent();
        if (parent == null || !Files.isDirectory(parent)) {
            throw new IllegalStateException("Document-server verification material export parent is unavailable.");
        }
        Path temporary = null;
        try {
            temporary = Files.createTempFile(parent, checkedTarget.getFileName().toString() + '.', ".tmp");
            final byte[] bytes = descriptorJson.getBytes(StandardCharsets.UTF_8);
            try (FileChannel channel = FileChannel.open(
                    temporary,
                    StandardOpenOption.WRITE,
                    StandardOpenOption.TRUNCATE_EXISTING)) {
                channel.write(ByteBuffer.wrap(bytes));
                channel.force(true);
            }
            moveIntoPlace(temporary, checkedTarget);
            forceDirectory(parent);
        } catch (final IOException exception) {
            deleteTemporary(temporary);
            throw new IllegalStateException("Document-server verification material export failed.");
        }
    }

    @SuppressWarnings("PMD.PreserveStackTrace")
    private static String readDescriptor(final Path path) {
        try {
            final byte[] bytes = Files.readAllBytes(Objects.requireNonNull(path, "path"));
            return new String(bytes, StandardCharsets.UTF_8);
        } catch (final IOException exception) {
            throw new IllegalStateException("Document-server verification material export validation failed.");
        }
    }

    private static void moveIntoPlace(final Path temporary, final Path target) throws IOException {
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (final AtomicMoveNotSupportedException exception) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static void forceDirectory(final Path directory) {
        try (FileChannel channel = FileChannel.open(directory, StandardOpenOption.READ)) {
            channel.force(true);
        } catch (final IOException exception) {
            ignoreDirectoryForceFailure(exception);
        }
    }

    private static void deleteTemporary(final Path temporary) {
        if (temporary == null) {
            return;
        }
        try {
            Files.deleteIfExists(temporary);
        } catch (final IOException exception) {
            ignoreDeleteFailure(exception);
        }
    }

    private static void appendString(final StringBuilder builder, final String name, final String value) {
        builder.append('"').append(name).append("\":\"");
        appendJsonString(builder, requireSafe(value, name));
        builder.append('"');
    }

    private static void appendNumber(final StringBuilder builder, final String name, final long value) {
        builder.append('"').append(name).append("\":").append(value);
    }

    private static void appendJsonString(final StringBuilder builder, final String value) {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character == '"' || character == '\\') {
                builder.append('\\').append(character);
            } else if (character >= 0x20 && character <= 0x7e) {
                builder.append(character);
            } else {
                throw new IllegalArgumentException("Descriptor value is invalid.");
            }
        }
    }

    private static String requireSafe(final String value, final String fieldName) {
        Objects.requireNonNull(value, fieldName);
        if (value.isBlank() || value.length() > 512) {
            throw new IllegalArgumentException("Descriptor field is invalid.");
        }
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (Character.isISOControl(character)) {
                throw new IllegalArgumentException("Descriptor field is invalid.");
            }
        }
        return value;
    }

    private static void ignoreDirectoryForceFailure(final IOException exception) {
        Objects.requireNonNull(exception, "exception");
    }

    private static void ignoreDeleteFailure(final IOException exception) {
        Objects.requireNonNull(exception, "exception");
    }
}

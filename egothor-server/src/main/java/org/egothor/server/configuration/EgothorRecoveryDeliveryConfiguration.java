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

package org.egothor.server.configuration;

import java.time.Duration;
import java.util.Objects;

/**
 * Recovery self-service delivery configuration.
 *
 * <p>The configuration is intentionally narrow. SMTP relay mode makes EGOTHOR a client that
 * submits one recovery message to an operator-managed relay or hub; it does not enable direct MX
 * delivery, local queueing, retries, bounce processing, or inbound mail handling.</p>
 *
 * <p>Instances are immutable and thread-safe. Secret-bearing values such as SMTP passwords are
 * retained only so the runtime provider can authenticate to the relay. Callers must use
 * {@link #safeSummary()} for diagnostics because it excludes relay hostnames, usernames, addresses,
 * passwords, and delivery targets.</p>
 *
 * @param providerKind selected delivery provider kind
 * @param smtpHost SMTP relay host when relay mode is configured, otherwise an empty string
 * @param smtpPort SMTP relay port
 * @param smtpTlsMode TLS posture for relay submission
 * @param smtpAuthMode SMTP AUTH mode
 * @param smtpUsername SMTP username when username/password auth is configured, otherwise empty
 * @param smtpPassword SMTP password when username/password auth is configured, otherwise empty
 * @param smtpFromAddress message From address when relay mode is configured, otherwise empty
 * @param smtpReplyToAddress optional Reply-To address, otherwise empty
 * @param smtpConnectTimeout connection timeout
 * @param smtpReadTimeout read timeout
 * @param smtpWriteTimeout write timeout
 * @param smtpSubject bounded fixed subject for recovery messages
 */
public record EgothorRecoveryDeliveryConfiguration(
        EgothorRecoveryDeliveryProviderKind providerKind,
        String smtpHost,
        int smtpPort,
        EgothorRecoverySmtpTlsMode smtpTlsMode,
        EgothorRecoverySmtpAuthMode smtpAuthMode,
        String smtpUsername,
        String smtpPassword,
        String smtpFromAddress,
        String smtpReplyToAddress,
        Duration smtpConnectTimeout,
        Duration smtpReadTimeout,
        Duration smtpWriteTimeout,
        String smtpSubject) {

    /**
     * Default recovery mail subject.
     */
    public static final String DEFAULT_SMTP_SUBJECT = "EGOTHOR account recovery code";

    private static final int DEFAULT_SMTP_PORT = 587;
    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(5L);
    private static final int MAX_HOST_LENGTH = 255;
    private static final int MAX_ADDRESS_LENGTH = 254;
    private static final int MAX_SUBJECT_LENGTH = 120;
    private static final int MAX_TIMEOUT_MILLIS = 120_000;

    /**
     * Creates a validated recovery delivery configuration.
     */
    public EgothorRecoveryDeliveryConfiguration {
        Objects.requireNonNull(providerKind, "providerKind");
        Objects.requireNonNull(smtpTlsMode, "smtpTlsMode");
        Objects.requireNonNull(smtpAuthMode, "smtpAuthMode");
        Objects.requireNonNull(smtpConnectTimeout, "smtpConnectTimeout");
        Objects.requireNonNull(smtpReadTimeout, "smtpReadTimeout");
        Objects.requireNonNull(smtpWriteTimeout, "smtpWriteTimeout");
        smtpHost = normalizeOptionalVisibleAscii(smtpHost, "recovery.delivery.smtp.host", MAX_HOST_LENGTH);
        smtpUsername = normalizeOptionalVisibleAscii(smtpUsername, "recovery.delivery.smtp.username", 256);
        smtpPassword = normalizeOptionalSecret(smtpPassword, "recovery.delivery.smtp.password", 512);
        smtpFromAddress = normalizeOptionalVisibleAscii(
                smtpFromAddress,
                "recovery.delivery.smtp.fromAddress",
                MAX_ADDRESS_LENGTH);
        smtpReplyToAddress = normalizeOptionalVisibleAscii(
                smtpReplyToAddress,
                "recovery.delivery.smtp.replyToAddress",
                MAX_ADDRESS_LENGTH);
        smtpSubject = normalizeSubject(smtpSubject);
        validatePort(smtpPort);
        validateTimeout(smtpConnectTimeout, "recovery.delivery.smtp.connectTimeoutMillis");
        validateTimeout(smtpReadTimeout, "recovery.delivery.smtp.readTimeoutMillis");
        validateTimeout(smtpWriteTimeout, "recovery.delivery.smtp.writeTimeoutMillis");
        if (!smtpHost.isEmpty()) {
            validateHost(smtpHost);
        }
        if (providerKind == EgothorRecoveryDeliveryProviderKind.SMTP_RELAY) {
            validateConfiguredAddress(smtpFromAddress, "recovery.delivery.smtp.fromAddress");
            if (!smtpReplyToAddress.isEmpty()) {
                validateConfiguredAddress(smtpReplyToAddress, "recovery.delivery.smtp.replyToAddress");
            }
        }
    }

    /**
     * Returns the default disabled delivery configuration.
     *
     * @return disabled delivery configuration
     */
    public static EgothorRecoveryDeliveryConfiguration disabled() {
        return new EgothorRecoveryDeliveryConfiguration(
                EgothorRecoveryDeliveryProviderKind.DISABLED,
                "",
                DEFAULT_SMTP_PORT,
                EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                EgothorRecoverySmtpAuthMode.NONE,
                "",
                "",
                "",
                "",
                DEFAULT_TIMEOUT,
                DEFAULT_TIMEOUT,
                DEFAULT_TIMEOUT,
                DEFAULT_SMTP_SUBJECT);
    }

    /**
     * Reports whether this configuration is complete enough to enable SMTP relay delivery.
     *
     * @return {@code true} when relay submission can be constructed
     */
    public boolean smtpRelayConfigured() {
        if (providerKind != EgothorRecoveryDeliveryProviderKind.SMTP_RELAY) {
            return false;
        }
        if (smtpHost.isEmpty() || smtpFromAddress.isEmpty()) {
            return false;
        }
        return smtpAuthMode != EgothorRecoverySmtpAuthMode.USERNAME_PASSWORD
                || (!smtpUsername.isEmpty() && !smtpPassword.isEmpty());
    }

    /**
     * Returns a non-secret summary for diagnostics.
     *
     * @return safe delivery summary
     */
    public String safeSummary() {
        final boolean configured = smtpRelayConfigured();
        return "recoveryDelivery.providerConfigured=" + configured
                + ", recoveryDelivery.providerKind=" + (configured ? "configured" : "disabled")
                + ", recoveryDelivery.smtpTlsMode=" + (configured ? smtpTlsMode : "none")
                + ", recoveryDelivery.smtpAuthMode=" + (configured ? smtpAuthMode : "none");
    }

    @Override
    public String toString() {
        return "EgothorRecoveryDeliveryConfiguration[" + safeSummary() + "]";
    }

    private static String normalizeOptionalVisibleAscii(
            final String value,
            final String fieldName,
            final int maxLength) {
        if (value == null) {
            return "";
        }
        final String text = value.trim();
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + maxLength + " characters.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            if (character < 0x21 || character > 0x7e) {
                throw new IllegalArgumentException(fieldName + " must contain only visible ASCII characters.");
            }
        }
        return text;
    }

    private static String normalizeOptionalSecret(
            final String value,
            final String fieldName,
            final int maxLength) {
        if (value == null) {
            return "";
        }
        final String text = value.trim();
        if (text.length() > maxLength) {
            throw new IllegalArgumentException(fieldName + " must not exceed " + maxLength + " characters.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            if (character < 0x21 || character > 0x7e) {
                throw new IllegalArgumentException(fieldName + " must contain only visible ASCII characters.");
            }
        }
        return text;
    }

    private static String normalizeSubject(final String value) {
        final String text = value == null || value.isBlank() ? DEFAULT_SMTP_SUBJECT : value.trim();
        if (text.length() > MAX_SUBJECT_LENGTH) {
            throw new IllegalArgumentException("recovery.delivery.smtp.subject must not exceed 120 characters.");
        }
        for (int index = 0; index < text.length(); index++) {
            final char character = text.charAt(index);
            if (character < 0x20 || character == 0x7f || character == '\r' || character == '\n') {
                throw new IllegalArgumentException("recovery.delivery.smtp.subject must not contain control characters.");
            }
        }
        return text;
    }

    private static void validatePort(final int port) {
        if (port < 1 || port > 65_535) {
            throw new IllegalArgumentException("recovery.delivery.smtp.port must be in the range 1..65535.");
        }
    }

    private static void validateTimeout(final Duration timeout, final String fieldName) {
        final long millis = timeout.toMillis();
        if (millis < 1L || millis > MAX_TIMEOUT_MILLIS) {
            throw new IllegalArgumentException(fieldName + " must be in the range 1..120000.");
        }
    }

    private static void validateHost(final String host) {
        if (host.indexOf('/') >= 0 || host.indexOf('\\') >= 0) {
            throw new IllegalArgumentException("recovery.delivery.smtp.host must be a relay host name or literal.");
        }
    }

    private static void validateConfiguredAddress(final String address, final String fieldName) {
        if (address.isEmpty()) {
            return;
        }
        if (address.indexOf('@') <= 0 || address.endsWith("@")) {
            throw new IllegalArgumentException(fieldName + " must be a bounded email address.");
        }
    }
}

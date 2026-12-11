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

package org.egothor.server.internal.identity;

import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.internet.AddressException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Properties;
import org.egothor.server.configuration.EgothorRecoveryDeliveryConfiguration;
import org.egothor.server.configuration.EgothorRecoverySmtpAuthMode;
import org.egothor.server.configuration.EgothorRecoverySmtpTlsMode;

/**
 * Recovery delivery provider that submits one plain-text message to a configured SMTP relay.
 *
 * <p>The provider is a client-side submission boundary only. It does not perform direct MX
 * delivery, queue mail locally, retry indefinitely, process bounces, or expose relay details through
 * public recovery responses.</p>
 */
final class SmtpRelayRecoveryDeliveryProvider implements RecoveryDeliveryProvider {

    private static final String MESSAGE_PREFIX = """
            EGOTHOR account recovery

            Use this recovery code only on the legitimate EGOTHOR recovery page.

            Recovery code:
            """;
    private static final String MESSAGE_SUFFIX = """

            If you did not request account recovery, ignore this message and contact your administrator.
            """;

    private final EgothorRecoveryDeliveryConfiguration configuration;
    private final Session session;
    private final InternetAddress fromAddress;
    private final InternetAddress replyToAddress;
    private final SmtpRelayMailTransport transport;

    SmtpRelayRecoveryDeliveryProvider(final EgothorRecoveryDeliveryConfiguration configuration) {
        this(configuration, new JakartaMailSmtpRelayTransport());
    }

    SmtpRelayRecoveryDeliveryProvider(
            final EgothorRecoveryDeliveryConfiguration configuration,
            final SmtpRelayMailTransport transport) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        if (!this.configuration.smtpRelayConfigured()) {
            throw new IllegalArgumentException("SMTP relay recovery delivery is not completely configured.");
        }
        this.transport = Objects.requireNonNull(transport, "transport");
        this.fromAddress = configuredAddress(this.configuration.smtpFromAddress(), "recovery.delivery.smtp.fromAddress");
        this.replyToAddress = this.configuration.smtpReplyToAddress().isEmpty()
                ? null
                : configuredAddress(this.configuration.smtpReplyToAddress(), "recovery.delivery.smtp.replyToAddress");
        this.session = mailSession(this.configuration);
    }

    @Override
    public RecoveryDeliveryState state() {
        return RecoveryDeliveryState.ENABLED;
    }

    @Override
    public RecoveryDeliveryResult deliver(final RecoveryDeliveryRequest request) throws RecoveryDeliveryException {
        final RecoveryDeliveryRequest deliveryRequest = Objects.requireNonNull(request, "request");
        try {
            final MimeMessage message = new MimeMessage(session);
            message.setFrom(fromAddress);
            if (replyToAddress != null) {
                message.setReplyTo(new InternetAddress[] { replyToAddress });
            }
            message.setRecipient(Message.RecipientType.TO, deliveryAddress(deliveryRequest.contactValue()));
            message.setSubject(configuration.smtpSubject(), StandardCharsets.UTF_8.name());
            message.setText(body(deliveryRequest), StandardCharsets.UTF_8.name());
            message.saveChanges();
            transport.send(message);
            return RecoveryDeliveryResult.deliveredResult();
        } catch (final MessagingException exception) {
            throw new RecoveryDeliveryException(
                    "SMTP relay recovery delivery failed.",
                    redactedCause("SMTP relay provider failure.", exception));
        }
    }

    private static Session mailSession(final EgothorRecoveryDeliveryConfiguration configuration) {
        final Properties properties = new Properties();
        properties.setProperty("mail.transport.protocol", "smtp");
        properties.setProperty("mail.smtp.host", configuration.smtpHost());
        properties.setProperty("mail.smtp.port", Integer.toString(configuration.smtpPort()));
        properties.setProperty("mail.smtp.connectiontimeout",
                Long.toString(configuration.smtpConnectTimeout().toMillis()));
        properties.setProperty("mail.smtp.timeout", Long.toString(configuration.smtpReadTimeout().toMillis()));
        properties.setProperty("mail.smtp.writetimeout", Long.toString(configuration.smtpWriteTimeout().toMillis()));
        if (configuration.smtpTlsMode() == EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED) {
            properties.setProperty("mail.smtp.starttls.enable", "true");
            properties.setProperty("mail.smtp.starttls.required", "true");
        } else if (configuration.smtpTlsMode() == EgothorRecoverySmtpTlsMode.TLS_REQUIRED) {
            properties.setProperty("mail.smtp.ssl.enable", "true");
        } else {
            properties.setProperty("mail.smtp.starttls.enable", "false");
        }
        if (configuration.smtpAuthMode() == EgothorRecoverySmtpAuthMode.USERNAME_PASSWORD) {
            properties.setProperty("mail.smtp.auth", "true");
            return Session.getInstance(properties, authenticator(configuration));
        }
        properties.setProperty("mail.smtp.auth", "false");
        return Session.getInstance(properties);
    }

    private static Authenticator authenticator(final EgothorRecoveryDeliveryConfiguration configuration) {
        return new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(configuration.smtpUsername(), configuration.smtpPassword());
            }
        };
    }

    private static InternetAddress configuredAddress(final String value, final String fieldName) {
        try {
            validateAddressLiteral(value);
            final InternetAddress address = new InternetAddress(value, true);
            address.validate();
            return address;
        } catch (final AddressException exception) {
            throw new IllegalArgumentException(fieldName + " must be a valid email address.", exception);
        }
    }

    private static InternetAddress deliveryAddress(final String value) throws RecoveryDeliveryException {
        try {
            validateAddressLiteral(value);
            final InternetAddress address = new InternetAddress(value, true);
            address.validate();
            return address;
        } catch (final AddressException exception) {
            throw new RecoveryDeliveryException(
                    "SMTP relay recovery delivery rejected the contact address.",
                    redactedCause("SMTP relay address validation failure.", exception));
        }
    }

    private static RecoveryDeliveryException redactedCause(final String message, final Exception exception) {
        final RecoveryDeliveryException redacted = new RecoveryDeliveryException(message);
        redacted.setStackTrace(Objects.requireNonNull(exception, "exception").getStackTrace());
        return redacted;
    }

    private static void validateAddressLiteral(final String value) throws AddressException {
        for (int index = 0; index < value.length(); index++) {
            final char character = value.charAt(index);
            if (character <= 0x20 || character > 0x7e) {
                throw new AddressException("Address must be a bounded ASCII mailbox.");
            }
        }
    }

    private static String body(final RecoveryDeliveryRequest request) {
        return MESSAGE_PREFIX
                + request.recoverySecret()
                + "\n\nThis code expires at:\n"
                + request.expiresAt()
                + "\n"
                + MESSAGE_SUFFIX;
    }
}

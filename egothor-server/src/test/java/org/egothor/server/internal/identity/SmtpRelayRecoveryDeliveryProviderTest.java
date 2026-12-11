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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import java.time.Duration;
import java.util.ArrayList;
import org.egothor.server.configuration.EgothorRecoveryDeliveryConfiguration;
import org.egothor.server.configuration.EgothorRecoveryDeliveryProviderKind;
import org.egothor.server.configuration.EgothorRecoverySmtpAuthMode;
import org.egothor.server.configuration.EgothorRecoverySmtpTlsMode;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for SMTP relay recovery delivery.
 */
final class SmtpRelayRecoveryDeliveryProviderTest {

    @Test
    void completeConfigurationCreatesEnabledProvider() {
        final RecoveryDeliveryProvider provider = RecoveryDeliveryProviderFactory.create(smtpConfiguration());

        assertEquals(RecoveryDeliveryState.ENABLED, provider.state());
    }

    @Test
    void incompleteConfigurationFallsBackToDisabledProvider() {
        final EgothorRecoveryDeliveryConfiguration configuration = new EgothorRecoveryDeliveryConfiguration(
                EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                "relay.internal.example",
                587,
                EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                EgothorRecoverySmtpAuthMode.NONE,
                "",
                "",
                "",
                "",
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                EgothorRecoveryDeliveryConfiguration.DEFAULT_SMTP_SUBJECT);

        final RecoveryDeliveryProvider provider = RecoveryDeliveryProviderFactory.create(configuration);

        assertEquals(RecoveryDeliveryState.UNAVAILABLE_MISSING_DELIVERY, provider.state());
    }

    @Test
    void deliverBuildsSinglePlainTextRecoveryMessage() throws Exception {
        final RecordingTransport transport = new RecordingTransport();
        final SmtpRelayRecoveryDeliveryProvider provider =
                new SmtpRelayRecoveryDeliveryProvider(smtpConfiguration(), transport);
        final RecoveryDeliveryRequest request = new RecoveryDeliveryRequest(
                "alice@example.test",
                "recovery-secret-one-time",
                "2026-06-13T12:15:00Z");

        final RecoveryDeliveryResult result = provider.deliver(request);

        assertTrue(result.delivered());
        assertEquals(1, transport.messages.size());
        final MimeMessage message = transport.messages.get(0);
        assertEquals("recovery@example.test", message.getFrom()[0].toString());
        assertEquals("helpdesk@example.test", message.getReplyTo()[0].toString());
        assertEquals("alice@example.test", message.getAllRecipients()[0].toString());
        assertEquals("EGOTHOR recovery", message.getSubject());
        assertEquals("text/plain", message.getContentType().substring(0, "text/plain".length()));
        final String body = assertInstanceOf(String.class, message.getContent());
        assertTrue(body.contains("recovery-secret-one-time"));
        assertTrue(body.contains("2026-06-13T12:15:00Z"));
        assertTrue(body.contains("legitimate EGOTHOR recovery page"));
        assertFalse(body.contains("passwordRecoveryToken"));
        assertFalse(body.contains("totpRecoveryToken"));
        assertFalse(body.contains("mfa-totp"));
        assertFalse(body.contains("relay.internal.example"));
        assertFalse(body.contains("smtp-user"));
        assertFalse(body.contains("smtp-password"));
        assertFalse(body.contains("sub-"));
    }

    @Test
    void invalidRecipientContactIsRejectedWithoutSecretLeakage() {
        final RecordingTransport transport = new RecordingTransport();
        final SmtpRelayRecoveryDeliveryProvider provider =
                new SmtpRelayRecoveryDeliveryProvider(smtpConfiguration(), transport);
        final RecoveryDeliveryRequest request = new RecoveryDeliveryRequest(
                "Alice <alice@example.test>",
                "recovery-secret-one-time",
                "2026-06-13T12:15:00Z");

        final RecoveryDeliveryException exception =
                assertThrows(RecoveryDeliveryException.class, () -> provider.deliver(request));

        assertEquals(0, transport.messages.size());
        assertTrue(exception.getMessage().contains("rejected the contact address"));
        assertFalse(exception.toString().contains("Alice"));
        assertFalse(exception.toString().contains("recovery-secret-one-time"));
        assertFalse(exception.toString().contains("alice@example.test"));
    }

    @Test
    void relayFailureExceptionIsRedacted() {
        final FailingTransport transport = new FailingTransport();
        final SmtpRelayRecoveryDeliveryProvider provider =
                new SmtpRelayRecoveryDeliveryProvider(smtpConfiguration(), transport);
        final RecoveryDeliveryRequest request = new RecoveryDeliveryRequest(
                "alice@example.test",
                "recovery-secret-one-time",
                "2026-06-13T12:15:00Z");

        final RecoveryDeliveryException exception =
                assertThrows(RecoveryDeliveryException.class, () -> provider.deliver(request));

        assertEquals("SMTP relay recovery delivery failed.", exception.getMessage());
        assertFalse(exception.toString().contains("relay.internal.example"));
        assertFalse(exception.toString().contains("alice@example.test"));
        assertFalse(exception.toString().contains("recovery-secret-one-time"));
        assertFalse(exception.toString().contains("/tmp"));
        assertFalse(exception.getCause().toString().contains("relay.internal.example"));
        assertFalse(exception.getCause().toString().contains("alice@example.test"));
        assertFalse(exception.getCause().toString().contains("recovery-secret-one-time"));
        assertFalse(exception.getCause().toString().contains("/tmp"));
    }

    @Test
    void smtpConfigurationRejectsHeaderInjection() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new EgothorRecoveryDeliveryConfiguration(
                        EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                        "relay.internal.example",
                        587,
                        EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                        EgothorRecoverySmtpAuthMode.NONE,
                        "",
                        "",
                        "recovery@example.test\r\nBcc: attacker@example.test",
                        "",
                        Duration.ofSeconds(5L),
                        Duration.ofSeconds(5L),
                        Duration.ofSeconds(5L),
                        EgothorRecoveryDeliveryConfiguration.DEFAULT_SMTP_SUBJECT));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EgothorRecoveryDeliveryConfiguration(
                        EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                        "relay.internal.example",
                        587,
                        EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                        EgothorRecoverySmtpAuthMode.NONE,
                        "",
                        "",
                        "recovery@example.test",
                        "",
                        Duration.ofSeconds(5L),
                        Duration.ofSeconds(5L),
                        Duration.ofSeconds(5L),
                        "Recovery\r\nBcc: attacker@example.test"));
    }

    private static EgothorRecoveryDeliveryConfiguration smtpConfiguration() {
        return new EgothorRecoveryDeliveryConfiguration(
                EgothorRecoveryDeliveryProviderKind.SMTP_RELAY,
                "relay.internal.example",
                587,
                EgothorRecoverySmtpTlsMode.STARTTLS_REQUIRED,
                EgothorRecoverySmtpAuthMode.USERNAME_PASSWORD,
                "smtp-user",
                "smtp-password",
                "recovery@example.test",
                "helpdesk@example.test",
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                Duration.ofSeconds(5L),
                "EGOTHOR recovery");
    }

    private static final class RecordingTransport implements SmtpRelayMailTransport {

        private final ArrayList<MimeMessage> messages = new ArrayList<>();

        @Override
        public void send(final MimeMessage message) {
            messages.add(message);
        }
    }

    private static final class FailingTransport implements SmtpRelayMailTransport {

        @Override
        public void send(final MimeMessage message) throws MessagingException {
            throw new MessagingException(
                    "relay.internal.example alice@example.test recovery-secret-one-time /tmp/provider.log");
        }
    }
}

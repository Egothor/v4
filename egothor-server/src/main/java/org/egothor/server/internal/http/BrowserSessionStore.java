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

package org.egothor.server.internal.http;

import com.sun.net.httpserver.HttpExchange;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.locks.ReentrantLock;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import org.egothor.server.configuration.EgothorBrowserSessionConfiguration;
import org.egothor.server.internal.identity.AuthenticationMethod;
import org.egothor.server.internal.identity.IdentityPermission;
import org.egothor.server.internal.identity.SubjectSession;
import org.egothor.server.internal.identity.TransportAuthenticationFacade;
import org.egothor.server.internal.authorization.SearchBrowserBinding;
import org.egothor.server.internal.authorization.SearchConflictAuthority;
import org.egothor.server.internal.security.SecurityAdministrationAuditEvent;
import org.egothor.server.internal.security.SecurityAdministrationAuditSink;
import org.egothor.server.internal.security.SecurityAdministrationOperation;
import org.egothor.server.internal.security.SecurityAdministrationReason;
import org.egothor.server.internal.security.SecurityAdministrationStatus;

final class BrowserSessionStore {

    static final String COOKIE_NAME = "__Host-egothor_session";
    static final String AUTHENTICATED_ATTRIBUTE = "egothor.browserSessionAuthenticated";
    static final String SEARCH_BINDING_ATTRIBUTE = "egothor.searchBrowserBinding";

    private static final int TOKEN_BYTES = 32;
    private static final String LOOPBACK_IPV4 = "127" + ".0.0.1";
    private static final String LOOPBACK_IPV6 = ":" + ":1";

    private final EgothorBrowserSessionConfiguration configuration;
    private final Clock clock;
    private final SecureRandom secureRandom;
    private final TransportAuthenticationFacade authentication;
    private final SecurityAdministrationAuditSink auditSink;
    private final LinkedHashMap<String, StoredSession> sessions;
    private final ReentrantLock sessionsLock;
    private final SearchConflictAuthority conflictAuthority;
    private final AtomicReference<Consumer<SearchBrowserBinding>> cacheInvalidator =
            new AtomicReference<>(binding -> { });

    BrowserSessionStore(
            final EgothorBrowserSessionConfiguration configuration,
            final Clock clock,
            final SecureRandom secureRandom,
            final TransportAuthenticationFacade authentication,
            final SecurityAdministrationAuditSink auditSink) {
        this(configuration, clock, secureRandom, authentication, auditSink, null);
    }

    BrowserSessionStore(
            final EgothorBrowserSessionConfiguration configuration,
            final Clock clock,
            final SecureRandom secureRandom,
            final TransportAuthenticationFacade authentication,
            final SecurityAdministrationAuditSink auditSink,
            final SearchConflictAuthority conflictAuthority) {
        this.configuration = Objects.requireNonNull(configuration, "configuration");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.secureRandom = Objects.requireNonNull(secureRandom, "secureRandom");
        if (configuration.enabled() && authentication == null) {
            throw new IllegalArgumentException("Enabled browser sessions require an authentication facade.");
        }
        this.authentication = authentication;
        this.auditSink = auditSink == null ? SecurityAdministrationAuditSink.noOp() : auditSink;
        this.sessions = new LinkedHashMap<>();
        this.sessionsLock = new ReentrantLock();
        this.conflictAuthority = conflictAuthority;
    }

    void setSearchCacheInvalidator(final Consumer<SearchBrowserBinding> invalidator) {
        cacheInvalidator.set(Objects.requireNonNull(invalidator, "invalidator"));
    }

    static BrowserSessionStore disabled() {
        return new BrowserSessionStore(
                new EgothorBrowserSessionConfiguration(false, EgothorBrowserSessionConfiguration.DEFAULT_SESSION_LIFETIME,
                        EgothorBrowserSessionConfiguration.DEFAULT_MAX_SESSIONS, "Lax", false),
                Clock.systemUTC(),
                new SecureRandom(),
                null,
                SecurityAdministrationAuditSink.noOp());
    }

    LocalLoginResult login(
            final String username,
            final byte[] password,
            final byte[] totpCode,
            final HttpRequestIdentity identity) {
        if (!configuration.enabled()) {
            audit(null, SecurityAdministrationOperation.LOCAL_BROWSER_LOGIN, SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.LOCAL_AUTHENTICATION_FAILED);
            return LocalLoginResult.failed();
        }
        final TransportAuthenticationFacade.TransportAuthenticationOutcome outcome =
                authentication.authenticateLocalPasswordMfa(username, password, totpCode);
        if (!outcome.authenticated()) {
            audit(null, SecurityAdministrationOperation.LOCAL_BROWSER_LOGIN, SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.LOCAL_AUTHENTICATION_FAILED);
            return LocalLoginResult.failed();
        }
        final Instant issuedAt = Instant.now(clock);
        final Instant expiresAt = issuedAt.plus(configuration.sessionLifetime());
        final byte[] token = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(token);
        final String tokenText = Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        Arrays.fill(token, (byte) 0);
        final String digest = digest(tokenText);
        StoredSession evicted = null;
        List<StoredSession> expired;
        sessionsLock.lock();
        try {
            expired = cleanupExpiredLocked(issuedAt);
            if (sessions.size() >= configuration.maxSessions()) {
                evicted = evictOldestLocked();
            }
            sessions.put(digest, new StoredSession(
                    newSessionHandle(),
                    outcome.session().subjectId(),
                    username,
                    AuthenticationMethod.LOCAL_PASSWORD_MFA,
                    TransportAuthenticationFacade.LOCAL_PASSWORD_MFA_PROVIDER_ID,
                    null,
                    issuedAt,
                    expiresAt,
                    false));
        } finally {
            sessionsLock.unlock();
        }
        for (final StoredSession session : expired) {
            invalidateConflict(session);
        }
        invalidateConflict(evicted);
        audit(outcome.session().subjectId(), SecurityAdministrationOperation.LOCAL_BROWSER_LOGIN,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.LOCAL_SESSION_CREATED);
        return LocalLoginResult.authenticated(outcome.session(), tokenText, expiresAt);
    }

    LocalLoginResult externalLogin(
            final SubjectSession session,
            final String externalBindingId,
            final HttpRequestIdentity identity) {
        Objects.requireNonNull(session, "session");
        final String bindingId = validateMachineId(externalBindingId, "externalBindingId");
        Objects.requireNonNull(identity, "identity");
        if (!configuration.enabled() || session.authenticationMethod() != AuthenticationMethod.EXTERNAL_EVIDENCE) {
            return LocalLoginResult.failed();
        }
        final Instant issuedAt = Instant.now(clock);
        final Instant expiresAt = issuedAt.plus(configuration.sessionLifetime());
        final byte[] token = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(token);
        final String tokenText = Base64.getUrlEncoder().withoutPadding().encodeToString(token);
        Arrays.fill(token, (byte) 0);
        final String digest = digest(tokenText);
        StoredSession evicted = null;
        List<StoredSession> expired;
        sessionsLock.lock();
        try {
            expired = cleanupExpiredLocked(issuedAt);
            if (sessions.size() >= configuration.maxSessions()) {
                evicted = evictOldestLocked();
            }
            sessions.put(digest, new StoredSession(
                    newSessionHandle(),
                    session.subjectId(),
                    "external",
                    AuthenticationMethod.EXTERNAL_EVIDENCE,
                    session.providerId(),
                    bindingId,
                    issuedAt,
                    expiresAt,
                    false));
        } finally {
            sessionsLock.unlock();
        }
        for (final StoredSession expiredSession : expired) {
            invalidateConflict(expiredSession);
        }
        invalidateConflict(evicted);
        audit(session.subjectId(), SecurityAdministrationOperation.EXTERNAL_BROWSER_LOGIN,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.EXTERNAL_SESSION_CREATED,
                AuthenticationMethod.EXTERNAL_EVIDENCE);
        return LocalLoginResult.authenticated(session, tokenText, expiresAt);
    }

    Optional<AuthenticatedBrowserSession> authenticateCookie(final HttpExchange exchange) {
        if (!configuration.enabled()) {
            return Optional.empty();
        }
        final String token = cookieValue(exchange);
        if (token == null) {
            return Optional.empty();
        }
        if (unsafeMethod(exchange) && !sameOrigin(exchange)) {
            return Optional.empty();
        }
        final String digest = digest(token);
        StoredSession stored = null;
        StoredSession expired = null;
        sessionsLock.lock();
        try {
            final StoredSession candidate = sessions.get(digest);
            if (candidate == null || candidate.revoked()) {
                return Optional.empty();
            }
            final Instant now = Instant.now(clock);
            if (!now.isBefore(candidate.expiresAt())) {
                sessions.remove(digest);
                expired = candidate;
            } else {
                stored = candidate;
            }
        } finally {
            sessionsLock.unlock();
        }
        if (expired != null) {
            invalidateConflict(expired);
            audit(expired.subjectId(), invalidationOperation(expired),
                    SecurityAdministrationStatus.REJECTED, invalidationReason(expired),
                    expired.authenticationMethod());
            return Optional.empty();
        }
        final TransportAuthenticationFacade.TransportAuthenticationOutcome outcome = restore(stored);
        if (!outcome.authenticated()) {
            revokeDigest(digest, stored);
            return Optional.empty();
        }
        exchange.setAttribute(AUTHENTICATED_ATTRIBUTE, Boolean.TRUE);
        return Optional.of(new AuthenticatedBrowserSession(
                outcome.session(),
                new SearchBrowserBinding(stored.sessionId(), stored.subjectId(), stored.expiresAt())));
    }

    record AuthenticatedBrowserSession(SubjectSession session, SearchBrowserBinding binding) {
    }

    boolean isLiveSearchBinding(final SearchBrowserBinding binding, final Instant now) {
        Objects.requireNonNull(binding, "binding");
        Objects.requireNonNull(now, "now");
        sessionsLock.lock();
        try {
            for (final StoredSession stored : sessions.values()) {
                if (stored.sessionId().equals(binding.handle())) {
                    return !stored.revoked()
                            && stored.subjectId().equals(binding.subjectId())
                            && stored.expiresAt().equals(binding.expiresAt())
                            && now.isBefore(stored.expiresAt());
                }
            }
            return false;
        } finally {
            sessionsLock.unlock();
        }
    }

    LogoutResult logout(final HttpExchange exchange) {
        final String token = cookieValue(exchange);
        if (token == null) {
            return new LogoutResult(clearingCookie());
        }
        final String digest = digest(token);
        StoredSession removed = null;
        sessionsLock.lock();
        try {
            final StoredSession stored = sessions.remove(digest);
            if (stored != null && !stored.revoked()) {
                removed = stored.withRevoked();
            }
        } finally {
            sessionsLock.unlock();
        }
        if (removed != null) {
            invalidateConflict(removed);
            audit(removed.subjectId(), logoutOperation(removed), SecurityAdministrationStatus.SUCCESS,
                    logoutReason(removed), removed.authenticationMethod());
        }
        return new LogoutResult(clearingCookie());
    }

    SessionInventoryResult listSessions(
            final SubjectSession actor,
            final int limit) {
        Objects.requireNonNull(actor, "actor");
        if (!hasServerAdmin(actor)) {
            audit(actor.subjectId(), SecurityAdministrationOperation.LIST_BROWSER_SESSIONS,
                    SecurityAdministrationStatus.DENIED, SecurityAdministrationReason.SERVER_ADMIN_REQUIRED);
            return new SessionInventoryResult(
                    SecurityAdministrationStatus.DENIED,
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED,
                    List.of());
        }
        if (!configuration.enabled()) {
            audit(actor.subjectId(), SecurityAdministrationOperation.LIST_BROWSER_SESSIONS,
                    SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.BROWSER_SESSION_INVENTORY_READ);
            return new SessionInventoryResult(
                    SecurityAdministrationStatus.SUCCESS,
                    SecurityAdministrationReason.BROWSER_SESSION_INVENTORY_READ,
                    List.of());
        }
        final Instant now = Instant.now(clock);
        final ArrayList<SessionSummary> summaries = new ArrayList<>(Math.min(limit, sessions.size()));
        List<StoredSession> expired;
        sessionsLock.lock();
        try {
            expired = cleanupExpiredLocked(now);
            for (final StoredSession stored : sessions.values()) {
                if (summaries.size() >= limit) {
                    break;
                }
                if (!stored.revoked()) {
                    summaries.add(stored.summary());
                }
            }
        } finally {
            sessionsLock.unlock();
        }
        for (final StoredSession expiredSession : expired) {
            invalidateConflict(expiredSession);
        }
        audit(actor.subjectId(), SecurityAdministrationOperation.LIST_BROWSER_SESSIONS,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.BROWSER_SESSION_INVENTORY_READ);
        return new SessionInventoryResult(
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.BROWSER_SESSION_INVENTORY_READ,
                List.copyOf(summaries));
    }

    SessionMutationResult invalidateSession(
            final SubjectSession actor,
            final String sessionId) {
        Objects.requireNonNull(actor, "actor");
        if (!hasServerAdmin(actor)) {
            audit(actor.subjectId(), SecurityAdministrationOperation.INVALIDATE_BROWSER_SESSION,
                    SecurityAdministrationStatus.DENIED, SecurityAdministrationReason.SERVER_ADMIN_REQUIRED);
            return new SessionMutationResult(
                    SecurityAdministrationStatus.DENIED,
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED,
                    0);
        }
        final String handle = validateMachineId(sessionId, "sessionId");
        StoredSession removed = null;
        sessionsLock.lock();
        try {
            final Iterator<Map.Entry<String, StoredSession>> iterator = sessions.entrySet().iterator();
            while (iterator.hasNext()) {
                final Map.Entry<String, StoredSession> entry = iterator.next();
                if (entry.getValue().sessionId().equals(handle)) {
                    removed = entry.getValue().withRevoked();
                    iterator.remove();
                    break;
                }
            }
        } finally {
            sessionsLock.unlock();
        }
        if (removed == null) {
            audit(actor.subjectId(), SecurityAdministrationOperation.INVALIDATE_BROWSER_SESSION,
                    SecurityAdministrationStatus.REJECTED, SecurityAdministrationReason.BROWSER_SESSION_NOT_FOUND);
            return new SessionMutationResult(
                    SecurityAdministrationStatus.REJECTED,
                    SecurityAdministrationReason.BROWSER_SESSION_NOT_FOUND,
                    0);
        }
        invalidateConflict(removed);
        audit(removed.subjectId(), invalidationOperation(removed), SecurityAdministrationStatus.REJECTED,
                invalidationReason(removed), removed.authenticationMethod());
        audit(actor.subjectId(), SecurityAdministrationOperation.INVALIDATE_BROWSER_SESSION,
                SecurityAdministrationStatus.SUCCESS, SecurityAdministrationReason.BROWSER_SESSION_INVALIDATED,
                removed.authenticationMethod());
        return new SessionMutationResult(
                SecurityAdministrationStatus.SUCCESS,
                SecurityAdministrationReason.BROWSER_SESSION_INVALIDATED,
                1);
    }

    SessionMutationResult invalidateSubjectSessions(
            final SubjectSession actor,
            final String subjectId) {
        Objects.requireNonNull(actor, "actor");
        if (!hasServerAdmin(actor)) {
            audit(actor.subjectId(), SecurityAdministrationOperation.INVALIDATE_SUBJECT_BROWSER_SESSIONS,
                    SecurityAdministrationStatus.DENIED, SecurityAdministrationReason.SERVER_ADMIN_REQUIRED);
            return new SessionMutationResult(
                    SecurityAdministrationStatus.DENIED,
                    SecurityAdministrationReason.SERVER_ADMIN_REQUIRED,
                    0);
        }
        final String targetSubjectId = validateMachineId(subjectId, "subjectId");
        final ArrayList<StoredSession> removed = new ArrayList<>();
        sessionsLock.lock();
        try {
            final Iterator<Map.Entry<String, StoredSession>> iterator = sessions.entrySet().iterator();
            while (iterator.hasNext()) {
                final Map.Entry<String, StoredSession> entry = iterator.next();
                if (entry.getValue().subjectId().equals(targetSubjectId)) {
                    removed.add(entry.getValue().withRevoked());
                    iterator.remove();
                }
            }
        } finally {
            sessionsLock.unlock();
        }
        for (final StoredSession session : removed) {
            invalidateConflict(session);
            audit(session.subjectId(), invalidationOperation(session), SecurityAdministrationStatus.REJECTED,
                    invalidationReason(session), session.authenticationMethod());
        }
        final SecurityAdministrationReason reason = removed.isEmpty()
                ? SecurityAdministrationReason.BROWSER_SESSION_NOT_FOUND
                : SecurityAdministrationReason.BROWSER_SESSION_INVALIDATED;
        audit(actor.subjectId(), SecurityAdministrationOperation.INVALIDATE_SUBJECT_BROWSER_SESSIONS,
                removed.isEmpty() ? SecurityAdministrationStatus.REJECTED : SecurityAdministrationStatus.SUCCESS,
                reason);
        return new SessionMutationResult(
                removed.isEmpty() ? SecurityAdministrationStatus.REJECTED : SecurityAdministrationStatus.SUCCESS,
                reason,
                removed.size());
    }

    boolean enabled() {
        return configuration.enabled();
    }

    boolean acceptsCookieUnsafeRequest(final HttpExchange exchange) {
        return !hasCookie(exchange) || !unsafeMethod(exchange) || sameOrigin(exchange);
    }

    String sessionCookie(final String token, final Instant expiresAt) {
        final long maxAge = Math.max(0L, expiresAt.getEpochSecond() - Instant.now(clock).getEpochSecond());
        return COOKIE_NAME + '=' + token
                + "; Max-Age=" + maxAge
                + "; Path=/; HttpOnly; SameSite=" + configuration.sameSite()
                + (configuration.secureCookies() ? "; Secure" : "");
    }

    String clearingCookie() {
        return COOKIE_NAME + "=; Max-Age=0; Path=/; HttpOnly; SameSite=" + configuration.sameSite()
                + (configuration.secureCookies() ? "; Secure" : "");
    }

    boolean hasCookie(final HttpExchange exchange) {
        return cookieValue(exchange) != null;
    }

    private String newSessionHandle() {
        final byte[] handleBytes = new byte[16];
        secureRandom.nextBytes(handleBytes);
        final String encoded = hex(handleBytes);
        Arrays.fill(handleBytes, (byte) 0);
        return "bss-" + encoded;
    }

    private static String hex(final byte[] bytes) {
        final char[] chars = new char[bytes.length * 2];
        for (int index = 0; index < bytes.length; index++) {
            final int value = bytes[index] & 0xFF;
            chars[index * 2] = Character.forDigit(value >>> 4, 16);
            chars[index * 2 + 1] = Character.forDigit(value & 0x0F, 16);
        }
        return new String(chars);
    }

    private static boolean hasServerAdmin(final SubjectSession actor) {
        return actor.identityPermissions().contains(IdentityPermission.SERVER_ADMIN);
    }

    private void revokeDigest(final String digest, final StoredSession stored) {
        sessionsLock.lock();
        try {
            sessions.remove(digest);
        } finally {
            sessionsLock.unlock();
        }
        invalidateConflict(stored);
        audit(stored.subjectId(), invalidationOperation(stored), SecurityAdministrationStatus.REJECTED,
                invalidationReason(stored), stored.authenticationMethod());
    }

    private TransportAuthenticationFacade.TransportAuthenticationOutcome restore(final StoredSession stored) {
        if (stored.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE) {
            return authentication.restoreExternalBrowserSession(
                    stored.subjectId(),
                    stored.providerId(),
                    stored.externalBindingId(),
                    stored.expiresAt());
        }
        return authentication.restoreLocalBrowserSession(stored.subjectId(), stored.username(), stored.expiresAt());
    }

    private static SecurityAdministrationOperation logoutOperation(final StoredSession stored) {
        return stored.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE
                ? SecurityAdministrationOperation.EXTERNAL_BROWSER_LOGOUT
                : SecurityAdministrationOperation.LOCAL_BROWSER_LOGOUT;
    }

    private static SecurityAdministrationReason logoutReason(final StoredSession stored) {
        return stored.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE
                ? SecurityAdministrationReason.EXTERNAL_SESSION_REVOKED
                : SecurityAdministrationReason.LOCAL_SESSION_REVOKED;
    }

    private static SecurityAdministrationOperation invalidationOperation(final StoredSession stored) {
        return stored.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE
                ? SecurityAdministrationOperation.EXTERNAL_BROWSER_SESSION_INVALIDATED
                : SecurityAdministrationOperation.LOCAL_BROWSER_SESSION_INVALIDATED;
    }

    private static SecurityAdministrationReason invalidationReason(final StoredSession stored) {
        return stored.authenticationMethod() == AuthenticationMethod.EXTERNAL_EVIDENCE
                ? SecurityAdministrationReason.EXTERNAL_SESSION_INVALIDATED
                : SecurityAdministrationReason.LOCAL_SESSION_INVALIDATED;
    }

    private List<StoredSession> cleanupExpiredLocked(final Instant now) {
        final ArrayList<StoredSession> removed = new ArrayList<>();
        final Iterator<Map.Entry<String, StoredSession>> iterator = sessions.entrySet().iterator();
        while (iterator.hasNext()) {
            final StoredSession session = iterator.next().getValue();
            if (session.revoked() || !now.isBefore(session.expiresAt())) {
                removed.add(session);
                iterator.remove();
            }
        }
        return removed;
    }

    private StoredSession evictOldestLocked() {
        final Iterator<Map.Entry<String, StoredSession>> iterator = sessions.entrySet().iterator();
        if (iterator.hasNext()) {
            final StoredSession removed = iterator.next().getValue();
            iterator.remove();
            return removed;
        }
        return null;
    }

    private void invalidateConflict(final StoredSession stored) {
        if (stored != null) {
            final SearchBrowserBinding binding = new SearchBrowserBinding(
                    stored.sessionId(), stored.subjectId(), stored.expiresAt());
            if (conflictAuthority != null) {
                conflictAuthority.invalidate(binding);
            }
            cacheInvalidator.get().accept(binding);
        }
    }

    private static String cookieValue(final HttpExchange exchange) {
        final List<String> values = exchange.getRequestHeaders().get("Cookie");
        if (values == null) {
            return null;
        }
        for (final String value : values) {
            if (value == null) {
                continue;
            }
            final String[] cookies = value.split(";");
            for (final String cookie : cookies) {
                final String trimmed = cookie.trim();
                final String prefix = COOKIE_NAME + '=';
                if (trimmed.startsWith(prefix)) {
                    final String token = trimmed.substring(prefix.length());
                    if (!token.isBlank() && token.length() <= 128 && tokenChars(token)) {
                        return token;
                    }
                    return null;
                }
            }
        }
        return null;
    }

    private static boolean tokenChars(final String token) {
        for (int index = 0; index < token.length(); index++) {
            final char ch = token.charAt(index);
            final boolean alpha = (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
            final boolean digit = ch >= '0' && ch <= '9';
            if (!alpha && !digit && ch != '-' && ch != '_') {
                return false;
            }
        }
        return true;
    }

    private static boolean unsafeMethod(final HttpExchange exchange) {
        final String method = exchange.getRequestMethod();
        return !"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method) && !"OPTIONS".equalsIgnoreCase(method);
    }

    private static boolean sameOrigin(final HttpExchange exchange) {
        final String fetchSite = exchange.getRequestHeaders().getFirst("Sec-Fetch-Site");
        if ("same-origin".equalsIgnoreCase(fetchSite)) {
            return true;
        }
        final String origin = exchange.getRequestHeaders().getFirst("Origin");
        if (origin == null || origin.isBlank()) {
            return false;
        }
        final String host = exchange.getRequestHeaders().getFirst("Host");
        try {
            final URI uri = new URI(origin);
            final String authority = uri.getRawAuthority();
            if (authority == null) {
                return false;
            }
            if (host != null && !host.isBlank()) {
                return authority.equalsIgnoreCase(host.trim()) || loopbackEquivalent(authority, host.trim());
            }
            final InetSocketAddress localAddress = exchange.getLocalAddress();
            return localAddress != null
                    && (authority.equalsIgnoreCase(
                            localAddress.getAddress().getHostAddress() + ':' + localAddress.getPort())
                            || loopbackEquivalent(
                                    authority,
                                    localAddress.getAddress().getHostAddress() + ':' + localAddress.getPort()));
        } catch (final URISyntaxException exception) {
            return false;
        }
    }

    private static boolean loopbackEquivalent(final String leftAuthority, final String rightAuthority) {
        try {
            final URI left = new URI("http://" + leftAuthority);
            final URI right = new URI("http://" + rightAuthority);
            return left.getPort() == right.getPort()
                    && isLoopbackHost(left.getHost())
                    && isLoopbackHost(right.getHost());
        } catch (final URISyntaxException exception) {
            return false;
        }
    }

    private static boolean isLoopbackHost(final String host) {
        return LOOPBACK_IPV4.equals(host) || "localhost".equalsIgnoreCase(host) || LOOPBACK_IPV6.equals(host);
    }

    private static String digest(final String token) {
        try {
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            final byte[] bytes = digest.digest(token.getBytes(StandardCharsets.US_ASCII));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        } catch (final NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 digest is unavailable.", exception);
        }
    }

    private void audit(
            final String subjectId,
            final SecurityAdministrationOperation operation,
            final SecurityAdministrationStatus status,
            final SecurityAdministrationReason reason) {
        audit(subjectId, operation, status, reason, AuthenticationMethod.LOCAL_PASSWORD_MFA);
    }

    private void audit(
            final String subjectId,
            final SecurityAdministrationOperation operation,
            final SecurityAdministrationStatus status,
            final SecurityAdministrationReason reason,
            final AuthenticationMethod authenticationMethod) {
        auditSink.record(new SecurityAdministrationAuditEvent(
                Instant.now(clock),
                operation,
                subjectId == null ? "anonymous" : subjectId,
                "browserSession",
                "hidden",
                status,
                reason,
                Map.of("authenticationMethod", authenticationMethod.name())));
    }

    record LocalLoginResult(boolean authenticated, SubjectSession session, String token, Instant expiresAt) {

        static LocalLoginResult authenticated(
                final SubjectSession session,
                final String token,
                final Instant expiresAt) {
            return new LocalLoginResult(true, Objects.requireNonNull(session, "session"),
                    Objects.requireNonNull(token, "token"), Objects.requireNonNull(expiresAt, "expiresAt"));
        }

        static LocalLoginResult failed() {
            return new LocalLoginResult(false, null, null, null);
        }

        @Override
        public String toString() {
            return "LocalLoginResult[authenticated=" + authenticated
                    + ",subjectId=" + (session == null ? "none" : session.subjectId())
                    + ",token=hidden,expiresAt=" + expiresAt + "]";
        }
    }

    record LogoutResult(String clearingCookie) {
    }

    record SessionSummary(
            String sessionId,
            String subjectId,
            String authenticationMethod,
            String providerId,
            Instant issuedAt,
            Instant expiresAt,
            String state) {

        SessionSummary {
            sessionId = validateMachineId(sessionId, "sessionId");
            subjectId = validateMachineId(subjectId, "subjectId");
            Objects.requireNonNull(authenticationMethod, "authenticationMethod");
            providerId = validateMachineId(providerId, "providerId");
            Objects.requireNonNull(issuedAt, "issuedAt");
            Objects.requireNonNull(expiresAt, "expiresAt");
            state = HttpTransportValidation.safeToken(state, "state", 24);
        }
    }

    record SessionInventoryResult(
            SecurityAdministrationStatus status,
            SecurityAdministrationReason reason,
            List<SessionSummary> sessions) {

        SessionInventoryResult {
            status = Objects.requireNonNull(status, "status");
            reason = Objects.requireNonNull(reason, "reason");
            sessions = List.copyOf(sessions);
        }
    }

    record SessionMutationResult(
            SecurityAdministrationStatus status,
            SecurityAdministrationReason reason,
            int affectedCount) {

        SessionMutationResult {
            status = Objects.requireNonNull(status, "status");
            reason = Objects.requireNonNull(reason, "reason");
            if (affectedCount < 0) {
                throw new IllegalArgumentException("affectedCount must not be negative.");
            }
        }
    }

    private record StoredSession(
            String sessionId,
            String subjectId,
            String username,
            AuthenticationMethod authenticationMethod,
            String providerId,
            String externalBindingId,
            Instant issuedAt,
            Instant expiresAt,
            boolean revoked) {

        StoredSession {
            sessionId = validateMachineId(sessionId, "sessionId");
            Objects.requireNonNull(subjectId, "subjectId");
            Objects.requireNonNull(username, "username");
            Objects.requireNonNull(authenticationMethod, "authenticationMethod");
            Objects.requireNonNull(providerId, "providerId");
            if (authenticationMethod == AuthenticationMethod.EXTERNAL_EVIDENCE) {
                externalBindingId = validateMachineId(externalBindingId, "externalBindingId");
            } else if (externalBindingId != null) {
                throw new IllegalArgumentException("Local browser sessions must not carry an external binding id.");
            }
            Objects.requireNonNull(issuedAt, "issuedAt");
            Objects.requireNonNull(expiresAt, "expiresAt");
        }

        StoredSession withRevoked() {
            return new StoredSession(
                    sessionId,
                    subjectId,
                    username,
                    authenticationMethod,
                    providerId,
                    externalBindingId,
                    issuedAt,
                    expiresAt,
                    true);
        }

        SessionSummary summary() {
            return new SessionSummary(
                    sessionId,
                    subjectId,
                    authenticationMethod.name(),
                    providerId,
                    issuedAt,
                    expiresAt,
                    "ACTIVE");
        }
    }

    private static String validateMachineId(final String value, final String name) {
        if (value == null || value.isBlank() || value.length() > 64) {
            throw new IllegalArgumentException(name + " must be a bounded machine identifier.");
        }
        final char first = value.charAt(0);
        if (!machineIdFirst(first)) {
            throw new IllegalArgumentException(name + " must be a bounded machine identifier.");
        }
        for (int index = 1; index < value.length(); index++) {
            if (!machineIdCharacter(value.charAt(index))) {
                throw new IllegalArgumentException(name + " must be a bounded machine identifier.");
            }
        }
        return value;
    }

    private static boolean machineIdFirst(final char character) {
        return (character >= 'a' && character <= 'z') || (character >= 'A' && character <= 'Z');
    }

    private static boolean machineIdCharacter(final char character) {
        return machineIdFirst(character) || (character >= '0' && character <= '9') || character == '-';
    }
}

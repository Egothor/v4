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

package org.egothor.server.internal.authorization;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.locks.ReentrantLock;
import org.egothor.server.internal.catalog.CatalogIndexRecord;
import org.egothor.server.internal.identity.SubjectSession;

/**
 * Bounded, process-local Chinese Wall reservation authority for browser search sessions.
 *
 * <p>One instance must be shared by direct and federated read paths. Candidates must already have
 * passed independent T7 policy and operation checks. The authority atomically selects a whole
 * candidate set and reserves every newly chosen conflict group before any protected data-plane
 * access, including searches returning no hits. Competing groups in one previously unassigned class
 * cause that class to be omitted. An existing assignment never changes or gets evicted because of
 * pressure. The lock is never held while searching or materializing documents. A live-session
 * validator is called while the authority lock is held, so its implementation must not acquire the
 * authority lock while holding its own lock. The authority and its bounded state are owned by one
 * server runtime and are discarded on restart.</p>
 */
public final class SearchConflictAuthority {

    /** Maximum browser sessions retaining conflict assignments in the default server assembly. */
    public static final int DEFAULT_MAX_BINDINGS = 4_096;

    private static final int MAX_CLASSES_PER_BINDING = 64;
    private final int maximumBindings;
    private final ReentrantLock lock = new ReentrantLock();
    @SuppressWarnings("PMD.UseConcurrentHashMap") // Every compound reservation is guarded by lock.
    private final Map<String, AssignmentState> assignments = new HashMap<>();

    /**
     * Creates a bounded authority.
     *
     * @param maximumBindings maximum simultaneous browser bindings retaining assignments
     */
    public SearchConflictAuthority(final int maximumBindings) {
        if (maximumBindings < 1 || maximumBindings > DEFAULT_MAX_BINDINGS) {
            throw new IllegalArgumentException("maximumBindings is outside the supported range.");
        }
        this.maximumBindings = maximumBindings;
    }

    /**
     * Atomically selects independently authorized targets and reserves their conflict groups.
     *
     * <p>When {@code binding} is null, only targets without a conflict policy may be selected.
     * A non-null invalid or expired binding rejects the entire selection. Capacity exhaustion
     * rejects protected targets without evicting any existing assignment. Callers must treat an
     * unavailable validator as an invalid binding, not as permission to proceed.</p>
     *
     * @param binding verified browser-session identity, or null for a non-browser caller
     * @param candidates distinct, independently authorized targets in stable source order
     * @param now deterministic decision time
     * @param validator live browser-session validator
     * @return immutable selected target identifiers and authority status
     */
    public Selection selectAndReserve(
            final SearchBrowserBinding binding,
            final List<Candidate> candidates,
            final Instant now,
            final BindingValidator validator) {
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(validator, "validator");
        if (candidates.size() > 64) {
            throw new IllegalArgumentException("Too many conflict candidates.");
        }
        final Set<String> seen = new HashSet<>();
        for (final Candidate candidate : candidates) {
            Objects.requireNonNull(candidate, "candidate");
            if (!seen.add(candidate.targetId())) {
                throw new IllegalArgumentException("Duplicate conflict target.");
            }
        }
        if (binding == null) {
            return new Selection(unprotected(candidates), false);
        }
        lock.lock();
        try {
            if (!now.isBefore(binding.expiresAt()) || !validator.isLive(binding, now)) {
                return new Selection(List.of(), true);
            }
            final AssignmentState prior = assignments.get(binding.handle());
            if (prior != null && (!prior.subjectId().equals(binding.subjectId())
                    || !prior.expiresAt().equals(binding.expiresAt()))) {
                return new Selection(List.of(), true);
            }
            final Map<String, String> chosen = prior == null
                    ? new LinkedHashMap<>() : new LinkedHashMap<>(prior.groups());
            final Set<String> ambiguous = new HashSet<>();
            for (final Candidate candidate : candidates) {
                if (!candidate.protectedTarget()) {
                    continue;
                }
                final String conflictClass = candidate.conflictClass();
                if (prior != null && prior.groups().containsKey(conflictClass)) {
                    continue;
                }
                final String earlier = chosen.putIfAbsent(conflictClass, candidate.conflictGroup());
                if (earlier != null && !earlier.equals(candidate.conflictGroup())) {
                    ambiguous.add(conflictClass);
                }
            }
            for (final String conflictClass : ambiguous) {
                chosen.remove(conflictClass);
            }
            final ArrayList<String> selected = new ArrayList<>(candidates.size());
            boolean newProtectedAssignment = false;
            for (final Candidate candidate : candidates) {
                if (!candidate.protectedTarget()) {
                    selected.add(candidate.targetId());
                } else if (!ambiguous.contains(candidate.conflictClass())
                        && candidate.conflictGroup().equals(chosen.get(candidate.conflictClass()))) {
                    selected.add(candidate.targetId());
                    newProtectedAssignment |= prior == null
                            || !prior.groups().containsKey(candidate.conflictClass());
                }
            }
            if (newProtectedAssignment) {
                if (chosen.size() > MAX_CLASSES_PER_BINDING) {
                    return new Selection(unprotected(candidates), true);
                }
                purgeExpiredLocked(now);
                if (prior == null && assignments.size() >= maximumBindings) {
                    return new Selection(unprotected(candidates), true);
                }
                assignments.put(binding.handle(), new AssignmentState(
                        binding.subjectId(), binding.expiresAt(), Map.copyOf(chosen),
                        prior == null ? 1L : Math.addExact(prior.revision(), 1L)));
            }
            return new Selection(List.copyOf(selected), false);
        } finally {
            lock.unlock();
        }
    }

    /**
     * Forgets a revoked, logged-out, evicted, or expired browser binding.
     *
     * @param binding former browser binding
     */
    public void invalidate(final SearchBrowserBinding binding) {
        Objects.requireNonNull(binding, "binding");
        lock.lock();
        try {
            final AssignmentState prior = assignments.get(binding.handle());
            if (prior != null && prior.subjectId().equals(binding.subjectId())
                    && prior.expiresAt().equals(binding.expiresAt())) {
                assignments.remove(binding.handle());
            }
        } finally {
            lock.unlock();
        }
    }

    /**
     * Reads current assignments without making a reservation.
     *
     * <p>Use this for control-plane visibility checks; it never grants first access. A false
     * {@code bindingValid} means the caller must not use the assignments for protected access.
     * The returned map is immutable and detached from authority state.</p>
     *
     * @param binding internal browser binding, or null for a non-browser caller
     * @param now deterministic decision time
     * @param validator live browser-session validator
     * @return immutable assignment snapshot and its per-binding revision
     */
    public Snapshot snapshot(
            final SearchBrowserBinding binding,
            final Instant now,
            final BindingValidator validator) {
        Objects.requireNonNull(now, "now");
        Objects.requireNonNull(validator, "validator");
        if (binding == null) {
            return new Snapshot(false, 0L, Map.of());
        }
        lock.lock();
        try {
            if (!now.isBefore(binding.expiresAt()) || !validator.isLive(binding, now)) {
                return new Snapshot(false, 0L, Map.of());
            }
            final AssignmentState state = assignments.get(binding.handle());
            if (state == null) {
                return new Snapshot(true, 0L, Map.of());
            }
            if (!state.subjectId().equals(binding.subjectId())
                    || !state.expiresAt().equals(binding.expiresAt())) {
                return new Snapshot(false, 0L, Map.of());
            }
            return new Snapshot(true, state.revision(), state.groups());
        } finally {
            lock.unlock();
        }
    }

    /**
     * Issues an unforgeable execution proof for an already reserved physical target.
     *
     * <p>The proof is detached from the authority lock and holds no index resource. Its validity
     * is rechecked at the actual mutation boundary against current catalog policy and live browser
     * assignment. An unprotected target receives a subject- and incarnation-bound proof without a
     * browser assignment, so a later policy flip or same-ID replacement cannot reuse the grant.</p>
     *
     * @param binding live browser binding that owns the existing assignment, or {@code null}
     *                for an unprotected target
     * @param record current physical catalog record
     * @param session authenticated subject for this physical operation
     * @param now decision time
     * @param validator live binding validator
     * @param sessionValidator current identity/session authority validator
     * @return the proof, or {@code null} if a required assignment does not match
     */
    public PhysicalExecutionPermit physicalExecutionPermit(
            final SearchBrowserBinding binding,
            final CatalogIndexRecord record,
            final SubjectSession session,
            final Instant now,
            final BindingValidator validator,
            final SessionValidator sessionValidator) {
        Objects.requireNonNull(record, "record");
        Objects.requireNonNull(session, "session");
        Objects.requireNonNull(sessionValidator, "sessionValidator");
        if (!sessionValidator.isCurrent(session, now)) {
            return null;
        }
        final ConflictPolicy policy = record.security().authorization().conflictPolicy();
        if (!policy.enabled()) {
            if (binding != null && (!binding.subjectId().equals(session.subjectId())
                    || !snapshot(binding, now, validator).bindingValid())) {
                return null;
            }
            return new PhysicalExecutionPermit(this, binding, session.subjectId(), record.indexId(),
                    record.incarnationId(), null, null, validator, sessionValidator);
        }
        if (binding == null || !binding.subjectId().equals(session.subjectId())) {
            return null;
        }
        final Snapshot current = snapshot(binding, now, validator);
        if (!current.bindingValid()
                || !policy.conflictGroup().equals(current.groups().get(policy.conflictClass()))) {
            return null;
        }
        return new PhysicalExecutionPermit(this, binding, session.subjectId(), record.indexId(),
                record.incarnationId(),
                policy.conflictClass(), policy.conflictGroup(), validator, sessionValidator);
    }

    /**
     * Capability bound to one live browser assignment and one physical incarnation.
     *
     * <p>Only {@link SearchConflictAuthority} creates instances. A proof is non-persistent and
     * cannot outlive the browser session or the current conflict policy. Callers must validate it
     * against the current catalog record immediately before a protected physical operation.</p>
     */
    public static final class PhysicalExecutionPermit {

        private final SearchConflictAuthority owner;
        private final SearchBrowserBinding binding;
        private final String subjectId;
        private final String indexId;
        private final String incarnationId;
        private final String conflictClass;
        private final String conflictGroup;
        private final BindingValidator validator;
        private final SessionValidator sessionValidator;

        private PhysicalExecutionPermit(
                final SearchConflictAuthority owner,
                final SearchBrowserBinding binding,
                final String subjectId,
                final String indexId,
                final String incarnationId,
                final String conflictClass,
                final String conflictGroup,
                final BindingValidator validator,
                final SessionValidator sessionValidator) {
            this.owner = owner;
            this.binding = binding;
            this.subjectId = subjectId;
            this.indexId = indexId;
            this.incarnationId = incarnationId;
            this.conflictClass = conflictClass;
            this.conflictGroup = conflictGroup;
            this.validator = validator;
            this.sessionValidator = sessionValidator;
        }

        /**
         * Rechecks this proof against a current physical record and live session.
         *
         * @param record current catalog record under the operation's index lease
         * @param session current authenticated subject
         * @param now authorization time
         * @return whether the exact incarnation and conflict assignment still match
         */
        public boolean validFor(
                final CatalogIndexRecord record,
                final SubjectSession session,
                final Instant now) {
            Objects.requireNonNull(record, "record");
            Objects.requireNonNull(session, "session");
            Objects.requireNonNull(now, "now");
            if (!subjectId.equals(session.subjectId())
                    || !indexId.equals(record.indexId())
                    || !incarnationId.equals(record.incarnationId())
                    || !sessionValidator.isCurrent(session, now)) {
                return false;
            }
            final ConflictPolicy policy = record.security().authorization().conflictPolicy();
            if (conflictClass == null) {
                return !policy.enabled() && (binding == null
                        || owner.snapshot(binding, now, validator).bindingValid());
            }
            if (binding == null) {
                return false;
            }
            if (!policy.enabled() || !conflictClass.equals(policy.conflictClass())
                    || !conflictGroup.equals(policy.conflictGroup())) {
                return false;
            }
            final Snapshot current = owner.snapshot(binding, now, validator);
            return current.bindingValid()
                    && conflictGroup.equals(current.groups().get(conflictClass));
        }
    }

    private static List<String> unprotected(final List<Candidate> candidates) {
        final ArrayList<String> selected = new ArrayList<>(candidates.size());
        for (final Candidate candidate : candidates) {
            if (!candidate.protectedTarget()) {
                selected.add(candidate.targetId());
            }
        }
        return List.copyOf(selected);
    }

    private void purgeExpiredLocked(final Instant now) {
        final Iterator<Map.Entry<String, AssignmentState>> iterator = assignments.entrySet().iterator();
        while (iterator.hasNext()) {
            final Map.Entry<String, AssignmentState> entry = iterator.next();
            if (!now.isBefore(entry.getValue().expiresAt())) {
                iterator.remove();
            }
        }
    }

    /**
     * One independently authorized candidate, with optional conflict policy.
     *
     * @param targetId internal target identifier
     * @param conflictClass conflict class, or null for an unprotected target
     * @param conflictGroup group within the class, or null for an unprotected target
     */
    public record Candidate(String targetId, String conflictClass, String conflictGroup) {

        /** Creates a validated candidate. */
        public Candidate {
            targetId = requireReference(targetId, "targetId");
            if ((conflictClass == null) != (conflictGroup == null)) {
                throw new IllegalArgumentException("Conflict class and group must both be present.");
            }
            if (conflictClass != null) {
                conflictClass = requireReference(conflictClass, "conflictClass");
                conflictGroup = requireReference(conflictGroup, "conflictGroup");
            }
        }

        /**
         * Reports whether this candidate has an active conflict policy.
         *
         * @return true for a conflict-protected target
         */
        public boolean protectedTarget() {
            return conflictClass != null;
        }
    }

    /**
     * Immutable result of one atomic selection and reservation.
     *
     * @param targetIds selected internal identifiers in candidate order
     * @param authorityDenied whether an invalid binding or capacity prevented protected access
     */
    public record Selection(List<String> targetIds, boolean authorityDenied) {

        /** Creates a defensive immutable result. */
        public Selection {
            targetIds = List.copyOf(Objects.requireNonNull(targetIds, "targetIds"));
        }
    }

    /**
     * Detached read-only state of one browser binding.
     *
     * @param bindingValid whether the exact browser binding is live
     * @param revision monotonic revision of this binding's assignments, or zero before first access
     * @param groups immutable conflict-class to group assignments
     */
    public record Snapshot(boolean bindingValid, long revision, Map<String, String> groups) {

        /** Creates a defensive immutable snapshot. */
        public Snapshot {
            if (revision < 0L) {
                throw new IllegalArgumentException("revision must not be negative.");
            }
            groups = Map.copyOf(Objects.requireNonNull(groups, "groups"));
        }
    }

    /** Live browser-session check supplied by its owning store. */
    @FunctionalInterface
    public interface BindingValidator {

        /**
         * Checks the exact binding against the live store.
         *
         * @param binding claimed internal binding
         * @param now current decision time
         * @return true only if the binding remains live for the same subject and expiry
         */
        boolean isLive(SearchBrowserBinding binding, Instant now);
    }

    /** Current identity and session-authority check supplied by the owning server runtime. */
    @FunctionalInterface
    public interface SessionValidator {

        /**
         * Checks that an authenticated subject still has its original effective authority.
         *
         * @param session original authenticated subject
         * @param now current decision time
         * @return true only when the session remains current
         */
        boolean isCurrent(SubjectSession session, Instant now);
    }

    private static String requireReference(final String value, final String name) {
        Objects.requireNonNull(value, name);
        if (value.isBlank() || value.length() > 128) {
            throw new IllegalArgumentException(name + " is invalid.");
        }
        return value;
    }

    private record AssignmentState(String subjectId, Instant expiresAt, Map<String, String> groups, long revision) {
    }
}

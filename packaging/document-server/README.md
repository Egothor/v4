# EGOTHOR Document-Server Container

This package defines the separate `egothor-document-server` container used by the Kappa
document-server-enabled deployment skeleton. It packages only the `egothor-document-server`
application distribution and runs it as its own process, separate from `egothor-server`.

The container expects an operator-supplied Java properties file at
`/etc/egothor/document-server.properties`. The K11m1 compose skeleton mounts an example
configuration from `packaging/deployments/document-server.properties.example`, a document-server
source storage volume, a document-server audit volume, and a shared public verification-material
handoff volume. The example contains no secrets, private signing keys, bearer values, or local
machine-specific paths.

The shared handoff volume contains only the backend-exported public verification descriptor used by
the document server to verify short-lived document-server tokens. It does not contain backend
private signing keys, backend source indexes, document-server source storage, or document-server
audit files.

This package remains part of the document-server-enabled deployment path. K11m2 wires the
verification-material handoff and document-server token helper, K11m3 adds the deployment helper
that stores documentation through source-key routes before invoking the backend index-from-source
route, K11m4 adds read-only backend search result-card verification for already-indexed
document-server-backed hits, and K11m5 documents local demo cleanup/reset and runbook coverage.
Named-volume reset for the document-server source store, document-server audit log, and shared
public verification descriptor is an explicit demo operator action documented in
`packaging/deployments/README.md`; it destroys local demo audit history and is not production audit
retention, backup/restore, archive/restore, or disaster-recovery support. K11m6 adds the isolated
Podman-first smoke helper `packaging/deployments/document-server-demo-smoke.mjs`, which starts the
document-server-enabled compose profile, verifies readiness, runs token issuance, stores and indexes
documentation through the document server, verifies backend result-card search behavior, and
optionally checks gateway UI HTTP availability. The smoke is not part of ordinary Gradle `test` or
`check`, and Docker Compose is only a secondary explicit fallback. This package is not production
qualification, release readiness, compliance evidence, benchmark evidence, p95/p99 evidence, true
cold-cache evidence, capacity planning, or authorization-completeness evidence.

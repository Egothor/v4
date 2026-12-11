# Harden a single-node deployment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

This guide describes a defensible *deployment pattern*, not a certification, accreditation, compliance finding, FIPS validation, capacity qualification, or disaster-recovery result. EGOTHOR's code enforces the described application decisions only when the corresponding profile and configuration are active. The site operator owns host isolation, certificates, trusted time, backup custody, retention, and independent assurance.

## Place each process and store

Run the backend and document server as dedicated unprivileged service identities. Keep the backend HTTP listener reachable only from the trusted gateway or reverse proxy. The container profile binds the backend to an internal container network; the host-local standalone pattern can bind it to loopback. Do not publish backend port `8080` or the document-server source routes to untrusted clients. Mount configuration read-only, state and audit writable only to their owning service, and share only the **public** verification descriptor between backend and document server. The backend's private signing key and ZeroEcho keyring must not be mounted into the document server or gateway.

```mermaid
flowchart LR
    Browser[Browser and API client] -->|HTTPS/mTLS| Proxy[Trusted reverse proxy]
    Proxy -->|bounded HTTP, stripped identity headers| Backend[EGOTHOR backend]
    Backend --> Index[(Index and catalog state)]
    Backend --> Audit[(Backend audit)]
    Backend -->|internal scoped source request| DS[Document server]
    DS --> Source[(Sealed source state)]
    DS --> DSAudit[(Source disclosure audit)]
    Backend -->|public verification descriptor| DS
    Custody[Secret manager / operator custody] --> Backend
```

*Figure 1 — A single-node trust layout.* TLS and certificate validation terminate at the operator-managed proxy. The backend decides index access; the document server decides source-object access. The drawing omits storage encryption, host-level controls, and backup replicas, which need a site-specific design.

Separate configuration, catalog, indexes, identity, pipeline registry, backend audit, document-store catalog/segments, source audit, operational logs, and provider-owned key state by ownership and backup policy. The example container runs as UID/GID `10001:10001` with a read-only root filesystem and writable named state/log volumes. A host layout may use `/srv/egothor` for state and `/var/log/egothor` for logs, but never assume that a path in an example is a portable identity or a complete confinement policy.

## Configure the trusted-proxy mTLS receiver

EGOTHOR receives normalized certificate evidence; it does not terminate TLS/mTLS, validate certificate chains, perform revocation checks, or manage a client CA. The proxy must validate the client certificate, apply the operator's revocation policy, discard all incoming `X-Egothor-Client-Cert-*` headers, and then set **only** the canonical evidence headers for a successfully verified client:

```text
X-Egothor-Client-Cert-Verified: SUCCESS
X-Egothor-Client-Cert-Fingerprint-Sha256: <64 hexadecimal SHA-256 characters>
```

Optional bounded supporting headers are `X-Egothor-Client-Cert-Subject` and `-Issuer` (visible ASCII, 1–256 characters) and `-Serial` (visible ASCII, 1–128 characters). Raw PEM forwarding is not the receiving contract. Duplicate, blank, malformed, overlong, or failed-verification evidence is denied. An unknown fingerprint without an explicit external-identity binding is denied; the backend does not create an account merely because a certificate was valid at the proxy.

Enable `trustedProxy.enabled=true` only with an explicit `trustedProxy.trustedSources` list of literal IPs, `loopback`, or narrow CIDR ranges. The parser rejects IPv4 ranges broader than `/24` and IPv6 ranges broader than `/64`; these minima are syntactic safeguards, not proof that an entire `/24` is appropriate for a specific site. Restrict the backend port at the network layer too. Configure `trustedProxy.externalProviderId` to the reviewed provider descriptor, such as `trusted-proxy-mtls`, and bind each accepted fingerprint to an intended local subject. Test a valid bound certificate, an unbound certificate, a failed proxy verification, a forged client header, and a direct connection attempt. The repository's NGINX mTLS example is a configuration aid, not a substitute for these tests.

## Keep secrets and audit distinct

Bootstrap uses a caller-held API-key suffix and a separately held `EGOTHOR_ZEROECHO_KEYRING_PASSWORD`. The keyring password must be available on every startup of that state; losing it prevents opening the encrypted provider state. Preserve the keyring with its lock and nonce sidecars as one custody set. Do not bake passwords, API keys, TOTP seeds, provider metadata, private certificates, or document-server signing material into a container image, properties file, browser asset, or ticket. Backend verification export contains public material only.

Operational logs are bounded, rotated runtime diagnostics. Backend audit is a separate canonical JSONL hash-chain record; document-server source disclosure audit is another store. A local hash chain is tamper-evident under its assumptions but is not WORM storage or external attestation. Set retention, external archive/SIEM transfer, access review, and protected time source under site policy. Never use raw queries, source text, metadata values, tokens, private paths, or certificate material as routine log fields. Audit failure under a strict policy must not be reported as a successful protected disclosure.

The [logging and audit retention guide](logging-and-audit-retention.md) lists configuration defaults and the distinct storage boundaries for each trail.

## Offline and recovery preparation

For disconnected environments, use the [air-gapped installation guide](air-gapped-deployment.md) to prepare and verify the distribution, provision the runtime and provider material, and rehearse startup without network access.

A coherent backup plan must cover server configuration, product catalog, index-local settings and persistent roots, identity repository, pipeline registry, backend audit segments and chain state, document-store catalog and payload segments, source-disclosure audit, ZeroEcho/provider key material and sidecars, and proxy certificates/trust configuration. An index backup without the required key provider can be unusable. A copied live directory may span manifest generations; stop writes or use a validated coherent snapshot method. Restore to an isolated non-production environment, reopen the index, verify a known synthetic query, source access, index labels/denials, audit continuity, and proxy trust. The current functional smoke did **not** execute this restore drill; no built-in backup/export/import service or universal recovery point is claimed.

Use the [state and key-custody recovery guide](backup-key-custody.md) for standalone recovery and the [five-volume procedure](../document-store/backup-and-restore.md#the-five-volume-compose-recovery-unit) when restoring the source-enabled deployment.

FIPS-oriented posture would require a separately selected and validated cryptographic module, correct configuration, approved procedures, and deployment-specific assessment. The repository's key-reference and provider abstractions do not by themselves establish FIPS validation, HSM/KMS integration, or organizational key-management compliance. Changing term-hash derivation material can change persistent term identity and may require a controlled rebuild; do not rotate it casually without a tested migration plan.

**Evidence trail:** trusted-proxy configuration and tests, container and compose templates, audit implementation, keyring provider, current implementation and reviewed deployment notes. Site-specific certificate, backup, restore, retention, and air-gap procedures still require local verification.

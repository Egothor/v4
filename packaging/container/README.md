# EGOTHOR Container Packaging

This directory contains the Theta Appendix A container packaging example for the first single-node
regulated backend deployment shape. It packages the existing `egothor-server` application
distribution; it does not add direct application TLS/mTLS termination, KMS/HSM runtime support,
backup/export/import, frontend/UI, cluster behavior, production qualification, release readiness,
compliance evidence, FIPS validation, certification, accreditation, or audit attestation.

## Files

- `Containerfile` - multi-stage Java 25 container build.
- `server.properties.example` - production-mode example for the container filesystem layout.
- `reverse-proxy-nginx.example.conf` - nginx-style trusted reverse-proxy boundary example.
- `compose.example.yaml` - local composition example using a same-network-namespace proxy.

## Build

Run the build from the repository root:

```bash
podman build -f packaging/container/Containerfile -t egothor-server:theta-appendix-a .
```

The repository root `.dockerignore` is part of this packaging contract. It keeps `.git`, Gradle
build outputs, local Codex worktree files, generated T19 evidence, and common secret file
extensions out of the image build context.

Air-gapped environments must mirror the Java 25 base images and Gradle dependency cache before
building. Appendix A does not define registry publication, image signing, SBOM, vulnerability scan,
or provenance attestation.

## Runtime User And Volumes

The runtime user is UID/GID `10001:10001`. Application binaries under `/opt/egothor` and
configuration templates under `/etc/egothor` are root-owned. Mount the operator configuration file
at `/etc/egothor/server.properties` as read-only.

Writable volumes:

- `/var/lib/egothor` - server root containing catalog, indexes, audit, identity, pipelines,
  provider-owned bootstrap keyring state, and monitored imports.
- `/var/log/egothor` - bounded JUL operational runtime logs.

The example is compatible with a read-only root filesystem when these volumes and a temporary
filesystem for `/tmp` are available.

## Reverse Proxy

The container example configuration binds to `0.0.0.0:8080` so a separate gateway or reverse-proxy
container can reach the backend over the internal container network. Do not publish backend port
`8080` directly to clients in gateway profiles. Direct host-local bare-metal examples may still bind
to loopback when the reverse proxy reaches the backend on the same host.

`compose.example.yaml` demonstrates a same-network-namespace sidecar pattern. The configuration
also trusts loopback for that pattern, while I24 compose profiles trust the deterministic internal
`10.89.24.0/24` network used by the gateway-to-backend path.

The proxy owns TLS/mTLS termination, certificate validation, certificate lifecycle, revocation
policy, and reload behavior. EGOTHOR only receives canonical trusted-proxy headers from a trusted
direct source. The nginx example overwrites inbound `X-Egothor-Client-Cert-*` headers and does not
forward raw client-controlled certificate evidence.

## Health And Readiness

The image intentionally does not install `curl`, `wget`, or shell helper packages for an internal
container healthcheck. Use platform or proxy-level liveness checks against the existing live route.
Readiness and authenticated administrative checks remain external operator checks because they
depend on deployment credentials and policy.

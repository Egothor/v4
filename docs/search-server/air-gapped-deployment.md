# Install Search Server in an air-gapped environment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--deploy">Deployment</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-cog-outline:</span> Operators</span>
</div>

Use this procedure to prepare a runnable Search Server distribution on a build system, transfer it through an approved offline channel, and start it on a host without access to build repositories or container registries. The verified example uses the standalone Java distribution on Linux. A source-enabled container deployment also requires the gateway and Document Server images, the private service network, and the shared public verification descriptor described in the [deployment architecture](deployment-architecture.md).

## Prepare the transfer on the build side

| Deliverable | Why the receiving environment needs it |
| --- | --- |
| Search Server distribution archive | Contains the launcher and its Java runtime dependencies under `bin/` and `lib/`. Transfer the complete archive. |
| Approved Java 25 runtime for the target OS and architecture | Runs the packaged Java application. The archive does not bundle the JVM. |
| Reviewed service configuration and operating-system dependencies | Define the listener, state root, log directory, reverse proxy, and optional local provider services. Package proxy and provider binaries separately if the selected topology uses them. |
| Authenticated artifact inventory | Lets the recipient identify the intended archive and check its contents against an independently trusted manifest. |

Use an approved, prebuilt archive or build it on the connected build system. The following example copies the `distTar` output and includes the disposable acceptance script. Use the actual archive name produced by your build. A distribution's Gradle filename can differ from the product version displayed in this manual.

```bash
set -euo pipefail
./gradlew --no-daemon :egothor-server:distTar
mkdir -p build
bundle=$(mktemp -d "$PWD/build/airgap-transfer.XXXXXX")
install -m 0644 egothor-server/build/distributions/egothor-server-0.1.0.tar \
  "$bundle/search-server.tar"
install -m 0644 docs/search-server/examples/check-air-gapped-start.sh \
  "$bundle/check-air-gapped-start.sh"
(cd "$bundle" && sha256sum search-server.tar check-air-gapped-start.sh > SHA256SUMS)
printf 'Transfer bundle: %s\n' "$bundle"
```

Record the artifact origin and versions for the approved transfer. Authenticate the manifest through the site's trusted channel, for example by verifying the supplier signature before the files enter the isolated environment. A checksum copied beside an archive detects changed bytes only relative to the manifest supplied. Transfer the approved Java runtime, platform packages, and their verification material under the same intake policy. Keep build and test outputs in their designated channels. Provision passwords, keys, and private certificates separately on the receiving side.

## Verify and install on the isolated host

As an authorized operator, verify the approved manifest before unpacking. The example uses an existing `/approved/egothor-transfer` directory and creates a new install directory under an operator-owned parent. Adapt both paths to the site. Keep the executable distribution writable only by the installation owner.

```bash
transfer=/approved/egothor-transfer
install_dir=/opt/egothor-distributions/search-server
(cd "$transfer" && sha256sum -c SHA256SUMS) &&
  mkdir "$install_dir" &&
  tar -xf "$transfer/search-server.tar" -C "$install_dir"
```

`sha256sum` must report `OK` for every file. An error stops the install chain. Request the approved copy again if the archive does not match the manifest. An existing install directory also stops this command. Use a new directory so extraction cannot overwrite the running distribution.

The archive expands under its own top-level directory. For the archive shown here, set the service command to `$install_dir/egothor-server-0.1.0/bin/egothor-server` and set `JAVA_HOME` in the service environment to the approved Java 25 installation. Create separate service-owned state and log directories. Keep properties read-only to the service account. Initialize a fresh state root once using the [bootstrap command](administration.md#bootstrap-is-a-one-time-cli-operation), then use the [standalone restart procedure](standalone-restart.md#bootstrap-and-start) to start and reopen it with the same keyring password. A restored state root must reopen with its matching provider material. Use the host's approved time source so certificate checks, TOTP, token lifetimes, and audit timestamps share reliable time.

## Run a network-disabled acceptance check

The [acceptance script](examples/check-air-gapped-start.sh) creates an empty state root inside a disposable container, boots the unpacked distribution and checks HTTP readiness on its private loopback. It reads the local audit with the fixture credential, shuts down, restarts with the same state and credential, then verifies audit readback again. The fixture discards its temporary state when the container exits.

Load an approved Java 25 JRE image in advance if this host uses Podman and the image is absent. Substitute the approved local image reference for the Temurin image shown. In the rootless Podman command below, `keep-id` maps the invoking operator to UID and GID `10001` inside the container. This allows read-only access to the operator's private rehearsal directory. On SELinux systems the `:Z` suffix labels that directory for the container. Use a dedicated rehearsal copy where relabeling is permitted.

```bash
podman run --rm --pull=never --network none \
  --userns=keep-id:uid=10001,gid=10001 --user 10001:10001 \
  -v "$transfer:/bundle:ro,Z" --entrypoint /bin/bash \
  docker.io/library/eclipse-temurin:25-jre /bundle/check-air-gapped-start.sh
```

Observed output with the newly built archive:

```text
bootstrap=completed
initialReadiness=READY
restartReadiness=READY
postRestartAuthenticatedAudit=VALID
```

The acceptance run verifies local bootstrap, startup, restart, and authenticated audit readback without a routable network interface. In the actual deployment, test the [authorized search and denial paths](multi-subject-policy-witness.md) and complete the [deployment acceptance sequence](acceptance-and-assurance.md) with the site's approved network, certificates, and storage. A failed runtime or provider initialization must be diagnosed against the configured JRE, artifact inventory, state root, and provider custody before the service is exposed.

## Keep the deployment operable offline

- **Local identity and certificates.** Provision approved CA trust, certificates, revocation data and certificate validation at the managed reverse proxy. External OIDC or SAML sign-in requires a provider and proxy reachable inside the approved trust boundary. Follow the [external sign-in acceptance procedure](external-provider-acceptance.md) for a configured provider.
- **Source-enabled assembly.** Preload every required runtime image and use an internal container network. Verify backend-to-Document Server communication, public descriptor readiness and result-card materialization using the [source-enabled deployment guide](deployment.md). The default smoke helper can build images, so inspect its [planning output](deployment.md#preview-before-starting) before using it on a disconnected host.
- **Audit and recovery.** Keep rotated operational logs, backend audit segments and chain state, and the source-disclosure trail under their respective retention and access policies. Rehearse an isolated restore with the matching key and configuration custody. Use [logging and audit retention](logging-and-audit-retention.md) and [source-store recovery](../document-store/backup-and-restore.md).
- **Maintenance.** Bring approved JRE, provider, service, and proxy updates through the same transfer process. Qualify changes to certificates and key material before activating them. Changes to term-hash derivation material can affect index compatibility. Review the [compatibility guide](../kernel/compatibility-and-upgrade.md) before changing an existing index profile.

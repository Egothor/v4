# Application cooperation and deployment

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--architecture">Architecture</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-rocket-launch-outline:</span> Deployers</span>
</div>

This architecture reference maps the source-enabled single-node assembly in `packaging/deployments/egothor-v4-document-server.compose.yaml`. Use it to decide which HTTP interfaces to expose, where files are mounted, and which service owns each authorization decision. The [deployment procedure](deployment.md) provides the installation and startup steps.

The two views use selected ArchiMate 3.2 elements and relationships. The application view describes who provides and consumes each interface. The technology view describes where software and configuration run. The [architecture map](../architecture-map.md) provides the wider product orientation, including the embeddable library.

## Application cooperation

<figure markdown="span">
  [![Four application components. The same-origin gateway interface serves the Web Client, the Search Server REST interface serves the gateway, and the internal source interface serves Search Server.](../assets/images/archimate-application-cooperation.svg)](../assets/images/archimate-application-cooperation.svg)
  <figcaption>Application cooperation for the source-enabled profile. Open arrows point from a provider’s interface to its consumer. The corresponding HTTP request starts at the consumer.</figcaption>
</figure>

Nested interface boxes identify the HTTP entry points exposed by their enclosing application components. The browser runs the Web Client component after loading its static assets from the gateway. The gateway also proxies browser calls under `/v1/` to Search Server.

| Provider and interface | Service delivered to the consumer | Decision made at this boundary |
| --- | --- | --- |
| Gateway · same-origin HTTP | Static application delivery and API forwarding to the Web Client. | The gateway selects a route. Search authorization remains with Search Server. |
| Search Server · search and administration API | Search, index administration, and source-token issuance behind `/v1/`. The gateway forwards the requests. | Search Server validates backend credentials and applies index policy. Issuing a scoped source token and permitting a mutation of the target index are distinct decisions. |
| Document Server · internal source interface | Search Server calls source-to-index and result-card materialization endpoints under `/v1/documents/source-key/`. | Document Server validates scoped source authority and evaluates its source-object policy before releasing evidence. |

The browser uses Search Server results through the gateway. In source-backed search, Search Server can request a result-card projection from Document Server. The gateway's `/v1/` proxy points to Search Server only. The direct source-key API and its caller requirements are covered in the [Document Server HTTP reference](../document-store/http-api.md). The [Search Server architecture](architecture.md) describes the separate index policy and execution path.

## Deployment and artifact placement

<figure markdown="span">
  [![Three container nodes on an internal network. The gateway hosts Nginx configuration and the Angular bundle. The backend and document server each host their own distribution and properties. A shared file carries public verification material.](../assets/images/archimate-source-deployment.svg)](../assets/images/archimate-source-deployment.svg)
  <figcaption>Container nodes and deployed artifacts. Nesting denotes artifact deployment on a node. The dashed boundary identifies the Compose network. Lines labeled Read/write and Read-only annotate the shared file mounts.</figcaption>
</figure>

The Compose example publishes the gateway on host port `8443` by default without specifying a host bind address. It forwards cleartext HTTP to Nginx on container port `8080`. The backend has no host port mapping. Document Server exposes a separate loopback-only host binding for local helpers. Peer services use its internal network address on port `8081`. For production TLS and trusted proxy placement, follow [hardened deployment](hardened-deployment.md).

| Node | Build and deployment inputs | Persistent or shared mounts |
| --- | --- | --- |
| `egothor-gateway` | `packaging/proxy/Containerfile` builds the Angular assets and packages them with Nginx. Compose mounts the browser runtime JSON read-only. | The example gateway has no named persistent state volume. |
| `egothor-backend` | `packaging/container/Containerfile` installs the Search Server distribution. Service properties are mounted read-only at `/etc/egothor/server.properties`. | Search state and backend audit under `/var/lib/egothor`, operational logs under `/var/log/egothor`, and write access to the shared public verification directory. |
| `egothor-document-server` | `packaging/document-server/Containerfile` installs the Document Server distribution. Service properties are mounted read-only at `/etc/egothor/document-server.properties`. | Source state under `/var/lib/egothor-document-server`, source audit under `/var/log/egothor-document-server`, and read-only access to the shared public verification directory. |

Search Server writes `public-verification.json` into the shared mount. Document Server reads it to verify source tokens. Signing authority stays with Search Server. Preserve the separation between the backend audit chain and the source-disclosure log when designing retention and recovery. The [recovery inventory](../document-store/backup-and-restore.md#the-five-volume-compose-recovery-unit) maps all five named volumes, the configuration copies, and the separate secret custody needs.

## Check the selected assembly

From the repository root, render the service inventory before bringing up the profile:

```console
$ podman-compose -f packaging/deployments/egothor-v4-document-server.compose.yaml --profile document-server config --services
egothor-backend
egothor-document-server
egothor-gateway
```

This command exits successfully after resolving the service model. Use the [deployment smoke procedure](deployment.md#run-the-isolated-functional-smoke) to verify running services and a materialized search result.

**Evidence.** Interface ownership is checked against the gateway's `packaging/proxy/nginx.conf` and the Search Server and Document Server HTTP references. Node placement, mounts, ports, and artifact paths are checked against the Compose descriptor, the three Containerfiles, and the mounted properties examples. The notation reference is the [ArchiMate 3.2 specification](https://pubs.opengroup.org/architecture/archimate32-doc/).

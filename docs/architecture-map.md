# Architecture map

<div class="eg-page-meta" markdown="span" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Orientation map</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-sitemap-outline:</span> Architects</span>
  <span class="eg-page-badge eg-page-badge--audience"><span aria-hidden="true">:material-code-tags:</span> Developers</span>
</div>

- **What can I embed?** See the [product layers](#product-layers) for the reusable Java libraries.
- **Who handles a request?** Follow the [Search Server control plane](search-server/architecture.md) for request ownership and authorization.
- **What do I deploy?** Start with [deployment topology](search-server/deployment.md#choose-the-supported-topology) to choose which services to run.

## Product layers

<figure class="eg-product-map" markdown="span">
  ![The product layer groups Document Store, Search Server, Web Client, and Integrations. The reusable Java foundation comprises Search Kernel and Analysis and Extraction.](assets/images/product-map.svg){ width="1240" height="418" }
  <div class="eg-map-mobile">
    <div class="eg-map-layer">
      <h3>Product services and applications</h3>
      <ul role="list">
        <li class="eg-map-store">Document Store</li>
        <li class="eg-map-server">Search Server</li>
        <li class="eg-map-web">Web Client</li>
        <li class="eg-map-integrations">Integrations</li>
      </ul>
    </div>
    <div class="eg-map-layer">
      <h3>Reusable Java foundation</h3>
      <ul role="list">
        <li class="eg-map-kernel">Search Kernel</li>
        <li class="eg-map-analysis">Analysis &amp; Extraction</li>
      </ul>
    </div>
  </div>
  <figcaption>The reusable Java foundation can be embedded independently of the product services and applications.</figcaption>
</figure>

## Documentation and integration dependencies

The diagram below shows **documentation and integration dependency order**. Read an arrow as “the destination uses or builds on the source”. For example, the arrow from Search Kernel to Search Server means that Search Server uses the kernel library. For HTTP request direction and deployable units, use the runtime and deployment views linked above.

```mermaid
flowchart BT
    K[Search Kernel Library] --> A[Analysis and Extraction]
    K --> S[Search Server]
    A --> S
    D[Document Store and Document Server] --> S
    S --> W[Web Client]
    K --> I[Integrations]
    S --> I
    W --> I
```

The search kernel is a reusable Java library. Analysis and extraction prepare content. The document store retains sources under its own identities. The search server composes public kernel and document-service capabilities with product security and operations. The web client and integrations depend on the supported service or library interfaces they use. A client can embed the kernel without deploying the server. Bell–LaPadula and Biba policy is a product-layer responsibility.

For **runtime request ownership**, start with the [search-server control plane](search-server/architecture.md) and the [source-to-index publication sequence](document-store/architecture.md). For **physical storage**, use the [persistent postings file topology](kernel/g5-file-format.md) and the [source catalog and segments](document-store/catalog-and-segments.md). The [deployment guide](search-server/deployment.md) describes the shipped container assembly. These are different views of one product; a dependency arrow above must not be used as evidence for a network route or an authorization decision.

The [application cooperation and deployment views](search-server/deployment-architecture.md) use ArchiMate to map the source-enabled assembly's HTTP interfaces, containers, and mounted artifacts.

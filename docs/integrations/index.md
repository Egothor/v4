# Part 6 — Integrations and Ingestion Tools

<div class="eg-page-meta" role="group" aria-label="Page classification">
  <span class="eg-page-badge eg-page-badge--overview">Part overview</span>
</div>

This Part covers the local indexer, runnable guidance examples, identity sidecars, reverse-proxy integration, and selected deployment adapters. The local indexer can upload source bytes to a server or build a local persistent index. These are different trust and ownership models; examples must name the one being demonstrated.

## Ingestion and examples

The [local indexer guide](local-indexer.md) distinguishes direct persistent-index creation from server upload. The [upload and resume walkthrough](local-indexer-server-upload.md) demonstrates a partial upload, local state inspection and a verified restart. The [office and legacy-text walkthrough](local-indexer-office-and-charset.md) shows DOC, DOCX and ODT extraction, explicit Windows-1250 conversion, and independent search readback. The [document-identity walkthrough](local-indexer-identity.md) verifies shared URL mapping and the effect of changing key strategy. The [example selector](examples.md) identifies runnable workflows and their evidence.

## Identity integration

The [identity-boundary guide](identity-boundaries.md) describes optional OIDC/SAML reference assemblies and where the server remains authoritative. [Interoperability and handoff](interoperability.md) compares the four ingest/search paths, authority, replay behavior, and the 0.9.0 qualification matrix.

# Example catalog reference

## Purpose

This page points to the canonical machine-readable catalog for this module.

## What the reader will learn

- how to locate the source-of-truth index map,
- how status is represented,
- how consolidated planning rows differ from implemented examples.

## Canonical catalog

The canonical catalog is:

- [Main/Resources/Org/Egothor/Examples/Example Catalog](../../src/main/resources/org/egothor/examples/example-catalog.md)

## How to read the catalog

Each row includes:

- example id,
- title,
- command,
- fixture set,
- JUnit owner test,
- documentation link,
- status marker (`Implemented` or `Consolidated`).

No catalog row remains deferred or proposed in the closed Guidance Examples track. Future additions
should use separate roadmap text until they are implemented or explicitly consolidated, so the
runtime catalog never makes unavailable work look runnable.

## Scope and limitation

The catalog is intentionally an index, not a full conceptual guide.
Detailed behavior lives in example walkthrough pages and concept/reference pages.

## Related pages

- [Command reference](command-reference.md)
- [Non-goals and current limits](non-goals-and-limits.md)
- [Cookbook index](../cookbook/index.md)
- [Troubleshooting index](../troubleshooting/index.md)

## Architectural and performance interpretation

- The catalog is a planning and governance artifact for reproducible runnable examples.
- Each row is an implementation promise for deterministic, public/facade-anchored behavior.
- Rows intentionally do not carry throughput or latency commitments; any such claims belong to dedicated benchmarks and production tuning documentation.

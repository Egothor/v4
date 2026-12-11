# Decision guides

## Purpose

Help integrators choose the right example and pattern for a common integration goal.
This is not a full kernel option matrix and does not replace architecture-level design.

## What this guide provides

- selection criteria for document identity,
- search entry-point choice for early integrations,
- mutation strategy selection,
- cleanup maintenance decision points.

## How to use this section

1. Start from the goal you need to demonstrate.
2. Open the matching decision page.
3. Follow the linked concept page and walkthrough for implementation shape.
4. Use the testing guide when you need a reproducer for issue report content.

## Available decision guides

- [Choosing document identity for your first guidance example](choosing-document-identity.md)
- [Choosing a search entry point for guidance code](choosing-search-entry-point.md)
- [Choosing a DocumentKey mutation pattern](choosing-mutation-pattern.md)
- [Choosing cleanup usage in guidance examples](choosing-cleanup-usage.md)

## Scope reminders

- these pages are intentionally limited to implemented example surface,
- unimplemented features remain references in the catalog and non-goals pages,
- they point to public/facade behavior used in this repository slice.

## Architectural and operational model

Decision pages are guardrails, not a replacement for architecture documentation.

- each recommendation begins from an operator objective;
- each recommendation maps to stable public/facade entry points;
- each recommendation includes a known non-goal so operators avoid false production inferences.

Performance posture for decision points:

- no production load profiles are established on this path;
- timings and allocations are intentionally deterministic and bounded by the fixture scale used in examples;
- architectural tuning is deferred until concrete load profiles are reproduced in a production-style benchmark harness.

## Follow-up pages

- [Cookbook index](../cookbook/index.md) for task-oriented execution recipes.
- [Troubleshooting index](../troubleshooting/index.md) for common failure patterns.

## Next reading

- [Public API boundaries for guidance examples](../reference/public-api-boundaries.md)
- [Non-goals and current limits](../reference/non-goals-and-limits.md)

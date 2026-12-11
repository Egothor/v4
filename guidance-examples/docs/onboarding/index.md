# Onboarding for first users

## Purpose

This onboarding path is for first-time readers who want to become productive with
`guidance-examples` quickly without learning all reference pages first.

## What this path is for

You will:

- run the first command sequence,
- read the exact matching test,
- interpret stable output markers,
- and start from a safe, reproducible baseline for bug reports.

## What you will accomplish

After completing this path, you can run the first example, confirm deterministic
output, inspect the test checks, and select a next goal without guessing about
private implementation details.

## Prerequisites

- Java 25 and the repository Gradle wrapper,
- the `guidance-examples` module built in this tree,
- no production or sensitive data for the first pass.

## What this path uses

All flows in this onboarding path use only public/facade APIs exposed by the
example module and documented kernel-facing contracts.

## What this path does not prove

It demonstrates behavior in this slice only. It does not claim production
qualification, benchmark evidence, or complete public API coverage.

## Guided learning path

1. [Run the first command sequence](first-run.md)
2. [Read the matching first test](read-the-first-test.md)
3. [Understand the first output](understand-the-first-output.md)
4. [Copy and modify a safe reproducer](modify-a-copy-safely.md)
5. [Choose your next path](next-paths.md)

## Where to go next if needed

- Concept references: [Guidance examples data model overview](../concepts/data-model-overview.md)
- Reference flow: [Public contract versus implementation detail](../reference/public-contract-vs-implementation-detail.md)
- Public glossary: [Guidance Examples glossary](../reference/glossary.md)

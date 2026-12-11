# Cookbook page template

## Purpose

Document one repeatable recipe and the minimal integration intent.

## When to use this recipe

- scenario criteria,
- supported versions/commands,
- constraints where this recipe is not suitable.

## Public/facade APIs or guidance classes involved

- command class,
- support/helper class names,
- relevant public/facade API entry points.

## Steps

1. prepare the index directory,
2. run the command,
3. validate deterministic output,
4. verify assertions and lifecycle points.

## Related command

- linked command reference.

## Related JUnit test

- test class name,
- which assertions to keep,
- whether `@TempDir` is required.

## Pitfalls

- command ordering issues,
- missing close/reopen checks,
- output cleanliness expectations.

## What this recipe does not cover

- non-relevant features,
- unsupported query types,
- deferred or future examples.

## Related reading

- concept pages,
- troubleshooting pages,
- source-map and command reference as needed.

## Architectural and performance constraints

- recipes must map to one deterministic operator objective;
- each recipe must state where contract verification ends and implementation policy begins;
- each recipe must describe any operational preconditions (index ownership, fixture scope, rebuild path).

Performance assumptions:

- no SLOs, no benchmark ceilings, no throughput guarantees in recipe text;
- execution model is explicitly serial unless a command explicitly states otherwise;
- deterministic output and stable assertions dominate correctness criteria.

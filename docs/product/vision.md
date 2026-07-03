# Product Vision -- FlagZen

## Mission

Prove that feature flags in Java can be type-safe, testable, and
provider-independent -- by building an open-source library where flags are
polymorphic types instead of scattered if/else conditionals, with zero runtime
reflection in the core.

FlagZen is deliberately **not market-driven**. It is a personal craft, eminence,
and research project: the lean canvas states plainly that "this is a
passion/craft project with reputational value. It's not a business." Success is
measured in community recognition and technical excellence signals (stars,
external articles, contributors, zero-reflection guarantees), not revenue. The
only real cost is the author's time; the learning and reputational value
justifies the investment regardless of adoption outcome.

## Value Proposition

For Java developers frustrated by flag boilerplate and provider lock-in,
FlagZen replaces scattered if/else conditionals with type-safe polymorphic
dispatch -- unlike OpenFeature (verbose API), LaunchDarkly SDK (vendor
lock-in), or Togglz (limited abstraction):

- **Testing DX first** -- `@PinFlag` pins a flag in one annotation vs 15-30
  lines of provider mocking; testing is the adoption wedge
- **Compile-time safety** -- the annotation processor catches variant typos,
  type mismatches, and incomplete coverage before runtime; no other Java flag
  library does
- **Polymorphic dispatch** -- `@Feature` interfaces and `@Variant`
  implementations, resolved through generated proxies; no conditionals in
  business logic
- **Pluggable backends** -- one `FlagProvider` SPI over env vars, LaunchDarkly,
  Togglz, and OpenFeature; switch providers without touching business logic

## Core Principles

1. **Zero runtime reflection in core** -- all dispatch code is generated at
   compile time; the technical moat and the eminence claim
2. **Type safety wherever possible** -- flags as types is the point, not a
   feature; it is what makes FlagZen "feel like Java"
3. **Modular, SPI-based design** -- core defines contracts, extension modules
   implement them; no extension depends on another
4. **Do things right** -- SOLID, no static-method traps, mutation-tested
   (>= 80% kill rate), Javadoc on every public type
5. **Scope discipline** -- no flag-management platform, no targeting rules
   engine, no dashboards; a library, nothing more

## Changelog

- 2026-07-03 (ssot-bootstrap): Initial vision distilled from
  `docs/project-brief.md` and `docs/feature/flagzen/discover/lean-canvas.md`.

# Developer catches never-dispatching enum variants at build time, not in production

ID: EXP-flagzen-hooks-7 · Spec rows: slice-07 · Persona: Marco Pellegrini, senior Java
developer at a fintech — his team declared an enum variant value for a premium-tier launch,
never implemented it, and the fallback served empty behavior to premium customers, discovered
in production. He chose this library for compile-time safety and expects the build to catch
this.

## Intent

Developer is warned at compile time about enum variants that can never dispatch. Before: an
unimplemented enum variant ships silently; premium customers get a no-op. After: Marco runs
the compiler and sees a warning naming the exact unimplemented variant value and listing the
implemented ones. Decision enabled: implement it or delete the enum value before release — at
build time, not in production.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. This is a compile-time
promise: the examination vehicle is COMPILING code with the project's own Gradle/javac
toolchain (Java 17+), not running it — the verdict is read from compiler output, and the
library's annotation processor runs within any normal Gradle/javac compilation. Author a small
throwaway consumer — a scratch module or scratch sources in the examples module, compiled
against the library's public API with `./gradlew compileJava` / `compileTestJava` (or the
module-scoped equivalent) — built only from the library's public documentation
(README/Javadoc): declare a feature whose flag takes enum variant values, implement behavior
for some of the values, and deliberately leave one value unimplemented.

## Charter

Explore what the build tells Marco before release, the way he would after the premium-tier
incident. Compile the consumer with one deliberately unimplemented enum variant value and read
the compiler output as a reviewer deciding "implement or delete": does it name the exact
value that can never dispatch, and list the implemented ones, without Marco opening the
library's source? Then walk the boundary in both directions: a fully covered enum, an enum
where a variant is covered by a declared default implementation (a declared decision, not a
gap), the strict fallback mode that has always FAILED compilation on a missing variant, the
per-feature suppression via Java's standard suppression idiom, and the documented compiler
option that silences the warning globally. Probe like a demanding user: several gaps at once,
several features where only one has a gap, suppression on one feature while another still has
a hole — and ask whether a clean build can be trusted: can Marco tell "checked, fully covered"
apart from a build where the check never ran at all?

## Expected observations (oracle)

- Compiling a consumer with a deliberately unimplemented enum variant value produces a
  compiler warning that names the exact unimplemented value and lists the implemented ones —
  actionable enough that Marco knows what to implement or delete without reading library
  internals.
- A fully covered enum compiles with zero such warnings.
- A variant value covered by a declared default implementation is NOT warned — the default is
  a declared decision, not a silent gap.
- The escape paths, followed literally, actually work: per-feature suppression via Java's
  standard suppression idiom silences the warning for that feature, and the documented
  compiler option silences it globally; in both cases the build still compiles.
- The strict fallback mode still FAILS compilation on a missing variant exactly as before — an
  error, not downgraded to a warning.
- A zero-warning build is trusted only after the same compilation setup demonstrably produces
  the warning on a known-broken enum — "clean because covered" must be distinguishable from
  "clean because the check never looked".
- Per-category check: in one session verify each category individually — an unimplemented
  value (warned), an implemented value (silent), a default-covered value (silent), a
  suppressed feature (silent by choice), and the strict mode (error) — so correctness in one
  category cannot mask blindness in another.
- Negative: an unimplemented enum variant value must NOT compile silently when nothing was
  suppressed and strict mode is off — that silence is exactly the no-op that reached premium
  customers in production.
- Negative: the strict mode's compilation FAILURE must NOT be softened into a warning — a
  build that used to break on a missing variant must never start passing.
- Negative: implemented or default-covered variant values must NOT be warned — false alarms
  teach the team to suppress everything, and the real gap slips through with them.
- Negative: suppressing the warning on one feature must NOT swallow warnings for other
  features' gaps — per-feature suppression that acts globally hides exactly the hole it was
  never asked about.
- Negative: the warning must NOT be vague — a message that fails to name WHICH variant value
  is unimplemented does not enable the implement-or-delete decision and sends Marco back to a
  manual audit.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|

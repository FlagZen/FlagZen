# Operator sees fallback and unmatched-variant outcomes, not only successful resolutions

ID: EXP-flagzen-hooks-3 · Spec rows: slice-03 · Persona: Mei-Lin Chen, platform engineer on a
shared Kubernetes cluster who, during an incident, needs to know not just which variant served
traffic but when dispatch quietly degraded

## Intent

Operator sees fallback and unmatched-variant outcomes, not only successful resolutions. Before:
during an incident only clean resolutions are visible — when dispatch fell back to a default,
hit a flag value with no matching variant, or found no flag value at all, Mei-Lin's tooling
shows nothing, so a degrading rollout looks identical to healthy traffic. After: the same
one-configuration-line hook she already registered receives those outcomes too, each event
carrying the feature key, the variant that actually served, and an outcome kind that
distinguishes which of the non-happy paths occurred. Decision enabled: diagnose the incident
correctly — tell "the provider stopped serving this flag" apart from "the flag serves a value
we don't recognize" apart from "we are silently riding the default" — and page the right team
or roll back accordingly.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define a feature flag with at least two variants and a default,
register ONE dispatch hook that records every event it receives, and use a flag-value source
under your own control so you can provoke each situation on demand — a value matching a known
variant, a value matching no variant, and no value at all.

## Charter

Explore what the registered hook shows Mei-Lin when dispatch does NOT resolve cleanly. Drive
dispatches through each degraded path — the default variant being used, a flag value that
matches no variant, a missing flag value — and verify each one becomes visible through the same
hook, distinguishable from a clean resolution and from each other. Probe the way an engineer
mid-incident would: mix clean and degraded dispatches in one stream and try to separate them
after the fact; check what variant the event claims served when the answer was a fallback;
switch the value source between the three degraded situations mid-run and see whether the
outcome kinds track the switch; ask whether anything in the event stream could make a degraded
run look healthy.

## Expected observations (oracle)

- When dispatch falls back to the default variant, the hook receives an event whose outcome
  kind identifies the fallback, carrying the feature key and the variant that actually served.
- When the flag value matches no variant, the hook receives an event whose outcome kind
  identifies that mismatch, distinct from both a clean resolution and a default fallback.
- When no flag value exists at all, the hook receives an event whose outcome kind identifies
  the missing value, distinct from the other kinds.
- Per-category check: in a single session provoke one instance of each of the four situations —
  clean resolution, default used, unmatched value, missing value — and confirm each is
  individually distinguishable in the hook's record; passing on one kind must not mask
  blindness to another.
- In a mixed stream of clean and degraded dispatches, the operator can partition the events by
  outcome kind and the per-kind counts match the dispatches actually provoked.
- Negative: a fallback, unmatched-value, or missing-value dispatch must NOT arrive labeled as a
  clean/successful resolution — the system must not claim success while the outcome is absent.
- Negative: degraded dispatches must NOT be silently dropped from the hook — a stream
  containing fallbacks must not reach the operator as clean-only events, falsely telling her
  the rollout is healthy.
- Negative: the three degraded situations must NOT collapse into one indistinguishable "error"
  kind — an event stream where Mei-Lin cannot tell which of the three happened does not enable
  her decision.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|

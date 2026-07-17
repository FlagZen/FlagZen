# Developer reads per-feature and per-variant usage counts with last-seen times on demand

ID: EXP-flagzen-hooks-4 · Spec rows: slice-04 · Persona: Marco Pellegrini, senior Java
developer at a fintech, managing 15+ flags across checkout/payment/onboarding, whose quarterly
flag audit is a grep session plus asking three teams "do you still use this?"

## Intent

Developer reads per-feature and per-variant usage counts with last-seen times on demand.
Before: Marco's quarterly flag audit is grep plus folklore. After: Marco calls the usage
snapshot API and sees per-variant dispatch counts and a last-dispatched timestamp for every
dispatched feature, with the observation-window start included. Decision enabled: which flags
go on the cleanup list this quarter, backed by counts instead of folklore.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define at least two feature flags with at least two variants
each, register the library's ready-made usage-statistics collector the same way any dispatch
hook is registered, then drive dispatches and query the collector's snapshot on demand.

## Charter

Explore FlagZen's on-demand usage snapshot the way Marco would run his quarterly audit. Drive
dispatches across several flags with multiple variants, then query the snapshot and check
whether it could put the RIGHT flags on the cleanup list: a flag dispatched heavily, a flag
dispatched once long before the query, a flag never dispatched at all. Probe beyond the happy
path: query before any traffic, query repeatedly mid-stream, hammer one flag from many
concurrent threads and check the arithmetic, let time pass between dispatches and compare the
last-seen times, and ask whether anything in the snapshot could make a dead flag look alive or
a live flag look dead.

## Expected observations (oracle)

- After a known mix of dispatches across several flags, the snapshot shows a count per feature
  and a breakdown per variant, and the per-variant counts sum to the per-feature count, which
  sums to the number of dispatches actually made.
- Every dispatched feature carries a last-dispatched timestamp that tracks recency: dispatching
  a flag again moves its timestamp forward, and a flag dispatched later shows a later
  last-dispatched time than one dispatched earlier.
- The snapshot states the observation-window start, so a zero-or-absent flag reads as "not
  dispatched since <window start>", never as an unqualified claim about all time — the
  snapshot declares how far back it could look instead of overstating its knowledge.
- Querying before any dispatch yields an empty view that still includes the window start — a
  readable, well-formed answer, not an error.
- The snapshot is on demand: querying mid-stream returns the counts accumulated so far, and a
  later query reflects the dispatches made in between.
- Under concurrent dispatch traffic from multiple threads, the per-feature and per-variant
  counts are exact — the totals match the number of dispatches actually made, with no lost or
  duplicated updates.
- Per-category check: in one session verify each reported dimension individually — per-feature
  count, per-variant breakdown, last-dispatched time, window start — across at least two
  features and two variants each; correctness in one dimension must not mask blindness in
  another.
- Negative: before any dispatch, the snapshot must NOT show a nonzero count or a
  last-dispatched time for any feature — a phantom count would keep a dead flag off the
  cleanup list.
- Negative: a feature genuinely dispatched inside the window must NOT be missing from the
  snapshot or show a zero count — a silent zero would falsely put a live flag on the cleanup
  list.
- Negative: under concurrent traffic, the counts must NOT undercount or overcount — approximate
  numbers degrade the audit back to folklore, which is exactly what this exists to replace.
- Negative: querying the snapshot must NOT disturb it — reading the stats must not reset,
  alter, or lose the accumulated counts, and must not change which variant subsequent
  dispatches serve.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|

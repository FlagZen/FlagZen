# Developer gets dead-flag removal candidates backed by an explicit evidence window

ID: EXP-flagzen-hooks-5 · Spec rows: slice-05 · Persona: Marco Pellegrini, senior Java
developer at a fintech, whose `legacy-invoice-format` flag shipped at 100% eight months ago —
the code is still there because deleting a flag without evidence feels risky. His customer
words from discovery: "Our codebase has if/else blocks for flags that were removed months ago."

## Intent

Developer gets dead-flag removal candidates backed by an explicit evidence window. Before:
deleting `legacy-invoice-format` means convincing himself and his reviewer that nothing still
hits it — with no data. After: Marco requests the dead-flag report and sees
`legacy-invoice-format: 0 dispatches since <window start>` while `checkout-flow` (with traffic)
is absent from the list. Decision enabled: delete the flag now, or extend the observation
window first (seasonal code path) — an informed judgment either way. Candidates are evidence,
not verdicts.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define several feature flags so they are compiled into the
consumer, register the library's ready-made usage-statistics collector the same way any
dispatch hook is registered, drive dispatches through some of the flags while leaving others
untouched, then request the dead-flag report on demand.

## Charter

Explore the dead-flag report the way Marco would decide what to delete this quarter. Compile
in a mix of flags: one with steady traffic, one with a single dispatch, one that nothing ever
touches (his `legacy-invoice-format`), and one that stands in for a seasonal path like
`year-end-statements` — zero dispatches in a July window, yet not safe to condemn. Request the
report and ask whether Marco could act on it without a leap of faith: would he delete the
right flag, keep the live one, and defer the seasonal one? Probe beyond the happy path:
request the report before any traffic at all, request it repeatedly as traffic arrives and
watch candidates drop off, dispatch a candidate flag once and see whether one hit is enough to
clear it, and ask whether anything in the report could make a live flag look dead or a dead
flag look alive.

## Expected observations (oracle)

- With a known mix of traffic, every compiled flag with zero dispatches in the window is
  listed as a removal candidate together with the window it was observed over — readable as
  "0 dispatches since <window start>" — while every flag with at least one dispatch in the
  window never appears among the candidates.
- Candidates come from the compiled feature inventory, not just from observed traffic: a flag
  interface built into the consumer that no code path ever touched still shows up as a
  candidate, even though the collector never saw a single event for it.
- The report enables the seasonal-flag judgment: because the exact window is stated, a reader
  can distinguish "dead" from "out of season" — `year-end-statements` with zero dispatches in
  a July window reads as deferrable evidence, not as a condemnation. Nothing in the report
  claims a flag is "dead" or "safe to delete" in unqualified, all-time terms.
- Requested before any traffic, the report is a well-formed answer, not an error: every
  compiled flag is a candidate, and the window start makes plain how little evidence that
  rests on.
- The report is on demand and tracks reality: after a candidate flag receives its first
  dispatch, a subsequent report no longer lists it.
- Per-category check: in one session verify each leg individually — inventory completeness
  (every compiled flag is either a candidate or has traffic), zero-dispatch listing,
  any-dispatch suppression, and the stated window — across at least two flags on each side of
  the line; correctness in one leg must not mask blindness in another.
- Negative: a flag with even one dispatch inside the window must NOT appear as a removal
  candidate — a false candidate would have Marco deleting live code, the exact fear that kept
  `legacy-invoice-format` alive for eight months.
- Negative: a compiled flag with zero dispatches must NOT be silently missing from the
  candidates — a silent miss sends Marco back to grep and folklore for exactly the flags this
  report exists to surface.
- Negative: the report must NOT present a candidate without its evidence window, and an empty
  candidate list must NOT look the same as never having looked — a report with no candidates
  still states the window it examined, so "all flags have traffic since <window start>" is
  never confused with "I never checked".
- Negative: requesting the report must NOT disturb the system — it must not reset or alter
  the accumulated usage data, and must not change which variant subsequent dispatches serve.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|

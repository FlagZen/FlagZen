# Developer sees which flags and variants are hottest, ranked by dispatch volume

ID: EXP-flagzen-hooks-6 · Spec rows: slice-06 · Persona: Marco Pellegrini, senior Java
developer at a fintech, whose review attention, cleanup priority, and ramp monitoring
currently run on intuition — "which flags matter most?" is answered by whoever shouts loudest
in planning.

## Intent

Developer sees which flags and variants are hottest, ranked by dispatch volume. Before: flag
priority is folklore. After: Marco requests the hotspot ranking and sees features ordered by
dispatch volume with counts shown, and within a feature the per-variant distribution —
confirming whether a ramp's traffic split matches the configured rollout. Decision enabled:
which flags get cleanup and review attention first. The ranking's numbers EQUAL the usage
snapshot's numbers — one source of truth; a ranking that disagrees with the snapshot is a
defect.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define at least three feature flags with at least two variants
each, register the library's ready-made usage-statistics collector the same way any dispatch
hook is registered, drive deliberately skewed dispatch traffic (one hot flag, one moderate,
one barely touched), then request the hotspot ranking on demand.

## Charter

Explore FlagZen's hotspot ranking the way Marco would open a planning meeting: with traffic
deliberately skewed across several flags, request the ranking and ask whether it would send
review and cleanup attention to the RIGHT flag first. Check the order against the traffic you
actually drove, and check the counts shown against the usage snapshot taken at the same moment
— they promise to be the same numbers. Within a feature driven at a known variant ratio (say a
90/10 ramp), check whether the per-variant distribution would let Marco confirm or refute the
configured rollout. Probe beyond the happy path: request the ranking before any traffic,
request it repeatedly mid-stream while a cold flag heats up and see whether it climbs, create
an exact tie between two flags, hammer flags from concurrent threads and check the ranking
still agrees with the snapshot, and ask whether anything in the ranking could crown the wrong
flag hottest or make a genuinely hot flag look ignorable.

## Expected observations (oracle)

- With deliberately skewed traffic across several flags, the ranking lists features ordered by
  dispatch volume, hottest first, with the count shown per feature — the order matches the
  traffic actually driven.
- Within a feature, the per-variant distribution is visible, and for a feature driven at a
  known variant ratio the distribution reflects that ratio closely enough to confirm or refute
  the configured rollout.
- The ranking's numbers equal the usage snapshot's numbers when both are read at the same
  point: every count shown in the ranking matches the count the snapshot reports for the same
  feature and variant — one source of truth.
- The ranking is on demand and current: requesting it mid-stream reflects the dispatches made
  so far, and a formerly cold flag that receives a burst of traffic climbs in a later ranking.
- Requesting the ranking before any dispatch yields a readable, well-formed empty answer — not
  an error, and not a fabricated ranking.
- Two flags with exactly equal dispatch counts are both present with their equal counts shown —
  the tie is visible as a tie, whichever of the two is listed first.
- The ranking declares how far back it could look (the same observation window the snapshot
  states), so a low-or-absent flag reads as "quiet since the window start", never as an
  unqualified all-time verdict.
- Per-category check: in one session verify each reported dimension individually — the feature
  order, the per-feature counts, the per-variant distribution, and the agreement with the
  snapshot — across at least three features and two variants each; a correct order must not
  mask wrong counts, and correct counts must not mask a wrong variant split.
- Negative: the ranking must NOT place a lower-volume flag above a higher-volume one — a wrong
  order sends cleanup and review attention to the wrong flag, which is the folklore this
  exists to replace.
- Negative: the ranking's counts must NOT disagree with the usage snapshot's counts read at the
  same point — any disagreement between the two is a defect, per the one-source-of-truth
  promise.
- Negative: with zero traffic, the ranking must NOT invent entries or crown a hottest flag —
  a phantom hotspot would steal review attention from flags that actually carry traffic.
- Negative: the per-variant distribution must NOT misstate the driven split — showing an even
  split for a 90/10 ramp would falsely confirm a broken rollout, exactly the ramp-monitoring
  mistake Marco is trying to escape.
- Negative: requesting the ranking must NOT disturb the underlying statistics — reading the
  ranking must not reset or alter the accumulated counts, and repeated requests without new
  traffic must return the same ranking.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|
| 2026-07-17 | nw-user-examiner | PASS | All 9 positive oracle rows verified + all 4 negative rows held. Probe walk: (1) empty ranking well-formed; (2) skewed traffic across 3 flags (100/50/5); (3) ranking orders hottest-first matching traffic; (4) per-variant distribution visible (90/10 ramp confirmed); (5) ranking counts == snapshot counts (one source of truth); (6) ranking on-demand, reflects new traffic (cold flag climbs 5→55→60); (7) tied entries visible with equal counts; (8) window start declared; (9) repeated reads don't mutate stats. Negatives held: no lower-volume above higher; no count disagreement; no phantom entries at zero traffic; variant split accurately reported. |

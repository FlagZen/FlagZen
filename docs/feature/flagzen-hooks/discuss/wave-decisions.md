# Wave Decisions — flagzen-hooks (DISCUSS)

## Locked Wave-Entry Decisions (user, 2026-07-03)

| # | Decision | Value |
| --- | ---------- | ------- |
| 1 | Feature type | Cross-cutting (runtime dispatch + compile-time processing + tooling) |
| 2 | Walking skeleton | "Depends" — evaluated below, recommendation recorded |
| 3 | UX research depth | Comprehensive |
| 4 | JTBD | Mandatory; every story traces to a job_id in `docs/product/jobs.yaml` |

## Prior-Wave Consultation (2026-07-03)

All 11 required artifacts read: SSOT (vision, jobs.yaml, both personas, architecture brief, developer-integration journey), project brief, DISCOVER (opportunity-tree, problem-validation), ADR-004, ADR-020.

## Risks

- **No feature-level DISCOVER/DIVERGE.** Grounding is project-level discovery (2026-03-25, ecosystem analysis — no direct interviews) plus the freshly bootstrapped SSOT. JOB-007 remains `status: identified`, the only non-validated functional job being built against. Mitigation: thinnest viable slices; scope stays inside the discovery-scoped S6a/S6b/S6c + hook-SPI surface, no speculative additions.
- **Weakest opportunity in the tree.** O6 scored 9 (lowest); discovery labeled it "less acute pain". The unused-variant-warnings capability is the exception — it rides validated JOB-004 (score 14).
- **Contradiction check verdict**: picking up JOB-007 now *sequences* discovery ("build after core adoption" — core is DONE, v1.1.0 shipped), it does not contradict it. Full analysis in `jtbd-analysis.md`.

## Scope Assessment: ESCALATED — 3 of 5 signals fired (ESC-1)

Closed signal list evaluated per the Elephant Carpaccio gate:

| Signal | Fired | Evidence |
| -------- | ------- | ---------- |
| Multiple independent user outcomes shippable separately | **YES** | Two distinct jobs (JOB-014 observability SPI; JOB-007 hygiene). Hook SPI ships alone with value (metrics/logging); compile-time unused-variant warnings ship alone with zero runtime component; stats/dead-flag/hotspot layer on the SPI afterwards. project-brief itself lists hooks (extensibility bullet) separately from the statistics module bullet. |
| >3 bounded contexts / modules | **YES** | Four distinct concerns: (1) runtime dispatch interception in generated proxies + dispatcher (`flagzen-core`), (2) statistics aggregation state (new `flagzen-hooks`/stats module — core must stay zero-dependency), (3) compile-time processing (annotation processor warnings), (4) dead-flag/hotspot analysis and reporting. Locked Decision 1 already names the cross-cut: runtime + compile-time + tooling. |
| Estimated effort >2 weeks | **YES** | Five milestone capabilities, each a story cluster of 2–4 days (SPI design on the hot path with error isolation, thread-safe stats aggregation, processor changes, two analysis capabilities) ≈ 10–20 days. Estimate, not measurement. |
| >10 user stories | BORDERLINE — not counted as fired | Honest estimate 8–12: hook registration + event emission (2), hook error isolation (1), usage stats (1–2), dead flag detection (1–2), unused-variant warnings (1–2), hotspot analysis (1–2), plus error paths under "comprehensive" UX depth. |
| Walking skeleton >5 integration points | NO | Skeleton needs ~4: generated proxy dispatch path, `FlagZen.configure()` hook registration, new module, one consumer hook. |

**Consequence (ESC contract)**: epic-mode (`/nw-discuss --epic`) is the proposal. No epic artifacts created, no mode switched — the decision goes to the user via the orchestrator.

**Recommendation**: epic-mode, split by job into two value-outcome-named features —

1. `F-FLAG-DISPATCH-VISIBLE-IN-PRODUCTION` (JOB-014): hook SPI in core + dispatch events + metrics/logging consumers. Carries the walking skeleton and the riskiest assumption (hot-path interception without degrading dispatch).
2. `F-STALE-FLAGS-FOUND-AND-REMOVED-SAFELY` (JOB-007 + JOB-004): usage statistics, dead flag detection, hotspot analysis (all consuming the SPI), plus compile-time unused-variant warnings (independent of the SPI).

Rationale: the split follows the job boundary exactly; feature 2 depends on feature 1's SPI but the compile-time warnings inside it are independently shippable; each feature is right-sized (4–6 stories). Trade-off accepted: breaks the 1:1 milestone↔feature-id precedent in `docs/progress.md` (M8 would map to an epic with two children). If the user declines epic-mode, feature-level DISCUSS continues with aggressive slicing and the same skeleton.

## Walking Skeleton Recommendation (Decision 2 was "Depends")

Brownfield evaluation: ADR-004 establishes that generated proxies re-evaluate the flag on every call and the dispatcher caches proxy singletons — the proxy dispatch path is the single natural interception point, and the generated `{Feature}_FlagZenMetadata` ServiceLoader registry (architecture brief) already gives dead-flag detection its "what exists" side for free later.

**Recommended skeleton** (thinnest end-to-end vertical): `DispatchHook` SPI defined in `flagzen-core` → generated proxy emits one dispatch event (feature key, resolved variant) → one trivial in-memory usage-counting hook registered via `FlagZen.configure()` → developer queries the count. This validates the riskiest assumptions in one slice: hot-path interception cost, hook error isolation (a throwing hook must not break dispatch), and zero-reflection code generation carrying the emission. Compile-time warnings are deliberately OUT of the skeleton — separate context, no integration risk with the runtime seam.

## Density Config

mode=lean, expansion_prompt=ask-intelligent — tier-1 output only. Triggered expansion suggestions (not prompted, per config): (a) hook event taxonomy exploration (which dispatch events beyond resolve — fallback triggered, unmatched variant — belong in the SPI v1), (b) NFR quantification for hook overhead (the "near-zero" outcome in JOB-014 needs a measurable threshold before DoR).

## Changelog

- 2026-07-03 (flagzen-hooks): STAGE 1 record — prior-wave consultation, JTBD grounding, scope escalation, walking-skeleton recommendation.

# JTBD Analysis — flagzen-hooks (M8: Hooks and Observability)

## Context

- **Feature ID**: flagzen-hooks
- **Date**: 2026-07-03
- **Wave**: DISCUSS Phase 1 (job grounding)
- **Evidence basis**: Project-level DISCOVER artifacts (`docs/feature/flagzen/discover/problem-validation.md`, `opportunity-tree.md`), SSOT (`docs/product/jobs.yaml`, personas, vision), `docs/project-brief.md`. No feature-level DISCOVER/DIVERGE exists; no direct user interviews — all scores carried from discovery, none invented.

## Contradiction Check: JOB-007 Deprioritization

Verdict: **sequences, does not contradict.**

| Evidence | Finding |
| ---------- | --------- |
| opportunity-tree.md O6 rationale | "Nice to have. Build after core adoption." — temporal sequencing, not rejection |
| docs/progress.md | M0–M6 DONE, v1.1.0 shipped; M8 roadmapped into v1.2.0 — the "after core" condition is met |
| vision.md | Project is craft/eminence-driven, not adoption-gated; "after core *adoption*" caveat is neutralized by JOB-013 (eminence via technical completeness) |
| opportunity-tree.md competitive table | FlagZen already claims "Yes" on O6 Lifecycle vs. all competitors — M8 fulfils a discovery-era claim rather than contradicting one |

Residual risk (recorded in wave-decisions.md): O6 scored lowest of all opportunities (9); the pain evidence is the weakest of the discovery set ("less acute pain"). Scope should stay thin-sliced accordingly.

## Job Discovery

The five M8 capabilities decompose into **two distinct jobs**, not one:

| Capability (progress.md M8) | Job | Grounding |
| ----------------------------- | ----- | ----------- |
| Hook SPI for dispatch events (metrics, structured logging) | **JOB-014 (new)** — production observability | project-brief lists "Hooks (metrics, structured logging)" under *extensibility*, a separate bullet from the statistics module; platform-engineer persona operates shared infrastructure |
| Flag usage statistics collection | JOB-007 | opportunity-tree S6a |
| Dead flag detection | JOB-007 | opportunity-tree O4 discussion + project-brief statistics module |
| Compile-time warnings for unused variants | JOB-007 + **JOB-004** (validated, score 14) | opportunity-tree S4c *and* S6c — dual-listed in discovery |
| Hotspot analysis | JOB-007 | opportunity-tree S6b |

### JOB-007 (existing — picked up by this feature)

"When flags accumulate in my codebase, I want usage statistics, unused-variant warnings, and dead flag detection, so I can find hotspots and remove stale flags safely."

- **Level**: operational | **Type**: functional | **Status**: identified | **Opportunity score**: 9 (Importance 6, Satisfaction 3 — carried verbatim from opportunity-tree.md)
- **Persona**: Backend Java Developer (Marco Pellegrini archetype — manages 15+ flags across checkout/payment/onboarding)

### JOB-014 (new — appended to jobs.yaml)

"When I operate flag-dependent services in production, I want dispatch events (feature resolved, variant selected, fallback triggered) emitted through a hook SPI to my existing metrics and logging stack, so I can see flag behavior in the tools I already run without provider-specific instrumentation."

- **Level**: operational | **Type**: functional | **Status**: identified | **Opportunity score**: omitted — no scored opportunity exists in discovery for this job (closest is O6, which scores the hygiene job); per jobs.yaml convention, unscored jobs omit the field
- **Personas**: Platform Engineer (primary — Mei-Lin Chen archetype, shared Kubernetes cluster, needs flag behavior visible in cluster-standard tooling), Backend Java Developer (secondary)
- **Grounding**: project-brief.md extensibility goal ("Hooks (metrics, structured logging, ...)"); JOB-007's "Information for dashboards (only the information, not the dashboard)" outcome implies an event-emission seam; ADR-004 (proxy re-evaluates flag per call) makes per-dispatch events architecturally natural

## Job Dimensions

### JOB-007 — flag hygiene

- **Functional**: identify removal candidates (dead flags, unused variants) and usage hotspots without manual grep audits
- **Emotional**: confidence to delete — removing a flag today is "risky" (JTBD map, Conclude step); the customer quote "our codebase has if/else blocks for flags that were removed months ago" is a shame/anxiety signal
- **Social**: clean flag hygiene signals engineering discipline to the team; for the project author, a lifecycle story completes the eminence claim no other Java flag library makes (JOB-013)

### JOB-014 — production observability

- **Functional**: dispatch events flow into Micrometer/SLF4J/OTel-style sinks the team already operates; zero provider-specific instrumentation
- **Emotional**: trust — when a variant misbehaves in production, the operator can see *which* variant served *which* volume of calls instead of inferring from application logs
- **Social**: platform engineer provides flag observability as a paved-road capability to product teams

## Four Forces

### JOB-007

| Force | Evidence |
| ------- | ---------- |
| **Push** | "Our codebase has if/else blocks for flags that were removed months ago" (problem-validation customer words); Monitor step pain: "No built-in usage tracking; manual audits"; Conclude step pain: "Must find and delete all conditionals; risky" |
| **Pull** | Removal candidates surfaced automatically; compile-time unused-variant warnings catch dead code at build, before it ships — no other Java flag library does (competitive table) |
| **Anxiety** | False positives: a "dead" flag may be seasonal or low-traffic — deleting on bad evidence is worse than not deleting; stats collection overhead on the dispatch hot path (brief: dispatch = map lookup + delegation, performance is a stated quality attribute) |
| **Habit** | grep + manual audit is internalized; teams on LaunchDarkly lean on its commercial flag-insights dashboards (opportunity-tree: "Some commercial tools offer this") |

### JOB-014

| Force | Evidence |
| ------- | ---------- |
| **Push** | Flag dispatch is invisible at runtime — generated proxies resolve per call (ADR-004) but emit nothing; diagnosing a misbehaving variant means correlating application logs by hand |
| **Pull** | One SPI, any sink — consistent with the FlagProvider SPI pattern that already proved the pluggable-seam approach (JOB-002, validated) |
| **Anxiety** | Hook overhead on the hot path must be near-zero when no hooks registered; a throwing hook must never break dispatch (reliability is a stated quality attribute) |
| **Habit** | Application-level logging around call sites; provider-native event streams (LaunchDarkly SDK events) for teams already locked in |

## Opportunity Scoring

No new scoring is computable — discovery evidence basis was ecosystem analysis, and no new user evidence exists for this feature. Scores carried, not invented:

| Job | Score | Source |
| ----- | ------- | -------- |
| JOB-007 | 9 | opportunity-tree.md O6 (Importance 6, Satisfaction 3) — lowest-scored opportunity in the tree; scope discipline warranted |
| JOB-014 | not scored | No corresponding scored opportunity; flagged for scoring if user evidence ever arrives |
| JOB-004 (touched via unused-variant warnings) | 14 | opportunity-tree.md O4 — the highest-leverage capability in this feature's scope by discovery evidence |

Implication for prioritization: within this feature, the compile-time unused-variant warnings ride the strongest validated job (JOB-004, score 14), while the runtime statistics capabilities serve the weakest (JOB-007, score 9). The Hook SPI is the enabling seam for all runtime capabilities and carries JOB-014.

## Changelog

- 2026-07-03 (flagzen-hooks): Initial JTBD analysis for DISCUSS Phase 1. JOB-014 appended to `docs/product/jobs.yaml`; JOB-007 picked up unchanged.

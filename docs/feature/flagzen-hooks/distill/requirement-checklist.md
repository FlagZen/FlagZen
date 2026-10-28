# Requirement Checklist: flagzen-hooks (DISTILL)

SSOT of "what must be covered" for the spec-coverage gate. One row per requirement from
`feature-delta.md` `[REF] Acceptance Criteria`, plus two induced rows (R21 from D6 /
journey failure mode; R22 from KPI-2 / DoD JMH guardrail). Every row is covered by at
least one scenario in `tests/acceptance/flagzen-hooks/` carrying the matching `@covers-Rn` tag.

| Rn | Requirement | Category |
| --- | ---------------------------------------------------------------------------------------------------------------------------- | ---------- |
| R1 | A registered hook receives one event per dispatch, carrying the exact `@Feature` key and `@Variant` value (no renaming) | functional |
| R2 | All registered hooks receive every event, in registration order | functional |
| R3 | Hook registration requires at most 3 lines through the existing FlagZen configuration; zero provider-specific code | functional |
| R4 | With zero hooks registered, dispatch behavior (variant, fallback, exceptions) is identical to v1.1.x semantics | functional |
| R5 | A hook throwing any exception never propagates to the dispatch caller; the correct variant is still returned | functional |
| R6 | A broken hook does not prevent other registered hooks from receiving events | functional |
| R7 | Hook failures are surfaced with hook identity and exception, outside the dispatch call path | functional |
| R8 | Property: for any hook combination, dispatch resolution equals hook-free resolution | functional |
| R9 | The usage snapshot exposes per-feature and per-variant dispatch counts, last-dispatched timestamps, and window start | functional |
| R10 | Querying before any dispatch returns an empty snapshot (with window start), never an error | validation |
| R11 | Property: counts are exact under concurrent dispatch (no lost updates) | nfr |
| R12 | Every compiled feature (per `FeatureMetadata` registry) with zero observed dispatches in the window is listed as a candidate | functional |
| R13 | Features with at least one dispatch in the window never appear in the dead-flag report | functional |
| R14 | The dead-flag report states the observation window start explicitly (candidate, not verdict) | functional |
| R15 | Features are ordered by dispatch volume with counts shown | functional |
| R16 | Per-variant distribution is visible per feature | functional |
| R17 | Ranking values equal the usage snapshot values (single source: `usage_snapshot`) | functional |
| R18 | 100% of enum variant values without an `@Variant` implementation produce a compile warning naming the value and listing implemented ones (fallback != REQUIRED) | build |
| R19 | Fully covered enums compile with zero flagzen warnings | build |
| R20 | `FallbackStrategy.REQUIRED` still fails compilation (error, not warning) -- zero behavior change | build |
| R21 | A null hook is rejected fast at configuration time, never at dispatch time (D6 null-hostile; journey step-1 failure mode) | validation |
| R22 | Hook-free dispatch shows no statistically significant JMH regression vs the v1.1.x baseline (KPI-2) | nfr |

## Coverage notes

- R22 has two legs: the behavioral leg is covered by the `@covers-R22 @kpi-2` scenario
  "Dispatch without hooks is unchanged"; the statistical leg is the JMH parity gate in
  DELIVER (`flagzen-benchmarks` vs the committed v1.1.x baseline, ADR-030 -- baseline
  captured BEFORE any hook change). The JMH leg is not expressible as a Gherkin AT.
- Mandatory categories ui/e2e/security: not applicable -- library feature, no UI, no
  security surface change; e2e is the acceptance suite itself (every runtime scenario
  drives the production composition root end-to-end).

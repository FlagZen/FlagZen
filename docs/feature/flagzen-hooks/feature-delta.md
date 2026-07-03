<!-- markdownlint-disable MD024 -->
# Feature Delta: flagzen-hooks (M8 -- Hooks and Observability)

- **Feature ID**: flagzen-hooks | **Release**: v1.2.0 | **Depends on**: M0 (DONE)
- **Wave**: DISCUSS (completed 2026-07-03) | **Density**: lean, Tier-1
- **Working artifacts**: `discuss/jtbd-analysis.md`, `discuss/wave-decisions.md` (stage-1); this file is self-contained

## Wave: DISCUSS / [REF] Wave-Decision Reconciliation

Prior corpus: SSOT bootstrap (2026-07-03) + stage-1 DISCUSS artifacts. Reconciliation:

| Prior decision / evidence | Source | Status in this wave |
| --- | --- | --- |
| O6 deprioritized: "build after core adoption" | opportunity-tree.md | HONORED AS SEQUENCING -- core (M0-M6) DONE, v1.1.0 shipped; M8 roadmapped v1.2.0. Verdict: sequences, does not contradict (full analysis: discuss/jtbd-analysis.md) |
| JOB-007 status: identified, no feature | jobs.yaml bootstrap | PICKED UP -- `feature: flagzen-hooks` set; status stays `identified` (no new user evidence; scores carried, not invented) |
| M8 capabilities serve one job | implicit in progress.md | REVISED -- two jobs: JOB-014 (operator observability, new) + JOB-007 (developer hygiene); unused-variant warnings dual-trace to validated JOB-004 (S4c) |
| Phase 1.5 scope escalation (3/5 signals fired) | discuss/wave-decisions.md | RESOLVED -- user declined epic-mode (ESC-5, AFK default per AUTONOMOUS-SESSION-2026-07-03.md); feature-level with internal carpaccio slicing |
| Walking-skeleton recommendation (DispatchHook keystone) | discuss/wave-decisions.md | ACCEPTED by user -- slice-01 below |
| Dispatch = map lookup + delegation; performance secondary QA but stated | architecture brief, ADR-004 | CARRIED -- hook-free overhead is guardrail KPI-2; per-call proxy resolution is the interception point |
| Zero runtime reflection in core; core has zero runtime dependencies | vision.md, architecture brief | CARRIED as hard constraint on every runtime story |
| `{Feature}_FlagZenMetadata` ServiceLoader registry exists | architecture brief | EXPLOITED -- supplies the "what exists" side of dead-flag detection with no new compile-time machinery |

## Wave: DISCUSS / [REF] Persona ID

| Persona (SSOT) | Named instance | Role in this feature |
| --- | --- | --- |
| `docs/product/personas/platform-engineer.yaml` | Mei-Lin Chen -- platform engineer, shared Kubernetes cluster | PRIMARY for the hook SPI / observability job (US-1, US-2) |
| `docs/product/personas/java-developer.yaml` | Marco Pellegrini -- senior Java developer, 8y, fintech, 15+ flags across checkout/payment/onboarding, LaunchDarkly + env vars | PRIMARY for hygiene tooling (US-3..US-6); secondary consumer of the hook SPI |

## Wave: DISCUSS / [REF] JTBD One-Liner

Make flag dispatch observable and flag inventories self-auditing: operators see flag behavior in the tools they already run (JOB-014), and developers find hotspots and remove stale flags safely (JOB-007), with unimplemented variants caught at compile time (JOB-004). Jobs SSOT: `docs/product/jobs.yaml`; full analysis: `discuss/jtbd-analysis.md`.

## Wave: DISCUSS / [REF] Locked Decisions

| ID | Decision | Value | Source |
| --- | --- | --- | --- |
| D1 | Feature type | Cross-cutting: runtime dispatch + compile-time processing + tooling | user, wave entry |
| D2 | Walking skeleton | DispatchHook SPI keystone slice (slice-01): SPI in core, generated proxy emits one event, one in-memory counting hook, queryable | user accepted Luna's recommendation |
| D3 | UX research depth | Comprehensive (journey, forces, error paths done; output lean per density config) | user, wave entry |
| D4 | JTBD traceability | Mandatory -- every story carries a `job_id` from `docs/product/jobs.yaml` | user, wave entry |
| D5 | Scope: feature-level | Epic-mode declined at Phase 1.5 escalation (ESC-5; AFK default, AUTONOMOUS-SESSION-2026-07-03.md); all five M8 capabilities in this feature, decomposed by the Slice Plan | user via orchestrator |

## Wave: DISCUSS / [REF] User Stories with Elevator Pitches

UAT scenarios embedded per story; consolidated acceptance criteria in the next section. All examples use real personas and realistic flag data.

### US-1: Flag Dispatch Visible in Production

`job_id: JOB-014` | KPIs: KPI-1, KPI-2 | Slices: 01, 03

#### Problem

Mei-Lin Chen is a platform engineer on a shared Kubernetes cluster where product teams run FlagZen-based services. During a `checkout-flow` ramp to STREAMLINED, checkout latency spiked -- and no metric could say which variant served the failing requests. She spent an hour correlating application logs by hand. Flag dispatch is invisible at runtime: proxies resolve on every call (ADR-004) but emit nothing.

#### Who

- Platform engineer (Mei-Lin) | operates cluster-standard metrics/logging | wants flag behavior in her own tooling
- Backend developer (Marco) | secondary | wants variant-level visibility during ramps

#### Solution

A dispatch hook SPI: register a hook through the existing FlagZen configuration; every dispatch emits an event carrying the feature key, the selected variant value, and the outcome kind. The hook routes events to any sink -- metrics, structured logs, anything.

#### Elevator Pitch

- **Before**: A variant misbehaves in production and nothing in Mei-Lin's observability stack can say which variant served which request; diagnosis is manual log archaeology.
- **After**: Mei-Lin registers a hook with one configuration line (`FlagZen.configure(c -> c.hook(loggingHook))`); on the next checkout request her log sink prints `flagzen dispatch feature=checkout-flow variant=STREAMLINED` and her counter shows 1080 STREAMLINED / 120 CLASSIC.
- **Decision enabled**: continue the STREAMLINED ramp or roll it back -- based on which variant actually serves traffic and how much.

#### Domain Examples

1. **Happy path**: Mei-Lin registers a counting hook; after 1200 `checkout-flow` dispatches the counter reads STREAMLINED=1080, CLASSIC=120 -- matching the 90/10 ramp she configured in LaunchDarkly.
2. **Edge**: Marco registers two hooks (a metrics counter and a structured-log emitter); a single dispatch of `payment-retry` reaches both, in registration order.
3. **Boundary**: a service with zero hooks registered dispatches `dark-mode` exactly as in v1.1.x -- same variant, same exceptions, same semantics.

#### UAT Scenarios (BDD)

Scenario: Operator sees which variant served a request
  Given Mei-Lin Chen registered a logging hook via the FlagZen configuration
  And the flag provider returns "STREAMLINED" for "checkout-flow"
  When the application dispatches a CheckoutFlow method call
  Then her hook receives one event naming feature "checkout-flow" and variant "STREAMLINED"
  And the dispatched call returns the StreamlinedCheckout behavior unchanged

Scenario: Every registered hook receives every dispatch event
  Given Marco registered a counting hook and a logging hook
  When the application dispatches PaymentRetry once
  Then both hooks receive the same dispatch event
  And the hooks are invoked in registration order

Scenario: Registration takes minimal code
  Given Mei-Lin has a working FlagZen application
  When she adds hook registration to her FlagZen configuration
  Then the change is at most 3 lines
  And no provider-specific instrumentation is added anywhere

Scenario: Dispatch without hooks is unchanged
  Given a service with no hooks registered
  When it dispatches "dark-mode" with provider value "on"
  Then the resolved behavior, fallback semantics, and exceptions are identical to v1.1.x

### US-2: Application Safe from Broken Hooks

`job_id: JOB-014` | KPIs: KPI-3, KPI-2 (guardrail) | Slice: 02

#### Problem

Mei-Lin will not attach an observability add-on to the checkout hot path if a bug in that add-on can take payments down. Today there is no hook seam, so there is also no defined failure contract; without one, adoption in production is irresponsible.

#### Who

- Platform engineer (Mei-Lin) | gatekeeper for what runs on shared production paths

#### Solution

A hard isolation contract: a hook that throws never breaks, delays indefinitely, or alters dispatch. Hook failures are surfaced through a separate reporting path so the operator learns the hook is broken without the application caring.

#### Elevator Pitch

- **Before**: adopting any dispatch instrumentation means accepting that an instrumentation bug can break checkout.
- **After**: Mei-Lin deploys a hook that (unknown to her) throws `NullPointerException` on every event; checkout keeps serving `StreamlinedCheckout` flawlessly, and her error log shows `flagzen hook failure: MetricsHook threw NullPointerException` so she can fix the hook.
- **Decision enabled**: approve hooks for production paths on the shared cluster -- the blast radius of a broken hook is provably zero.

#### Domain Examples

1. **Error path**: Mei-Lin's `MetricsHook` throws NPE on every event; 100% of `checkout-flow` dispatches still return the correct variant.
2. **Containment**: with a broken `MetricsHook` and a healthy `LoggingHook` registered together, the logging hook still receives every event.
3. **Visibility**: after one hour with the broken hook, Mei-Lin finds the hook failure surfaced (with the hook's identity and the exception) without any change to application behavior.

#### UAT Scenarios (BDD)

Scenario: A throwing hook never breaks dispatch
  Given a registered hook that throws NullPointerException on every event
  And the flag provider returns "STREAMLINED" for "checkout-flow"
  When the application dispatches CheckoutFlow
  Then the call returns the StreamlinedCheckout behavior
  And the caller observes no exception from the hook

Scenario: One broken hook does not silence the others
  Given a throwing hook and a healthy counting hook are both registered
  When the application dispatches CheckoutFlow 10 times
  Then the counting hook has received all 10 events

Scenario: Hook failures are visible to the operator
  Given a registered hook that throws on every event
  When the application dispatches CheckoutFlow
  Then the failure is surfaced with the hook's identity and the thrown exception
  And it is surfaced outside the dispatch call path

@property
Scenario: Dispatch correctness is independent of hook behavior
  Given any combination of registered hooks including throwing, slow, and healthy hooks
  Then every dispatch resolves to exactly the variant it would resolve to with no hooks registered

### US-3: Flag Usage Known on Demand

`job_id: JOB-007` | KPIs: KPI-4, KPI-2 (guardrail) | Slice: 04

#### Problem

Marco Pellegrini manages 15+ flags across checkout, payment, and onboarding. "Which flags are actually used, and when did each last fire?" is answered today by grep and guesswork -- the JTBD Monitor step's pain verbatim: "No built-in usage tracking; manual audits."

#### Who

- Backend developer (Marco) | flag inventory owner | audits before each quarterly cleanup

#### Solution

A usage-statistics collector built on the hook SPI: per-feature and per-variant dispatch counts, last-dispatched timestamps, and the observation-window start, exposed as a queryable snapshot -- the information for dashboards, not the dashboard (JOB-007 outcome).

#### Elevator Pitch

- **Before**: Marco's quarterly flag audit is a grep session plus asking three teams "do you still use this?"
- **After**: Marco calls the usage snapshot API and sees `checkout-flow: STREAMLINED=1080, CLASSIC=120, last=2026-07-03T14:22:05Z` for every dispatched feature, window start included.
- **Decision enabled**: which flags go on the cleanup list this quarter, backed by counts instead of folklore.

#### Domain Examples

1. **Happy path**: after a day of traffic, the snapshot shows `checkout-flow` with 1200 dispatches split across variants and a last-seen time from minutes ago.
2. **Boundary**: Marco queries the snapshot at startup before any dispatch -- he gets an empty view with the window start, not an error.
3. **Edge (concurrency)**: 8 threads dispatch `payment-retry` 1000 times each; the snapshot total is exactly 8000.

#### UAT Scenarios (BDD)

Scenario: Developer reads per-variant usage on demand
  Given Marco's service dispatched "checkout-flow" 1080 times to STREAMLINED and 120 times to CLASSIC
  When he queries the usage snapshot
  Then he sees both per-variant counts and the last-dispatched timestamp for "checkout-flow"
  And the snapshot states when the observation window began

Scenario: Empty snapshot before traffic is a valid answer
  Given the statistics collector is registered and no dispatch has occurred
  When Marco queries the usage snapshot
  Then he receives an empty snapshot with the window start
  And no error is raised

@property
Scenario: Counts are exact under concurrent dispatch
  Given 8 threads each dispatch "payment-retry" 1000 times concurrently
  When the usage snapshot is queried after all threads complete
  Then the total count for "payment-retry" is exactly 8000

### US-4: Dead Flags Surfaced for Safe Removal

`job_id: JOB-007` | KPI: KPI-5 | Slice: 05

#### Problem

"Our codebase has if/else blocks for flags that were removed months ago" (DISCOVER customer words). Marco's `legacy-invoice-format` flag shipped at 100% eight months ago; the code is still there because deleting a flag without evidence feels risky (JTBD Conclude pain: "Must find and delete all conditionals; risky").

#### Who

- Backend developer (Marco) | wants to delete with evidence, not courage

#### Solution

A dead-flag report: compare the compiled feature inventory (the generated `{Feature}_FlagZenMetadata` ServiceLoader registry -- already exists) against observed usage. Features with zero dispatches in the window are listed as removal *candidates*, with the observation window stated explicitly -- evidence, not a verdict.

#### Elevator Pitch

- **Before**: deleting `legacy-invoice-format` means convincing himself and his reviewer that nothing still hits it -- with no data.
- **After**: Marco requests the dead-flag report and sees `legacy-invoice-format: 0 dispatches since 2026-06-01T00:00:00Z (window: 32 days)` while `checkout-flow` is absent from the list.
- **Decision enabled**: delete the flag now, or extend the observation window first (seasonal code path) -- an informed judgment either way.

#### Domain Examples

1. **Happy path**: `legacy-invoice-format` is compiled into the service, has zero observed dispatches over the 32-day window, and appears as a candidate.
2. **Negative**: `checkout-flow` (1200 dispatches) does not appear in the report.
3. **Anxiety path**: Marco's `year-end-statements` flag shows zero dispatches in a July window; the report's explicit window start lets him recognize a seasonal flag and defer deletion instead of trusting a bare "dead" verdict.

#### UAT Scenarios (BDD)

Scenario: Never-dispatched flag listed as a removal candidate
  Given "legacy-invoice-format" is a compiled @Feature in Marco's service
  And it has zero observed dispatches since the observation window began
  When Marco requests the dead-flag report
  Then "legacy-invoice-format" is listed as a removal candidate
  And the report states the observation window start

Scenario: Active flags never appear in the report
  Given "checkout-flow" was dispatched during the observation window
  When Marco requests the dead-flag report
  Then "checkout-flow" is not listed

Scenario: Seasonal flag is judged, not auto-condemned
  Given "year-end-statements" has zero dispatches in a 32-day July window
  When Marco reads the report
  Then the entry shows the exact window so he can defer deletion of a seasonal flag

### US-5: Hotspots Ranked by Dispatch Volume

`job_id: JOB-007` | KPI: KPI-4 | Slice: 06

#### Problem

Marco knows some flags dominate runtime behavior but not which: review attention, cleanup priority, and ramp monitoring all currently run on intuition. JOB-007's stated want -- "find hotspots" -- has no answer today.

#### Who

- Backend developer (Marco) | prioritizes flag cleanup and review by actual traffic

#### Solution

A hotspot ranking derived from the same usage snapshot: features ordered by dispatch volume, with per-variant distribution per feature. No additional collection machinery.

#### Elevator Pitch

- **Before**: "which flags matter most?" is answered by whoever shouts loudest in planning.
- **After**: Marco requests the hotspot ranking and sees `1. checkout-flow (1200) 2. payment-retry (800) 3. dark-mode (40)`, with `checkout-flow` split 90% STREAMLINED / 10% CLASSIC.
- **Decision enabled**: which flags get cleanup and review attention first, and whether the STREAMLINED ramp distribution matches the configured rollout.

#### Domain Examples

1. **Happy path**: `checkout-flow` (1200) ranks above `payment-retry` (800) above `dark-mode` (40), counts shown.
2. **Edge**: within `checkout-flow`, the variant distribution reads STREAMLINED=90%, CLASSIC=10% -- confirming the ramp configuration.
3. **Consistency**: the ranking's numbers equal the usage snapshot's numbers -- one source of truth (shared artifact `usage_snapshot`).

#### UAT Scenarios (BDD)

Scenario: Features ranked by dispatch volume
  Given "checkout-flow" has 1200, "payment-retry" 800, and "dark-mode" 40 dispatches
  When Marco requests the hotspot ranking
  Then the features appear in that order with their dispatch counts

Scenario: Variant distribution visible inside a hotspot
  Given "checkout-flow" dispatched 1080 times to STREAMLINED and 120 times to CLASSIC
  When Marco inspects the "checkout-flow" hotspot entry
  Then he sees the per-variant distribution

Scenario: Ranking agrees with the usage snapshot
  Given a usage snapshot has been collected
  When Marco compares the hotspot ranking against the snapshot
  Then every count in the ranking equals the corresponding snapshot count

### US-6: Unused Variants Caught at Compile Time

`job_id: JOB-004` | KPI: KPI-6 | Slice: 07

#### Problem

With `FallbackStrategy.NOOP` or `EXCEPTION`, a `Variant` enum value with no `@Variant` implementation compiles silently. Marco's team declared `CheckoutFlow.Variant.PREMIUM` for the premium-tier launch, never implemented it, and the NOOP fallback served empty behavior to premium customers -- discovered in production.

#### Who

- Backend developer (Marco) | chose FlagZen for compile-time safety (JOB-004, the validated score-14 job); expects the build to catch this

#### Solution

The annotation processor emits a compile-time *warning* naming every enum variant value that has no `@Variant` implementation when the fallback strategy is not REQUIRED. REQUIRED semantics are untouched (still a compile error). Warning taxonomy beyond this case (e.g., condition-shadowed variants) is a DESIGN-wave input -- see Pre-requisites.

#### Elevator Pitch

- **Before**: an unimplemented enum variant ships silently; premium customers get a no-op.
- **After**: Marco runs `./gradlew compileJava` and sees `warning: [flagzen] CheckoutFlow.Variant.PREMIUM has no @Variant implementation (implemented: CLASSIC, STREAMLINED)`.
- **Decision enabled**: implement PREMIUM or delete the enum value before release -- at build time, not in production.

#### Domain Examples

1. **Happy path**: `CheckoutFlow` declares CLASSIC/STREAMLINED/PREMIUM with NOOP fallback; only CLASSIC and STREAMLINED are implemented; compilation succeeds with a warning naming PREMIUM.
2. **Negative**: all three enum values implemented -- compilation is silent.
3. **Boundary**: same gap under `FallbackStrategy.REQUIRED` remains a compile *error* exactly as in v1.1.x -- no downgrade.

#### UAT Scenarios (BDD)

Scenario: Missing enum implementation warned at compile time
  Given CheckoutFlow declares Variant enum CLASSIC, STREAMLINED, PREMIUM with NOOP fallback
  And only CLASSIC and STREAMLINED have @Variant implementations
  When Marco compiles the project
  Then compilation succeeds
  And a warning names CheckoutFlow.Variant.PREMIUM and lists the implemented values

Scenario: Fully covered enum compiles silently
  Given all CheckoutFlow.Variant values have @Variant implementations
  When Marco compiles the project
  Then no flagzen warning is emitted

Scenario: REQUIRED fallback semantics are unchanged
  Given CheckoutFlow uses FallbackStrategy.REQUIRED and PREMIUM has no implementation
  When Marco compiles the project
  Then compilation fails with the existing missing-variant error, not a warning

## Wave: DISCUSS / [REF] Acceptance Criteria

Derived one-to-one from the UAT scenarios above; each is automatable through the Driving Ports.

US-1 -- Flag dispatch visible:

- [ ] A registered hook receives one event per dispatch, carrying the exact `@Feature` key and `@Variant` value (no renaming/normalization)
- [ ] All registered hooks receive every event, in registration order
- [ ] Hook registration requires at most 3 lines through the existing FlagZen configuration; zero provider-specific code
- [ ] With zero hooks registered, dispatch behavior (variant, fallback, exceptions) is byte-for-byte identical to v1.1.x semantics

US-2 -- Safe from broken hooks:

- [ ] A hook throwing any exception never propagates to the dispatch caller; the correct variant is still returned
- [ ] A broken hook does not prevent other registered hooks from receiving events
- [ ] Hook failures are surfaced with hook identity and exception, outside the dispatch call path
- [ ] Property: for any hook combination, dispatch resolution equals hook-free resolution

US-3 -- Usage known on demand:

- [ ] The usage snapshot exposes per-feature and per-variant dispatch counts, last-dispatched timestamps, and window start
- [ ] Querying before any dispatch returns an empty snapshot (with window start), never an error
- [ ] Property: counts are exact under concurrent dispatch (no lost updates)

US-4 -- Dead flags surfaced:

- [ ] Every compiled feature (per `FeatureMetadata` registry) with zero observed dispatches in the window is listed as a removal candidate
- [ ] Features with at least one dispatch in the window never appear
- [ ] The report states the observation window start explicitly (candidate, not verdict)

US-5 -- Hotspots ranked:

- [ ] Features are ordered by dispatch volume with counts shown
- [ ] Per-variant distribution is visible per feature
- [ ] Ranking values equal the usage snapshot values (single source: `usage_snapshot`)

US-6 -- Unused variants warned:

- [ ] 100% of enum variant values without an `@Variant` implementation produce a compile warning naming the value and listing implemented ones (fallback != REQUIRED)
- [ ] Fully covered enums compile with zero flagzen warnings
- [ ] `FallbackStrategy.REQUIRED` still fails compilation (error, not warning) -- zero behavior change

## Wave: DISCUSS / [REF] Definition of Done

- All UAT scenarios green as acceptance tests (including `@property` scenarios as property-based tests)
- Unit/integration tests green; negative compilation tests for US-6 (first-class per architecture brief)
- PITest mutation kill rate >= 80% on every touched module, including any new module
- Zero runtime reflection in `flagzen-core` preserved (ArchUnit guards pass); core keeps zero external runtime dependencies
- Javadoc on every new public API type; markdownlint clean on all touched `.md`
- JMH guardrail: no statistically significant hook-free dispatch regression vs the pre-change baseline (KPI-2)
- Merged to main; demoable end-to-end (slice demo scripts); `docs/progress.md` M8 checkboxes and status updated; CHANGELOG entry for v1.2.0

## Wave: DISCUSS / [REF] Out-of-Scope

- **Context-based targeting via hooks or conditions** -- targeting belongs in the flag provider (project-brief M6 note: server-side targeting rules are the preferred mechanism); hooks observe, they never influence resolution
- **Reactive context propagation** -- M7 (`flagzen-reactor`, `flagzen-mutiny`), v1.3.0
- **CDI/Quarkus integration** -- M10, v1.4.0
- **Dashboards or any UI** -- explicit project non-goal; this feature ships the *information* for dashboards only (JOB-007 outcome)
- **Alerting/thresholds on flag metrics** -- consumer concern in their own observability stack
- **Persistence of usage statistics across restarts** -- the snapshot is in-process observation data; durable storage is the consuming system's job
- **Flag-management platform features** (flag CRUD, rollout control) -- project non-goal
- **Hook support for JUnit 4 / TestNG test frameworks** -- M9 territory

## Wave: DISCUSS / [REF] WS Strategy

Walking skeleton = slice-01 (accepted D2): `DispatchHook` SPI defined against `flagzen-core`'s dispatch path -> generated proxy emits one dispatch event -> one in-memory counting hook registered via `FlagZen.configure()` -> developer queries the count. One thin end-to-end vertical through the riskiest territory:

- **Riskiest assumption validated first**: hooks can intercept the generated-proxy hot path with zero reflection, zero new core dependencies, and no dispatch behavior change (guardrail KPI-2)
- **Keystone**: every runtime capability (stats, dead flags, hotspots) is a hook consumer -- the SPI seam must be right before anything layers on it
- **Deliberately excluded from the skeleton**: hook error isolation (slice-02, next), event taxonomy beyond successful resolution (slice-03), and all compile-time work (slice-07 -- separate bounded context, zero integration risk with the runtime seam)

Brownfield anchors: ADR-004 (proxy re-evaluates per call -- the single natural interception point); generated `{Feature}_FlagZenMetadata` ServiceLoader registry (free "what exists" inventory for slice-05).

## Wave: DISCUSS / [REF] Driving Ports

Aligned with `docs/product/architecture/brief.md`; these are the seams acceptance tests drive:

| Port | Drives | Used by |
| --- | --- | --- |
| `FlagZen.configure()` / `FlagZen.dispatcher()` | Hook registration, statistics collector wiring | US-1, US-2, US-3 |
| `FeatureDispatcher.resolve()` + generated proxy method calls | Dispatch events on the hot path | US-1, US-2, US-3, US-5 |
| `InMemoryFlagProvider` (core, `ConcurrentHashMap`-backed) | Deterministic flag values in runtime acceptance tests | all runtime stories |
| Java compiler via compile-testing (negative compilation tests first-class) | Annotation processor warnings | US-6 |
| ServiceLoader / `META-INF/services` (`FeatureMetadata` registry) | Compiled feature inventory for the dead-flag report | US-4 |
| Usage snapshot / report query API (names decided in DESIGN) | Statistics, dead-flag, hotspot reads | US-3, US-4, US-5 |
| `flagzen-test` (`@PinFlag`, `TestFlagContext`) | Flag-value pinning inside acceptance tests | all runtime stories |

## Wave: DISCUSS / [REF] Slice Plan

| Slice | Value statement | Status | Annotation | Justification |
| ------- | ----------------- | -------- | ------------ | --------------- |
| slice-01 | Operator sees a live count of flag dispatches through one registered hook | pending | @walking-skeleton | Keystone slice: validates hot-path interception in zero-reflection generated code end-to-end; thin value accepted |
| slice-02 | Application dispatch survives any misbehaving hook, and the operator learns the hook failed | pending | | |
| slice-03 | Operator sees fallback and unmatched-variant outcomes, not only successful resolutions | pending | | |
| slice-04 | Developer reads per-feature and per-variant usage counts with last-seen times on demand | pending | | |
| slice-05 | Developer gets dead-flag removal candidates backed by an explicit evidence window | pending | | |
| slice-06 | Developer sees which flags and variants are hottest, ranked by dispatch volume | pending | | |
| slice-07 | Developer is warned at compile time about enum variants that can never dispatch | pending | | |

Row order = dependency order (backward-only): 02/03/04 depend on 01; 05/06 depend on 04; 07 is dependency-free (may be pulled forward or parallelized -- it rides the strongest validated job, JOB-004 score 14). Slice briefs: `slices/slice-NN-*.md`.

## Wave: DISCUSS / [REF] Story Map

Persona-goal pair: Marco/Mei-Lin -- "see flag behavior, remove stale flags safely."

| Observe dispatch | Trust the seam | Measure usage | Judge liveness | Focus attention | Catch at build |
| --- | --- | --- | --- | --- | --- |
| Count dispatches via one hook (01, WS) | Broken hook contained + surfaced (02) | Usage snapshot on demand (04) | Dead-flag candidates with window (05) | Hotspot ranking (06) | Unused-variant warnings (07) |
| Fallback/unmatched events (03) | | | | | |

- **Walking skeleton**: slice-01 -- one task from the first activity; the remaining activities are consumers of its seam, so the skeleton line intentionally covers the seam-bearing activity end-to-end (SPI -> proxy -> hook -> queryable count)
- **Release slice R1 -- "production dispatch observable and safe"** (slices 02, 03): targets KPI-1/KPI-3; JOB-014 complete
- **Release slice R2 -- "stale flags found and removed safely"** (slices 04, 05, 06): targets KPI-4/KPI-5; JOB-007 complete
- **Release slice R3 -- "variant gaps caught at build"** (slice 07): targets KPI-6; JOB-004 extension; dependency-free, may ship any time

Priority rationale: skeleton first (riskiest assumption); safety second (02 -- production adoption is blocked without the isolation contract, so it outranks richer events); then the hygiene chain in data-dependency order (04 -> 05/06); slice-07 is ordered last only by track cohesion -- its job score (14) justifies pulling it forward if capacity allows. Ordering follows Value x Urgency / Effort with the walking-skeleton and riskiest-assumption tie-breakers.

## Wave: DISCUSS / [REF] Outcome KPIs

Objective: flag behavior answers come from FlagZen itself -- operators observe dispatch in their own tooling, developers audit and prune flags on evidence, within v1.2.0.

| # | Who | Does What | By How Much | Baseline | Measured By | Type |
| --- | ----- | ----------- | ------------- | ---------- | ------------- | ------ |
| KPI-1 | Platform engineers | route dispatch events into their own metrics/logging stack | <=3 lines of registration, 0 provider-specific instrumentation | impossible today (no seam exists) | acceptance test + docs example line count | Leading |
| KPI-2 | Hook-free applications | dispatch with unchanged performance | no statistically significant regression vs pre-change JMH baseline | v1.1.x dispatch benchmark -- **to be captured before implementation** | JMH benchmark in CI | Guardrail |
| KPI-3 | Applications with failing hooks | complete every dispatch correctly | 100% of dispatches; 0 hook-caused failures | n/a (new contract) | property-based + acceptance tests | Guardrail |
| KPI-4 | Java developers | answer "which flags/variants are active" from one snapshot query | 100% of dispatched features present; 0 external tooling | manual grep audit (duration unknown -- not invented) | acceptance tests + docs walkthrough | Leading |
| KPI-5 | Java developers | identify dead-flag removal candidates from one report | every compiled zero-dispatch feature listed, with explicit window; 0 false omissions | manual audit (unknown baseline) | acceptance tests | Leading |
| KPI-6 | Java developers | see every unimplemented enum variant at build time | 100% warned | 0% today (compiles silently) | negative compilation tests | Leading |

North star: flag-behavior questions answered without leaving the developer's/operator's own tooling. Guardrails: KPI-2, KPI-3, mutation kill rate >= 80%. Honest-baseline note: no adoption/usage-rate targets are set -- the project has no user telemetry and discovery evidence was ecosystem analysis; all targets above are absolute, testable properties of the library itself.

## Wave: DISCUSS / [REF] DoR Validation

| # | DoR Item | Status | Evidence |
| --- | ---------- | -------- | ---------- |
| 1 | Problem statement clear, domain language | PASS | Every story opens from persona pain (Mei-Lin's log archaeology; Marco's grep audits); zero "implement X" phrasing |
| 2 | User/persona specific | PASS | Mei-Lin Chen (platform engineer, shared K8s cluster) and Marco Pellegrini (senior dev, fintech, 15+ flags) from SSOT personas |
| 3 | 3+ domain examples, real data | PASS | 3 per story, 18 total; real flag keys (checkout-flow, legacy-invoice-format, year-end-statements), real counts (1080/120), real timestamps |
| 4 | UAT Given/When/Then, 3-7 per story | PASS | US-1: 4, US-2: 4 (incl. @property), US-3: 3, US-4: 3, US-5: 3, US-6: 3 -- 20 scenarios; titles are business outcomes, no class names |
| 5 | AC derived from UAT | PASS | Consolidated AC section maps 1:1 to scenarios; all observable/automatable through Driving Ports |
| 6 | Right-sized | PASS | 6 stories x 3-4 scenarios, each 1-2 days; 7 slices <=1 day each (Slice Plan) |
| 7 | Technical notes/constraints | PASS | Zero runtime reflection in core; zero core runtime dependencies; thread-safe aggregation; hot-path overhead guardrail; REQUIRED semantics untouched (see stories + Pre-requisites) |
| 8 | Dependencies resolved or tracked | PASS | M0 DONE (only milestone dependency); slice dependency order in Slice Plan; slice-07 independent |
| 9 | Outcome KPIs with measurable targets | PASS | 6 KPIs, all absolute/testable; unknown baselines declared as unknown, none invented |

DoR verdict: **PASSED** (9/9).

Validation record (2026-07-03): `des validate-feature-delta --require-slice-plan --format=json` -> verdict `accepted` ("slice plan is well formed; 7 slice rows"). Peer review: nw-product-owner-reviewer iteration 1 -> `approved`, 0 critical, 0 high -- all hard gates passed (DoR 9/9, JTBD traceability 6 stories / 3 jobs, Dimension 0 elevator pitches, slice composition all value-bearing).

## Wave: DISCUSS / [REF] Pre-requisites

Satisfied:

- M0 (core dispatch) DONE -- the only declared milestone dependency
- Generated `FeatureMetadata` ServiceLoader registry exists (dead-flag inventory source)
- SSOT updated: journey `flag-observability.yaml`, jobs.yaml (JOB-007/JOB-014 feature-assigned), both personas

DESIGN-wave inputs (carried from lean-mode expansion notes -- must not be lost):

1. **Hook event taxonomy** (expansion note a): decide the exact SPI event set and payload -- successful resolution, fallback used, unmatched variant, provider error? Requirements fix only the minimum: feature key + variant value + outcome kind (US-1, slice-03)
2. **Hook-overhead NFR quantification** (expansion note b): define the measurable budget for hook-free and hook-present dispatch, and capture the v1.1.x JMH baseline BEFORE implementation (KPI-2 is unmeasurable otherwise)
3. **Unused-variant warning taxonomy**: v1 scope fixed to unimplemented-enum-values (US-6); decide whether condition-shadowed/unreachable variants join the taxonomy, and the warning-suppression story (red card from Example Mapping)
4. **Module placement**: hook SPI must live where the generated proxy can reach it with core's zero-dependency constraint intact (SPI in `flagzen-core`, consumers in a new `flagzen-hooks` module is the natural split -- DESIGN decides)
5. **Statistics memory bounds**: long-running services with many features -- snapshot data structure and growth characteristics (red card)

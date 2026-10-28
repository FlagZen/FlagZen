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
| slice-01 | Operator sees a live count of flag dispatches through one registered hook | shipped | @walking-skeleton | Keystone slice: validates hot-path interception in zero-reflection generated code end-to-end; thin value accepted |
| slice-02 | Application dispatch survives any misbehaving hook, and the operator learns the hook failed | shipped | | |
| slice-03 | Operator sees fallback and unmatched-variant outcomes, not only successful resolutions | shipped | | |
| slice-04 | Developer reads per-feature and per-variant usage counts with last-seen times on demand | shipped | | |
| slice-05 | Developer gets dead-flag removal candidates backed by an explicit evidence window | shipped | | |
| slice-06 | Developer sees which flags and variants are hottest, ranked by dispatch volume | shipped | | |
| slice-07 | Developer is warned at compile time about enum variants that can never dispatch | shipped | | |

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

## Wave: DESIGN / [REF] Design Decisions

Wave completed 2026-07-16 (Morgan, propose mode; all recommendations user-accepted). Full records: ADR-024..ADR-030 in `docs/adrs/`.

| # | Decision | Verdict | One-line rationale |
| --- | --- | --- | --- |
| D1 | Event taxonomy | Single immutable `DispatchEvent` (`featureKey`, `outcome`, `variantValue`, `rawFlagValue`) + `DispatchOutcome` enum: `RESOLVED`, `DEFAULT_VARIANT`, `NOOP_FALLBACK`, `UNMATCHED_VALUE`, `FLAG_MISSING` | Maps 1:1 to existing `resolveVariant()` exit paths; smallest surface covering slice-01 + slice-03; `PROVIDER_ERROR` deferred (would alter v1.1.x exception flow) |
| D2 | Overhead NFR | Gate: hook-free v1.2 vs v1.1.x JMH baseline, no statistically significant regression. Informational: one no-op hook adds <= 50 ns/dispatch (provisional, revisit against baseline). Baseline captured from v1.1.x code BEFORE any hook change | Relative gate is hardware-robust; absolute budget documented but non-gating to avoid CI flakiness |
| D3 | Warning taxonomy | v1 = unimplemented enum values only; warn iff no `@Variant` impl AND no `@DefaultVariant` AND fallback != REQUIRED. Suppression: `@SuppressWarnings("flagzen:unused-variant")` on the `@Feature` interface + processor option `-Aflagzen.warn.unusedVariant=off`. Condition-shadow detection rejected (undecidable over arbitrary predicates) | Reuses `VariantValidator.hasIncompleteVariantCoverage` logic path with `Diagnostic.Kind.WARNING`; zero new annotation API |
| D4 | Module placement | SPI (`DispatchHook`, `DispatchEvent`, `DispatchOutcome`, `HookFailureHandler`) in `flagzen-core` `com.flagzen.spi`; consumers in NEW `flagzen-hooks` module (depends only on core) | SPI placement is forced by inward dependency flow (generated proxies + dispatcher reference the notifier); consumer split keeps core a kernel |
| D5 | Statistics memory | `ConcurrentHashMap` keyed by feature key; per-variant `LongAdder` keyed ONLY by matched `@Variant` values; fixed outcome buckets; `volatile long` last-seen; `InstantSource`-injected window start. Growth O(features x declared variants), compile-time bounded | Unbounded `rawFlagValue` is never a map key -- the cardinality-explosion bug class is non-representable; `LongAdder` gives exact counts under contention |
| D6 | Wiring + SPI evolution | Generated `resolveVariant()` emits via a proxy-held `DispatchHookNotifier` (core-internal composite: loop, isolation, static NOOP singleton). `FeatureMetadata` evolves via default methods `createProxy/4` + `metadataVersion()` (v1 default, v2 generated); dispatcher diagnoses stale metadata when hooks are registered. Registration: `FlagZenConfiguration.hook(...)`, order-preserving, null-hostile, immutable after construction | Only `resolveVariant()` knows the outcome; default-method evolution keeps pre-built v1.1.x-generated jars binary-compatible in a minor release |
| D7 | Failure isolation | Notifier catches `Throwable` per hook, rethrows only `VirtualMachineError`; failures go to `HookFailureHandler` (configurable), default logs hook class + exception at WARNING via JDK `System.Logger` (`com.flagzen.hooks`); handler failures swallowed; remaining hooks always run; delivery synchronous and ordered; no timeouts (a library must not own threads) | Satisfies KPI-3 with zero deps; programmatically observable for acceptance tests via custom handler |
| D8 | Spring seam | `FlagZenAutoConfiguration` injects `ObjectProvider<DispatchHook>` (order = Spring `@Order`) + optional `HookFailureHandler` bean; NO auto-registration of the statistics collector | Minimal honest version of the journey's Spring consumer; auto-activating a memory-holding collector is surprising behavior |
| D9 | API naming | Keep `FlagZen.dispatcher(...)`; the `FlagZen.configure(...)` named in DISCUSS artifacts does not exist -- corrected in journey/docs (see Changed Assumptions) | No duplicate API surface; KPI-1 (<=3 lines) met with one line |

## Wave: DESIGN / [REF] Component Decomposition

```text
flagzen-core (EXTEND -- zero new runtime deps, zero reflection)
  com.flagzen.spi       DispatchHook (observe-only, void)                     [NEW]
                        DispatchEvent, DispatchOutcome                        [NEW]
                        HookFailureHandler                                    [NEW]
                        FeatureMetadata: default createProxy/4,
                          default metadataVersion()                           [EXTEND]
  com.flagzen           FlagZenConfiguration.hook(), .hookFailureHandler()    [EXTEND]
  com.flagzen.internal  DispatchHookNotifier (loop, isolation, NOOP)          [NEW]
                        DefaultFeatureDispatcher (wire notifier,
                          stale-metadata diagnostic)                          [EXTEND]
  com.flagzen.processor ProxyGenerator (notifier field + exit-path emission)  [EXTEND]
                        MetadataGenerator (createProxy/4 override, version 2) [EXTEND]
                        VariantValidator + FlagZenProcessor (warning path,
                          suppression, processor option)                      [EXTEND]

flagzen-hooks (NEW module; depends ONLY on flagzen-core; pure JDK)
  UsageStatisticsCollector implements DispatchHook  -- bounded-change (own counters only)
  UsageSnapshot                                     -- immutable value
  DeadFlagReport, HotspotRanking                    -- pure functions over (snapshot, inventory)

flagzen-spring (EXTEND)     FlagZenAutoConfiguration wires DispatchHook beans
flagzen-benchmarks (NEW, non-publishable)  JMH dispatch benchmarks; v1.1.x baseline first
```

Contract shapes: `DispatchHook.onDispatch` observe-only void (unbounded user code -- isolation enforced by notifier, probed by property tests); `DispatchHookNotifier` bounded-change (never alters resolution -- the US-2 property AC is its behavioral proof); collector bounded-change (own state, bounded key universe by construction); reports pure functions; generated-proxy delta fire-and-forget at exit paths (JMH parity gate is the probe).

Architecture enforcement (Java/ArchUnit, existing harness): `flagzen-hooks` depends only on `com.flagzen..`; no `java.lang.reflect` in new core runtime code; `com.flagzen.internal` not referenced from `flagzen-hooks` public API.

## Wave: DESIGN / [REF] Driving Ports (updated)

DISCUSS table carried; names now decided:

| Port | DESIGN resolution |
| --- | --- |
| Hook registration | `FlagZen.dispatcher(c -> c.provider(p).hook(h))` -- NOT `configure()` (see Changed Assumptions); `c.hookFailureHandler(f)` for failure capture |
| Usage snapshot / report query API | `UsageStatisticsCollector.snapshot()` returning `UsageSnapshot`; `DeadFlagReport.from(snapshot, inventory)`; `HotspotRanking.from(snapshot)` (exact internal structure = crafter's) |
| Compiled feature inventory | `ServiceLoader.load(FeatureMetadata.class)` -- existing registry, reused unchanged |
| Annotation processor | Existing negative-compilation harness; new WARNING diagnostics + `-Aflagzen.warn.unusedVariant` option |

## Wave: DESIGN / [REF] Driven Ports, Adapters, and Trust Probes

| Driven port (core calls out) | Adapter(s) | Trust probe (how the contract is demonstrated, not assumed) |
| --- | --- | --- |
| `DispatchHook` | User hooks; `UsageStatisticsCollector` (flagzen-hooks) | Null rejected at configuration time; isolation property test: any hook combination (throwing/slow/healthy) yields hook-free-identical resolution (KPI-3) |
| `HookFailureHandler` | User handlers; default `System.Logger` sink | Handler-throwing path swallowed (no recursion) -- covered by dedicated test; acceptance tests observe failures via custom handler |
| `FeatureMetadata.createProxy/4` | Generated metadata classes (user compile output) | `metadataVersion()` staleness probe: dispatcher detects v1-era generated code when hooks are registered and reports "recompile to receive dispatch events" -- no reflection |
| Hot-path performance claim | NOOP notifier singleton | JMH gate vs committed v1.1.x baseline (`dev/benchmarks/baseline-v1.1.x.json`) -- empirical, captured before implementation |

External integrations: none new (hooks route to operator-owned sinks through user code; no vendor SDK enters this feature). Contract-test annotation for platform-architect: not applicable this wave; the existing FlagProvider-SPI contract-test recommendation stands.

## Wave: DESIGN / [REF] Technology Choices

| Choice | License | Rationale |
| --- | --- | --- |
| Pure JDK for SPI + stats (`ConcurrentHashMap`, `LongAdder`, `InstantSource`, `System.Logger`) | JDK (GPLv2+CE, platform) | Core zero-external-dep constraint; `System.Logger` bridges to SLF4J/Log4j via standard providers without adding a dependency |
| JMH (`flagzen-benchmarks` only) | GPL-2.0 WITH Classpath-exception | Dev-only, never published, never a runtime dep; the de-facto JVM microbenchmark standard |
| `me.champeau.jmh` Gradle plugin | Apache-2.0 | Standard JMH integration; module joins acceptance-tests/examples in the PITest exclusion set |
| ArchUnit (existing) | Apache-2.0 | Already guards core; three new rules (see Component Decomposition) |

## Wave: DESIGN / [REF] C4 Diagrams

Location call: diagrams live here (feature delta) rather than a separate `c4-diagrams.md` -- the topology delta is feature-scoped and the brief stays lean.

### Level 1 -- System Context

```mermaid
C4Context
  title System Context -- FlagZen with Hooks and Observability (M8)
  Person(meilin, "Mei-Lin Chen", "Platform engineer: observes dispatch in her own tooling")
  Person(marco, "Marco Pellegrini", "Java developer: audits and prunes flags")
  System(app, "Consuming Application", "Java 17+ service embedding FlagZen-generated proxies")
  System_Ext(flagsource, "Flag Source", "LaunchDarkly / Togglz / OpenFeature / env vars")
  System_Ext(obs, "Observability Stack", "Operator-owned metrics and logging sinks")
  Rel(meilin, app, "Registers dispatch hooks in")
  Rel(marco, app, "Queries usage snapshot and reports from")
  Rel(app, flagsource, "Resolves flag values from")
  Rel(app, obs, "Routes dispatch events to (through user hooks)")
```

### Level 2 -- Container (Gradle modules, v1.2.0 delta)

```mermaid
C4Container
  title Container Diagram -- FlagZen modules (v1.2.0 delta)
  Person(dev, "Developer / Operator")
  System_Boundary(fz, "FlagZen library") {
    Container(core, "flagzen-core", "Java 17, zero ext deps", "Annotations, processor, dispatch, DispatchHook SPI, DispatchHookNotifier")
    Container(hooks, "flagzen-hooks", "Java 17, NEW", "UsageStatisticsCollector, UsageSnapshot, DeadFlagReport, HotspotRanking")
    Container(spring, "flagzen-spring", "Spring Boot", "Auto-config wires DispatchHook beans into the dispatcher")
    Container(bench, "flagzen-benchmarks", "JMH, NEW, non-published", "Dispatch-overhead guardrail vs v1.1.x baseline")
  }
  System_Ext(provider, "FlagProvider adapter", "LaunchDarkly / Togglz / OpenFeature / env")
  Rel(dev, core, "Registers hooks through FlagZen.dispatcher() in")
  Rel(dev, hooks, "Queries snapshot and reports from")
  Rel(hooks, core, "Implements DispatchHook and reads FeatureMetadata inventory from")
  Rel(spring, core, "Builds the hook-wired dispatcher in")
  Rel(core, provider, "Reads flag values from")
  Rel(bench, core, "Measures the dispatch hot path of")
```

Level 3 omitted deliberately: no subsystem reaches the 5+ internal-component threshold.

## Wave: DESIGN / [REF] ADR Refs

New this wave (full records in `docs/adrs/`):

| ADR | Title | Decides |
| --- | --- | --- |
| ADR-024 | Dispatch hook SPI and proxy emission | D6 interception point, notifier, NOOP fast path |
| ADR-025 | FeatureMetadata SPI evolution | D6 default-method binary compatibility + `metadataVersion()` staleness probe |
| ADR-026 | Dispatch event taxonomy | D1 payload, five outcome kinds, `PROVIDER_ERROR` exclusion |
| ADR-027 | Hook failure isolation | D7 catch policy, `HookFailureHandler`, `System.Logger` default, no timeouts |
| ADR-028 | Hooks module and statistics memory model | D4 placement, D5 `LongAdder` + bounded keying |
| ADR-029 | Unused-variant warning strategy | D3 taxonomy, suppression, condition-shadow rejection |
| ADR-030 | JMH guardrail methodology | D2 budgets, baseline-before-implementation sequencing |

Prior ADRs relied on: ADR-004 (proxy re-evaluates per call -- the interception anchor), ADR-005 (module structure -- inward dependency flow), ADR-015 (small-module precedent).

## Wave: DESIGN / [REF] Architecture & Contract Tests

| Test class | Harness | Contract demonstrated |
| --- | --- | --- |
| ArchUnit: `flagzen-hooks` depends only on `com.flagzen..` | existing ArchUnit suite (new rule) | Extension modules depend inward on core only (ADR-005) |
| ArchUnit: no `java.lang.reflect` in new core runtime code | existing ArchUnit suite (new rule) | Zero-reflection constitution preserved |
| ArchUnit: `com.flagzen.internal` not referenced from `flagzen-hooks` public API | existing ArchUnit suite (new rule) | Internal notifier stays internal |
| Isolation property test: any hook combination yields hook-free-identical resolution | property-based (KPI-3) | `DispatchHookNotifier` bounded-change contract; only `VirtualMachineError` propagates |
| Concurrency property test: exact counts under parallel dispatch | property-based (KPI-4/US-3) | `LongAdder` aggregation loses no updates |
| Negative-compilation tests: warning emission + suppression + REQUIRED unchanged | existing compile-testing harness | US-6 diagnostics contract (ADR-029) |
| JMH parity gate: hook-free v1.2 vs committed v1.1.x baseline | `flagzen-benchmarks` (NEW) | KPI-2 hot-path guardrail (ADR-030) |

External-vendor contract tests: none new this wave -- no vendor SDK enters the feature; the existing FlagProvider-SPI contract-test recommendation stands.

## Wave: DESIGN / [REF] Open Questions (deferred, owned downstream)

| Question | Deferred to | Owner |
| --- | --- | --- |
| Confirm/adjust the provisional 50 ns hook-present budget against the measured v1.1.x baseline | DELIVER (first commit = baseline capture) | software-crafter + user |
| `PROVIDER_ERROR` outcome kind (requires generated try/catch around provider calls) | v1.3 candidate | product owner |
| Spring auto-registration of `UsageStatisticsCollector` (rejected P2) | future, additive | product owner |
| Condition-shadowed / unreachable-variant detection (rejected W2) | future, needs demand evidence | product owner |
| `canonical-category` assignments in `component-manifest.yaml` need acceptance-designer confirmation | DISTILL | acceptance-designer |

## Reuse Analysis

| Existing Component | File | Overlap | Decision | Justification |
| --- | --- | --- | --- | --- |
| `FlagZen.FlagZenConfiguration` | `flagzen-core/src/main/java/com/flagzen/FlagZen.java` | Hook + failure-handler registration joins the existing `provider()` builder | EXTEND | Existing configuration seam; adding methods preserves the single registration idiom (KPI-1) |
| `DefaultFeatureDispatcher` | `flagzen-core/src/main/java/com/flagzen/internal/DefaultFeatureDispatcher.java` | Builds notifier from configured hooks; passes it to `createProxy/4`; emits stale-metadata diagnostic | EXTEND | Only construction point for proxies; owns metadata discovery already |
| `FeatureMetadata` SPI | `flagzen-core/src/main/java/com/flagzen/spi/FeatureMetadata.java` | Gains default `createProxy/4` + `metadataVersion()` | EXTEND | Default-method evolution keeps v1.1.x-generated classes binary-compatible (ADR-025) |
| `ProxyGenerator` | `flagzen-core/src/main/java/com/flagzen/processor/ProxyGenerator.java` | Notifier constructor param + emission at each `resolveVariant()` exit path | EXTEND | The generated `resolveVariant()` is the only code that knows the dispatch outcome (ADR-024) |
| `MetadataGenerator` | `flagzen-core/src/main/java/com/flagzen/processor/MetadataGenerator.java` | Generates the `createProxy/4` override and `metadataVersion()` returning 2 | EXTEND | Companion of the proxy change; same generation pass |
| `VariantValidator` | `flagzen-core/src/main/java/com/flagzen/processor/VariantValidator.java` | `hasIncompleteVariantCoverage` (existing REQUIRED-error check) gains a WARNING-emitting sibling path | EXTEND | The US-6 gap detection already exists; only the diagnostic kind and guard conditions differ (ADR-029) |
| `FlagZenProcessor` | `flagzen-core/src/main/java/com/flagzen/processor/FlagZenProcessor.java` | Warning invocation beside the REQUIRED-error branch; `@SuppressWarnings` check; processor option | EXTEND | Owns the validation sequencing and the `Messager` |
| `FlagZenAutoConfiguration` | `flagzen-spring/src/main/java/com/flagzen/spring/FlagZenAutoConfiguration.java` | Injects `ObjectProvider<DispatchHook>` + optional `HookFailureHandler` into `featureDispatcher()` | EXTEND | Existing dispatcher bean factory is the single Spring wiring point (D8) |
| Hook SPI types (`DispatchHook`, `DispatchEvent`, `DispatchOutcome`, `HookFailureHandler`) | `flagzen-core` `com.flagzen.spi` (new files) | none | CREATE_NEW | Lexical sweep for hook/listener/observer/interceptor/event across core main sources returned zero matches -- no existing extension point observes dispatch |
| `DispatchHookNotifier` | `flagzen-core` `com.flagzen.internal` (new file) | none | CREATE_NEW | No existing composite/isolation machinery; centralizes the hook loop that would otherwise be duplicated into every generated proxy class |
| `UsageStatisticsCollector` / `UsageSnapshot` | new module `flagzen-hooks` | none | CREATE_NEW | No statistics or aggregation code exists in any module; the journey artifact `usage_snapshot` has no current producer |
| `DeadFlagReport` / `HotspotRanking` | new module `flagzen-hooks` | Consumes the existing `FeatureMetadata` ServiceLoader registry (reused, not rebuilt) | CREATE_NEW | Inventory side reused from core; the comparison and ranking logic exists nowhere |
| JMH benchmark harness | new module `flagzen-benchmarks` | none | CREATE_NEW | No JMH usage anywhere in build files or `dev/`; KPI-2 is unmeasurable without a baseline harness |

Untouched-but-relied-on (no changes): `InMemoryFlagProvider`, `flagzen-test` extension, `UnmatchedVariantException`, generated-proxy dispatch semantics.

## Changed Assumptions

DISCUSS artifacts and the journey assumed a `FlagZen.configure(...)` entry point that does not exist in the codebase. Quoted verbatim:

- `docs/feature/flagzen-hooks/feature-delta.md` (US-1 elevator pitch): "Mei-Lin registers a hook with one configuration line (`FlagZen.configure(c -> c.hook(loggingHook))`)"
- `docs/product/journeys/flag-observability.yaml` (step 1, `displayed_as`, pre-correction): `FlagZen.configure(c -> c.hook(myHook))`

Correction (user decision, naming option i, 2026-07-16): the real and only factory is `FlagZen.dispatcher(Consumer<FlagZenConfiguration>)` (`flagzen-core/src/main/java/com/flagzen/FlagZen.java`). Registration form: `FlagZen.dispatcher(c -> c.provider(p).hook(h))` -- one line, satisfying the KPI-1 <=3-lines target. No alias is added. The journey YAML has been corrected; DISCUSS sections above are historical record and stand unedited. Acceptance tests MUST drive `FlagZen.dispatcher(...)`. Details: `design/upstream-changes.md`.

## Wave: DISTILL / [REF] Scenario List

Wave executed 2026-07-16 (Quinn). Scenario SSOT: `tests/acceptance/flagzen-hooks/*.feature` (7 files, 31 scenarios = 20 DISCUSS UAT scenarios + 4 D1 outcome-taxonomy scenarios + 1 induced null-hook validation + 1 typed-proxy emission scenario closing the slice-01 AT gap D5, added 2026-07-17 + 5 feature-end audit-remediation pins -- outcome-bucket semantics per D5/ADR-028 and pre-traffic report boundaries, added 2026-07-17, never `@pending` since the production behavior already exists). Slices 02-07 carry `@pending` (repo `not @pending` filter; each DELIVER slice removes its tag); slice-01 is active-RED. File-level `@feature-flagzen-hooks` + per-scenario `@slice-NN` per the carpaccio gate contract.

| Scenario | Tags | Real-Surface Binding |
| --- | --- | --- |
| Operator sees which variant served a request | `@slice-01 @US-1 @covers-R1 @kpi-1` | `FlagZen.dispatcher(c -> c.provider(p).hook(h))` + generated proxy method call |
| Registration takes minimal code | `@slice-01 @US-1 @covers-R3 @kpi-1` | `FlagZenConfiguration.hook(...)` registration delta |
| Dispatch without hooks is unchanged | `@slice-01 @US-1 @covers-R4 @covers-R22 @kpi-2` | hook-free `FlagZen.dispatcher(...)` + generated proxy |
| Null hook is rejected when the application is configured | `@slice-01 @US-1 @error @covers-R21` | `FlagZenConfiguration.hook(null)` at configuration time |
| Every registered hook receives every dispatch event | `@pending @slice-03 @US-1 @covers-R2` | two hooks via `FlagZen.dispatcher(...)` + proxy call |
| Default-variant fallback is visible to the operator | `@pending @slice-03 @US-1 @covers-R1` | proxy dispatch, `DispatchOutcome.DEFAULT_VARIANT` observed via hook |
| No-op fallback is visible to the operator | `@pending @slice-03 @US-1 @covers-R1` | proxy dispatch, `DispatchOutcome.NOOP_FALLBACK` observed via hook |
| Unmatched flag value is visible to the operator | `@pending @slice-03 @US-1 @error @covers-R1` | proxy dispatch, `DispatchOutcome.UNMATCHED_VALUE` observed via hook |
| Missing flag value is visible to the operator | `@pending @slice-03 @US-1 @error @covers-R1` | proxy dispatch, `DispatchOutcome.FLAG_MISSING` observed via hook |
| Integer-typed dispatch is visible to the operator | `@pending @slice-03 @US-1 @covers-R1` | INT-typed proxy (`RetryStrategy`) dispatch via `FlagZen.dispatcher(...)`, event observed via hook |
| A throwing hook never breaks dispatch | `@pending @slice-02 @US-2 @error @kpi-3 @covers-R5` | throwing hook via `FlagZen.dispatcher(...)` + proxy call |
| One broken hook does not silence the others | `@pending @slice-02 @US-2 @error @covers-R6` | broken + healthy hooks via `FlagZen.dispatcher(...)` |
| Hook failures are visible to the operator | `@pending @slice-02 @US-2 @error @covers-R7` | custom `HookFailureHandler` via `c.hookFailureHandler(f)` |
| Dispatch correctness is independent of hook behavior | `@pending @slice-02 @US-2 @property @kpi-3 @covers-R8` | hook-combination sweep through `FlagZen.dispatcher(...)` |
| Developer reads per-variant usage on demand | `@pending @slice-04 @US-3 @kpi-4 @covers-R9` | `UsageStatisticsCollector.snapshot()` |
| Empty snapshot before traffic is a valid answer | `@pending @slice-04 @US-3 @covers-R10` | `UsageStatisticsCollector.snapshot()` pre-traffic |
| Counts are exact under concurrent dispatch | `@pending @slice-04 @US-3 @property @covers-R11` | 8-thread proxy dispatch + `snapshot()` |
| Statistics count every dispatch outcome, not only clean resolutions | `@slice-04 @US-3 @covers-R9 @contract-shape:pure-function` | mixed resolved + noop-fallback proxy dispatch, outcome buckets via `snapshot()` |
| Never-dispatched flag listed as a removal candidate | `@pending @slice-05 @US-4 @kpi-5 @covers-R12 @covers-R14` | `DeadFlagReport.from(snapshot, inventory)` over `ServiceLoader.load(FeatureMetadata.class)` |
| Active flags never appear in the report | `@pending @slice-05 @US-4 @covers-R13` | `DeadFlagReport.from(snapshot, inventory)` |
| Seasonal flag is judged, not auto-condemned | `@pending @slice-05 @US-4 @covers-R14` | `DeadFlagReport.from(snapshot, inventory)` window field |
| A flag serving only fallbacks is alive, not dead | `@slice-05 @US-4 @covers-R13 @contract-shape:pure-function` | `DeadFlagReport.from(snapshot, inventory)` over fallback-only proxy traffic |
| Report requested before any traffic is evidence, not a crash | `@slice-05 @US-4 @error @covers-R12 @covers-R14 @contract-shape:pure-function` | `DeadFlagReport.from(...)` over empty snapshot + full `ServiceLoader` inventory |
| Features ranked by dispatch volume | `@pending @slice-06 @US-5 @kpi-4 @covers-R15` | `HotspotRanking.from(snapshot)` |
| Variant distribution visible inside a hotspot | `@pending @slice-06 @US-5 @covers-R16` | `HotspotRanking.from(snapshot)` |
| Ranking agrees with the usage snapshot | `@pending @slice-06 @US-5 @covers-R17` | `HotspotRanking.from(snapshot)` vs `snapshot()` |
| Hotspot volume counts every outcome kind | `@slice-06 @US-5 @covers-R15 @contract-shape:pure-function` | `HotspotRanking.from(snapshot)` over mixed resolved + fallback proxy traffic |
| Ranking before any traffic is empty, not an error | `@slice-06 @US-5 @error @covers-R15 @contract-shape:pure-function` | `HotspotRanking.from(...)` over empty snapshot |
| Missing enum implementation warned at compile time | `@pending @slice-07 @US-6 @kpi-6 @covers-R18` | `javac` via compile-testing (existing negative-compilation harness) |
| Fully covered enum compiles silently | `@pending @slice-07 @US-6 @covers-R19` | `javac` via compile-testing |
| REQUIRED fallback semantics are unchanged | `@pending @slice-07 @US-6 @error @covers-R20` | `javac` via compile-testing |

Error-path density: 9/31 scenarios `@error` + 2 `@property` invariants (the delta's two declared property scenarios: US-2 isolation, US-3 concurrency). The US-1 multi-hook scenario lands in slice-03 per the delta's US-1 slice assignment ("Slices: 01, 03"); slice-01 owns the three scenarios its brief enumerates plus the induced R21 validation.

## Wave: DISTILL / [REF] WS Strategy

Slice-01 = walking skeleton (D2, user-accepted). Driving treatment: in-process through the production composition root `FlagZen.dispatcher(...)` -- for a library, the real entry point IS an in-process API call, so the in-process driving default and the "real entry" coincide; no subprocess leg exists to reserve. The skeleton closes configuration API -> generated proxy hot path -> hook -> observable event, the riskiest seam (zero reflection, zero new core deps) first.

## Wave: DISTILL / [REF] Adapter Coverage

| Driven adapter | Exercised by |
| --- | --- |
| `DispatchHook` (user hooks) | counting/logging/throwing test hooks in slices 01, 02, 03 |
| `HookFailureHandler` | custom capturing handler in "Hook failures are visible to the operator" (default `System.Logger` sink covered by unit tests in DELIVER, per D7) |
| `FeatureMetadata` inventory (`ServiceLoader`) | dead-flag report scenarios (slice-05), reusing the existing generated registry |
| `InMemoryFlagProvider` | every runtime scenario (deterministic flag values, existing core adapter) |

## Wave: DISTILL / [REF] Scaffolds

| File | Marker |
| --- | --- |
| `flagzen-acceptance-tests/src/test/java/com/flagzen/acceptance/steps/HookDispatchSteps.java` | 14 step stubs, each `throw new AssertionError("__SCAFFOLD__ slice-01: ...")`; compiles against current main (zero references to not-yet-existing API) |
| `tests/acceptance/flagzen-hooks/*.feature` | 7 files; slice-01 active-RED, slices 02-07 `@pending` (steps intentionally undefined until each slice's DELIVER) |

## Wave: DISTILL / [REF] Test Placement

`tests/acceptance/flagzen-hooks/` + glue in `com.flagzen.acceptance.steps` -- exact precedent of the 7 existing per-feature acceptance directories registered in `flagzen-acceptance-tests/build.gradle.kts` (`cucumber.features` list extended).

## Wave: DISTILL / [REF] Driving Adapter Coverage

| DESIGN driving port | Scenario coverage |
| --- | --- |
| `FlagZen.dispatcher(c -> c.provider(p).hook(h))` / `c.hookFailureHandler(f)` | all slice-01/02/03 scenarios (registration, isolation, failure capture) |
| `FeatureDispatcher.resolve()` + generated proxy calls | every runtime scenario dispatches through resolved proxies |
| `UsageStatisticsCollector.snapshot()` | slice-04 scenarios |
| `DeadFlagReport.from(snapshot, inventory)` | slice-05 scenarios |
| `HotspotRanking.from(snapshot)` | slice-06 scenarios |
| `ServiceLoader.load(FeatureMetadata.class)` | slice-05 inventory side |
| Java compiler via compile-testing | slice-07 scenarios (warning, silence, REQUIRED error) |
| `flagzen-test` (`@PinFlag`, `TestFlagContext`) | not driven directly; `InMemoryFlagProvider` pinning suffices in this suite (hook support for the test extension is M9 territory per Out-of-Scope) |

## Wave: DISTILL / [REF] Pre-requisites

- DELIVER sequencing: FIRST commit = v1.1.x JMH baseline capture (`dev/benchmarks/baseline-v1.1.x.json`, ADR-030) -- KPI-2/R22 unmeasurable otherwise; only then any hook change
- Slice order per Slice Plan (01 -> 02 -> 03 -> 04 -> 05/06; 07 independent, may parallelize)
- Expectation-charter fill BLOCKED: charter template not shipped by the current nWave experimental version (confirmed live packaging defect, not version skew); interim path: hand-author charters per `nw-expectation-charter` anatomy, verify with `des verify-charter-filled`; charters must exist before each DELIVER EXAMINE -- see `distill/upstream-issues.md`
- `@pending` removal is each DELIVER slice's first act, turning that slice's scenarios active-RED

## Wave: DISTILL / [REF] Requirement Checklist

`docs/feature/flagzen-hooks/distill/requirement-checklist.md` -- 22 rows (R1-R20 from the Acceptance Criteria, R21 null-hook fail-fast from D6, R22 JMH guardrail from KPI-2). Every row has >=1 `@covers-Rn` scenario tag; R22's statistical leg is the DELIVER JMH gate (documented in the checklist).

## Test Reuse & Consolidation Analysis

| Existing Test/DSL-Step | File | Overlap | Decision | Justification |
| --- | --- | --- | --- | --- |
| `SharedDispatcherHolder` | `flagzen-acceptance-tests/.../steps/SharedDispatcherHolder.java` | dispatcher/provider sharing across step classes | REUSE | |
| `SharedCompilationContext` + `CompileTimeSteps` compile-testing harness | `flagzen-acceptance-tests/.../steps/SharedCompilationContext.java` | slice-07 negative-compilation scenarios | REUSE | |
| `InMemoryFlagProvider` + pre-compiled fixtures (`CheckoutFlow`, `DarkMode`, metadata classes) | `flagzen-acceptance-tests/.../fixtures/` | deterministic flag values + fallback-strategy toggles in every runtime scenario | REUSE | |
| Fallback/default-variant steps (`{string} uses fallback strategy NOOP/EXCEPTION`, `a default variant {string} is registered for {string}`) | `flagzen-acceptance-tests/.../steps/RuntimeDispatchSteps.java` | slice-03 outcome scenarios bind to these existing steps | REUSE | |
| `ScenarioHooks` | `flagzen-acceptance-tests/.../steps/ScenarioHooks.java` | per-scenario reset will need hook-state reset | EXTEND | |
| `HookDispatchSteps` | `flagzen-acceptance-tests/.../steps/HookDispatchSteps.java` | none | CREATE_NEW | No existing step class owns the hook domain (glue grep for hook/listener/observer step patterns returned zero); step defs are domain-split per project convention, and hook phrasings are deliberately distinct from `RuntimeDispatchSteps` patterns to avoid glue collisions |

## Wave: DISTILL / [REF] Final Wave Review Gate (2026-07-16)

Consolidated mandatory review over the full 4-wave chain; Forge N/A (no DEVOPS wave ran -- recorded, not inferred as pass). Density expansion menu skipped per `ask-intelligent` (decisions were user-reviewed interactively at each wave).

| Reviewer | Scope | Verdict | Blockers/High | Conditions and disposition |
| --- | --- | --- | --- | --- |
| Eclipse (`nw-product-owner-reviewer`) | DISCUSS sections | conditionally_approved | 0 / 0 | Phantom `FlagZen.configure()` in `docs/product/architecture/brief.md` driving-ports line -- FIXED same day (brief corrected); DISCUSS elevator pitches stand as historical record per Changed Assumptions |
| Architect (`nw-solution-architect-reviewer`) | DESIGN sections + ADR-024..030 | approved | 0 / 0 | none -- D1/D6/D7/ADR-030 coherence with the AT set validated |
| Sentinel (`nw-acceptance-designer-reviewer`) | DISTILL sections + 7 .feature files + scaffold + checklist | approved (after fix) | 0 / 0 | HIGH `@contract-shape` tags missing on 25 scenarios -- FIXED same day per Sentinel's mapping (13 bounded-change / 9 pure-function / 3 unbounded-preservation), re-verified by Sentinel |

DELIVER-scope obligations carried forward: v1.1.x JMH baseline as first commit (ADR-030); driving-port purity validated during step implementation; charter hand-authoring + `des verify-charter-filled` before each slice's EXAMINE (template is a live packaging defect, upstream-issues #1); reviewer dispatches were unblocked via user-authorized `des wave-clear` (framework defect record: upstream-issues #4).

## Wave: DELIVER / [REF] Implementation Summary

All 7 slices shipped 2026-07-16..17 through the atdd_pure carpaccio loop (entry gate, A_GREEN, EXAMINE with per-slice charters, separate-instance refactor, independent review, trailer-sealed commit, behavioral SliceCommitVerified). Runtime: `DispatchHook`/`DispatchEvent`/`DispatchOutcome`/`HookFailureHandler` SPI in `flagzen-core`, internal `DispatchHookNotifier` (isolation contract, NOOP zero-allocation fast path), emission at every `resolveVariant()` exit path across all 10 generated proxy shapes, `FeatureMetadata` default-method evolution (`createProxy/4` + `metadataVersion()`) with the ADR-025 stale-metadata diagnostic, Spring auto-config hook-bean injection (D8). New publishable `flagzen-hooks` module: `UsageStatisticsCollector`/`UsageSnapshot` (LongAdder, variant-value-bounded keys), `DeadFlagReport` and `HotspotRanking` as pure functions over the snapshot. Compile-time: unused-variant WARNING with both ADR-029 suppression paths, REQUIRED error untouched.

## Wave: DELIVER / [REF] Scenarios Green

31 of 31 scenarios green, 0 @pending (2026-07-17 ~19:45, suite total 318 completed / 0 failed / 27 skipped — the 27 are pre-existing `@spring-test`-class skips). Per-slice EXAMINE: 7 PASS charters; feature-end hostile EXAMINE: 2 critical charters PASS.

## Wave: DELIVER / [REF] Quality Gates

| Gate | Outcome |
| --- | --- |
| Per-slice reviews | 7 x APPROVED (slice-04 on iteration 2 after test-budget consolidation) |
| Feature-scope refactor | bc346b4 (modest coherence batch; per-slice passes were thorough) |
| Deep review: correctness | APPROVED 0 blockers (concurrency, re-entrancy, event immutability, event-then-throw x isolation all verified) |
| Deep review: AT-completeness | conditionally approved -> remediated same-day (5 audit-pin scenarios, zero production gaps found) |
| Deep review: architecture | rejected pending revisions -> remediated same-day (C1 ADR-025 diagnostic, C2 D8 Spring seam, H1 ArchUnit suite all implemented; f46a4c3) |
| ArchUnit | 4 rules live, passing strict (was: falsely claimed, D17) |
| Regression ladder | 7 per-slice pytest files, all green on every seal |
| Mutation testing | see PITest note below |

## Wave: DELIVER / [REF] KPI-2 JMH Parity (honest report)

Hook-free v1.2 vs the committed v1.1.x baseline (same machine, 2 runs for variance):

| Benchmark | v1.1.x ns/op | v1.2 run1 | v1.2 run2 | delta |
| --- | --- | --- | --- | --- |
| stringMapDispatch | 3.656 | 4.063 | 3.997 | +9..11% (~+0.4 ns) |
| conditionOrderedIntDispatch | 4.813 | 5.112 | 5.136 | +6..7% (~+0.3 ns) |
| dispatcherResolve (control) | 3.951 | 3.873 | 3.864 | -2% |

Verdict: the strict "no statistically significant regression" reading FAILS (CIs are ultra-tight; even the control moved "significantly", showing environmental drift ~2%, but the +0.3-0.4 ns on proxy dispatch is consistent across runs and plausibly real — the generated code now carries a notifier field + guarded NOOP call). Absolute cost: ~0.4 ns on a ~3.7 ns operation; any real provider lookup dwarfs it. The provisional 50 ns hook-present budget is 10-14x the entire dispatch (session log D4). ROUTED TO ATTILA: accept the measured cost as the KPI-2 verdict (recommended: the gate's intent was "no meaningful hot-path cost", which holds), or investigate the emission codegen for a zero-cost hook-free shape.

**Decision (Attila, 2026-10-27): ACCEPTED.** The measured +0.3-0.4 ns/op hook-free cost is the KPI-2 verdict; no zero-cost codegen investigation. The gate's intent ("no meaningful hot-path cost") holds. Recorded in the v1.2.0 CHANGELOG entry.

**ADR-027 amendment (Attila, 2026-10-27): APPLIED.** Session-log D12 (handler-thrown `VirtualMachineError` was swallowed) fixed test-first; ADR-027 amended.

## Wave: DELIVER / [REF] Deferred / Open (post-M8)

- Hook-present 50 ns budget (ADR-030 D2, session-log D4): 10-14x the whole dispatch cost; left informational and non-gating by decision 2026-10-27 — revisit with a no-op-hook JMH measurement before tightening
- PROVIDER_ERROR outcome kind (v1.3, additive enum)
- Spring auto-registration of UsageStatisticsCollector (rejected P2, additive)
- Condition-shadow warning taxonomy (rejected W2, needs demand)
- Condition-ordered hook emission AT (implemented + unit-tested; acceptance fixture lacks @Condition features — declared gap, D5)
- Docs/README: hooks are Javadoc-only; Vera flagged discoverability in 3 EXAMINEs (M12-continuous work for the v1.2.0 release notes)
- Examiner UX suggestions: hook ordering guarantee documentation, snapshot export helpers, build-summary surfacing of the warning

## Wave: DELIVER / [REF] Pre-requisites Honored

JMH baseline captured BEFORE any hook change (949515b, ADR-030); charters hand-authored per slice (framework template defect, upstream-issues #1); behavioral SliceCommitVerified route via per-slice regression files (upstream-issues #7 workaround, D11/D14).

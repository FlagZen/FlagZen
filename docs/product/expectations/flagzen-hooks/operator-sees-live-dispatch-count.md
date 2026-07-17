# Operator sees a live count of flag dispatches through one registered hook

ID: EXP-flagzen-hooks-1 · Spec rows: slice-01 · Persona: Mei-Lin Chen, platform engineer on a
shared Kubernetes cluster who wants flag behavior visible in her own tooling without
provider-specific instrumentation

## Intent

Operator sees a live count of flag dispatches through one registered hook. Before: a variant
misbehaves in production and nothing in Mei-Lin's observability stack can say which variant
served which request. After: Mei-Lin registers a hook with one configuration line; on the next
checkout request her counter shows how many dispatches each variant served. Decision enabled:
continue the ramp or roll it back, based on which variant actually serves traffic.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define a feature flag named `checkout-flow` with at least two
variants, register ONE hook that counts dispatches, then drive several dispatches of that flag.

## Charter

Explore FlagZen's hook observability via a scratch Java consumer to verify that one registered
hook makes flag-dispatch traffic countable, per variant, while dispatches happen. Probe beyond
the happy path the way a platform engineer deciding a ramp would: read the count mid-stream,
dispatch zero times, dispatch a burst, mix variants — and look for any way the count could
mislead her continue-or-rollback decision.

## Expected observations (oracle)

- After several dispatches of `checkout-flow`, the operator reads a nonzero count from her
  hook, broken down by variant, and the per-variant counts sum to the number of dispatches
  actually made.
- The count is live: reading it partway through a run of dispatches shows fewer dispatches
  than reading it after the run completes.
- Each dispatch is attributed to the variant that actually served it, not to a fixed or wrong
  variant.
- Negative: before any dispatch happens, the counter must NOT show a nonzero count (no phantom
  dispatches).
- Negative: while dispatches genuinely happen, the registered hook's count must NOT stay at
  zero — a silent zero would falsely tell the operator "no traffic" while traffic flows.
- Negative: registering the counting hook must NOT change which variant a request is served —
  observing traffic must not alter it.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|
| 2026-07-16 | nw-user-examiner | PASS | Verified all oracle lines via scratch JUnit test covering checkout-flow flag with STREAMLINED/CLASSIC variants. (1) Counter hook recorded nonzero per-variant counts matching dispatches: 3 STREAMLINED → count 3, 2 STREAMLINED + 3 CLASSIC → counts 2 + 3. (2) Live count confirmed: mid-stream after 2 dispatches showed 2, final after 4 showed 4. (3) Variant attribution correct: each dispatch credited to the variant that served it. Negative tests all pass: (4) No phantom dispatches before any dispatch (counter empty). (5) Not silent zero: 5 dispatches produced count 5. (6) Hook registration does not alter dispatch behavior (dispatch returned correct variant). Public API: FlagZen.dispatcher(config -> { config.provider(provider); config.hook(hook); }), DispatchHook SPI, DispatchEvent.variantValue(). |
| 2026-07-17 | nw-user-examiner | PASS | Hostile re-walk via 12 JUnit test scenarios on checkout-flow flag with STREAMLINED/CLASSIC variants. (1) Counter hook records per-variant counts matching dispatches exactly: 3 STREAMLINED→count 3, 2+3 mixed→counts 2+3. (2) Count is LIVE: mid-stream after 2 showed 2, final after 4 showed 4. (3) Each dispatch attributed to correct variant. (4) Negative: no phantom dispatches before dispatch (counter=0). (5) Negative: count not silent zero—5 dispatches produced count 5. (6) Negative: hook registration preserves variant resolution. (7) Same hook instance registered twice: receives twice, system stable. (8) Counting hook accurate while concurrent throwing hook fails. (9) Hook sees FLAG_MISSING for absent flag value. (10) Cross-slice state stable: no corruption between counting and failure handling. |

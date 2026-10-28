# Application dispatch survives any misbehaving hook, and the operator learns the hook failed

ID: EXP-flagzen-hooks-2 · Spec rows: slice-02 · Persona: Mei-Lin Chen, platform engineer —
gatekeeper for what runs on shared production paths; she will not attach an observability
add-on to the checkout hot path if a bug in that add-on can take payments down

## Intent

Application dispatch survives any misbehaving hook, and the operator learns the hook failed.
Before: adopting any dispatch instrumentation means accepting that an instrumentation bug can
break checkout. After: Mei-Lin deploys a hook that (unknown to her) throws
NullPointerException on every event; checkout keeps serving the right behavior flawlessly, and
her error log shows the hook failure with the hook's identity and the exception so she can fix
the hook. Decision enabled: approve hooks for production paths on the shared cluster — the
blast radius of a broken hook is provably zero.

## Preconditions

FlagZen is a Java 17+ library in a Gradle monorepo at this repo's root. The execution surface
is the project's own Gradle/JUnit runner (Java 17+), not any other runtime: author a small
throwaway consumer program — a scratch JUnit test in the examples module, or an equivalent
scratch consumer compiled against the library's public API — and run it with `./gradlew test`
(or the module-scoped equivalent). Build the consumer only from the library's public
documentation (README/Javadoc): define a feature flag named `checkout-flow` with at least two
variants, register a dispatch hook exactly the way the docs show (one configuration line —
that capability shipped in the previous slice), but make the hook's body defective, then drive
dispatches of that flag through it.

## Charter

Explore what happens to a consuming application when its registered dispatch hook is broken,
the way a gatekeeper deciding whether hooks may touch the checkout hot path would. Deploy a
hook that throws on every event and watch two things at once: does every dispatch still serve
the correct variant to the caller, and does the operator get told — with enough identity and
detail to find and fix the offending hook? Probe beyond the single obvious breakage: a hook
that throws a different exception type, a hook that fails only on some events, several hooks
where only one is broken (do the healthy ones keep observing?), a hook broken from the very
first dispatch. Hunt for any way a misbehaving hook could either leak its failure into the
application's behavior or fail invisibly.

## Expected observations (oracle)

- With a hook that throws on every event registered, every dispatch of `checkout-flow` still
  returns the correct variant behavior to the application caller — same answers as with no
  hook attached, for every dispatch, from the first one onward.
- The operator finds a failure record (error log or equivalent operator-visible signal) that
  identifies WHICH hook failed and carries the exception that caused it — enough for Mei-Lin
  to locate and fix the defective hook without guessing.
- Negative: the hook's exception must NOT propagate to the application caller — dispatch must
  never throw, hang, or return a wrong/missing variant because a hook misbehaved.
- Negative: the failure must NOT be silent — a throwing hook must NOT leave zero
  operator-visible trace, and the failure record must NOT omit the hook's identity or the
  exception (a bare "something failed" does not let her fix it).
- Negative: the system must NOT report the hook as working (or stay indistinguishable from a
  healthy-hook run on the operator's side) while the hook is in fact failing on every event.

## Session log (append-only)

| date | examiner | verdict | observations |
|------|----------|---------|--------------|
| 2026-07-17 | nw-user-examiner | PASS | Hostile re-walk via 12 JUnit test scenarios testing hook failure isolation. (1) Throwing hook on every event → dispatch returns correct variant unchanged. (2) Failure logged with hook class and RuntimeException identity. (3) Negative: hook exception does NOT propagate to caller. (4) Negative: failure NOT silent—System.Logger com.flagzen.hooks logged failure. (5) Multiple hooks (healthy + throwing) → healthy hook continues observing all events. (6) Conditional throwing hook (odd/even) → partial failures don't leak. (7) Hook sees FLAG_MISSING outcome before exception. (8) Custom HookFailureHandler receives hook, event, and Throwable. (9) Same throwing hook registered twice → both fail independently, dispatch succeeds. (10) Failure handler + counting hook cross-slice independent. |

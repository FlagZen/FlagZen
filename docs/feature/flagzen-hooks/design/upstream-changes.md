# Upstream Changes — flagzen-hooks DESIGN (2026-07-16)

For the product owner. One correction discovered during existing-system analysis; user decided naming option (i) on 2026-07-16.

## `FlagZen.configure()` does not exist

**Fact** (verified in source): the only FlagZen factory is
`FlagZen.dispatcher(Consumer<FlagZenConfiguration>)`
(`flagzen-core/src/main/java/com/flagzen/FlagZen.java`). There is no `configure()` method
anywhere in the public API.

**Where the phantom appears upstream:**

| Artifact | Occurrence |
| --- | --- |
| `docs/feature/flagzen-hooks/feature-delta.md` (DISCUSS, US-1 elevator pitch) | "`FlagZen.configure(c -> c.hook(loggingHook))`" |
| `docs/feature/flagzen-hooks/feature-delta.md` (DISCUSS, Driving Ports) | "`FlagZen.configure()` / `FlagZen.dispatcher()`" listed as one port |
| `docs/product/journeys/flag-observability.yaml` (step 1) | `displayed_as: "FlagZen.configure(c -> c.hook(myHook))"` and design lever "existing FlagZen.configure() pattern" |
| `docs/product/architecture/brief.md` (For Acceptance Designer) | lists "`FlagZen.dispatcher()`, `FlagZen.configure()`" — the second is phantom |

**Decision (user, naming option i)**: keep `dispatcher()` as the single factory; no alias.
Registration form: `FlagZen.dispatcher(c -> c.provider(p).hook(h))` — one line, so the
KPI-1 "<= 3 lines" target still holds comfortably.

**Corrections applied in DESIGN:**

- `docs/product/journeys/flag-observability.yaml` — `displayed_as` and design lever fixed, changelog entry added
- `docs/feature/flagzen-hooks/feature-delta.md` — `## Changed Assumptions` section records the discrepancy; DISCUSS sections stand unedited as historical record

**Not corrected (owner's call whether to touch):** the brief's "For Acceptance Designer"
line naming `FlagZen.configure()` predates this feature (ssot-bootstrap); recommend fixing
in the next brief edit.

**Impact on downstream waves:** UAT scenario wordings are business-level ("registers a
hook via the FlagZen configuration") and stand unchanged. Acceptance tests (DISTILL) MUST
drive `FlagZen.dispatcher(...)`; the DISTILL handoff carries this annotation.

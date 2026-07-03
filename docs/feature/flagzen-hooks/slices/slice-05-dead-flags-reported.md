# Slice 05: Dead Flags Reported

- **Value statement**: Developer gets dead-flag removal candidates backed by an explicit evidence window.
- **Story / Job / KPI**: US-4 | JOB-007 | KPI-5
- **Effort**: <= 1 day

## Learning Hypothesis

Diffing the compiled feature inventory (generated `{Feature}_FlagZenMetadata` ServiceLoader registry -- already exists) against observed usage yields removal candidates developers actually trust -- provided the report presents an explicit observation window (evidence, not verdict), defusing the seasonal-flag false-positive anxiety.

## Scope

In: dead-flag report listing every compiled feature with zero observed dispatches in the window; window start stated in the report; active features never listed.

Out: "registered since" ages (not knowable), cross-module inventory completeness caveats beyond a documented note (journey step 4 failure mode), auto-deletion of anything.

## Dependencies

slice-04 (usage snapshot is the "what was observed" side).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: compiled-but-never-dispatched feature -> appears in the report with window
- [x] User-verifiable: Marco sees `legacy-invoice-format: 0 dispatches since <window start>`
- [x] Backward-only dependency (04)

## Demo

Compile a fixture with `legacy-invoice-format` and `checkout-flow`; dispatch only `checkout-flow`; request the report; show exactly one candidate with the window start.

## UAT Coverage

US-4 all 3 scenarios (candidate listed, active flag absent, seasonal-flag anxiety path via explicit window).

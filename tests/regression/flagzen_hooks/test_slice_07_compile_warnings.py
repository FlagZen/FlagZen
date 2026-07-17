"""Regression protection for flagzen-hooks slice-07 (compile-time warnings)."""

from __future__ import annotations

from conftest import GradleSuiteResult, scenarios_tagged


def test_slice_07_scenarios_stay_green(gradle_suite: GradleSuiteResult) -> None:
    """Every @slice-07 scenario passes in the real Gradle acceptance suite."""
    assert gradle_suite.returncode == 0, f"suite failed:\n{gradle_suite.tail}"
    expected = scenarios_tagged("@slice-07")
    assert expected, "no @slice-07 scenarios found — scenario SSOT moved?"
    failing = {
        name: gradle_suite.scenario_status.get(name, "missing") for name in expected
    }
    assert all(v == "passed" for v in failing.values()), f"slice-07 regressions: {failing}"

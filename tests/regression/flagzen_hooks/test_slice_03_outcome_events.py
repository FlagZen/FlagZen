"""Regression protection for flagzen-hooks slice-03 (outcome-event taxonomy)."""

from __future__ import annotations

from conftest import GradleSuiteResult, scenarios_tagged


def test_slice_03_scenarios_stay_green(gradle_suite: GradleSuiteResult) -> None:
    """Every @slice-03 scenario passes in the real Gradle acceptance suite."""
    assert gradle_suite.returncode == 0, f"suite failed:\n{gradle_suite.tail}"
    expected = scenarios_tagged("@slice-03")
    assert expected, "no @slice-03 scenarios found — scenario SSOT moved?"
    failing = {
        name: gradle_suite.scenario_status.get(name, "missing") for name in expected
    }
    assert all(v == "passed" for v in failing.values()), f"slice-03 regressions: {failing}"

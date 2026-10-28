"""Regression protection for flagzen-hooks slice-06 (hotspot ranking)."""

from __future__ import annotations

from conftest import GradleSuiteResult, scenarios_tagged


def test_slice_06_scenarios_stay_green(gradle_suite: GradleSuiteResult) -> None:
    """Every @slice-06 scenario passes in the real Gradle acceptance suite."""
    assert gradle_suite.returncode == 0, f"suite failed:\n{gradle_suite.tail}"
    expected = scenarios_tagged("@slice-06")
    assert expected, "no @slice-06 scenarios found — scenario SSOT moved?"
    failing = {
        name: gradle_suite.scenario_status.get(name, "missing") for name in expected
    }
    assert all(v == "passed" for v in failing.values()), f"slice-06 regressions: {failing}"

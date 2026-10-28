"""Regression protection for flagzen-hooks slice-01 (walking skeleton)."""

from __future__ import annotations

from conftest import GradleSuiteResult, scenarios_tagged


def test_slice_01_scenarios_stay_green(gradle_suite: GradleSuiteResult) -> None:
    """Every @slice-01 scenario passes in the real Gradle acceptance suite."""
    assert gradle_suite.returncode == 0, f"suite failed:\n{gradle_suite.tail}"
    expected = scenarios_tagged("@slice-01")
    assert expected, "no @slice-01 scenarios found — scenario SSOT moved?"
    failing = {
        name: gradle_suite.scenario_status.get(name, "missing") for name in expected
    }
    assert all(v == "passed" for v in failing.values()), f"slice-01 regressions: {failing}"

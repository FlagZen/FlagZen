"""Shared fixture for flagzen-hooks per-slice regression files (JVM bridge).

The nWave DES regression gate resolves per-slice pytest files by the
convention ``tests/**/flagzen_hooks/test_slice_NN_*.py`` and runs them
behaviorally. This repo's real contract suite is Gradle/Cucumber-JVM
(no JVM adapter in DES yet — upstream-issues #7), so the fixture below
runs the ACTUAL Gradle acceptance suite once per pytest session and
exposes per-scenario results parsed from the JUnit XML; each slice file
asserts its own ``@slice-NN``-tagged scenarios passed.

Delete this directory when nWave ships a JVM contract-gate adapter.
Authorized: AUTONOMOUS-SESSION-2026-07-16.md D11/D14.
"""

from __future__ import annotations

import pathlib
import re
import subprocess
import xml.etree.ElementTree as ET

import pytest

_REPO_ROOT = pathlib.Path(__file__).resolve().parents[3]
_FEATURE_DIR = _REPO_ROOT / "tests" / "acceptance" / "flagzen-hooks"
_RESULTS_DIR = (
    _REPO_ROOT / "flagzen-acceptance-tests" / "build" / "test-results" / "test"
)


class GradleSuiteResult:
    """Outcome of one full Gradle acceptance-suite run."""

    def __init__(self, returncode: int, scenario_status: dict[str, str], tail: str):
        self.returncode = returncode
        self.scenario_status = scenario_status  # name -> "passed"|"failed"|"skipped"
        self.tail = tail


def scenarios_tagged(slice_tag: str) -> list[str]:
    """Scenario names carrying ``@slice-NN`` in the feature files (scenario SSOT)."""
    names: list[str] = []
    for feature_file in sorted(_FEATURE_DIR.glob("*.feature")):
        pending_tags: list[str] = []
        for line in feature_file.read_text().splitlines():
            stripped = line.strip()
            if stripped.startswith("@"):
                pending_tags.extend(stripped.split())
            elif stripped.startswith("Scenario"):
                name = stripped.split(":", 1)[1].strip()
                if slice_tag in pending_tags:
                    names.append(name)
                pending_tags = []
            elif not stripped.startswith("#") and stripped:
                pending_tags = []
    return names


@pytest.fixture(scope="session")
def gradle_suite() -> GradleSuiteResult:
    """Run the full Gradle acceptance suite once; parse per-scenario results."""
    proc = subprocess.run(
        ["./gradlew", ":flagzen-acceptance-tests:test", "--rerun", "--console=plain"],
        cwd=_REPO_ROOT,
        capture_output=True,
        text=True,
        timeout=1800,
    )
    status: dict[str, str] = {}
    for xml_file in _RESULTS_DIR.glob("*.xml"):
        try:
            root = ET.parse(xml_file).getroot()
        except ET.ParseError:
            continue
        for case in root.iter("testcase"):
            name = re.sub(r"\s*\(#\d+\)$", "", case.get("name", ""))
            if case.find("failure") is not None or case.find("error") is not None:
                status[name] = "failed"
            elif case.find("skipped") is not None:
                status.setdefault(name, "skipped")
            else:
                status.setdefault(name, "passed")
    return GradleSuiteResult(
        proc.returncode, status, (proc.stdout or "")[-2000:] + (proc.stderr or "")[-1000:]
    )

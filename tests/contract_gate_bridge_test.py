"""nWave contract-gate bridge — pytest -> Gradle (JVM adapter stopgap).

The nWave DES contract gate (``des run-contract-gate``) ships only pytest and
vitest adapters, so on this Gradle/Java repository it collects zero tests and
fails vacuously (exit 5) — see
``docs/feature/flagzen-hooks/distill/upstream-issues.md`` #7. This bridge makes
the gate honest instead of vacuous: pytest collects this one test, which runs
the repository's REAL contract suite (the full Gradle acceptance-test build).

Delete this file when nWave ships a JVM/Gradle contract-gate adapter.

Authorized: AUTONOMOUS-SESSION-2026-07-16.md decision D11 (2026-07-17).
"""

from __future__ import annotations

import pathlib
import subprocess

import pytest

_REPO_ROOT = pathlib.Path(__file__).resolve().parent.parent


@pytest.mark.acceptance
def test_gradle_contract_suite_is_green() -> None:
    """The whole-tree Java contract suite (Gradle acceptance tests) passes."""
    result = subprocess.run(
        ["./gradlew", ":flagzen-acceptance-tests:test", "--console=plain"],
        cwd=_REPO_ROOT,
        capture_output=True,
        text=True,
        timeout=1800,
    )
    assert result.returncode == 0, (
        "Gradle contract suite failed (exit "
        f"{result.returncode}):\n{result.stdout[-3000:]}\n{result.stderr[-2000:]}"
    )

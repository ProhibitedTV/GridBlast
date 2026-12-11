#!/usr/bin/env python3
"""Summarize emulator job failures without changing the required CI pass gate.

A failed Android emulator action may fail before our test script runs (SDK
download/boot), inside adb/package manager, or in real UI assertions. The
diagnosis here is advisory: it never converts a failed job into a success.
"""
from __future__ import annotations

import argparse
import os
from pathlib import Path
import re
import xml.etree.ElementTree as ET


INFRA_SIGNATURES = (
    re.compile(r"Failure calling service package: Broken pipe \(32\)", re.I),
    re.compile(r"Error reading Zip content from a SeekableByteChannel", re.I),
    re.compile(r"\bdevice offline\b", re.I),
    re.compile(r"no devices/emulators found", re.I),
    re.compile(r"adb: .*device .* not found", re.I),
    re.compile(r"unable to connect to adb daemon", re.I),
    re.compile(r"failed to connect to localhost:5554", re.I),
    re.compile(r"could not connect to TCP port 5554: Connection refused", re.I),
)
ASSERTION_SIGNATURES = (
    re.compile(r"\b(?:java\.lang\.)?AssertionError:", re.I),
    re.compile(r"\bAssertionFailedError:", re.I),
    re.compile(r"\bComposeNotIdleException:", re.I),
    re.compile(r"\bComposeTimeoutException:", re.I),
)


AGP_INCOMPLETE_RUN = re.compile(r"Test run failed to complete\. Expected \d+ tests, received \d+")
AGP_ABORTED_TEST = "Test failed with status -1"


def junit_failure_counts(build_dir: Path) -> tuple[int, int]:
    """Return genuine failed cases and AGP's interrupted-run placeholders."""
    failed = interrupted = 0
    roots = (build_dir / "outputs/androidTest-results", build_dir / "test-results")
    for directory in roots:
        if not directory.exists():
            continue
        for xml_file in directory.rglob("*.xml"):
            try:
                root = ET.parse(xml_file).getroot()
            except (ET.ParseError, OSError):
                continue

            def entries(case: ET.Element) -> list[ET.Element]:
                return [child for child in case if child.tag in ("failure", "error")]

            def diagnostic(entry: ET.Element) -> str:
                return (entry.text or entry.get("message") or "").strip()

            def incomplete_marker(case: ET.Element, entry: ET.Element) -> bool:
                return (
                    case.get("classname") == "android-test"
                    and case.get("name") == "testRunFailed"
                    and AGP_INCOMPLETE_RUN.fullmatch(diagnostic(entry)) is not None
                )

            cases = list(root.iter("testcase"))
            incomplete_run = any(incomplete_marker(case, entry) for case in cases for entry in entries(case))
            for case in cases:
                failures = entries(case)
                if not failures:
                    continue
                if all(
                    incomplete_marker(case, entry)
                    or (
                        incomplete_run
                        and diagnostic(entry) == AGP_ABORTED_TEST
                        and not (entry.get("type") or "").strip()
                        and (entry.get("message") or "").strip() in ("", AGP_ABORTED_TEST)
                    )
                    for entry in failures
                ):
                    interrupted += 1
                else:
                    failed += 1
    return failed, interrupted


def failing_test_cases(build_dir: Path) -> int:
    return junit_failure_counts(build_dir)[0]


def classify(outcome: str, phase: str, log: str, failed_tests: int = 0) -> tuple[str, str]:
    """Classification is for triage only; never override GitHub job outcome."""
    if outcome == "success":
        return "passed", "The emulator action passed. All required checks remain enforced."
    if outcome in ("cancelled", "skipped"):
        return "not evaluated", "The action did not complete; do not interpret this as a test pass."
    if outcome != "failure":
        return "unclassified", "The emulator action has no final failure or success result."
    if not phase:
        return (
            "likely infrastructure (setup/boot)",
            "The GridBlast test script never started. Inspect system-image download, emulator provisioning and cold boot in the action log.",
        )
    if failed_tests or any(sig.search(log) for sig in ASSERTION_SIGNATURES):
        return (
            "test assertion failure",
            "A JUnit failure or assertion is recorded. Treat this as a test regression until investigated; do not auto-retry it away.",
        )
    if any(sig.search(log) for sig in INFRA_SIGNATURES):
        return (
            "likely infrastructure (adb/package service)",
            "A known transient emulator/adb signature is present without recorded assertion failures. Inspect raw logs and rerun only the affected job if appropriate.",
        )
    if phase in ("script-started", "adb-ready"):
        return (
            "likely infrastructure (device/configuration)",
            "The failure happened before UI instrumentation began. Inspect emulator/adb configuration diagnostics.",
        )
    return (
        "unclassified failure",
        "The test runner started, but evidence does not identify an assertion or known infrastructure signature. Investigate before choosing a rerun.",
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--outcome", required=True)
    parser.add_argument("--api", required=True)
    parser.add_argument("--profile", required=True)
    parser.add_argument("--diagnostics-dir", type=Path, required=True)
    args = parser.parse_args()

    directory: Path = args.diagnostics_dir
    directory.mkdir(parents=True, exist_ok=True)
    phase_file = directory / "phase.txt"
    phase = phase_file.read_text(encoding="utf-8").strip() if phase_file.exists() else ""
    test_log = directory / "gradle-connected-test.log"
    log = test_log.read_text(encoding="utf-8", errors="replace") if test_log.exists() else ""
    assertion_count, interruption_count = junit_failure_counts(Path("app/build"))
    label, details = classify(args.outcome, phase, log, assertion_count)

    report = (
        f"### GridBlast emulator CI triage: API {args.api} / {args.profile}\n\n"
        f"- **Action outcome:** {args.outcome} (unchanged by diagnostics)\n"
        f"- **Advisory classification:** {label}\n"
        f"- **Last recorded phase:** {phase or 'script not started'}\n"
        f"- **JUnit test cases with explicit failures/errors:** {assertion_count}\n"
        f"- **JUnit interrupted-run placeholders:** {interruption_count}\n\n"
        f"{details}\n\n"
        "The full emulator action log remains the source of truth. "
        "Passing assertions, real save recovery and APK upgrade checks are never waived. "
        "See [CI reliability issue #60](https://github.com/ProhibitedTV/GridBlast/issues/60).\n"
    )
    (directory / "triage.md").write_text(report, encoding="utf-8")
    print(report)
    summary_path = os.environ.get("GITHUB_STEP_SUMMARY")
    if summary_path:
        with open(summary_path, "a", encoding="utf-8") as summary:
            summary.write(report + "\n")


if __name__ == "__main__":
    main()

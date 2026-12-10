"""Pure Python regressions for advisory Android emulator failure triage."""
import os
import subprocess
import unittest
from pathlib import Path
from tempfile import TemporaryDirectory

from report_emulator_ci import classify, failing_test_cases, read_failure_evidence


class EmulatorFailureTriageTest(unittest.TestCase):
    def test_pre_script_failure_is_provisioning_not_gameplay(self):
        label, _ = classify("failure", "", "")
        self.assertEqual(label, "likely infrastructure (setup/boot)")

    def test_package_manager_broken_pipe_is_infrastructure(self):
        label, _ = classify(
            "failure", "ui-tests",
            "Failure calling service package: Broken pipe (32) while uninstalling",
        )
        self.assertEqual(label, "likely infrastructure (adb/package service)")

    def test_sdk_image_corruption_is_infrastructure(self):
        label, _ = classify(
            "failure", "ui-tests",
            "Error reading Zip content from a SeekableByteChannel",
        )
        self.assertEqual(label, "likely infrastructure (adb/package service)")

    def test_assertion_takes_precedence_over_adb_signature(self):
        label, _ = classify(
            "failure", "ui-tests",
            "java.lang.AssertionError: wrong score\nFailure calling service package: Broken pipe (32)",
        )
        self.assertEqual(label, "test assertion failure")

    def test_junit_failure_takes_precedence_even_without_text(self):
        label, _ = classify("failure", "ui-tests", "", failed_tests=1)
        self.assertEqual(label, "test assertion failure")

    def test_unknown_test_failure_is_not_dismissed_as_infrastructure(self):
        label, _ = classify("failure", "ui-tests", "Gradle failed unexpectedly")
        self.assertEqual(label, "unclassified failure")

    def test_success_is_never_downgraded_based_on_incidental_log(self):
        label, _ = classify("success", "completed", "java.lang.AssertionError:")
        self.assertEqual(label, "passed")

    def test_cancelled_is_never_called_passed(self):
        label, _ = classify("cancelled", "", "")
        self.assertEqual(label, "not evaluated")

    def test_post_gradle_failure_uses_named_logs_and_not_teardown(self):
        with TemporaryDirectory() as temp:
            diagnostics = Path(temp) / "emulator-diagnostics"
            screenshots = Path(temp) / "emulator-screenshots"
            diagnostics.mkdir()
            screenshots.mkdir()
            (diagnostics / "gradle-connected-test.log").write_text("BUILD SUCCESSFUL")
            (diagnostics / "post-run.txt").write_text("no devices/emulators found")
            log, names = read_failure_evidence(diagnostics, screenshots)
            self.assertEqual(names, ["gradle-connected-test.log"])
            self.assertEqual(classify("failure", "process-recovery", log)[0], "unclassified failure")

            (diagnostics / "post-gradle-adb.log").write_text(
                "Failure calling service package: Broken pipe (32)"
            )
            log, _ = read_failure_evidence(diagnostics, screenshots)
            self.assertEqual(classify("failure", "post-gradle-install", log)[0],
                             "likely infrastructure (adb/package service)")

            (screenshots / "GridBlast-upgrade-verify.txt").write_text(
                "FAILURES!!!\nTests run: 1,  Failures: 1"
            )
            log, names = read_failure_evidence(diagnostics, screenshots)
            self.assertIn("GridBlast-upgrade-verify.txt", names)
            self.assertEqual(classify("failure", "apk-upgrade", log)[0], "test assertion failure")

    def test_explicit_junit_failure_even_if_phase_marker_missing(self):
        self.assertEqual(classify("failure", "", "", 1)[0], "test assertion failure")

    def test_required_adb_captures_stdout_failure_and_preserves_exit_status(self):
        helper = Path(__file__).with_name("emulator-test-diagnostics.sh")
        with TemporaryDirectory() as temp:
            mock = Path(temp) / "adb"
            mock.write_text(
                '#!/bin/sh\nif [ "$1" = good ]; then echo ok; echo note >&2; exit 0; fi\n'
                'echo "Failure calling service package: Broken pipe (32)"; exit 7\n'
            )
            mock.chmod(0o755)
            log = Path(temp) / "adb.log"
            for invocation, expected in (("good", 0), ("install", 7)):
                result = subprocess.run(
                    ["sh", "-c", '. "$1"; record_required_adb "$2" "$3"', "sh",
                     str(helper), str(log), invocation],
                    env={**os.environ, "PATH": temp + os.pathsep + os.environ["PATH"]},
                    capture_output=True, text=True, timeout=5,
                )
                self.assertEqual(result.returncode, expected)
                if not expected:
                    self.assertEqual(result.stdout, "ok\n")
                    self.assertEqual(result.stderr, "note\n")
                    self.assertFalse(log.exists())
            self.assertIn("adb install (exit 7)", log.read_text())
            self.assertIn("Broken pipe (32)", log.read_text())

    def test_junit_xml_counts_real_failed_cases(self):
        with TemporaryDirectory() as temp:
            output = Path(temp) / "outputs/androidTest-results/connected"
            output.mkdir(parents=True)
            (output / "TEST-gridblast.xml").write_text(
                '<testsuite tests="2" failures="1">'
                '<testcase name="place"><failure message="wrong board"/></testcase>'
                '<testcase name="undo"/></testsuite>', encoding="utf-8"
            )
            self.assertEqual(failing_test_cases(Path(temp)), 1)

    def test_corrupted_partial_xml_is_not_falsely_called_assertion(self):
        with TemporaryDirectory() as temp:
            output = Path(temp) / "outputs/androidTest-results/connected"
            output.mkdir(parents=True)
            (output / "partial.xml").write_text("<testsuite>", encoding="utf-8")
            self.assertEqual(failing_test_cases(Path(temp)), 0)


if __name__ == "__main__":
    unittest.main()

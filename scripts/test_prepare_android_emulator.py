"""Test that emulator SDK provisioning retries only documented archive errors."""
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

from prepare_android_emulator import prepare


class EmulatorProvisioningTest(unittest.TestCase):
    def setUp(self):
        self.addCleanup(patch.stopall)
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.sdk = self.root / "sdk"
        self.diagnostics = self.root / "diagnostics"

    def install(self):
        for name in (
            "platform-tools/adb", "build-tools/37.0.0/aapt2",
            "platforms/android-35/android.jar", "emulator/emulator",
            "system-images/android-35/google_apis/x86_64/system.img",
        ):
            path = self.sdk / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_bytes(b"verified fixture")

    def test_corrupt_zip_even_with_zero_exit_gets_one_fresh_attempt(self):
        attempts = []

        def sdkmanager(command, **kwargs):
            if command[0] == "sdkmanager":
                self.assertIn("--channel=0", command)
                self.assertIn("system-images;android-35;google_apis;x86_64", command)
                attempts.append(kwargs["env"]["TMPDIR"])
                if len(attempts) == 1:
                    return subprocess.CompletedProcess(command, 0, "Warning: An error occurred while preparing SDK package Android Emulator: Error reading Zip content from a SeekableByteChannel.")
                self.install()
                return subprocess.CompletedProcess(command, 0, "Installed")
            self.assertEqual(command, [str(self.sdk / "emulator/emulator"), "-version"])
            return subprocess.CompletedProcess(command, 0, "Android emulator version verified")

        with patch.dict(os.environ, {"RUNNER_TEMP": str(self.root)}), patch("prepare_android_emulator.subprocess.run", side_effect=sdkmanager):
            self.assertTrue(prepare(self.sdk, "35", self.diagnostics))
        self.assertEqual(len(set(attempts)), 2)
        self.assertFalse(any(Path(path).exists() for path in attempts))

    def test_repeated_corruption_fails_closed_after_two_attempts(self):
        failure = subprocess.CompletedProcess(["sdkmanager"], 1, "Error reading Zip content from a SeekableByteChannel.")
        with patch("prepare_android_emulator.subprocess.run", return_value=failure) as runner:
            self.assertFalse(prepare(self.sdk, "35", self.diagnostics))
        self.assertEqual(runner.call_count, 2)

    def test_license_or_missing_package_never_gets_archive_retry(self):
        for result in (subprocess.CompletedProcess(["sdkmanager"], 1, "license unavailable"),
                       subprocess.CompletedProcess(["sdkmanager"], 0, "Install finished")):
            with self.subTest(result=result), patch("prepare_android_emulator.subprocess.run", return_value=result) as runner:
                self.assertFalse(prepare(self.sdk, "35", self.diagnostics))
                self.assertEqual(runner.call_count, 1)

    def test_unusable_emulator_binary_does_not_count_as_provisioned(self):
        self.install()
        outputs = [subprocess.CompletedProcess(["sdkmanager"], 0, "Install finished"),
                   subprocess.CompletedProcess(["emulator"], 1, "Loader failure")]
        with patch("prepare_android_emulator.subprocess.run", side_effect=outputs) as runner:
            self.assertFalse(prepare(self.sdk, "35", self.diagnostics))
            self.assertEqual(runner.call_count, 2)


if __name__ == "__main__":
    unittest.main()

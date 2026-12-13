#!/usr/bin/env python3
"""Provision the exact hosted emulator packages with one archive-only retry."""
import argparse
import os
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ARCHIVE_ERROR = re.compile(r"Error reading Zip content from a SeekableByteChannel", re.I)
PREPARATION_ERROR = re.compile(r"An error occurred while preparing SDK package", re.I)


def prepare(sdk: Path, api: str, diagnostics: Path) -> bool:
    image = f"system-images;android-{api};google_apis;x86_64"
    command = [
        "sdkmanager", "--sdk_root=" + str(sdk), "--install", "--channel=0",
        "platform-tools", "build-tools;37.0.0", f"platforms;android-{api}", "emulator", image,
    ]
    required_files = [
        sdk / "platform-tools/adb",
        sdk / "build-tools/37.0.0/aapt2",
        sdk / f"platforms/android-{api}/android.jar",
        sdk / "emulator/emulator",
        sdk / f"system-images/android-{api}/google_apis/x86_64/system.img",
    ]
    diagnostics.mkdir(parents=True, exist_ok=True)
    log = diagnostics / "sdk-emulator-provisioning.txt"
    for attempt in (1, 2):
        # Leave Android SDK paths and licenses intact. Isolate Java scratch
        # space per download instead of deleting caches or changing package versions.
        with TemporaryDirectory(prefix="gridblast-sdk-", dir=os.environ.get("RUNNER_TEMP")) as scratch:
            env = dict(os.environ)
            env["TMPDIR"] = scratch
            env["JAVA_TOOL_OPTIONS"] = (
                env.get("JAVA_TOOL_OPTIONS", "") + f' "-Djava.io.tmpdir={scratch}"'
            ).strip()
            result = subprocess.run(command, env=env, text=True, errors="replace",
                                    stdout=subprocess.PIPE, stderr=subprocess.STDOUT, check=False)
            version = None
            if not result.returncode and not PREPARATION_ERROR.search(result.stdout) and all(
                path.is_file() and path.stat().st_size > 0 for path in required_files
            ):
                version = subprocess.run([str(sdk / "emulator/emulator"), "-version"], text=True,
                                         errors="replace", stdout=subprocess.PIPE,
                                         stderr=subprocess.STDOUT, check=False)
            with log.open("a", encoding="utf-8") as stream:
                stream.write(f"Attempt {attempt}, SDK manager returned {result.returncode}\n")
                stream.write(result.stdout + "\n")
                if version is not None:
                    stream.write(version.stdout + "\n")
                for path in required_files:
                    stream.write(f"{path.relative_to(sdk)}: {'present' if path.is_file() else 'missing'}\n")
            if version is not None and not version.returncode:
                print(version.stdout.splitlines()[0] if version.stdout else "Emulator version check passed")
                return True
            if attempt == 1 and ARCHIVE_ERROR.search(result.stdout):
                print("Corrupt Android SDK archive reported; retrying provisioning once with fresh scratch.")
                continue
            print(f"Android SDK preflight failed; see {log}")
            return False
    return False


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--sdk", type=Path, required=True)
    parser.add_argument("--api", choices=("26", "29", "35", "36"), required=True)
    parser.add_argument("--diagnostics", type=Path, required=True)
    options = parser.parse_args()
    return 0 if prepare(options.sdk, options.api, options.diagnostics) else 1


if __name__ == "__main__":
    raise SystemExit(main())

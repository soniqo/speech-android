"""Exercise setup's LiteRT cache without network access or an Android SDK."""

import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import unittest
import zipfile


REPO = Path(__file__).resolve().parents[1]


class LiteRtSetupTest(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory(prefix="speech-setup-")
        self.addCleanup(self.temp.cleanup)
        self.root = Path(self.temp.name)
        self.script = (REPO / "setup.sh").read_text()
        shutil.copyfile(REPO / "setup.sh", self.root / "setup.sh")
        self.version = self.pin("LITERT_VERSION")
        self.cache = self.root / "litert"
        self.curl_log = self.root / "curl.log"
        self.archive = self.root / "litert.aar"
        self.make_archive()

        # Keep setup's unrelated submodule, ONNX Runtime and CMake work cached.
        (self.root / "speech-core").mkdir()
        (self.root / "speech-core/CMakeLists.txt").touch()
        (self.root / "ort/include").mkdir(parents=True)
        (self.root / "ort/version.txt").write_text(self.pin("ORT_VERSION") + "\n")
        (self.root / "ort/include/onnxruntime_c_api.h").write_text("#define ORT_API_VERSION 1\n")
        (self.root / "ort/include/onnxruntime_ep_c_api.h").write_text("struct OrtEpApi {\n")
        (self.root / "sdk").mkdir()
        (self.root / "sdk/build.gradle.kts").write_text('version = "1.0.0"\n')
        (self.root / "android-sdk/cmake/1.0.0").mkdir(parents=True)
        (self.root / "local.properties").write_text(f"sdk.dir={self.root}/android-sdk\n")

        (self.root / "bin").mkdir()
        curl = self.root / "bin/curl"
        curl.write_text('''#!/bin/bash
set -eu
printf '%s\\n' "$*" >> "$SETUP_TEST_CURL_LOG"
if [ "${SETUP_TEST_CURL_FAIL:-0}" = 1 ]; then exit 22; fi
while [ "$#" -gt 0 ]; do
    case "$1" in
        --output|-o) cp "$SETUP_TEST_ARCHIVE" "$2"; exit 0 ;;
    esac
    shift
done
exit 2
''')
        curl.chmod(0o755)

    def pin(self, name):
        return re.search(rf'^{name}="([^"]+)"', self.script, re.MULTILINE).group(1)

    def make_archive(self, abis=("arm64-v8a", "x86_64")):
        with zipfile.ZipFile(self.archive, "w") as archive:
            for abi in abis:
                archive.writestr(f"jni/{abi}/libLiteRt.so", f"new runtime {abi}")
                archive.writestr(f"jni/{abi}/libLiteRtGpuAccelerator.so", f"new GPU {abi}")

    def seed_cache(self, version=None, abis=("arm64-v8a", "x86_64")):
        self.cache.mkdir(exist_ok=True)
        for abi in abis:
            (self.cache / abi).mkdir(exist_ok=True)
            (self.cache / abi / "libLiteRt.so").write_text(f"old runtime {abi}")
            (self.cache / abi / "libLiteRtClGlAccelerator.so").write_text("old GPU")
        if version is not None:
            (self.cache / "version.txt").write_text(version + "\n")

    def run_setup(self, fail_download=False):
        env = os.environ.copy()
        env.pop("ANDROID_HOME", None)
        env.pop("ANDROID_SDK_ROOT", None)
        env.update(
            PATH=str(self.root / "bin") + os.pathsep + env["PATH"],
            SETUP_TEST_CURL_LOG=str(self.curl_log),
            SETUP_TEST_ARCHIVE=str(self.archive),
            SETUP_TEST_CURL_FAIL="1" if fail_download else "0",
        )
        return subprocess.run(
            ["bash", str(self.root / "setup.sh")], cwd=self.root, env=env,
            text=True, capture_output=True, timeout=15,
        )

    def assert_installed(self, result):
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertEqual(self.version, (self.cache / "version.txt").read_text().strip())
        for abi in ("arm64-v8a", "x86_64"):
            self.assertEqual(f"new runtime {abi}", (self.cache / abi / "libLiteRt.so").read_text())
            self.assertTrue((self.cache / abi / "libLiteRtGpuAccelerator.so").is_file())
            self.assertFalse((self.cache / abi / "libLiteRtClGlAccelerator.so").exists())
        self.assertEqual(1, len(self.curl_log.read_text().splitlines()))

    def test_fresh_install_then_offline_cache_hit(self):
        self.assert_installed(self.run_setup())
        result = self.run_setup(fail_download=True)
        self.assertEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertEqual(1, len(self.curl_log.read_text().splitlines()))

    def test_unversioned_cache_is_replaced(self):
        self.seed_cache()
        self.assert_installed(self.run_setup())

    def test_old_version_and_stale_libraries_are_replaced(self):
        self.seed_cache(version="0.0.0")
        (self.cache / "armeabi-v7a").mkdir()
        (self.cache / "armeabi-v7a/libLiteRt.so").write_text("stale 32-bit runtime")
        self.assert_installed(self.run_setup())
        self.assertFalse((self.cache / "armeabi-v7a").exists())

    def test_matching_version_with_missing_abi_is_repaired(self):
        self.seed_cache(version=self.version, abis=("arm64-v8a",))
        self.assert_installed(self.run_setup())

    def test_failed_download_preserves_existing_cache(self):
        self.seed_cache(version="0.0.0")
        result = self.run_setup(fail_download=True)
        self.assertNotEqual(0, result.returncode)
        self.assertEqual("0.0.0\n", (self.cache / "version.txt").read_text())
        self.assertEqual("old runtime arm64-v8a", (self.cache / "arm64-v8a/libLiteRt.so").read_text())

    def test_incomplete_archive_preserves_existing_cache(self):
        self.seed_cache(version="0.0.0")
        self.make_archive(abis=("arm64-v8a",))
        result = self.run_setup()
        self.assertNotEqual(0, result.returncode, result.stdout + result.stderr)
        self.assertEqual("0.0.0\n", (self.cache / "version.txt").read_text())
        self.assertEqual("old runtime arm64-v8a", (self.cache / "arm64-v8a/libLiteRt.so").read_text())


if __name__ == "__main__":
    unittest.main()

"""Regression tests for the bundled payload."""
import importlib.util
import os
import shutil
import sys
import tempfile
import unittest
from unittest import mock
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SERVER = ROOT / "app/src/main/assets/nx2a/payload/webgui/server.py"

def load_server():
    os.environ.setdefault("NX2A_REPO", str(Path(tempfile.gettempdir()) / "nx2a-test-repo"))
    sys.path.insert(0, str(SERVER.parent.parent))
    spec = importlib.util.spec_from_file_location("nx2a_server", SERVER)
    mod = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(mod)
    return mod

class RemovePathsTests(unittest.TestCase):
    """/api/rm must never delete outside allowed storage through symlinks."""
    @classmethod
    def setUpClass(cls):
        cls.server = load_server()
        cls.base = Path(tempfile.mkdtemp(prefix="nx2a-rm-"))
        cls.victim = cls.base / "victim"
        cls.victim.mkdir()
        (cls.victim / "keep.txt").write_text("keep")
    @classmethod
    def tearDownClass(cls):
        shutil.rmtree(cls.base, ignore_errors=True)
    def test_symlinked_parent_cannot_reach_outside_allowed_areas(self):
        link = self.base / "link"
        link.symlink_to(self.victim)
        result = self.server.remove_paths([str(link / "keep.txt")])
        self.assertEqual(result[0][1], "not allowed")
        self.assertTrue((self.victim / "keep.txt").exists())
    def test_symlink_target_survives_a_removal_attempt(self):
        link = self.base / "plain-link"
        link.symlink_to(self.victim)
        self.server.remove_paths([str(link)])
        self.assertTrue((self.victim / "keep.txt").exists())
    def test_storage_roots_and_app_files_are_protected(self):
        for path in ("/", "/root", "/sdcard", "/storage", "/root/.config/nx2android"):
            with self.subTest(path=path):
                self.assertEqual(self.server.remove_paths([path])[0][1], "not allowed")
    def test_paths_outside_allowed_prefixes_are_refused(self):
        self.assertEqual(self.server.remove_paths(["/etc/passwd"])[0][1], "not allowed")
        self.assertEqual(self.server.remove_paths(["/tmp/../etc/passwd"])[0][1], "not allowed")

class NormPathTests(unittest.TestCase):
    def setUp(self):
        self.server = load_server()
    def test_emulated_storage_maps_to_sdcard(self):
        self.assertEqual(self.server.norm_path("/storage/emulated/0/Switch"), "/sdcard/Switch")
        self.assertEqual(self.server.norm_path("/storage/self/primary/x"), "/sdcard/x")
    def test_unrelated_paths_are_unchanged(self):
        self.assertEqual(self.server.norm_path("/storage/1234-ABCD/games"), "/storage/1234-ABCD/games")
        self.assertEqual(self.server.norm_path("/sdcardx/y"), "/sdcardx/y")


class AutoDriverTests(unittest.TestCase):
    """Auto must only select Turnip for positively identified supported Adreno GPUs."""
    @classmethod
    def setUpClass(cls):
        cls.server = load_server()

    def test_supported_adreno_uses_installed_turnip_in_auto_mode(self):
        with tempfile.TemporaryDirectory(prefix="nx2a-turnip-") as temp:
            driver = Path(temp) / "libvulkan_freedreno.so"
            driver.write_bytes(b"app-local test driver")
            with mock.patch.object(self.server, "device_graphics_info", return_value={
                "gpu": "Adreno (TM) 750", "family": "Adreno 7xx", "turnip_supported": True
            }), mock.patch.object(self.server, "cfg", return_value={"turnip": str(driver)}), \
                 mock.patch.object(self.server, "profile_vulkan_driver", return_value=""):
                advice = self.server.auto_driver_for_game({})
            self.assertEqual(advice["driver"], str(driver))
            self.assertIn("Turnip", advice["reason"])

    def test_mali_keeps_android_vendor_vulkan(self):
        with mock.patch.object(self.server, "device_graphics_info", return_value={
            "gpu": "Mali-G715", "family": "Mali", "turnip_supported": False
        }), mock.patch.object(self.server, "cfg", return_value={"turnip": "/not/used.so"}), \
             mock.patch.object(self.server, "profile_vulkan_driver", return_value=""):
            advice = self.server.auto_driver_for_game({})
        self.assertEqual(advice["driver"], "")

    def test_explicit_system_profile_overrides_turnip_auto(self):
        with tempfile.TemporaryDirectory(prefix="nx2a-turnip-") as temp:
            driver = Path(temp) / "libvulkan_freedreno.so"
            driver.write_bytes(b"app-local test driver")
            with mock.patch.object(self.server, "device_graphics_info", return_value={
                "gpu": "Adreno 750", "family": "Adreno 7xx", "turnip_supported": True
            }), mock.patch.object(self.server, "cfg", return_value={"turnip": str(driver)}), \
                 mock.patch.object(self.server, "profile_vulkan_driver", return_value="system"):
                advice = self.server.auto_driver_for_game({})
        self.assertEqual(advice["driver"], "system")

    def test_explicit_turnip_profile_uses_installed_driver(self):
        with tempfile.TemporaryDirectory(prefix="nx2a-turnip-") as temp:
            driver = Path(temp) / "libvulkan_freedreno.so"
            driver.write_bytes(b"app-local test driver")
            with mock.patch.object(self.server, "device_graphics_info", return_value={
                "gpu": "Adreno 750", "family": "Adreno 7xx", "turnip_supported": True
            }), mock.patch.object(self.server, "cfg", return_value={"turnip": str(driver)}), \
                 mock.patch.object(self.server, "profile_vulkan_driver", return_value="turnip"):
                advice = self.server.auto_driver_for_game({})
        self.assertEqual(advice["driver"], str(driver))

    def test_unknown_gpu_cannot_install_catalogue_turnip(self):
        with mock.patch.object(self.server, "device_graphics_info", return_value={
            "gpu": "Not detected", "family": "unknown", "turnip_supported": False
        }):
            with self.assertRaises(ValueError):
                self.server.download_catalog_driver(123)


if __name__ == "__main__":
    unittest.main()

"""The pinned client installer must use the qualified local JDK."""
import importlib.metadata
import subprocess
import sys
import tempfile
import types
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

import client_acceptance
import forge_production_acceptance


class LocalJavaInstallTests(unittest.TestCase):
    def setUp(self):
        self.root = Path(self.enterContext(tempfile.TemporaryDirectory()))
        # Exercise the actual worker with the in-process fake launcher. Windows
        # normally spawns a child, which cannot inherit unittest mocks.
        if sys.platform == "win32":
            self.enterContext(patch("graphics_platform.install_in_child",
                side_effect=lambda *a, **kw: client_acceptance.install_with_local_java(*a, **kw, _worker=True)))
        self.java = self.root / ("java.exe" if sys.platform == "win32" else "java")
        self.java.write_text("fixture")
        self.java.chmod(0o755)
        self.installation = self.root / "game"
        self.runtime = types.ModuleType("minecraft_launcher_lib.runtime")
        self.runtime.install_jvm_runtime = Mock(side_effect=AssertionError("redundant runtime download"))
        self.install = types.ModuleType("minecraft_launcher_lib.install")
        self.install.install_jvm_runtime = self.runtime.install_jvm_runtime
        self.loader = Mock()
        mod_loader = types.ModuleType("minecraft_launcher_lib.mod_loader")
        mod_loader.get_mod_loader = Mock(return_value=self.loader)
        package = types.ModuleType("minecraft_launcher_lib")
        package.install = self.install
        package.runtime = self.runtime
        self.enterContext(patch.dict(sys.modules, {
            "minecraft_launcher_lib": package,
            "minecraft_launcher_lib.install": self.install,
            "minecraft_launcher_lib.runtime": self.runtime,
            "minecraft_launcher_lib.mod_loader": mod_loader,
        }))
        self.version = self.enterContext(patch.object(importlib.metadata, "version", return_value="8.0"))
        self.process = self.enterContext(patch.object(subprocess, "run"))
        self.factory = mod_loader.get_mod_loader

    def configure(self, major):
        self.process.return_value = subprocess.CompletedProcess(
            [], 0, "", f"    java.specification.version = {major}\n")

    def test_forge_and_neoforge_install_real_loader_with_local_runtime(self):
        for module, loader, major, component, mc, expected in (
            (forge_production_acceptance, "forge", 17, "java-runtime-gamma",
             "1.20.1", "1.20.1-forge-47.4.29"),
            (client_acceptance, "neoforge", 21, "java-runtime-delta",
             "1.21.1", "neoforge-21.1.228"),
        ):
            with self.subTest(loader=loader):
                self.configure(major)
                def install(version, directory, **kwargs):
                    self.assertEqual(mc, version)
                    self.assertEqual(self.installation, directory)
                    self.assertEqual(str(self.java), kwargs["java"])
                    self.assertEqual(self.runtime.install_jvm_runtime.call_count, 0)
                    self.install.install_jvm_runtime(component, directory)
                    self.install.install_jvm_runtime(component, directory)
                    return expected
                self.loader.install.side_effect = install
                self.assertEqual(expected, module.install_client(self.installation, str(self.java), 15))
                self.factory.assert_called_with(loader)
                self.assertIs(self.install.install_jvm_runtime, self.runtime.install_jvm_runtime)

    def test_wrong_jdk_and_unreviewed_launcher_fail_before_install(self):
        self.configure(21)
        with self.assertRaisesRegex(ValueError, "Expected Java 17"):
            forge_production_acceptance.install_client(self.installation, str(self.java), 15)
        self.loader.install.assert_not_called()
        self.configure(17)
        self.version.return_value = "8.1"
        with self.assertRaisesRegex(ValueError, "Unreviewed launcher"):
            forge_production_acceptance.install_client(self.installation, str(self.java), 15)
        self.loader.install.assert_not_called()

    def test_unexpected_component_or_path_is_not_suppressed(self):
        self.configure(17)
        for component, path in (("java-runtime-delta", self.installation),
                                ("java-runtime-gamma", self.root / "wrong")):
            self.loader.install.side_effect = lambda *a, **kw: self.install.install_jvm_runtime(component, path)
            with self.assertRaisesRegex(ValueError, "Unexpected launcher runtime"):
                forge_production_acceptance.install_client(self.installation, str(self.java), 15)
            self.assertIs(self.install.install_jvm_runtime, self.runtime.install_jvm_runtime)

    def test_unrelated_transport_failure_propagates_and_hook_is_restored(self):
        self.configure(17)
        self.loader.install.side_effect = OSError("network unreachable")
        with self.assertRaisesRegex(OSError, "network unreachable"):
            forge_production_acceptance.install_client(self.installation, str(self.java), 15)
        self.assertIs(self.install.install_jvm_runtime, self.runtime.install_jvm_runtime)


if __name__ == "__main__":
    unittest.main()

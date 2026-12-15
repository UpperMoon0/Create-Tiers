import tempfile
import sys
from profile_acceptance import smoke
import unittest
from pathlib import Path
import zipfile
from profile_acceptance import make_lock, verify_lock, copy_locked, safe_rel

class ProfileAcceptanceTest(unittest.TestCase):
    def test_lock_rejects_changed_or_extra_dependencies(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)/"pack"
            (root/"mods").mkdir(parents=True)
            for name, mod, version in (("ct.jar", "createtiers", "0.3.2"), ("create.jar", "create", "6.0.10")):
                with zipfile.ZipFile(root/"mods"/name, "w") as jar:
                    jar.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="{mod}"\nversion="{version}"\n')
            lock = make_lock(root, name="fixture", target="neoforge-1.21.1", pack_version="test",
                             loader_version="21.1", candidate="mods/ct.jar", create="mods/create.jar")
            verify_lock(root, lock)
            copy_locked(root, Path(directory)/"copy", lock)
            (root/"mods"/"extra.jar").write_bytes(b"unlocked")
            with self.assertRaises(ValueError):
                verify_lock(root, lock)

    def test_smoke_requires_reload_completion_and_rejects_errors_even_after_witness(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory) / "pack"
            (root / "mods").mkdir(parents=True)
            for name in ("create", "createtiers"):
                with zipfile.ZipFile(root / f"mods/{name}.jar", "w") as jar:
                    jar.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="{name}"\nversion="1"\n')
            lock = make_lock(root, name="probe", target="neoforge-1.21.1", pack_version="1",
                             loader_version="21.1", candidate="mods/createtiers.jar", create="mods/create.jar")
            script = """
import os, sys
from pathlib import Path
world = Path('ct-profile-world')
world.mkdir()
(world/'createtiers-registry-manifest.txt').write_text('createtiers-world-registry-v1\\n')
print('Done (1s)! For help, type help')
assert input() == 'ct_profile_reload'
print('Loaded 5 recipes')
if sys.argv[1] == 'progress': sys.exit()
print('CT_PROFILE_RELOAD_OK_' + os.environ['CT_PROFILE_RELOAD_NONCE'])
if sys.argv[1] == 'failed': print('Failed to execute reload')
if sys.argv[1] == 'script': print('[KubeJS Server/ERROR] broken script')
assert input() == 'stop'
"""
            for mode in ("failed", "script", "progress", "success"):
                result = smoke(root, lock, Path(directory) / mode, [sys.executable, "-u", "-c", script, mode], 5)
                self.assertEqual(mode == "success", result["pass"], result)

    def test_manifest_paths_are_relative_canonical_and_not_traversals(self):
        for value in ("../bad", "/tmp/bad", "mods/../bad", "mods//bad", "C:/bad", "mods\\bad"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                safe_rel(value)
        self.assertEqual("mods/create.jar", safe_rel("mods/create.jar"))

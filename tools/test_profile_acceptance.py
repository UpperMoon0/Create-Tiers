import tempfile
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

    def test_manifest_paths_are_relative_canonical_and_not_traversals(self):
        for value in ("../bad", "/tmp/bad", "mods/../bad", "mods//bad", "C:/bad", "mods\\bad"):
            with self.subTest(value=value), self.assertRaises(ValueError):
                safe_rel(value)
        self.assertEqual("mods/create.jar", safe_rel("mods/create.jar"))

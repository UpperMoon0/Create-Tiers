import json
from pathlib import Path
import tempfile
import unittest
import zipfile

import pack_matrix as matrix
from profile_acceptance import verify_lock


def jar(path, mod, version, neo=True):
    path.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(path, "w") as out:
        name = "META-INF/neoforge.mods.toml" if neo else "META-INF/mods.toml"
        out.writestr(name, f'[[mods]]\nmodId="{mod}"\nversion="{version}"\n')


class PackMatrixTest(unittest.TestCase):
    def test_catalog_pins_four_distinct_official_releases(self):
        data = matrix.catalog()
        self.assertEqual(set(data), {"atm10-8.7", "craftoria-1.37.0",
                                    "ftb-continuum-2-1.0.4", "cozy-create-1.0.0"})
        self.assertEqual(data["atm10-8.7"]["provider"]["server"], 10130202)
        self.assertEqual(data["ftb-continuum-2-1.0.4"]["provider"]["release"], 100677)

    def test_sealed_installed_profile_and_candidate_injection(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            installed = root / "installed"
            jar(installed / "mods/create.jar", "create", "6.0.10")
            jar(installed / "mods/kubejs.jar", "kubejs", "2101.7.2")
            launch = installed / "libraries/net/neoforged/neoforge/21.1.268/unix_args.txt"
            launch.parent.mkdir(parents=True)
            launch.write_text("example")
            source = root / "official.zip"
            source.write_bytes(b"test archive")
            candidate = root / "candidate.jar"
            jar(candidate, "createtiers", "0.3.2")
            lock = matrix.base_lock(installed, "atm10-8.7", source)
            out = root / "prepared"
            exact = matrix.prepare(installed, lock, "atm10-8.7", candidate, out)
            verify_lock(out, exact)
            self.assertEqual(exact["candidate"]["version"], "0.3.2")
            self.assertTrue((out / "kubejs/startup_scripts/ct_acceptance_profile.js").is_file())
            self.assertFalse((installed / "mods/candidate.jar").exists())
            launch.write_text("different")
            with self.assertRaisesRegex(ValueError, "differs"):
                matrix.validate_base(installed, lock, "atm10-8.7")

    def test_rejects_wrong_create_or_loader(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            jar(root / "mods/create.jar", "create", "6.0.8")
            launch = root / "libraries/net/neoforged/neoforge/21.1.268/unix_args.txt"
            launch.parent.mkdir(parents=True)
            launch.write_text("example")
            with self.assertRaisesRegex(ValueError, "not the reviewed"):
                matrix.verify_base(root, matrix.selected("atm10-8.7"))
            launch.unlink()
            with self.assertRaisesRegex(ValueError, "exactly one"):
                matrix.verify_base(root, matrix.selected("atm10-8.7"))

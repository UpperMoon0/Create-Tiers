"""Reject observer resources that contaminate the immutable historical control."""
import json
from pathlib import Path
import tempfile
import unittest
import warnings
import zipfile

import verify_forge_observer as observer


class ForgeObserverTests(unittest.TestCase):
    def setUp(self):
        self.temp = tempfile.TemporaryDirectory()
        self.addCleanup(self.temp.cleanup)
        root = Path(self.temp.name)
        self.raw = root / "intermediate.jar"
        self.final = root / "observer.jar"
        self.entries = {
            observer.MANIFEST: b"Manifest-Version: 1.0\r\n\r\n",
            "META-INF/mods.toml": b'modLoader="javafml"\n',
            "pack.mcmeta": json.dumps({"pack": {"pack_format": 15, "description": "Probe"}}).encode(),
            "LICENSE": b"MIT",
        } | {name: name.encode() for name in observer.REQUIRED_CLASSES}
        self.write(self.raw, self.entries | {
            "createtiers-refmap.json": b'{"mappings": {}}',
            observer.MANIFEST: b"Manifest-Version: 1.0\nMixinConfigs: createtiers.mixins.json\n",
        })

    def write(self, path, entries):
        with zipfile.ZipFile(path, "w") as jar:
            for name, data in entries.items():
                jar.writestr(name, data)

    def test_isolated_reobfuscated_bytes_pass(self):
        self.write(self.final, self.entries)
        self.assertRegex(observer.verify(self.final, self.raw), r"^[0-9a-f]{64}$")

    def test_product_resources_and_classes_are_rejected(self):
        for name in ("createtiers-refmap.json", "createtiers.mixins.json",
                     "com/createtiers/CreateTiers.class", "META-INF/services/transformer"):
            with self.subTest(name=name):
                self.write(self.final, self.entries | {name: b"contamination"})
                with self.assertRaisesRegex(ValueError, "unexpected or missing"):
                    observer.verify(self.final, self.raw)

    def test_manifest_cannot_declare_product_mixin_config(self):
        self.write(self.final, self.entries | {
            observer.MANIFEST: b"Manifest-Version: 1.0\nMixinConfigs: createtiers.mixins.json\n"})
        with self.assertRaisesRegex(ValueError, "manifest"):
            observer.verify(self.final, self.raw)

    def test_missing_pack_and_changed_bytecode_are_rejected(self):
        entries = self.entries.copy()
        del entries["pack.mcmeta"]
        self.write(self.final, entries)
        with self.assertRaisesRegex(ValueError, "unexpected or missing"):
            observer.verify(self.final, self.raw)
        name = next(iter(observer.REQUIRED_CLASSES))
        self.write(self.final, self.entries | {name: b"not the reobfuscated class"})
        with self.assertRaisesRegex(ValueError, "content differs"):
            observer.verify(self.final, self.raw)

    def test_incorrect_pack_version_is_rejected_even_when_bytes_match(self):
        entries = self.entries | {
            "pack.mcmeta": b'{"pack":{"pack_format":34,"description":"Probe"}}'}
        self.write(self.raw, entries)
        self.write(self.final, entries)
        with self.assertRaisesRegex(ValueError, "pack metadata"):
            observer.verify(self.final, self.raw)

    def test_duplicate_entry_rejected(self):
        self.write(self.final, self.entries)
        with warnings.catch_warnings(), zipfile.ZipFile(self.final, "a") as jar:
            warnings.simplefilter("ignore", UserWarning)
            jar.writestr("pack.mcmeta", self.entries["pack.mcmeta"])
        with self.assertRaisesRegex(ValueError, "Duplicate"):
            observer.verify(self.final, self.raw)


if __name__ == "__main__":
    unittest.main()

import json
import sys
import tempfile
import unittest
from pathlib import Path
import hashlib

# Also supports the protected central copy.
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "minecraft-mods/create-tiers"))
import graphics_installation as gi


class GraphicsInstallationTests(unittest.TestCase):
    def test_prepared_installation_binds_bytes_and_exact_identity(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp) / "installation"
            root.mkdir()
            lib = root / "library.jar"
            lib.write_bytes(b"library")
            jar = Path(tmp) / "candidate.jar"
            jar.write_bytes(b"candidate")
            inputs = {"candidate": jar}
            gi.seal(root, "a"*40, "forge", "version", inputs, "java")
            self.assertEqual(gi.restore(root, "a"*40, "forge", inputs, "java"), "version")
            for head, target, java in [("b"*40,"forge","java"),("a"*40,"neo","java"),("a"*40,"forge","other")]:
                with self.assertRaises(ValueError):
                    gi.restore(root, head, target, inputs, java)
            lib.write_bytes(b"tampered")
            with self.assertRaises(ValueError):
                gi.restore(root,"a"*40,"forge",inputs,"java")

    def test_aggregate_requires_complete_unique_successful_roster(self):
        with tempfile.TemporaryDirectory() as tmp:
            base = Path(tmp)
            source = base / "shards"
            source.mkdir()
            for case in ("a", "b"):
                shard = source / case
                (shard / case).mkdir(parents=True)
                result = {"case":case,"head":"a"*40,"passed":True}
                (shard / case / "result.json").write_text(json.dumps(result))
                (shard / "summary.json").write_text(json.dumps(
                    {"head":"a"*40,"passed":True,"java_version":"java","cases":[result]}))
            self.assertEqual([r["case"] for r in gi.aggregate(source,base/"out","a"*40,["a","b"])["cases"]],["a","b"])
            for names, head in [(["a"],"a"*40),(["a","a"],"a"*40),(["a","b"],"b"*40)]:
                with self.assertRaises(ValueError):
                    gi.aggregate(source,base/"bad",head,names)
                if (base/"bad").exists():
                    import shutil
                    shutil.rmtree(base/"bad")

if __name__ == "__main__":
    unittest.main()


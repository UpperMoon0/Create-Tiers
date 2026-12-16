import json
from pathlib import Path
import tempfile
import unittest
import uuid

import compare_restarts
import graphics_installation as graphics
import graphics_setup_probe as setup
from group_probe import analyze
from refund_negative_probe import change_count
from handshake_acceptance import launch_seal
from world_acceptance import BOUNDARIES


class ExperimentTests(unittest.TestCase):
    def test_mutates_count_only(self):
        snapshot = "{shaft/Tier{name='tier', maxRPM=1024, maxSU=4096}=2}"
        self.assertEqual(change_count(snapshot), snapshot[:-2] + "3}")
        with self.assertRaises(ValueError):
            change_count("{}")

    def test_native_snapshot_decodes_properties_tints(self):
        raw = r"refund-spawn save\=all {create\:shaft/Tier{shaftColor\=\#66CCFF}\=2}"
        self.assertEqual(compare_restarts.native_snapshot(raw), "{create:shaft/Tier{shaftColor=#66CCFF}=2}")

    def test_changed_refund_is_attributed_only_to_its_transaction(self):
        records = []
        for i, stage in enumerate(BOUNDARIES):
            tx = str(uuid.uuid4())
            records.append(f"CT_GROUP_AT|{stage}|{tx}|{2047 + i*128}|33|inventory;air;refund=1")
            same = stage != "refund-spawn"
            records.append(f"CT_GROUP_FINAL|{stage}|{tx}|false|{str(same).lower()}|true|"
                           f"inventory;air;refund={int(same)}")
        rows = analyze("\n".join(records), "forward")
        issues = {k: compare_restarts.compare(v["at"], v) for k, v in rows.items()}
        self.assertEqual({k: v for k, v in issues.items() if v},
                         {"refund-spawn": ["halt snapshot differs"]})
        for bad in (records[:-1], records + records[:1], records[::-1]):
            with self.assertRaises(ValueError):
                analyze("\n".join(bad), "forward")

    def test_later_callback_even_when_resources_look_identical(self):
        row = dict(at="same", end="same", advanced=True, admitted=True)
        self.assertEqual(compare_restarts.compare("same", row), ["later callback"])

    def test_private_copy_and_corruption(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            seed = root / "seed"
            seed.mkdir()
            lib = seed / "library"
            lib.write_bytes(b"original")
            graphics.seal(seed, "a"*40, "forge", "v1", {}, "jdk")
            manifest = seed / graphics.MANIFEST
            trusted = graphics.digest(manifest)
            setup.copy_case(seed, root / "first", trusted)
            (root / "first/library").write_bytes(b"changed")
            setup.copy_case(seed, root / "second", trusted)
            self.assertEqual((root / "second/library").read_bytes(), b"original")
            lib.write_bytes(b"broken")
            with self.assertRaises(ValueError):
                setup.copy_case(seed, root / "third", trusted)
            manifest.write_text("{}")
            with self.assertRaises(ValueError):
                setup.copy_case(seed, root / "fourth", trusted)

    def test_launch_bound_to_target_original_and_argfile(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp).resolve()
            args = root / ".prepared-runtime-args/1.args"
            args.parent.mkdir()
            args.write_text("original")
            spec = root / "spec"
            spec.write_text(json.dumps(dict(schema=1, target="forge", cwd=str(root),
                                            command=[str(Path(__file__).resolve()), "@" + str(args)])))
            seal = launch_seal(spec, "forge", root)
            for target, path in [("neo", root), ("forge", root / "other")]:
                with self.assertRaises(ValueError):
                    launch_seal(spec, target, path)
            args.write_text("broken")
            self.assertNotEqual(launch_seal(spec, "forge", root), seal)

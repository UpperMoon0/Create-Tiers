import json
import tempfile
import unittest
from pathlib import Path
import uuid

import world_acceptance as acceptance

class WorldAcceptanceTest(unittest.TestCase):
    def test_full_matrix_has_all_six_boundaries_and_four_save_orders(self):
        cases = acceptance.plan(list(acceptance.BOUNDARIES), list(acceptance.ORDERS),
                                ["migration", "network", "clean", "benchmark", "crash"])
        self.assertEqual(28, len(cases))
        self.assertEqual(24, sum(c["family"] == "crash" for c in cases))
        self.assertEqual(len(cases), len({c["name"] for c in cases}))

    def test_cases_cannot_overwrite_or_use_traversal(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            acceptance.create_case(root, "extraction-all", eula=True)
            with self.assertRaises(FileExistsError):
                acceptance.create_case(root, "extraction-all", eula=True)
            with self.assertRaises(ValueError):
                acceptance.create_case(root, "../world", eula=True)
            with self.assertRaises(ValueError):
                acceptance.create_case(root, "clean", eula=False)

    def test_crash_receipt_needs_nonce_exact_boundary_and_exit17(self):
        with tempfile.TemporaryDirectory() as directory:
            case = acceptance.create_case(Path(directory), "extraction-all", eula=True)
            phase = "fault-extraction"
            tx = str(uuid.uuid4())
            receipt = {"nonce": (case/".ct-acceptance").read_text().strip(), "phase": phase,
                       "status": "crash", "transaction": tx}
            acceptance.write_properties(case/"result.properties", receipt)
            log = case/"evidence/test.log"
            log.write_text(f"CT_WORLD_ACCEPTANCE_CRASH:extraction:{tx}\nnon-zero exit value 17\n")
            self.assertEqual(tx, acceptance.validate_result(case, phase, "crash", 1, log)["transaction"])
            for code in (0,):
                with self.assertRaises(RuntimeError):
                    acceptance.validate_result(case, phase, "crash", code, log)
            log.write_text(f"CT_WORLD_ACCEPTANCE_CRASH:extraction:{tx}\nexit value 1\n")
            with self.assertRaises(RuntimeError):
                acceptance.validate_result(case, phase, "crash", 1, log)
            receipt["nonce"] = "wrong"
            acceptance.write_properties(case/"result.properties", receipt)
            with self.assertRaises(RuntimeError):
                acceptance.validate_result(case, phase, "crash", 1, log)

    def test_shards_cover_whole_cases_with_balanced_phase_counts(self):
        cases = acceptance.full_plan()
        for count in range(1, len(cases) + 1):
            shards = [acceptance.shard_plan(cases, index, count) for index in range(count)]
            self.assertCountEqual([spec["name"] for spec in cases],
                                  [spec["name"] for shard in shards for spec in shard])
            weights = [sum(len(spec["phases"]) for spec in shard) for shard in shards]
            self.assertLessEqual(max(weights) - min(weights), 3)
        for index, count in [(0, 0), (-1, 2), (2, 2), (0, 29)]:
            with self.assertRaises(ValueError):
                acceptance.shard_plan(cases, index, count)

    def test_portable_receipt_merge_rejects_missing_duplicate_stale_and_tampered_evidence(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            sha = "a" * 40
            paths = []
            for target in acceptance.TARGETS:
                for index in range(4):
                    shard = root / f"{target}-{index}"
                    shard.mkdir()
                    report = {"schema": 1, "revision": sha, "target": target, "pass": True, "cases": []}
                    for spec in acceptance.shard_plan(acceptance.full_plan(), index, 4):
                        case = acceptance.create_case(shard, spec["name"], eula=True)
                        nonce = (case / ".ct-acceptance").read_text().strip()
                        tx = str(uuid.uuid4())
                        receipts = []
                        for phase in spec["phases"]:
                            crash = phase.startswith("fault-")
                            log = case / "evidence" / f"{phase}.log"
                            log.write_text(
                                f"CT_WORLD_ACCEPTANCE_CRASH:{phase.removeprefix('fault-')}:{tx}\nexit value 17\n"
                                if crash else f"CT_WORLD_ACCEPTANCE_PASS:{phase}\n")
                            marker = {"clean-recover": "CT_WORLD_LOOT_PASS:attached-default-authored-empty-decay",
                                      "network-reload": "CT_WORLD_NETWORK_TOPOLOGY_PASS:split-merge"}.get(phase)
                            if marker:
                                with log.open("a") as output:
                                    output.write(marker + "\n")
                            profile = case / "evidence" / f"{phase}.startup.js"
                            profile.write_bytes(acceptance.startup(case, phase != "migration-missing").read_bytes())
                            receipt = {"phase": phase, "nonce": nonce, "status": "crash" if crash else "pass",
                                       "exit_code": 1 if crash else 0, "log_sha256": acceptance.digest(log),
                                       "profile_sha256": acceptance.digest(profile)}
                            if crash or phase.startswith("recover-"):
                                receipt["transaction"] = tx
                            (case / "evidence" / f"{phase}.json").write_text(json.dumps(receipt))
                            receipts.append(receipt)
                        report["cases"].append({"spec": spec, "pass": True, "receipts": receipts})
                    path = shard / "result.json"
                    path.write_text(json.dumps(report))
                    paths.append(path)
            self.assertEqual(56, acceptance.merge_results(paths, sha)["case_count"])
            for supplied, revision in [(paths[:-1], sha), (paths + paths[:1], sha), (paths, "b" * 40)]:
                with self.assertRaises(ValueError):
                    acceptance.merge_results(supplied, revision)
            log = next(root.glob("*/*/evidence/*.log"))
            log.write_text("tampered")
            with self.assertRaises(ValueError):
                acceptance.merge_results(paths, sha)

    def test_prepared_launch_relocates_only_the_case_and_keeps_loader_arguments(self):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            original = acceptance.create_case(root, "seed", eula=True)
            case = acceptance.create_case(root, "recover", eula=True)
            args_file = root / "loader.args"
            args_file.write_text(f'-Dct.worldAcceptanceDir="{original}"\n-classpath\nloader.jar\n', encoding="utf-8")
            spec = root / "prepared.json"
            executable = str(root / "java")
            spec.write_text(json.dumps({"schema": 1, "target": acceptance.TARGETS[0],
                "cwd": str(original), "command": [executable, "@" + str(args_file), "server.Main"],
                "environment": {"MOD_CLASSES": str(root / "classes")}}), encoding="utf-8")
            command, environment = acceptance.prepared_command(spec, case, acceptance.TARGETS[0], "recover")
            self.assertEqual(executable, command[0])
            self.assertEqual("server.Main", command[-1])
            relocated = Path(command[1][1:]).read_text(encoding="utf-8")
            self.assertIn(str(case), relocated)
            self.assertNotIn(str(original), relocated)
            self.assertIn("loader.jar", relocated)
            self.assertEqual(str(root / "classes"), environment["MOD_CLASSES"])
            self.assertIn(str(original), args_file.read_text(encoding="utf-8"))
            with self.assertRaises(ValueError):
                acceptance.prepared_command(spec, case, acceptance.TARGETS[1], "recover")

    def test_prepared_crash_requires_exact_process_exit(self):
        marker = "CT_WORLD_ACCEPTANCE_PROCESS_EXIT:17"
        self.assertTrue(acceptance.abrupt_exit_verified(17, marker, True))
        self.assertFalse(acceptance.abrupt_exit_verified(1, marker, True))
        self.assertFalse(acceptance.abrupt_exit_verified(17, "exit value 17", True))
        self.assertTrue(acceptance.abrupt_exit_verified(1, "exit value 17", False))
        self.assertFalse(acceptance.abrupt_exit_verified(0, "exit value 17", False))

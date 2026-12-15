import copy
import json
import shutil
import tempfile
import unittest
from pathlib import Path
import uuid

import world_acceptance as acceptance

def write_matrix(root: Path, sha: str):
    paths = []
    for target in acceptance.TARGETS:
        cases = acceptance.full_plan()
        for index in range(4):
            shard = root / f"{target}-{index}"
            shard.mkdir()
            report = {"schema": 1, "revision": sha, "target": target, "pass": True, "cases": []}
            for spec in acceptance.shard_plan(cases, index, 4):
                case = shard / spec["name"]
                evidence = case / "evidence"
                evidence.mkdir(parents=True)
                nonce = uuid.uuid4().hex
                (case / ".ct-acceptance").write_text(nonce, encoding="ascii")
                tx = str(uuid.uuid4())
                receipts = []
                for phase in spec["phases"]:
                    crash = phase.startswith("fault-")
                    log = evidence / f"{phase}.log"
                    log.write_text(f"CT_WORLD_ACCEPTANCE_CRASH:{phase.removeprefix('fault-')}:{tx}\nCT_WORLD_ACCEPTANCE_PROCESS_EXIT:17\n"
                                   if crash else f"CT_WORLD_ACCEPTANCE_PASS:{phase}\n")
                    marker = {"clean-recover": "CT_WORLD_LOOT_PASS:attached-default-authored-empty-decay",
                              "network-disconnected": "CT_WORLD_NETWORK_SOURCE_PASS:consumer-first-restart",
                              "network-repeat": "CT_WORLD_NETWORK_REPEAT_PASS:reverse-order",
                              "network-reload": "CT_WORLD_NETWORK_TOPOLOGY_PASS:split-merge"}.get(phase)
                    if marker:
                        with log.open("a") as output:
                            output.write(marker + "\n")
                    if phase == "clean-recover":
                        with log.open("a") as output:
                            output.write("CT_ESCROW_ACK_RESTART_PASS:exact-pruned-changed-retained\n")
                            output.write("CT_WORLD_MOVEMENT_PASS:powered-rotated-blocked-no-drops\n")
                            output.write("CT_WORLD_ESCROW_COMMAND_PASS:canonical-id-permissions-fingerprint-sibling\n")
                    if f"replay-{spec.get('boundary')}" in spec["phases"]:
                        kind = "flight" if spec["boundary"] == "staging" else "refund"
                        if phase.startswith("recover-"):
                            with log.open("a") as output:
                                output.write(f"CT_WORLD_ACK_STALE_CAPTURE:{kind}:{tx}\n")
                        if phase.startswith("replay-"):
                            with log.open("a") as output:
                                output.write(f"CT_WORLD_ACK_REPLAY_PASS:{kind}:{tx}\n")
                    profile = evidence / f"{phase}.startup.js"
                    profile.write_text(acceptance.STARTUP + ("" if phase == "migration-missing" else acceptance.AUTHORIZATION))
                    receipt = {"phase": phase, "nonce": nonce, "status": "crash" if crash else "pass",
                               "exit_code": 17 if crash else 0, "launch": "prepared",
                               "log_sha256": acceptance.digest(log), "profile_sha256": acceptance.digest(profile)}
                    if crash:
                        # Match the actual Java Properties.store result: this
                        # detail is emitted after the native save has completed.
                        receipt["detail"] = spec["boundary"] + " save\\=" + spec["order"] + " native snapshot"
                    if crash or phase.startswith(("recover-", "replay-")):
                        receipt["transaction"] = tx
                    (evidence / f"{phase}.json").write_text(json.dumps(receipt))
                    receipts.append(receipt)
                report["cases"].append({"spec": spec, "pass": True, "receipts": receipts})
            path = shard / "result.json"
            path.write_text(json.dumps(report))
            paths.append(path)
    return paths


def index_matrix(paths):
    reports = {path: json.loads(path.read_text()) for path in paths}
    cases = {(report["target"], item["spec"]["name"]): (path, item)
             for path, report in reports.items() for item in report["cases"]}
    return reports, cases


def rewrite_case(path, report, item):
    for receipt in item["receipts"]:
        (path.parent / item["spec"]["name"] / "evidence" / (receipt["phase"] + ".json")).write_text(
            json.dumps(receipt))
    path.write_text(json.dumps(report))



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
            with (case/"result.properties").open("a") as output:
                output.write("detail=extraction save\\=all native snapshot\n")
            log = case/"evidence/test.log"
            log.write_text(f"CT_WORLD_ACCEPTANCE_CRASH:extraction:{tx}\nnon-zero exit value 17\n")
            self.assertEqual(tx, acceptance.validate_result(case, phase, "crash", 1, log, ordering="all")["transaction"])
            with self.assertRaisesRegex(ValueError, "save order mismatch"):
                acceptance.validate_result(case, phase, "crash", 1, log, ordering="none")
            with self.assertRaisesRegex(ValueError, "save order mismatch"):
                acceptance.validate_result(case, phase, "crash", 1, log)
            for code in (0,):
                with self.assertRaises(RuntimeError):
                    acceptance.validate_result(case, phase, "crash", code, log, ordering="all")
            log.write_text(f"CT_WORLD_ACCEPTANCE_CRASH:extraction:{tx}\nexit value 1\n")
            with self.assertRaises(RuntimeError):
                acceptance.validate_result(case, phase, "crash", 1, log, ordering="all")
            receipt["nonce"] = "wrong"
            acceptance.write_properties(case/"result.properties", receipt)
            with self.assertRaises(RuntimeError):
                acceptance.validate_result(case, phase, "crash", 1, log, ordering="all")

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
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            sha = "a" * 40
            paths = write_matrix(root, sha)
            self.assertEqual(56, acceptance.merge_results(paths, sha)["case_count"])
            for supplied, revision in [(paths[:-1], sha), (paths + paths[:1], sha), (paths, "b"*40)]:
                with self.assertRaises(ValueError):
                    acceptance.merge_results(supplied, revision)
            next(root.glob("*/*/evidence/*.log")).write_text("altered")
            with self.assertRaises(ValueError):
                acceptance.merge_results(paths, sha)

    def test_required_restart_and_command_witnesses_cannot_be_omitted(self):
        for case, phase, prefix, error in (
                ("staging-all", "replay-staging", "CT_WORLD_ACK_REPLAY_PASS:", "acknowledged-world replay"),
                ("escrow-publication-all", "recover-escrow-publication", "CT_WORLD_ACK_STALE_CAPTURE:", "stale-world capture"),
                ("clean", "clean-recover", "CT_ESCROW_ACK_RESTART_PASS:", "ack restart"),
                ("clean", "clean-recover", "CT_WORLD_MOVEMENT_PASS:", "movement"),
                ("clean", "clean-recover", "CT_WORLD_ESCROW_COMMAND_PASS:", "escrow command")):
            for target in acceptance.TARGETS:
                with self.subTest(case=case, phase=phase, target=target), tempfile.TemporaryDirectory() as temp:
                    sha = "a" * 40
                    paths = write_matrix(Path(temp), sha)
                    reports, cases = index_matrix(paths)
                    path, item = cases[target, case]
                    receipt = next(r for r in item["receipts"] if r["phase"] == phase)
                    log = path.parent / case / "evidence" / (phase + ".log")
                    log.write_text("\n".join(line for line in log.read_text().splitlines()
                                             if not line.startswith(prefix)) + "\n")
                    receipt["log_sha256"] = acceptance.digest(log)
                    rewrite_case(path, reports[path], item)
                    with self.assertRaisesRegex(ValueError, error):
                        acceptance.merge_results(paths, sha)

    def test_third_boot_must_be_present_and_bind_the_same_transaction(self):
        for mutation in ("omit", "wrong-transaction"):
            with self.subTest(mutation=mutation), tempfile.TemporaryDirectory() as temp:
                sha = "a" * 40
                paths = write_matrix(Path(temp), sha)
                reports, cases = index_matrix(paths)
                path, item = cases[acceptance.TARGETS[1], "staging-all"]
                self.assertEqual("replay-staging", item["receipts"][-1]["phase"])
                if mutation == "omit":
                    item["receipts"].pop()
                    error = "Missing or reordered phases"
                else:
                    item["receipts"][-1]["transaction"] = str(uuid.uuid4())
                    error = "Recovery transaction mismatch"
                rewrite_case(path, reports[path], item)
                with self.assertRaisesRegex(ValueError, error):
                    acceptance.merge_results(paths, sha)

    def test_copied_all_save_pairs_cannot_credit_three_other_orders(self):
        # Reproduce the review: only 12 distinct crash executions are copied
        # into all 48 crash slots, retaining the claimed original case specs.
        with tempfile.TemporaryDirectory() as temp:
            sha = "a" * 40
            paths = write_matrix(Path(temp), sha)
            reports, cases = index_matrix(paths)
            for target in acceptance.TARGETS:
                for boundary in acceptance.BOUNDARIES:
                    source_path, source = cases[target, boundary + "-all"]
                    for order in ("none", "chunks", "data"):
                        path, victim = cases[target, boundary + "-" + order]
                        destination = path.parent / victim["spec"]["name"]
                        shutil.rmtree(destination)
                        shutil.copytree(source_path.parent / source["spec"]["name"], destination)
                        victim["receipts"] = copy.deepcopy([r for r in source["receipts"]
                                                           if r["phase"] in victim["spec"]["phases"]])
            for path, report in reports.items():
                path.write_text(json.dumps(report))
            with self.assertRaisesRegex(ValueError, "save order mismatch|nonce reused"):
                acceptance.merge_results(paths, sha)

    def test_observed_save_order_is_checked_independently_of_unique_identities(self):
        for detail in (None, "extraction save\\=all native snapshot",
                       "commit save\\=none native snapshot",
                       "extraction save\\=unknown native snapshot",
                       "extraction save\\=none"):
            with self.subTest(detail=detail), tempfile.TemporaryDirectory() as temp:
                sha = "a" * 40
                paths = write_matrix(Path(temp), sha)
                reports, cases = index_matrix(paths)
                path, item = cases[acceptance.TARGETS[0], "extraction-none"]
                fault = item["receipts"][0]
                if detail is None:
                    fault.pop("detail")
                else:
                    fault["detail"] = detail
                rewrite_case(path, reports[path], item)
                with self.assertRaisesRegex(ValueError, "save order"):
                    acceptance.merge_results(paths, sha)

    def test_native_case_nonce_must_be_unique_across_loaders(self):
        with tempfile.TemporaryDirectory() as temp:
            sha = "a" * 40
            paths = write_matrix(Path(temp), sha)
            reports, cases = index_matrix(paths)
            _, source = cases[acceptance.TARGETS[0], "extraction-none"]
            path, victim = cases[acceptance.TARGETS[1], "extraction-none"]
            nonce = source["receipts"][0]["nonce"]
            (path.parent / victim["spec"]["name"] / ".ct-acceptance").write_text(nonce)
            for receipt in victim["receipts"]:
                receipt["nonce"] = nonce
            rewrite_case(path, reports[path], victim)
            with self.assertRaisesRegex(ValueError, "Native case nonce reused"):
                acceptance.merge_results(paths, sha)

    def test_crash_transaction_must_be_unique_even_with_distinct_nonces_and_orders(self):
        with tempfile.TemporaryDirectory() as temp:
            sha = "a" * 40
            paths = write_matrix(Path(temp), sha)
            reports, cases = index_matrix(paths)
            _, source = cases[acceptance.TARGETS[0], "extraction-none"]
            path, victim = cases[acceptance.TARGETS[1], "extraction-chunks"]
            old = victim["receipts"][0]["transaction"]
            reused = source["receipts"][0]["transaction"]
            # Keep the different observed save order and nonce valid, and
            # make the raw log and both receipts agree about the reused UUID.
            log = path.parent / victim["spec"]["name"] / "evidence/fault-extraction.log"
            log.write_text(log.read_text().replace(old, reused))
            victim["receipts"][0]["log_sha256"] = acceptance.digest(log)
            for receipt in victim["receipts"]:
                receipt["transaction"] = reused
            rewrite_case(path, reports[path], victim)
            with self.assertRaisesRegex(ValueError, "Crash transaction reused"):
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
            self.assertIn(case.as_posix(), relocated)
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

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

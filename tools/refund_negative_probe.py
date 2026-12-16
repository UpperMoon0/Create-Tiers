"""Negative control: the native recovery must notice one extra expected shaft."""
import argparse
import json
import os
from pathlib import Path
import re

from world_acceptance import TARGETS, create_case, phase_run, properties


def change_count(snapshot):
    # Change the drop quantity, leaving tier attributes (RPM, SU and tints) intact.
    changed, count = re.subn(r"(?<=})=2(?=[,}])", "=3", snapshot, count=1)
    if count != 1:
        raise ValueError("Expected a two-item tiered refund at the crash boundary")
    return changed


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--accept-eula", action="store_true", required=True)
    parser.add_argument("--gradle-arg", action="append", default=[])
    args = parser.parse_args()
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    repo = Path(__file__).resolve().parents[1]
    case = create_case(root, "negative-refund", eula=args.accept_eula)
    gradle = ["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"]

    def launch(phase, **kwargs):
        return phase_run(repo, case, args.target, phase, gradle=gradle + args.gradle_arg,
                         timeout=600, prepared=root / ".prepared-runtime.json", ordering="all", **kwargs)

    fault = launch("fault-refund-spawn", expected="crash")
    saved = case / "saved-refund.txt"
    original = saved.read_text()
    saved.write_text(change_count(original))
    try:
        launch("recover-refund-spawn", transaction=fault["transaction"])
    except RuntimeError:
        result = properties(case / "result.properties")
        if (result["status"] != "fail" or result["nonce"] != fault["nonce"]
                or result["phase"] != "recover-refund-spawn"
                or "Restored refund differs from the fully saved crash snapshot" not in result["detail"]):
            raise
        (root / "negative.json").write_text(json.dumps(result, indent=2))
        return
    raise RuntimeError("Recovery accepted the wrong refund count")


if __name__ == "__main__":
    main()

"""Measure drift in a shared world. Never produces release receipts."""
import argparse
import json
from pathlib import Path
import os
import subprocess
import uuid

import world_acceptance as world


def analyze(log, direction):
    observed, final = {}, {}
    for line in log.splitlines():
        if line.startswith("CT_GROUP_AT|"):
            _, stage, tx, x, tick, snapshot = line.split("|")
            if stage in observed:
                raise ValueError("Duplicate boundary")
            observed[stage] = (str(uuid.UUID(tx)), int(x), int(tick), snapshot)
        if line.startswith("CT_GROUP_FINAL|"):
            _, stage, tx, advanced, same, admitted, snapshot = line.split("|")
            if stage in final or any(v not in ("true", "false") for v in (advanced, same, admitted)):
                raise ValueError("Invalid final record")
            final[stage] = (tx, advanced, same, admitted, snapshot)
    expected = list(world.BOUNDARIES)
    if direction == "reverse":
        expected.reverse()
    if list(observed) != expected or list(final) != expected:
        raise ValueError("Missing or reordered group member")
    if len({v[0] for v in observed.values()}) != len(expected):
        raise ValueError("Shared transaction")
    rows = {}
    for index, stage in enumerate(expected):
        tx, x, tick, at = observed[stage]
        actual, advanced, same, admitted, end = final[stage]
        if actual != tx or x != 2047 + index * 128 or (same == "true") != (at == end):
            raise ValueError(f"Invalid evidence for {stage}")
        rows[stage] = dict(transaction=tx, x=x, tick=tick, advanced=advanced == "true",
                           resources_changed=at != end, admitted=admitted == "true", at=at, end=end)
    return rows


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=world.TARGETS, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--accept-eula", action="store_true", required=True)
    parser.add_argument("--gradle-arg", action="append", default=[])
    args = parser.parse_args()
    repo = Path(__file__).resolve().parents[1]
    if subprocess.check_output(["git", "status", "--porcelain"], cwd=repo).strip():
        parser.error("Commit the experiment first")
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    gradle = ["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"]
    report = {"revision": subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo,
                                                 text=True).strip(), "target": args.target, "groups": {}}
    for direction in ("forward", "reverse"):
        for order in world.ORDERS:
            name = f"{direction}-{order}"
            case = world.create_case(root, name, eula=args.accept_eula)
            receipt = world.phase_run(repo, case, args.target, "fault-group-" + direction,
                                      gradle=gradle + args.gradle_arg, timeout=600,
                                      expected="crash", ordering=order,
                                      prepared=root / ".prepared-runtime.json")
            rows = analyze((root / receipt["log"]).read_text(errors="replace"), direction)
            if receipt["transaction"] != list(rows.values())[-1]["transaction"]:
                raise ValueError("Halt transaction mismatch")
            report["groups"][name] = {"receipt": receipt, "members": rows}
            (root / "drift.json").write_text(json.dumps(report, indent=2))
            print(name, [k for k, v in rows.items() if v["advanced"] or v["resources_changed"]
                         or not v["admitted"]], flush=True)


if __name__ == "__main__":
    main()

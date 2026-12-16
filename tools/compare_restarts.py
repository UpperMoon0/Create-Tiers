"""Compare complete isolated evidence with diagnostic shared-stop probes."""
import argparse
import json
import re
from pathlib import Path

from group_probe import analyze
import world_acceptance as world


def read_groups(root, target, revision):
    data = json.loads((root / "drift.json").read_text())
    if data["target"] != target or data["revision"] != revision:
        raise ValueError("Stale or wrong-loader diagnostic")
    expected = {f"{direction}-{save}" for direction in ("forward", "reverse") for save in world.ORDERS}
    if set(data["groups"]) != expected:
        raise ValueError("Incomplete group matrix")
    seen = set()
    for name, group in data["groups"].items():
        direction, order = name.split("-")
        phase = "fault-group-" + direction
        receipt = group["receipt"]
        log = root / name / "evidence" / (phase + ".log")
        result = world.validate_result(root / name, phase, "crash", receipt["exit_code"], log,
                                       direct=receipt["launch"] == "prepared", ordering=order)
        rows = analyze(log.read_text(errors="replace"), direction)
        if (world.digest(log) != receipt["log_sha256"] or rows != group["members"]
                or result["transaction"] != list(rows.values())[-1]["transaction"]
                or any(receipt[k] != v for k, v in result.items())):
            raise ValueError(f"Invalid diagnostic {name}")
        for row in rows.values():
            if row["transaction"] in seen:
                raise ValueError("Reused group transaction")
            seen.add(row["transaction"])
    return data["groups"]


def native_snapshot(detail):
    # Java Properties.store escapes punctuation (including hex tint prefixes).
    # Console snapshots are plain text. Decode the snapshot, never the evidence.
    return re.sub(r"\\([:=#!\\])", r"\1", detail.split(" ", 2)[2])


def compare(snapshot, member):
    issues = []
    if snapshot != member["at"]:
        issues.append("boundary snapshot differs")
    if member["advanced"]:
        issues.append("later callback")
    if snapshot != member["end"]:
        issues.append("halt snapshot differs")
    if not member["admitted"]:
        issues.append("lost admission")
    return issues


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline", required=True)
    parser.add_argument("--probe", required=True)
    parser.add_argument("--isolated", nargs=2, type=Path, required=True)
    parser.add_argument("--grouped", nargs=2, type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    world.merge_results([p / "result.json" for p in args.isolated], args.baseline)
    report = dict(baseline=args.baseline, probe=args.probe, targets={})
    for target, isolated, grouped in zip(world.TARGETS, args.isolated, args.grouped):
        source = json.loads((isolated / "result.json").read_text())
        if source["target"] != target:
            parser.error("Supply Forge first, then NeoForge")
        groups = read_groups(grouped, target, args.probe)
        cases = {}
        for item in source["cases"]:
            spec = item["spec"]
            receipts = item["receipts"]
            row = cases[spec["name"]] = dict(phases=spec["phases"],
                seconds=[r["seconds"] for r in receipts], statuses=[r["status"] for r in receipts])
            if spec["family"] != "crash":
                continue
            snapshot = native_snapshot(receipts[0]["detail"])
            for direction in ("forward", "reverse"):
                group = groups[direction + "-" + spec["order"]]
                member = group["members"][spec["boundary"]]
                row[direction] = compare(snapshot, member)
        report["targets"][target] = dict(cases=cases,
            diagnostic_seconds={k: g["receipt"]["seconds"] for k, g in groups.items()},
            # A matching snapshot alone cannot prove a frozen stack or recovery.
            eligible_for_release=False)
    with args.output.open("x") as out:
        json.dump(report, out, indent=2)


if __name__ == "__main__":
    main()

"""Compare project-cold and warm Gradle inputs in a disposable clone.

The dependency cache stays populated. Every test task reruns. Corruption
is introduced only inside the private clone after the measured runs.
"""
import argparse
import json
import os
from pathlib import Path
import shutil
import subprocess
import time
import xml.etree.ElementTree as ET

from world_acceptance import TARGETS, digest


def cases(directory):
    roster = []
    for path in directory.glob("TEST-*.xml"):
        for case in ET.parse(path).iter("testcase"):
            if case.find("failure") is not None or case.find("error") is not None:
                raise ValueError(f"Failed test in {path}")
            roster.append((case.attrib["classname"], case.attrib["name"], case.find("skipped") is not None))
    if not roster:
        raise ValueError("No executed test evidence")
    return sorted(roster)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=TARGETS)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    repo = Path(__file__).resolve().parents[1]
    source = root / "src"
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
    subprocess.run(["git", "clone", "--local", "--no-hardlinks", str(repo), str(source)], check=True)
    subprocess.run(["git", "checkout", "--detach", revision], cwd=source, check=True)
    build = source / args.target / "build"
    wrapper = ["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"]
    command = wrapper + ["--offline", "--no-build-cache", "--no-daemon", "--console=plain",
                         "--max-workers=2", f"-PctWorldAcceptanceDir={root / 'unused'}"]
    prefix = ":" + args.target + ":"
    fixture = "compileWorldAcceptanceJava"
    report = {"revision": revision, "target": args.target, "runs": {}}

    def run(label, *tasks):
        log = root / (label + ".log")
        start = time.monotonic()
        with log.open("x") as out:
            subprocess.run(command + list(tasks), cwd=source, stdout=out, stderr=subprocess.STDOUT, check=True)
        seconds = round(time.monotonic()-start, 2)
        lines = log.read_text(errors="replace").splitlines()
        executed = [line for line in lines if line.startswith("> Task " + prefix)]
        report["runs"][label] = dict(seconds=seconds, tasks=executed)
        print(label, seconds, flush=True)
        return executed

    for label in ("cold", "warm"):
        executed = run(label, prefix + "test", "--rerun", prefix + fixture)
        if "> Task " + prefix + "test" not in executed:
            raise ValueError("Test task did not run")
        destination = root / label
        # Move XML away so the next invocation cannot inherit it.
        shutil.move(build / "test-results/test", destination)
        roster = cases(destination)
        if label == "cold":
            report["tests"] = roster
        elif roster != report["tests"]:
            raise ValueError("Changed JVM test roster")
    product = build / "classes/java/worldAcceptance/com/createtiers/gametest/PreparedWorldLaunch.class"
    original = digest(product)
    product.write_bytes(b"invalid")
    executed = run("corrupt", prefix + fixture)
    if "> Task " + prefix + fixture not in executed or digest(product) != original:
        raise ValueError("Corruption was not repaired")
    java = next((source / "common/src/worldAcceptance").rglob("PreparedWorldLaunch.java"))
    java.write_text(java.read_text().replace("Unknown prepared launch target", "Changed diagnostic"))
    executed = run("stale", prefix + fixture)
    if "> Task " + prefix + fixture not in executed or digest(product) == original:
        raise ValueError("Changed source was not recompiled")
    (root / "gradle.json").write_text(json.dumps(report, indent=2))


if __name__ == "__main__":
    main()

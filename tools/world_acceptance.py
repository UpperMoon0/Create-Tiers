"""Run opt-in dedicated-server persisted-world fixtures in isolated directories.

No production server is contacted. Each crash case has its own world; the
second launch reuses exactly that world's files and original startup profile.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import signal
import sys
import time
import uuid

TARGETS = ("forge-1.20.1", "neoforge-1.21.1")
BOUNDARIES = ("extraction", "escrow-publication", "staging", "commit", "refund-spawn", "receipt-retirement")
ORDERS = ("none", "chunks", "data", "all")
STARTUP = """CreateTiers.registerTierStyled('gametest_native', 1024, 4096, 0x66CCFF, 0x44AAEE, 'GameTest Native')
CreateTiers.registerTierStyled('acceptance_low', 128, 512, 0x333333, 0x555555, 'Acceptance Low')
CreateTiers.registerTierUpgrade('create:shaft', 'acceptance_low')
"""
AUTHORIZATION = "CreateTiers.registerTierUpgrade('create:shaft', 'gametest_native')\n"

def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def properties(path: Path) -> dict[str, str]:
    # The fixture writes simple ASCII status, nonce, phase and UUID fields.
    result = {}
    for line in path.read_text(encoding="iso-8859-1").splitlines():
        if line.startswith(("#", "!")) or "=" not in line:
            continue
        key, value = line.split("=", 1)
        result[key] = value
    return result

def write_properties(path: Path, values: dict[str, str]) -> None:
    for key, value in values.items():
        if not re.fullmatch(r"[a-zA-Z0-9._-]+", key) or not re.fullmatch(r"[a-zA-Z0-9._:-]+", value):
            raise ValueError("Unsupported control property")
    path.write_text("".join(f"{key}={value}\n" for key, value in values.items()), encoding="ascii")

def create_case(root: Path, name: str, *, eula: bool) -> Path:
    if not eula:
        raise ValueError("Pass --accept-eula only if you accept the Minecraft EULA for local tests")
    if not re.fullmatch(r"[a-z0-9-]+", name):
        raise ValueError("Invalid case name")
    case = root / name
    case.mkdir(mode=0o700)  # Never overwrite an existing test or production world.
    nonce = uuid.uuid4().hex
    (case / ".ct-acceptance").write_text(nonce + "\n", encoding="ascii")
    (case / "eula.txt").write_text("eula=true\n", encoding="ascii")
    (case / "server.properties").write_text(
        "level-name=world\nlevel-type=minecraft:flat\nlevel-seed=1\n"
        "server-ip=127.0.0.1\nserver-port=0\nonline-mode=false\n"
        "enable-query=false\nenable-rcon=false\nspawn-protection=0\n"
        "view-distance=2\nsimulation-distance=3\nmax-tick-time=-1\n"
        "allow-flight=true\nspawn-animals=false\nspawn-monsters=false\n",
        encoding="ascii")
    (case / "kubejs/startup_scripts").mkdir(parents=True)
    (case / "evidence").mkdir()
    return case

def startup(case: Path, authorized: bool = True) -> Path:
    path = case / "kubejs/startup_scripts/ct_acceptance.js"
    path.write_text(STARTUP + (AUTHORIZATION if authorized else ""), encoding="utf-8")
    return path

def validate_result(case: Path, phase: str, expected: str, code: int, log: Path) -> dict:
    result_path = case / "result.properties"
    if not result_path.is_file():
        raise RuntimeError(f"{phase}: no fixture result; inspect {log}")
    data = properties(result_path)
    if data.get("phase") != phase or data.get("nonce") != (case / ".ct-acceptance").read_text().strip():
        raise RuntimeError(f"{phase}: stale or unrelated fixture result")
    if data.get("status") != expected:
        raise RuntimeError(f"{phase}: expected {expected}, got {data}; inspect {log}")
    # Gradle normally converts the child's exit 17 into build exit 1. Require
    # the exact child exit evidence as well as the nonce-scoped result.
    text = log.read_text(encoding="utf-8", errors="replace")
    if expected == "crash":
        tx = str(uuid.UUID(data["transaction"]))
        stage = phase.removeprefix("fault-")
        if code == 0 or f"CT_WORLD_ACCEPTANCE_CRASH:{stage}:{tx}" not in text:
            raise RuntimeError(f"{phase}: missing abrupt process exit marker")
        if not re.search(r"exit value 17\b|exit code 17\b", text, re.IGNORECASE):
            raise RuntimeError(f"{phase}: child did not exit at the requested hard-stop boundary")
    elif code != 0 or f"CT_WORLD_ACCEPTANCE_PASS:{phase}" not in text:
        raise RuntimeError(f"{phase}: incomplete clean exit ({code}); inspect {log}")
    return data

def spawn(command: list[str], cwd: Path, output):
    # All cleanup targets only the process tree started by this harness.
    group = {"creationflags": subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == "nt" else {"start_new_session": True}
    return subprocess.Popen(command, cwd=cwd, stdin=subprocess.DEVNULL, stdout=output,
                            stderr=subprocess.STDOUT, **group)

def stop_process(process) -> None:
    if process.poll() is not None:
        return
    if os.name == "nt":
        subprocess.run(["taskkill", "/PID", str(process.pid), "/T", "/F"],
                       stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, check=False)
    else:
        try:
            os.killpg(process.pid, signal.SIGTERM)
            process.wait(timeout=8)
        except subprocess.TimeoutExpired:
            os.killpg(process.pid, signal.SIGKILL)
        except ProcessLookupError:
            pass
    process.wait()

def wait_process(process, timeout: int) -> int:
    try:
        return process.wait(timeout=timeout)
    finally:
        stop_process(process)

def phase_run(repo: Path, case: Path, target: str, phase: str, *,
              gradle: list[str], timeout: int, expected: str = "pass",
              transaction: str | None = None, ordering: str = "all",
              authorized: bool = True) -> dict:
    evidence = case / "evidence"
    log = evidence / f"{phase}.log"
    if log.exists():
        raise ValueError(f"Refusing to overwrite evidence {log}")
    profile = startup(case, authorized)
    control = {"nonce": (case / ".ct-acceptance").read_text().strip(), "phase": phase, "save": ordering}
    if transaction is not None:
        control["transaction"] = str(uuid.UUID(transaction))
    write_properties(case / "control.properties", control)
    (case / "result.properties").unlink(missing_ok=True)
    command = [*gradle, f":{target}:runServer", "--no-daemon", "--console=plain",
               f"-PctWorldAcceptanceDir={case.resolve()}"]
    print(f"{target} {case.name}: {phase}", flush=True)
    began = time.monotonic()
    with log.open("x", encoding="utf-8") as output:
        code = wait_process(spawn(command, repo, output), timeout)
    result = validate_result(case, phase, expected, code, log)
    receipt = {**result, "exit_code": code, "seconds": round(time.monotonic()-began, 2),
               "profile_sha256": digest(profile), "log_sha256": digest(log), "log": str(log)}
    (evidence / f"{phase}.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    return receipt

def plan(boundaries: list[str], orders: list[str], families: list[str]) -> list[dict]:
    cases = []
    if "migration" in families:
        cases.append({"name": "migration", "family": "migration", "phases": ["migration-seed", "migration-missing", "migration-restored"]})
    if "network" in families:
        cases.append({"name": "network", "family": "network", "phases": ["network-seed", "network-reload"]})
    if "clean" in families:
        cases.append({"name": "clean", "family": "clean", "phases": ["clean-seed", "clean-recover"]})
    if "benchmark" in families:
        cases.append({"name": "benchmark", "family": "benchmark", "phases": ["benchmark"]})
    if "crash" in families:
        for boundary in boundaries:
            for order in orders:
                cases.append({"name": f"{boundary}-{order}", "family": "crash", "boundary": boundary,
                              "order": order, "phases": [f"fault-{boundary}", f"recover-{boundary}"]})
    return cases

def execute(args) -> int:
    repo = Path(__file__).resolve().parent.parent
    root = args.output.resolve()
    root.mkdir(mode=0o700, parents=True, exist_ok=False)
    commands = [args.gradle] if args.gradle else (["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"])
    commands.extend(args.gradle_arg)
    cases = plan(args.boundary or list(BOUNDARIES), args.save or list(ORDERS),
                 args.family or ["migration", "network", "clean", "benchmark", "crash"])
    report = {"schema": 1, "target": args.target, "revision": subprocess.check_output(
        ["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip(), "cases": [], "pass": False}
    if subprocess.check_output(["git", "status", "--porcelain"], cwd=repo, text=True).strip():
        raise ValueError("Verify an exact committed revision, not a dirty checkout")
    try:
        for spec in cases:
            case = create_case(root, spec["name"], eula=args.accept_eula)
            item = {"spec": spec, "receipts": []}
            report["cases"].append(item)
            transaction = str(uuid.uuid4()) if spec["family"] == "clean" else None
            for phase in spec["phases"]:
                result = phase_run(repo, case, args.target, phase, gradle=commands,
                    timeout=args.timeout, expected="crash" if phase.startswith("fault-") else "pass",
                    transaction=transaction, ordering=spec.get("order", "all"),
                    authorized=phase != "migration-missing")
                if phase.startswith("fault-"):
                    transaction = result["transaction"]
                item["receipts"].append(result)
            item["pass"] = True
        report["pass"] = True
        return 0
    except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as exc:
        report["error"] = str(exc)
        print(str(exc), file=sys.stderr)
        return 1
    finally:
        (root / "result.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--output", type=Path, required=True, help="New directory; existing paths are refused")
    parser.add_argument("--family", choices=("migration", "network", "clean", "benchmark", "crash"), action="append")
    parser.add_argument("--boundary", choices=BOUNDARIES, action="append")
    parser.add_argument("--save", choices=ORDERS, action="append")
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--gradle", help="Path to an already installed compatible Gradle")
    parser.add_argument("--gradle-arg", action="append", default=[])
    parser.add_argument("--accept-eula", action="store_true")
    parser.add_argument("--matrix", action="store_true", help="Print planned cases without launching")
    args = parser.parse_args()
    if args.matrix:
        print(json.dumps(plan(args.boundary or list(BOUNDARIES), args.save or list(ORDERS),
                              args.family or ["migration", "network", "clean", "benchmark", "crash"]), indent=2))
        return 0
    if not args.accept_eula:
        parser.error("--accept-eula is required for dedicated Minecraft server tests")
    return execute(args)

if __name__ == "__main__":
    raise SystemExit(main())

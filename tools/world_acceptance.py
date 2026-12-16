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
import shutil
import sys
import time
import uuid

TARGETS = ("forge-1.20.1", "neoforge-1.21.1")
BOUNDARIES = ("extraction", "escrow-publication", "staging", "commit", "refund-spawn", "receipt-retirement")
ORDERS = ("none", "chunks", "data", "all")
FAMILIES = ("migration", "network", "clean", "benchmark", "crash")
STARTUP = """CreateTiers.registerTierStyled('gametest_native', 1024, 4096, 0x66CCFF, 0x44AAEE, 'GameTest Native')
CreateTiers.registerTierStyled('acceptance_low', 128, 512, 0x333333, 0x555555, 'Acceptance Low')
CreateTiers.registerTierUpgrade('create:shaft', 'acceptance_low')
"""
AUTHORIZATION = "CreateTiers.registerTierUpgrade('create:shaft', 'gametest_native')\n"

def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def properties(path: Path) -> dict[str, str]:
    # Preserve Java Properties escapes in the fixture-produced native detail.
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

def setup_loot_pack(case: Path, target: str) -> None:
    """Author a real datapack before the disposable world is first opened."""
    pack = case / "world/datapacks/ct-acceptance-loot"
    folder = pack / "data/createtiers" / ("loot_tables" if target.startswith("forge-") else "loot_table") / "blocks"
    folder.mkdir(parents=True)
    (pack / "pack.mcmeta").write_text(json.dumps({"pack": {
        "pack_format": 15 if target.startswith("forge-") else 48,
        "description": "Create Tiers native loot acceptance"}}))
    # One authored table deliberately returns an unrelated item for axis X
    # and no items for other states. Neither path may mint a tiered shaft.
    table = {"type": "minecraft:block", "pools": [{"rolls": 1, "entries": [
        {"type": "minecraft:item", "name": "minecraft:iron_ingot"}],
        "conditions": [{"condition": "minecraft:block_state_property",
                        "block": "createtiers:powered_shaft_acceptance_low",
                        "properties": {"axis": "x"}}]}]}
    (folder / "powered_shaft_acceptance_low.json").write_text(json.dumps(table))

def startup(case: Path, authorized: bool = True) -> Path:
    path = case / "kubejs/startup_scripts/ct_acceptance.js"
    path.write_text(STARTUP + (AUTHORIZATION if authorized else ""), encoding="utf-8")
    return path

def validate_result(case: Path, phase: str, expected: str, code: int, log: Path, *,
                    direct: bool = False, ordering: str | None = None) -> dict:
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
        validate_crash_save_order(data, stage, ordering)
        if code == 0 or f"CT_WORLD_ACCEPTANCE_CRASH:{stage}:{tx}" not in text:
            raise RuntimeError(f"{phase}: missing abrupt process exit marker")
        if not abrupt_exit_verified(code, text, direct):
            raise RuntimeError(f"{phase}: child did not exit at the requested hard-stop boundary")
    elif code != 0 or f"CT_WORLD_ACCEPTANCE_PASS:{phase}" not in text:
        raise RuntimeError(f"{phase}: incomplete clean exit ({code}); inspect {log}")
    return data

def spawn(command: list[str], cwd: Path, output, env=None):
    # All cleanup targets only the process tree started by this harness.
    group = {"creationflags": subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == "nt" else {"start_new_session": True}
    return subprocess.Popen(command, cwd=cwd, stdin=subprocess.DEVNULL, stdout=output,
                            stderr=subprocess.STDOUT, env=env, **group)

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

def abrupt_exit_verified(code: int, log: str, direct: bool) -> bool:
    if direct:
        return code == 17 and "CT_WORLD_ACCEPTANCE_PROCESS_EXIT:17" in log
    return code != 0 and bool(re.search(r"exit value 17\b|exit code 17\b", log, re.IGNORECASE))

def prepared_command(spec_file: Path, case: Path, target: str, phase: str):
    """Repoint one loader-resolved launch at a fresh world without rebuilding."""
    spec = json.loads(spec_file.read_text(encoding="utf-8"))
    if spec.get("schema") != 1 or spec.get("target") != target:
        raise ValueError("Prepared launch target/schema mismatch")
    original = Path(spec["cwd"])
    command = spec["command"]
    if not original.is_absolute() or not command or not Path(command[0]).is_absolute():
        raise ValueError("Unresolved prepared launch paths")
    destination = str(case.resolve())
    origin = str(original)
    def relocate(value: str) -> str:
        # Java argument files on Windows can contain escaped separators.
        return value.replace(origin.replace("\\", "\\\\"), destination.replace("\\", "\\\\")).replace(
            origin, destination).replace(original.as_posix(), case.resolve().as_posix())

    args = []
    target_found = False
    for index, arg in enumerate(command):
        if arg.startswith("@"):
            path = Path(arg[1:])
            if not path.is_absolute():
                path = original / path
            content = path.read_text(encoding="utf-8")
            target_found |= "-Dct.worldAcceptanceDir=" in content
            relocated = case / "evidence" / f"{phase}-launch-{index}.args"
            fresh = case.resolve().as_posix()
            content = content.replace(origin.replace("\\", "\\\\"), fresh).replace(origin, fresh)
            relocated.write_text(content.replace(original.as_posix(), fresh), encoding="utf-8")
            args.append("@" + str(relocated))
        else:
            target_found |= arg.startswith("-Dct.worldAcceptanceDir=")
            args.append(relocate(arg))
    if not target_found:
        raise ValueError("Prepared Java invocation does not specify the acceptance world")
    environment = dict(os.environ)
    environment.update({key: relocate(value) for key, value in spec["environment"].items()})
    return args, environment

def phase_run(repo: Path, case: Path, target: str, phase: str, *,
              gradle: list[str], timeout: int, expected: str = "pass",
              transaction: str | None = None, ordering: str = "all",
              authorized: bool = True, prepared: Path | None = None,
              startup_script: Path | None = None) -> dict:
    evidence = case / "evidence"
    log = evidence / f"{phase}.log"
    if log.exists():
        raise ValueError(f"Refusing to overwrite evidence {log}")
    if startup_script is None:
        profile = startup(case, authorized)
    else:
        profile = case / "kubejs/startup_scripts/ct_acceptance.js"
        shutil.copyfile(startup_script, profile)
    control = {"nonce": (case / ".ct-acceptance").read_text().strip(), "phase": phase, "save": ordering}
    if transaction is not None:
        control["transaction"] = str(uuid.UUID(transaction))
    write_properties(case / "control.properties", control)
    (case / "result.properties").unlink(missing_ok=True)
    command = [*gradle, f":{target}:runServer", "--no-daemon", "--console=plain",
               f"-PctWorldAcceptanceDir={case.resolve()}"]
    direct = prepared is not None and prepared.is_file()
    environment = None
    cwd = repo
    if direct:
        command, environment = prepared_command(prepared, case, target, phase)
        cwd = case
    elif prepared is not None:
        command.append(f"-PctWorldAcceptanceLaunchFile={prepared.resolve()}")
    print(f"{target} {case.name}: {phase} ({'prepared Java' if direct else 'Gradle'})", flush=True)
    began = time.monotonic()
    with log.open("x", encoding="utf-8") as output:
        code = wait_process(spawn(command, cwd, output, env=environment), timeout)
        if direct:
            output.write(f"\nCT_WORLD_ACCEPTANCE_PROCESS_EXIT:{code}\n")
    result = validate_result(case, phase, expected, code, log, direct=direct, ordering=ordering)
    if prepared is not None and not prepared.is_file():
        raise RuntimeError("Gradle did not export the prepared world-server launch")
    receipt = {**result, "exit_code": code, "seconds": round(time.monotonic()-began, 2),
               "launch": "prepared" if direct else "gradle",
               "profile_sha256": digest(profile), "log_sha256": digest(log), "log": f"{case.name}/evidence/{phase}.log",
               "profile": f"{case.name}/evidence/{phase}.startup.js"}
    (evidence / f"{phase}.startup.js").write_bytes(profile.read_bytes())
    (evidence / f"{phase}.json").write_text(json.dumps(receipt, indent=2) + "\n", encoding="utf-8")
    return receipt

def plan(boundaries: list[str], orders: list[str], families: list[str]) -> list[dict]:
    boundaries = list(dict.fromkeys(boundaries))
    orders = list(dict.fromkeys(orders))
    cases = []
    if "migration" in families:
        cases.append({"name": "migration", "family": "migration", "phases": ["migration-seed", "migration-missing", "migration-restored"]})
    if "network" in families:
        cases.append({"name": "network", "family": "network", "phases": ["network-seed", "network-reload", "network-disconnected", "network-repeat"]})
    if "clean" in families:
        cases.append({"name": "clean", "family": "clean", "phases": ["clean-seed", "clean-recover"]})
    if "benchmark" in families:
        cases.append({"name": "benchmark", "family": "benchmark", "phases": ["benchmark"]})
    if "crash" in families:
        for boundary in boundaries:
            for order in orders:
                phases = [f"fault-{boundary}", f"recover-{boundary}"]
                if order == "all" and boundary in ("staging", "escrow-publication"):
                    phases.append(f"replay-{boundary}")
                cases.append({"name": f"{boundary}-{order}", "family": "crash", "boundary": boundary,
                              "order": order, "phases": phases})
    return cases

def full_plan() -> list[dict]:
    return plan(list(BOUNDARIES), list(ORDERS), list(FAMILIES))

def shard_plan(cases: list[dict], index: int, count: int) -> list[dict]:
    if not 1 <= count <= len(cases) or not 0 <= index < count:
        raise ValueError("Shard count must be between 1 and the number of cases; index is zero-based")
    # Keep every crash/restart pair together. Longest-first balancing spreads
    # three-phase migration and the one-phase benchmark across executors.
    shards = [[] for _ in range(count)]
    weights = [0] * count
    for case in sorted(cases, key=lambda item: -len(item["phases"])):
        dest = min(range(count), key=lambda i: (weights[i], i))
        shards[dest].append(case)
        weights[dest] += len(case["phases"])
    return shards[index]

def execute(args) -> int:
    repo = Path(__file__).resolve().parent.parent
    root = args.output.resolve()
    root.mkdir(mode=0o700, parents=True, exist_ok=False)
    commands = [args.gradle] if args.gradle else (["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"])
    commands.extend(args.gradle_arg)
    cases = plan(args.boundary or list(BOUNDARIES), args.save or list(ORDERS),
                 args.family or list(FAMILIES))
    cases = shard_plan(cases, args.shard_index, args.shard_count)
    if args.prepare_only:
        cases = [{"name": "prepare-runtime", "family": "prepare", "phases": ["prepare-runtime"]}]
    prepared = root / ".prepared-runtime.json" if args.reuse_runtime or args.prepare_only else None
    report = {"schema": 1, "target": args.target, "revision": subprocess.check_output(
        ["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip(),
              "shard": {"index": args.shard_index, "count": args.shard_count},
              "cases": [], "pass": False}
    if subprocess.check_output(["git", "status", "--porcelain"], cwd=repo, text=True).strip():
        raise ValueError("Verify an exact committed revision, not a dirty checkout")
    try:
        if args.prepared_runtime:
            from prepared_runtime import materialize
            prepared = materialize(args.prepared_runtime, root / ".runtime", target=args.target,
                                   revision=report["revision"], java=args.java)
        for spec in cases:
            case = create_case(root, spec["name"], eula=args.accept_eula)
            if spec["family"] == "clean":
                setup_loot_pack(case, args.target)
            item = {"spec": spec, "receipts": []}
            report["cases"].append(item)
            transaction = str(uuid.uuid4()) if spec["family"] == "clean" else None
            replay = any(phase.startswith("replay-") for phase in spec["phases"])
            stale = case / ".before-ack-world"
            for phase in spec["phases"]:
                if replay and phase.startswith("replay-"):
                    # Restore exactly the first hard-stop world, retaining
                    # only the journal with the second boot's durable ACK.
                    world = case / "world"
                    journal = "createtiers-schematic-journal.bin"
                    shutil.copy2(world / journal, stale / journal)
                    acknowledged = case / ".after-ack-world"
                    world.rename(acknowledged)
                    stale.rename(world)
                result = phase_run(repo, case, args.target, phase, gradle=commands,
                    timeout=args.timeout, expected="crash" if phase.startswith("fault-") else "pass",
                    transaction=transaction, ordering=spec.get("order", "all"),
                    authorized=phase != "migration-missing", prepared=prepared)
                if phase.startswith("fault-"):
                    transaction = result["transaction"]
                    if replay:
                        shutil.copytree(case / "world", stale,
                                        ignore=shutil.ignore_patterns("createtiers-schematic-journal.bin", "session.lock"))
                if phase.startswith("replay-"):
                    shutil.rmtree(acknowledged)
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

def validate_crash_save_order(receipt: dict, boundary: str, expected: str | None) -> None:
    """Use the native post-save result, never the requested case label.

    PersistedWorldAcceptance.crashAt writes "<boundary> save=<ordering> <snapshot>"
    only after the selected save operation returns. Java Properties.store
    escapes the equals sign; retain support for that native representation.
    """
    detail = receipt.get("detail")
    match = (re.fullmatch(re.escape(boundary) + r" save(?:\\)?=([a-z]+) .+", detail)
             if isinstance(detail, str) else None)
    observed = match.group(1) if match else None
    if observed not in ORDERS:
        raise ValueError(f"Missing or invalid fixture-observed save order for {boundary}")
    if expected not in ORDERS or observed != expected:
        raise ValueError(f"Crash save order mismatch for {boundary}: expected {expected}, observed {observed}")


def merge_results(paths: list[Path], revision: str) -> dict:
    """Require the full canonical matrix on both loaders, once per case.

    Receipts must travel with their case directories. Never trust the shard's
    top-level pass flag alone or allow it to redefine the required matrix.
    """
    if not re.fullmatch(r"[0-9a-f]{40}", revision):
        raise ValueError("Expected a full candidate SHA")
    expected = {spec["name"]: spec for spec in full_plan()}
    seen = {}
    # One identity namespace for the entire campaign, including both loaders
    # and every independent shard. Recovery may reuse its own fault identity,
    # but another case must not receive credit for the same native execution.
    seen_nonces = {}
    seen_transactions = {}
    reports = {}
    for path in paths:
        root = path.resolve().parent
        report = json.loads(path.read_text(encoding="utf-8"))
        target = report.get("target")
        if (report.get("schema") != 1 or target not in TARGETS
                or report.get("revision") != revision or report.get("pass") is not True):
            raise ValueError(f"Invalid, failed or stale shard: {path}")
        for item in report["cases"]:
            spec = item["spec"]
            name = spec["name"]
            key = (target, name)
            if key in seen or expected.get(name) != spec or item.get("pass") is not True:
                raise ValueError(f"Unexpected, duplicate or failed case: {key}")
            receipts = item["receipts"]
            if [r.get("phase") for r in receipts] != spec["phases"]:
                raise ValueError(f"Missing or reordered phases: {key}")
            nonce_path = root / name / ".ct-acceptance"
            nonce = nonce_path.read_text(encoding="ascii").strip()
            if not re.fullmatch(r"[0-9a-f]{32}", nonce):
                raise ValueError(f"Invalid native case nonce: {key}")
            if nonce in seen_nonces:
                raise ValueError(f"Native case nonce reused: {seen_nonces[nonce]} and {key}")
            seen_nonces[nonce] = key
            transaction = None
            for receipt in receipts:
                phase = receipt["phase"]
                crash = phase.startswith("fault-")
                status = "crash" if crash else "pass"
                log = root / name / "evidence" / f"{phase}.log"
                profile = root / name / "evidence" / f"{phase}.startup.js"
                phase_file = root / name / "evidence" / f"{phase}.json"
                if (json.loads(phase_file.read_text(encoding="utf-8")) != receipt
                        or receipt.get("nonce") != nonce
                        or receipt.get("status") != status
                        or receipt.get("log_sha256") != digest(log)
                        or receipt.get("profile_sha256") != digest(profile)
                        or profile.read_text(encoding="utf-8") != STARTUP + (
                            "" if phase == "migration-missing" else AUTHORIZATION)):
                    raise ValueError(f"Invalid phase evidence: {key}/{phase}")
                log_text = log.read_text(encoding="utf-8", errors="replace")
                marker = {"clean-recover": "CT_WORLD_LOOT_PASS:attached-default-authored-empty-decay",
                          "network-disconnected": "CT_WORLD_NETWORK_SOURCE_PASS:consumer-first-restart",
                          "network-repeat": "CT_WORLD_NETWORK_REPEAT_PASS:reverse-order",
                          "network-reload": "CT_WORLD_NETWORK_TOPOLOGY_PASS:split-merge"}.get(phase)
                if marker is not None and marker not in log_text:
                    raise ValueError(f"Missing native regression evidence: {key}/{phase}")
                if crash:
                    transaction = str(uuid.UUID(receipt["transaction"]))
                    if receipt["transaction"] != transaction:
                        raise ValueError(f"Noncanonical crash transaction: {key}")
                    if transaction in seen_transactions:
                        raise ValueError(f"Crash transaction reused: {seen_transactions[transaction]} and {key}")
                    seen_transactions[transaction] = key
                    stage = phase.removeprefix("fault-")
                    validate_crash_save_order(receipt, stage, spec["order"])
                    if (receipt.get("exit_code") == 0
                            or f"CT_WORLD_ACCEPTANCE_CRASH:{stage}:{transaction}" not in log_text
                            or not abrupt_exit_verified(receipt["exit_code"], log_text, receipt.get("launch") == "prepared")):
                        raise ValueError(f"Missing abrupt exit evidence: {key}/{phase}")
                elif (receipt.get("exit_code") != 0 or f"CT_WORLD_ACCEPTANCE_PASS:{phase}" not in log_text):
                    raise ValueError(f"Missing clean exit evidence: {key}/{phase}")
                if phase.startswith(("recover-", "replay-")) and receipt.get("transaction") != transaction:
                    raise ValueError(f"Recovery transaction mismatch: {key}/{phase}")
                if phase == "clean-recover":
                    lines = set(log_text.splitlines())
                    for witness, label in (
                            ("CT_WORLD_ESCROW_COMMAND_PASS:canonical-id-permissions-fingerprint-sibling", "escrow command"),
                            ("CT_ESCROW_ACK_RESTART_PASS:exact-pruned-changed-retained", "ack restart"),
                            ("CT_WORLD_MOVEMENT_PASS:powered-rotated-blocked-no-drops", "movement")):
                        if witness not in lines:
                            raise ValueError(f"Missing native {label} evidence: {key}/{phase}")
                if f"replay-{spec.get('boundary')}" in spec["phases"]:
                    kind = "flight" if spec["boundary"] == "staging" else "refund"
                    if phase.startswith("recover-") and f"CT_WORLD_ACK_STALE_CAPTURE:{kind}:{transaction}" not in log_text:
                        raise ValueError(f"Missing stale-world capture evidence: {key}/{phase}")
                    if phase.startswith("replay-") and f"CT_WORLD_ACK_REPLAY_PASS:{kind}:{transaction}" not in log_text:
                        raise ValueError(f"Missing acknowledged-world replay evidence: {key}/{phase}")
            seen[key] = item
        reports.setdefault(target, []).append(str(path))
    missing = {(target, name) for target in TARGETS for name in expected} - seen.keys()
    if missing:
        raise ValueError(f"Missing required world cases: {sorted(missing)}")
    return {"schema": 1, "revision": revision, "pass": True,
            "case_count": len(seen), "targets": reports,
            "cases": [{"target": target, **seen[target, name]} for target, name in sorted(seen)]}

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS)
    parser.add_argument("--output", type=Path, required=True, help="New directory; existing paths are refused")
    parser.add_argument("--family", choices=FAMILIES, action="append")
    parser.add_argument("--boundary", choices=BOUNDARIES, action="append")
    parser.add_argument("--save", choices=ORDERS, action="append")
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--gradle", help="Path to an already installed compatible Gradle")
    parser.add_argument("--gradle-arg", action="append", default=[])
    parser.add_argument("--accept-eula", action="store_true")
    parser.add_argument("--matrix", action="store_true", help="Print planned cases without launching")
    preparation = parser.add_mutually_exclusive_group()
    preparation.add_argument("--reuse-runtime", action="store_true",
                        help="Prepare once per shard, then reuse the exact loader Java invocation")
    preparation.add_argument("--prepare-only", action="store_true", help="Capture one real server launch for portable runtime export")
    preparation.add_argument("--prepared-runtime", type=Path, help="Verified portable prepared runtime directory")
    parser.add_argument("--java", type=Path, help="Exact receiving Java toolchain when using a portable runtime")
    parser.add_argument("--shard-index", type=int, default=0)
    parser.add_argument("--shard-count", type=int, default=1)
    parser.add_argument("--merge-results", type=Path, nargs="+",
                        help="Verify and merge complete, portable shard evidence across both loaders")
    parser.add_argument("--revision", help="Expected full candidate SHA for --merge-results")
    args = parser.parse_args()
    if args.merge_results:
        if not args.revision:
            parser.error("--revision is required for --merge-results")
        try:
            result = merge_results(args.merge_results, args.revision)
            with args.output.open("x", encoding="utf-8") as stream:
                json.dump(result, stream, indent=2)
                stream.write("\n")
            return 0
        except (OSError, ValueError, KeyError, TypeError) as exc:
            parser.exit(1, f"World receipt verification failed: {exc}\n")
    if not args.target:
        parser.error("--target is required for world launches and plans")
    if args.matrix:
        print(json.dumps(shard_plan(plan(args.boundary or list(BOUNDARIES), args.save or list(ORDERS),
                              args.family or list(FAMILIES)), args.shard_index, args.shard_count), indent=2))
        return 0
    if args.prepared_runtime and args.java is None:
        parser.error("--prepared-runtime requires --java")
    if not args.accept_eula:
        parser.error("--accept-eula is required for dedicated Minecraft server tests")
    return execute(args)

if __name__ == "__main__":
    raise SystemExit(main())

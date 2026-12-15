"""Lock and smoke-test an installed modpack using an exact disposable server copy.

No pack is declared supported merely because a lock can be generated. The
launcher must be provided explicitly; the run records startup and a real
datapack reload, not full client/graphical compatibility.
"""
from __future__ import annotations
import argparse
import hashlib
import json
import os
from pathlib import Path, PurePosixPath
import re
import shutil
import subprocess
import sys
import time
import tomllib
import uuid
import zipfile

from world_acceptance import TARGETS, digest, stop_process

INPUT_DIRS = ("mods", "config", "defaultconfigs", "kubejs", "datapacks", "resourcepacks", "libraries")
ROOT_SUFFIXES = (".jar", ".txt", ".sh", ".bat", ".ps1", ".json")
EXCLUDED = {"eula.txt", "ops.json", "whitelist.json", "banned-players.json", "banned-ips.json", "usercache.json"}
METADATA = ("META-INF/mods.toml", "META-INF/neoforge.mods.toml")

def safe_rel(value: str) -> str:
    p = PurePosixPath(value)
    if not value or p.is_absolute() or ".." in p.parts or "\\" in value or ":" in value or str(p) != value:
        raise ValueError(f"Unsafe manifest path: {value!r}")
    return value

def inventory(root: Path) -> dict[str, str]:
    paths = []
    for name in INPUT_DIRS:
        folder = root / name
        if folder.is_symlink():
            raise ValueError(f"Symlinked profile input: {folder}")
        if not folder.exists():
            continue
        for path in folder.rglob("*"):
            if path.is_symlink():
                raise ValueError(f"Symlinked profile input: {path}")
            if path.is_file():
                # KubeJS runtime caches/logs/exports are not pack inputs.
                if name == "kubejs" and len(path.relative_to(folder).parts) > 1 and path.relative_to(folder).parts[0] in {
                        "logs", "cache", "exported", "generated"}:
                    continue
                paths.append(path)
    for path in root.iterdir():
        if path.name in EXCLUDED or path.suffix not in ROOT_SUFFIXES:
            continue
        if path.is_symlink():
            raise ValueError(f"Symlinked profile launcher: {path}")
        if path.is_file():
            paths.append(path)
    return {path.relative_to(root).as_posix(): digest(path) for path in sorted(paths)}

def mod_info(path: Path, expected: str) -> dict:
    with zipfile.ZipFile(path) as jar:
        for name in METADATA:
            if name not in jar.namelist():
                continue
            data = tomllib.loads(jar.read(name).decode("utf-8"))
            for mod in data.get("mods", []):
                if mod.get("modId") == expected:
                    version = str(mod.get("version", ""))
                    if version == "${file.jarVersion}":
                        manifest = jar.read("META-INF/MANIFEST.MF").decode(errors="replace")
                        match = re.search(r"^Implementation-Version:\s*(.+)$", manifest, re.M)
                        version = match.group(1).strip() if match else ""
                    if not version or version.startswith("$"):
                        raise ValueError(f"Unresolved mod version in {path}")
                    return {"id": expected, "version": version, "metadata": name}
    raise ValueError(f"{path} does not declare mod {expected}")

def make_lock(root: Path, *, name: str, target: str, pack_version: str, loader_version: str,
              candidate: str, create: str) -> dict:
    candidate, create = safe_rel(candidate), safe_rel(create)
    files = inventory(root)
    if candidate not in files or create not in files or not candidate.startswith("mods/") or not create.startswith("mods/"):
        raise ValueError("Candidate and Create must be actual locked mods/ JARs")
    return {
        "schema": 1, "profile": name, "pack_version": pack_version,
        "target": target, "loader_version": loader_version,
        "candidate": {"path": candidate, "sha256": files[candidate], **mod_info(root/candidate, "createtiers")},
        "create": {"path": create, "sha256": files[create], **mod_info(root/create, "create")},
        "files": files,
    }

def verify_lock(root: Path, lock: dict) -> None:
    if lock.get("schema") != 1 or lock.get("target") not in TARGETS:
        raise ValueError("Unsupported profile lock")
    expected = lock["files"]
    for path in expected:
        safe_rel(path)
    current = inventory(root)
    if current != expected:
        raise ValueError("Profile inputs changed: missing=" + str(sorted(expected.keys()-current.keys()))
                         + " extra=" + str(sorted(current.keys()-expected.keys()))
                         + " changed=" + str(sorted(k for k in expected.keys() & current.keys()
                                                    if expected[k] != current[k])))
    for key, mod in (("candidate", "createtiers"), ("create", "create")):
        entry = lock[key]
        path = safe_rel(entry["path"])
        if current.get(path) != entry["sha256"] or mod_info(root/path, mod)["version"] != entry["version"]:
            raise ValueError(f"Profile lock {key} identity mismatch")

def copy_locked(root: Path, run: Path, lock: dict) -> None:
    verify_lock(root, lock)
    run.mkdir(mode=0o700)
    for name, expected in lock["files"].items():
        src, dst = root/safe_rel(name), run/name
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        if digest(dst) != expected:
            raise ValueError(f"Source changed during profile copy: {name}")
    verify_lock(run, lock)

RELOAD_ERROR = re.compile(
    r"CT_PROFILE_RELOAD_FAILED_|failed to (?:execute )?reload|reload(?:ing)? (?:failed|failure)"
    r"|(?:error|exception).*kubejs|kubejs.*(?:/error|error loading|exception|[1-9]\d* errors?\b)"
    r"|error (?:parsing|loading) recipe", re.I)


def wait_log(process, log: Path, start: int, pattern: str, timeout: int) -> int:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        with log.open("r", encoding="utf-8", errors="replace") as source:
            source.seek(start)
            for line in source:
                if RELOAD_ERROR.search(line):
                    raise RuntimeError(f"Profile error: {line.strip()}")
                if re.search(pattern, line, re.I):
                    return log.stat().st_size
        if process.poll() is not None:
            raise RuntimeError(f"Profile server exited before {pattern}: {log}")
        time.sleep(.25)
    raise TimeoutError(f"Profile did not produce {pattern}: {log}")

def verify_registration(run: Path, log: Path, scripted: bool) -> str:
    manifest = run / "ct-profile-world/createtiers-registry-manifest.txt"
    if not manifest.is_file():
        raise RuntimeError("Create Tiers never wrote its world registry manifest")
    lines = manifest.read_text(encoding="utf-8").splitlines()
    if not lines or lines[0] != "createtiers-world-registry-v1":
        raise RuntimeError("Unknown profile world registry manifest")
    if scripted:
        expected = {f"{kind} createtiers:shaft_ct_profile_{tier}"
                    for tier in ("low", "high") for kind in ("block", "item")}
        if not expected.issubset(lines):
            raise RuntimeError("Missing scripted profile components in the world registry")
        if "CT_PROFILE_UPGRADES_REGISTERED" not in log.read_text(encoding="utf-8", errors="replace"):
            raise RuntimeError("Profile upgrade registration did not complete")
    return digest(manifest)


def smoke(root: Path, lock: dict, output: Path, command: list[str], timeout: int) -> dict:
    output.mkdir(mode=0o700, parents=True, exist_ok=False)
    run = output/"installation"
    copy_locked(root, run, lock)
    (run/"eula.txt").write_text("eula=true\n")
    (run/"server.properties").write_text(
        "level-name=ct-profile-world\nserver-ip=127.0.0.1\nserver-port=0\n"
        "online-mode=false\nenable-rcon=false\nenable-query=false\n"
        "view-distance=2\nsimulation-distance=3\nmax-tick-time=-1\n")
    log = output/"server.log"
    receipt = {"schema": 1, "profile": lock["profile"], "target": lock["target"],
               "candidate": lock["candidate"], "create": lock["create"], "pass": False,
               "coverage": ["dedicated-startup", "datapack-reload", "graceful-shutdown"]}
    with log.open("xb", buffering=0) as stream:
        flags = {"creationflags": subprocess.CREATE_NEW_PROCESS_GROUP} if os.name == "nt" else {"start_new_session": True}
        scripted = "kubejs/startup_scripts/ct_acceptance_profile.js" in lock["files"]
        nonce = uuid.uuid4().hex
        env = dict(os.environ, CT_PROFILE_RELOAD_NONCE=nonce, CT_PROFILE_SCRIPTED="1" if scripted else "0")
        process = subprocess.Popen(command, cwd=run, stdin=subprocess.PIPE, env=env,
                                   stdout=stream, stderr=subprocess.STDOUT, **flags)
        def send(text: str) -> None:
            assert process.stdin is not None
            process.stdin.write((text+"\n").encode())
            process.stdin.flush()
        try:
            wait_log(process, log, 0, r'Done \(.*\)! For help, type', timeout)
            start = log.stat().st_size
            send("ct_profile_reload")
            marker = "CT_PROFILE_RELOAD_OK_" + nonce
            wait_log(process, log, start, re.escape(marker) + r"\s*$", timeout)
            send("stop")
            code = process.wait(timeout=timeout)
            if code != 0:
                raise RuntimeError(f"Profile server exited with {code}")
            with log.open(encoding="utf-8", errors="replace") as source:
                for line in source:
                    if RELOAD_ERROR.search(line):
                        raise RuntimeError(f"Profile error: {line.strip()}")
            receipt["reload_witness"] = marker
            receipt["registry_sha256"] = verify_registration(run, log, scripted)
            receipt["coverage"].append("world-registry")
            if scripted:
                receipt["coverage"].extend(["kubejs-profile-registration", "active-upgrades-and-recipes"])
            receipt["pass"] = True
        except (OSError, RuntimeError, subprocess.TimeoutExpired) as exc:
            receipt["error"] = str(exc)
        finally:
            stop_process(process)
            if process.stdin is not None:
                process.stdin.close()
            receipt["log_sha256"] = digest(log)
            (output/"result.json").write_text(json.dumps(receipt, indent=2)+"\n")
    return receipt

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    lock = sub.add_parser("lock")
    lock.add_argument("--root", type=Path, required=True)
    lock.add_argument("--output", type=Path, required=True)
    lock.add_argument("--profile", required=True)
    lock.add_argument("--pack-version", required=True)
    lock.add_argument("--loader-version", required=True)
    lock.add_argument("--target", choices=TARGETS, required=True)
    lock.add_argument("--candidate", required=True, help="Relative mods/ JAR path")
    lock.add_argument("--create", required=True, help="Relative mods/ Create JAR path")
    verify = sub.add_parser("verify")
    run = sub.add_parser("smoke")
    for command in (verify, run):
        command.add_argument("--root", type=Path, required=True)
        command.add_argument("--lock", type=Path, required=True)
    run.add_argument("--output", type=Path, required=True)
    run.add_argument("--timeout", type=int, default=600)
    run.add_argument("--accept-eula", action="store_true", required=True)
    run.add_argument("command", nargs=argparse.REMAINDER)
    args = parser.parse_args()
    try:
        root = args.root.resolve(strict=True)
        if args.action == "lock":
            result = make_lock(root, name=args.profile, target=args.target, pack_version=args.pack_version,
                               loader_version=args.loader_version, candidate=args.candidate, create=args.create)
            with args.output.open("x", encoding="utf-8") as output:
                json.dump(result, output, indent=2); output.write("\n")
        else:
            data = json.loads(args.lock.read_text())
            if args.action == "verify":
                verify_lock(root, data)
            else:
                command = args.command
                if command and command[0] == "--":
                    command = command[1:]
                if not command:
                    raise ValueError("Supply an explicit local launcher command after --")
                return 0 if smoke(root, data, args.output.resolve(), command, args.timeout)["pass"] else 1
        return 0
    except (OSError, ValueError, RuntimeError, KeyError, zipfile.BadZipFile, subprocess.TimeoutExpired) as exc:
        print(str(exc), file=sys.stderr)
        return 1

if __name__ == "__main__":
    raise SystemExit(main())

"""Run a real dedicated server, matching client reconnect, and negative registry handshake.

Requires a display (or xvfb-run), compatible Java/Gradle, and an exact
committed checkout. All launches and network connections are local to the
disposable acceptance directories.
"""
from __future__ import annotations
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import socket
import subprocess
import sys
import time

from world_acceptance import (
    TARGETS, STARTUP, AUTHORIZATION, create_case, digest, properties, spawn,
    startup, stop_process, validate_result, wait_process, write_properties,
)

def local_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]

def mismatch_evidence(text: str) -> bool:
    # Reject ordinary network failures. A native diagnostic must actually
    # refer to the removed tier/registry, or report registry synchronization
    # failure during the observed connection. Server join count is checked
    # independently by the live fixture.
    return any(
        (re.search(r"createtiers:.*acceptance_low|createtiers:.*registry", line, re.I)
         and re.search(r"missing|unknown|unregistered|mismatch|failed|reject", line, re.I))
        or re.search(r"failed to synchroni[sz]e registry data|registry.*(mismatch|missing entries|failed to load)", line, re.I)
        for line in text.splitlines()
    )

def verify_reconnect(text: str) -> None:
    if "You logged in from another location" in text or "multiplayer.disconnect.duplicate_login" in text:
        raise RuntimeError("Second join replaced a live session")
    joins = re.findall(r"CT_WORLD_ACCEPTANCE_JOIN:(\d+)", text)
    if joins != ["1", "2"]:
        raise RuntimeError(f"Expected two distinct server sessions, observed {joins}")


def launch_args(gradle: list[str], target: str, task: str, run: Path) -> list[str]:
    return [*gradle, f":{target}:{task}", "--no-daemon", "--console=plain",
            f"-PctWorldAcceptanceDir={run.resolve()}"]

def wait_ready(process, log: Path, timeout: int) -> None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"Dedicated test server stopped before readiness: {log}")
        if "CT_WORLD_ACCEPTANCE_STARTED:handshake" in log.read_text(errors="replace"):
            return
        time.sleep(0.25)
    raise TimeoutError(f"Dedicated server readiness timed out: {log}")

def client_run(repo: Path, root: Path, phase: str, port: int, args, gradle: list[str]) -> dict:
    client = create_case(root, phase, eula=True)
    # Only these disposable profiles are automated. First-run accessibility
    # onboarding blocks the title-screen join and can stall both real clients.
    (client / "options.txt").write_text(
        "onboardAccessibility:false\npauseOnLostFocus:false\nrenderDistance:3\n"
        "simulationDistance:5\nmaxFps:40\nsoundCategory_master:0.0\n", encoding="utf-8")
    script = startup(client)
    if phase == "handshake-mismatch":
        # Remove one generated tier and all registrations referencing it.
        # Keep the other tier and identical candidate/dependency classpath.
        script.write_text("\n".join(line for line in STARTUP.splitlines()
                                    if "acceptance_low" not in line) + "\n" + AUTHORIZATION)
    nonce = (client / ".ct-acceptance").read_text().strip()
    write_properties(client / "control.properties", {"nonce": nonce, "phase": phase,
                                                       "address": f"127.0.0.1:{port}"})
    log = client / "evidence/client.log"
    prefix = ["xvfb-run", "-a"] if args.xvfb else []
    with log.open("x", encoding="utf-8") as out:
        code = wait_process(spawn(prefix + launch_args(gradle, args.target, "runClient", client), repo, out),
                            args.timeout)
    data = properties(client / "result.properties")
    expected = "pass" if phase == "handshake-match" else "rejected"
    text = log.read_text(errors="replace")
    if code != 0 or data.get("nonce") != nonce or data.get("phase") != phase or data.get("status") != expected:
        raise RuntimeError(f"Client {phase} failed: {data}; {log}")
    if f"CT_WORLD_CLIENT_RESULT:{expected}:" not in text:
        raise RuntimeError("Missing actual client result marker")
    return {**data, "exit_code": code, "log": str(log), "log_sha256": digest(log),
            "profile_sha256": digest(script)}

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=600)
    parser.add_argument("--gradle")
    parser.add_argument("--gradle-arg", action="append", default=[])
    parser.add_argument("--xvfb", action="store_true")
    parser.add_argument("--accept-eula", action="store_true", required=True)
    args = parser.parse_args()
    if args.xvfb and not shutil.which("xvfb-run"):
        parser.error("xvfb-run is not installed")
    repo = Path(__file__).resolve().parent.parent
    revision = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=repo, text=True).strip()
    if subprocess.check_output(["git", "status", "--porcelain"], cwd=repo, text=True).strip():
        parser.error("Handshake acceptance requires a clean committed checkout")
    root = args.output.resolve()
    root.mkdir(mode=0o700, parents=True, exist_ok=False)
    # Separate projects avoid Gradle's project-cache lock while the dedicated
    # server task is alive. Local clones contain exactly the same source.
    client_repo = root / "client-checkout"
    subprocess.run(["git", "clone", "--local", "--no-hardlinks", str(repo), str(client_repo)], check=True)
    subprocess.run(["git", "-C", str(client_repo), "checkout", "--detach", revision], check=True)
    gradle = [args.gradle] if args.gradle else (["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"])
    gradle += args.gradle_arg
    server = create_case(root, "server", eula=True)
    startup(server)
    port = local_port()
    config = server / "server.properties"
    config.write_text(config.read_text().replace("server-port=0", f"server-port={port}"))
    write_properties(server / "control.properties", {
        "nonce": (server / ".ct-acceptance").read_text().strip(), "phase": "handshake"})
    log = server / "evidence/server.log"
    report = {"schema": 1, "revision": revision, "target": args.target, "pass": False, "clients": []}
    with log.open("x", encoding="utf-8") as output:
        process = spawn(launch_args(gradle, args.target, "runServer", server), repo, output)
        try:
            wait_ready(process, log, args.timeout)
            for phase in ("handshake-match", "handshake-mismatch"):
                if phase == "handshake-mismatch":
                    negative_start = log.stat().st_size
                receipt = client_run(client_repo, root, phase, port, args, gradle)
                report["clients"].append(receipt)
            mismatch = report["clients"][-1]
            text = Path(mismatch["log"]).read_text(errors="replace") + "\n" + log.read_bytes()[negative_start:].decode(errors="replace")
            if not mismatch_evidence(text):
                raise RuntimeError("Negative client exit lacked a native registry mismatch diagnostic")
            (server / "handshake-finished").touch()
            code = wait_process(process, 120)
            report["server"] = validate_result(server, "handshake", "pass", code, log)
            verify_reconnect(log.read_text(errors="replace"))
            report["server_log_sha256"] = digest(log)
            report["pass"] = True
            return 0
        except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as exc:
            report["error"] = str(exc)
            print(str(exc), file=sys.stderr)
            return 1
        finally:
            stop_process(process)
            (root / "result.json").write_text(json.dumps(report, indent=2) + "\n")

if __name__ == "__main__":
    raise SystemExit(main())

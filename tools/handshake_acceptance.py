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
    phase_run, prepared_command, startup, stop_process, validate_result, wait_process, write_properties,
)

def local_port() -> int:
    with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as sock:
        sock.bind(("127.0.0.1", 0))
        return sock.getsockname()[1]

def mismatch_evidence(text: str, target: str) -> bool:
    if target == "forge-1.20.1":
        return bool(re.search(r"Channels \[createtiers:registry\] rejected their (?:server|client) side version number", text))
    return target == "neoforge-1.21.1" and any(
        "registries with unknown keys" in line and re.search(r"createtiers:[a-z_]+_acceptance_low\b", line)
        for line in text.splitlines())


def verify_reconnect(text: str) -> None:
    if "You logged in from another location" in text or "multiplayer.disconnect.duplicate_login" in text:
        raise RuntimeError("Second join replaced a live session")
    events = re.findall(r"CT_WORLD_ACCEPTANCE_(JOIN|LEAVE):(\d+):([0-9a-f-]{36})", text)
    if ([(kind, number) for kind, number, _ in events] !=
            [("JOIN", "1"), ("LEAVE", "1"), ("JOIN", "2"), ("LEAVE", "2")]
            or len({player for _, _, player in events}) != 1):
        raise RuntimeError(f"Expected two complete sessions for one player, observed {events}")


def launch_args(gradle: list[str], target: str, task: str, run: Path) -> list[str]:
    return [*gradle, f":{target}:{task}", "--no-daemon", "--console=plain",
            f"-PctWorldAcceptanceDir={run.resolve()}"]

# ForgeGradle's runServer and runClient both depend on downloadAssets. Prepare
# the content-addressed objects once in the same Gradle home before any live
# server/client process starts. Retry only the asset task on transient CDN
# errors; never retry or reinterpret a real registry/handshake failure.
ASSET_TASK = ":forge-1.20.1:downloadAssets"
ASSET_ATTEMPTS = 3


def transient_asset_failure(text: str) -> bool:
    return bool(re.search(r"Execution failed for task ['\"]" + re.escape(ASSET_TASK) +
                          r"['\"]", text) and
                re.search(r"SocketTimeoutException|Read timed out|Connection reset|"
                          r"ConnectException|HTTP response code: (?:429|5[0-9][0-9])",
                          text, re.IGNORECASE))


def prepare_assets(repo: Path, evidence: Path, target: str, gradle: list[str],
                   timeout: int) -> list[dict]:
    if target != "forge-1.20.1":
        return []
    receipts = []
    command = [*gradle, ASSET_TASK, "--no-daemon", "--console=plain"]
    for attempt in range(1, ASSET_ATTEMPTS + 1):
        log = evidence / f"asset-download-{attempt}.log"
        with log.open("x", encoding="utf-8") as output:
            code = wait_process(spawn(command, repo, output), timeout)
        receipts.append({"attempt": attempt, "exit_code": code, "log": str(log),
                         "log_sha256": digest(log)})
        if code == 0:
            return receipts
        if attempt == ASSET_ATTEMPTS or not transient_asset_failure(log.read_text(errors="replace")):
            raise RuntimeError(f"Forge asset preparation failed (attempt {attempt}): {log}")
        print(f"Transient Forge asset download failed; retrying only the asset task ({attempt + 1}/{ASSET_ATTEMPTS})",
              flush=True)
        time.sleep(2 ** attempt)
    raise AssertionError("Asset retry loop exhausted without a result")


def wait_ready(process, log: Path, timeout: int) -> None:
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if process.poll() is not None:
            raise RuntimeError(f"Dedicated test server stopped before readiness: {log}")
        if "CT_WORLD_ACCEPTANCE_STARTED:handshake" in log.read_text(errors="replace"):
            return
        time.sleep(0.25)
    raise TimeoutError(f"Dedicated server readiness timed out: {log}")

def client_run(repo: Path, root: Path, phase: str, port: int, args, gradle: list[str],
               *, capture: Path | None = None, prepared: Path | None = None) -> dict:
    if (capture is None) == (prepared is None):
        raise ValueError("Client launch must either capture or reuse the exact runtime")
    if (capture is not None) != (phase == "prepare-client-runtime"):
        raise ValueError("Only the isolated preparation phase may capture the runtime")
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
    if prepared is not None:
        command, environment = prepared_command(prepared, client, args.target, phase)
        cwd = client
    else:
        command = launch_args(gradle, args.target, "runClient", client)
        command.append(f"-PctWorldAcceptanceLaunchFile={capture.resolve()}")
        environment, cwd = None, repo
    with log.open("x", encoding="utf-8") as out:
        code = wait_process(spawn(prefix + command, cwd, out, env=environment), args.timeout)
    if code != 0 or not (client / "result.properties").is_file():
        raise RuntimeError(f"Client {phase} exited with {code} without a receipt; inspect {log}")
    data = properties(client / "result.properties")
    expected = "rejected" if phase == "handshake-mismatch" else "pass"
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
    # Capture the two loader-resolved commands from independent exact source
    # projects before the actual handshake. No Gradle daemon or toolchain probe
    # competes with the live server or clients during the handshake.
    client_repo = root / "client-checkout"
    subprocess.run(["git", "clone", "--local", "--no-hardlinks", str(repo), str(client_repo)], check=True)
    subprocess.run(["git", "-C", str(client_repo), "checkout", "--detach", revision], check=True)
    gradle = [args.gradle] if args.gradle else (["gradlew.bat"] if os.name == "nt" else ["bash", "./gradlew"])
    gradle += args.gradle_arg
    server = create_case(root, "server", eula=True)
    startup(server)
    log = server / "evidence/server.log"
    report = {"schema": 1, "revision": revision, "target": args.target, "pass": False, "clients": []}
    with log.open("x", encoding="utf-8") as output:
        process = None
        try:
            report["asset_preparation"] = prepare_assets(repo, server / "evidence", args.target,
                                                         gradle, args.timeout)
            server_spec = root / ".prepared-runtime.json"
            client_spec = root / ".prepared-client-runtime.json"
            preparation = create_case(root, "server-prepare", eula=True)
            report["server_preparation"] = phase_run(
                repo, preparation, args.target, "prepare-runtime", gradle=gradle,
                timeout=args.timeout, prepared=server_spec)
            report["client_preparation"] = client_run(
                client_repo, root, "prepare-client-runtime", 0, args, gradle, capture=client_spec)
            if not client_spec.is_file():
                raise RuntimeError("Gradle did not export the prepared client launch")
            port = local_port()
            config = server / "server.properties"
            config.write_text(config.read_text().replace("server-port=0", f"server-port={port}"))
            write_properties(server / "control.properties", {
                "nonce": (server / ".ct-acceptance").read_text().strip(), "phase": "handshake"})
            command, environment = prepared_command(server_spec, server, args.target, "handshake")
            process = spawn(command, server, output, env=environment)
            wait_ready(process, log, args.timeout)
            for phase in ("handshake-match", "handshake-mismatch"):
                if phase == "handshake-mismatch":
                    negative_start = log.stat().st_size
                receipt = client_run(client_repo, root, phase, port, args, gradle, prepared=client_spec)
                report["clients"].append(receipt)
            mismatch = report["clients"][-1]
            text = Path(mismatch["log"]).read_text(errors="replace") + "\n" + log.read_bytes()[negative_start:].decode(errors="replace")
            if not mismatch_evidence(text, args.target):
                raise RuntimeError("Negative client exit lacked a native registry mismatch diagnostic")
            (server / "handshake-finished").touch()
            code = wait_process(process, 120)
            report["server"] = validate_result(server, "handshake", "pass", code, log, direct=True)
            verify_reconnect(log.read_text(errors="replace"))
            report["server_log_sha256"] = digest(log)
            report["pass"] = True
            return 0
        except (OSError, ValueError, RuntimeError, subprocess.TimeoutExpired) as exc:
            report["error"] = str(exc)
            print(str(exc), file=sys.stderr)
            return 1
        finally:
            if process is not None:
                stop_process(process)
            (root / "result.json").write_text(json.dumps(report, indent=2) + "\n")

if __name__ == "__main__":
    raise SystemExit(main())

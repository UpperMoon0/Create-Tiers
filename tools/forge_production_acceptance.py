"""Verify #9 with real production Forge JARs, a joined world and survival drops.

Run on a dedicated Xvfb display. The published 0.3.0 binary must reproduce its
a precisely identified missing-remap injection failure; the exact candidate must boot and
preserve a registered upgrade through real player placement and survival mining.
"""
from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import time
import zipfile

from client_acceptance import (digest, download, install_with_local_java, logs, screenshot,
                               stop_client, text_file, write_json)

MC = "1.20.1"
FORGE = "47.4.29"  # The exact loader reported in #9; compilation keeps its configured pin.
CREATE_VERSION = "6.0.8"
CREATE_SHA256 = "6fbb910c367dbce8e4fc7e5bf64b6edd4de980906ed00af8e47e4af843c0d9b0"
USER_ID = "00000000-0000-4000-8000-000000000043"
CASES = ("published-0.3.0", "candidate")
PUBLISHED_FILE = "create-tiers-forge-1.20.1-0.3.0.jar"
HISTORICAL_FAILURES = ("reported-mixin-failure", "published-powered-shaft-remap-failure")
ASSERTIONS = [
    "integrated-world-joined", "survival-player", "upgraded-item-placed",
    "simple-production-drop", "survival-tool-break", "single-preserved-drop", "dropped-item-replaced",
]
DOWNLOADS = {
    "create": (
        "https://cdn.modrinth.com/data/LNytGWDc/versions/8amzvn9x/create-1.20.1-6.0.8.jar",
        "sha512",
        "5b51f5d31437d9bfbf221b67459abd87260d284874e1e23b7ed1d522b23a48059a3b1d2c1c541428da35dc6be15561b4f3c7f36aac6df3a0e8db6a278f6b0316",
    ),
    "published-0.3.0": (
        "https://github.com/UpperMoon0/Create-Tiers/releases/download/v0.3.0/create-tiers-forge-1.20.1-0.3.0.jar",
        "sha256", "c5f1923d7bb88e5d0ba8b80537fd51d9a43104c799171a5d8bc4ae09394de6cb",
    ),
}


def reported_mixin_failure(log: str) -> bool:
    # Require the actual #9 selector failure, not an arbitrary mod-loading error.
    return any(all(part in line for part in (
        "TierUpgradeBlockDropsMixin", "InvalidInjectionException",
        "createtiers$preserveTierSimple", "could not find any targets matching",
        "getDrops(Lnet/minecraft/world/level/block/state/BlockState;",
        "net.minecraft.world.level.block.Block", "No refMap loaded",
    )) for line in log.splitlines())


def powered_shaft_remap_failure(log: str) -> bool:
    # Build #11 observed a different first failing injection on the exact
    # published binary. Never classify an arbitrary crash as this control.
    return any(all(part in line for part in (
        "PoweredShaftBlockMixin", "InvalidInjectionException",
        "createtiers$captureAttachedTierBeforePoweredShaftRevert",
        "could not find any targets matching 'tick' in "
        "com.simibubi.create.content.kinetics.steamEngine.PoweredShaftBlock",
        "Using refmap createtiers-refmap.json",
    )) for line in log.splitlines())


def verify_published_archive(path: Path) -> None:
    # Raw historical bytes are required when the first observed failure is
    # not the exact #9 log. A missing configured refmap in that immutable
    # release, plus the exact runtime selector failure, proves the control.
    if not path.is_file() or path.is_symlink() or digest(path) != DOWNLOADS["published-0.3.0"][2]:
        raise ValueError("Published Forge control archive differs")
    with zipfile.ZipFile(path) as archive:
        config = json.loads(archive.read("createtiers.mixins.json"))
        if (config.get("refmap") != "createtiers-refmap.json"
                or config["refmap"] in archive.namelist()
                or "PoweredShaftBlockMixin" not in config.get("mixins", [])
                or "TierUpgradeBlockDropsMixin" not in config.get("mixins", [])):
            raise ValueError("Published Forge control does not demonstrate the missing configured refmap")


def expected_statuses(case: str) -> tuple[str, ...]:
    return HISTORICAL_FAILURES if case == "published-0.3.0" else ("survival-drop-pass",)


def valid_observation(observation: dict, head: str) -> bool:
    expected = {
        "head": head, "passed": True, "assertions": ASSERTIONS, "game_mode": "survival",
        "drop_item": "create:shaft", "drop_count": 1,
        "tier": "createtiers:production_acceptance", "player_joined": USER_ID,
    }
    return (isinstance(observation, dict) and observation == expected
            and observation.get("passed") is True and type(observation.get("drop_count")) is int)


def classify(case: str, log: str, observation: dict, head: str,
             screenshot_ok: bool, observer_failed: bool, timed_out: bool) -> str:
    if case not in CASES:
        raise ValueError("Unknown production Forge case")
    if observer_failed or "CT_FORGE_PRODUCTION_SETUP_FAILED" in log:
        return "setup-failure"
    if reported_mixin_failure(log):
        return "reported-mixin-failure"
    if powered_shaft_remap_failure(log):
        return "published-powered-shaft-remap-failure"
    if (case == "candidate" and screenshot_ok and not timed_out
            and valid_observation(observation, head)
            and "CT_FORGE_PRODUCTION_TIER_SEEDED" in log
            and "CT_FORGE_PRODUCTION_SURVIVAL_PASS" in log):
        return "survival-drop-pass"
    return "timeout" if timed_out else "unexpected-exit"


def read_observation(path: Path) -> dict:
    try:
        result = json.loads(text_file(path))
        return result if isinstance(result, dict) else {}
    except ValueError:
        return {}


def install_client(installation: Path, java: str, timeout: int) -> str:
    return install_with_local_java(installation, java, timeout, loader_id="forge",
                                   minecraft=MC, loader_version=FORGE,
                                   java_major=17, java_component="java-runtime-gamma")

def run_case(case: str, root: Path, installation: Path, installed_version: str,
             jars: dict[str, Path], observer: Path, java: str, head: str, timeout: int, *, gpu: dict | None = None) -> dict:
    from minecraft_launcher_lib import command, utils

    directory = root / case
    observations = directory / "observations"
    observations.mkdir(parents=True)
    mod_dir = directory / "mods"
    mod_dir.mkdir()
    inputs = {"create": jars["create"], "observer": observer, "candidate": jars[case]}
    identities = [{"role": role, "file": jar.name, "sha256": digest(jar)}
                  for role, jar in inputs.items()]
    for jar in inputs.values():
        shutil.copy2(jar, mod_dir / jar.name)
    (directory / "options.txt").write_text(
        "lang:en_us\nrenderDistance:4\nsimulationDistance:4\nguiScale:2\nmaxFps:30\n"
        "enableVsync:false\npauseOnLostFocus:false\ntutorialStep:none\nonboardAccessibility:false\n",
        encoding="utf-8",
    )
    env = os.environ.copy()
    env.update({"LIBGL_ALWAYS_SOFTWARE": "1", "ALSOFT_DRIVERS": "null"})
    hardware_args, process_flags, nonce = ["-Xmx3G"], {"start_new_session": True}, None
    if gpu is not None:
        from graphics_platform import launch_options, raw_frame, GPU
        hardware_args, env, process_flags, nonce = launch_options(gpu)
        write_json(observations / "gpu-qualification.json", gpu)
    options = utils.generate_test_options()
    options.update({
        "username": "CTForgeAcceptance", "uuid": USER_ID, "token": "",
        "gameDirectory": str(directory), "executablePath": java,
        "customResolution": True, "resolutionWidth": "1280", "resolutionHeight": "720",
        "disableMultiplayer": True, "disableChat": True,
        "jvmArguments": [
            "-Dct.forgeAcceptance.head=" + head,
            "-Dct.forgeAcceptance.resultDir=" + str(observations),
            *hardware_args,
        ],
    })
    launch = command.get_minecraft_command(installed_version, installation, options)
    result = {
        "case": case, "head": head, "minecraft": MC, "forge": FORGE, "create": CREATE_VERSION,
        "installed_version": installed_version, "jars": identities, "passed": False,
    }
    if gpu is not None:
        result.update({"graphics_transport": GPU, "gpu": gpu, "graphics_nonce": nonce})
    write_json(directory / "result.json", result)
    screen = None
    capture_error = None
    timed_out = False
    start = time.monotonic()
    with (directory / "process.log").open("wb") as output:
        proc = subprocess.Popen(launch, cwd=directory, env=env, stdout=output,
                                stderr=subprocess.STDOUT, **process_flags)
        try:
            while proc.poll() is None and not (observations / "observer-failure.txt").exists():
                if (observations / "survival-drop.json").exists():
                    try:
                        screen = (raw_frame(directory / "screen.png", nonce=nonce, pid=proc.pid) if gpu is not None
                                  else screenshot(proc, directory / "screen.png"))
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as failure:
                        capture_error = str(failure)
                    break
                if time.monotonic() - start >= timeout:
                    timed_out = True
                    break
                time.sleep(0.5)
        finally:
            stop_client(proc, observations, screen is not None)
        result["exit_code"] = proc.returncode
    observation = read_observation(observations / "survival-drop.json")
    status = classify(case, logs(directory), observation, head, screen is not None,
                      (observations / "observer-failure.txt").exists(), timed_out)
    if case == "candidate" and proc.returncode != 0:
        status = "unexpected-exit"
    if case == "published-0.3.0" and (timed_out or proc.returncode == 0 or observation):
        status = "unexpected-exit"
    expected = expected_statuses(case)
    result.update({
        "status": status, "expected": list(expected), "passed": status in expected,
        "timed_out": timed_out,
        "elapsed_seconds": round(time.monotonic() - start, 2), "screenshot": screen,
        "capture_error": capture_error, "observation": observation,
        "observer_failure": text_file(observations / "observer-failure.txt"),
    })
    if any(identity["sha256"] != digest(inputs[identity["role"]]) for identity in identities):
        result.update({"passed": False, "status": "input-mutated"})
    write_json(directory / "result.json", result)
    print(f"{case}: {result['status']} (expected {expected})", flush=True)
    return result


def validate_evidence(root: Path, head: str, candidate: Path) -> None:
    """Independent readback of archived raw evidence, suitable for protected CI."""
    summary = json.loads((root / "summary.json").read_text())
    if summary.get("head") != head or summary.get("passed") is not True:
        raise ValueError("Missing successful exact-head production Forge summary")
    rows = summary.get("cases", [])
    if [row.get("case") for row in rows] != list(CASES):
        raise ValueError("Production Forge case set differs")
    for case, row in zip(CASES, rows):
        directory = root / case
        if row != json.loads((directory / "result.json").read_text()):
            raise ValueError("Production Forge case receipt differs")
        if (row.get("head") != head or row.get("passed") is not True
                or row.get("minecraft") != MC or row.get("forge") != FORGE
                or row.get("create") != CREATE_VERSION):
            raise ValueError("Production Forge identity differs")
        if not any(item.get("role") == "create" and item.get("sha256") == CREATE_SHA256
                   for item in row.get("jars", [])):
            raise ValueError("Production Forge Create binary differs")
        if case == "candidate" and row.get("exit_code") != 0:
            raise ValueError("Production Forge candidate did not exit cleanly")
        observation = read_observation(directory / "observations/survival-drop.json")
        if row.get("observation") != observation:
            raise ValueError("Production Forge raw observation differs")
        frame = row.get("screenshot")
        screen_ok = False
        if case == "candidate":
            expected = {"role": "candidate", "file": candidate.name, "sha256": digest(candidate)}
            if expected not in row.get("jars", []):
                raise ValueError("Production Forge tested candidate differs")
            screen_ok = (isinstance(frame, dict) and frame.get("width", 0) >= 320
                         and frame.get("height", 0) >= 240 and frame.get("colors", 0) > 1
                         and frame.get("sha256") == digest(directory / "screen.png"))
            if not screen_ok:
                raise ValueError("Production Forge frame is missing or invalid")
        elif not any(item.get("role") == "candidate"
                     and item.get("sha256") == DOWNLOADS["published-0.3.0"][2]
                     for item in row.get("jars", [])):
            raise ValueError("Production Forge historical binary differs")
        actual = classify(case, logs(directory), observation, head, screen_ok,
                          (directory / "observations/observer-failure.txt").exists(), False)
        if actual not in expected_statuses(case) or row.get("status") != actual:
            raise ValueError("Production Forge raw log and result differ")
        if case == "published-0.3.0":
            if (type(row.get("exit_code")) is not int or row["exit_code"] == 0
                    or row.get("timed_out", False) or observation):
                raise ValueError("Published Forge control did not fail naturally")
            historical = directory / "mods" / PUBLISHED_FILE
            if actual == HISTORICAL_FAILURES[1] or historical.exists():
                verify_published_archive(historical)


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--observer", type=Path)
    parser.add_argument("--head", required=True)
    parser.add_argument("--evidence", type=Path, required=True)
    parser.add_argument("--installation", type=Path)
    parser.add_argument("--java", default="java")
    parser.add_argument("--timeout", type=int, default=300)
    parser.add_argument("--install-timeout", type=int, default=1200)
    choices = list(CASES)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--prepare-only", action="store_true")
    mode.add_argument("--case", choices=choices)
    parser.add_argument("--prepared-installation", action="store_true")
    parser.add_argument("--launcher-tools", type=Path, help="Shared sealed launcher dependencies")
    parser.add_argument("--hardware", action="store_true", help="Require native Windows GPU and actual render-target evidence")
    parser.add_argument("--verify-only", action="store_true")
    args = parser.parse_args()
    if args.hardware and (args.prepare_only or args.prepared_installation) and args.launcher_tools is None:
        parser.error("Split hardware acceptance requires --launcher-tools")
    if not re.fullmatch(r"[0-9a-f]{40}", args.head):
        parser.error("An exact source SHA is required")
    candidate = args.candidate.resolve(strict=True)
    if args.verify_only:
        validate_evidence(args.evidence.resolve(strict=True), args.head, candidate)
        return 0
    if args.observer is None or args.installation is None:
        parser.error("--observer and --installation are required for execution")
    root = args.evidence.resolve()
    root.mkdir(parents=True, exist_ok=False)
    summary = {"head": args.head, "passed": False, "cases": []}
    try:
        gpu = None
        if args.hardware:
            from graphics_platform import qualify
            gpu = qualify(True)
            summary["graphics_transport"] = "windows-gpu"
        elif sys.platform != "linux" or not os.environ.get("DISPLAY"):
            raise ValueError("Run on a dedicated Linux Xvfb display or require native Windows GPU")
        else:
            summary["graphics_transport"] = "linux-xvfb"
        if args.timeout <= 0 or args.install_timeout <= 0:
            raise ValueError("Timeouts must be positive")
        head = subprocess.check_output(["git", "rev-parse", "HEAD"], text=True).strip()
        if head != args.head:
            raise ValueError("Source checkout differs from exact candidate head")
        installation = args.installation.resolve()
        if installation == root or installation.is_relative_to(root) or root.is_relative_to(installation):
            raise ValueError("Keep the fresh installation separate from evidence")
        if not args.prepared_installation:
            installation.mkdir(parents=True, exist_ok=False)
        elif args.prepare_only:
            raise ValueError("Cannot prepare an already prepared installation")
        java = shutil.which(args.java)
        if java is None:
            raise ValueError("Java executable is unavailable")
        observer = args.observer.resolve(strict=True)
        summary["java_version"] = subprocess.run(
            [java, "-version"], capture_output=True, text=True, check=True, timeout=10).stderr
        if args.prepare_only or args.prepared_installation:
            from graphics_installation import seal, restore
        inputs = {"candidate": candidate, "observer": observer}
        cache = installation / "acceptance-inputs"
        if args.prepared_installation:
            version = restore(installation, head if "head" in locals() else args.head,
                              "forge-1.20.1", inputs, summary["java_version"], args.launcher_tools)
            jars = {name: cache / spec[0].rsplit("/", 1)[-1] for name, spec in DOWNLOADS.items()}
            jars["candidate"] = candidate
        else:
            cache = installation / "acceptance-inputs"
            cache.mkdir()
            jars = {name: download(cache, spec) for name, spec in DOWNLOADS.items()}
            verify_published_archive(jars["published-0.3.0"])
            jars["candidate"] = candidate
            version = install_client(installation, java, args.install_timeout)
            if args.prepare_only:
                seal(installation, head if "head" in locals() else args.head,
                     "forge-1.20.1", version, inputs, summary["java_version"], args.launcher_tools)
                summary.update({"passed": True, "prepared": True})
                return 0
        chosen = [case for case in CASES if args.case is None or case == args.case]
        for case in chosen:
            try:
                result = run_case(case, root, installation, version, jars, observer, java, head, args.timeout, gpu=gpu)
            except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as failure:
                result = {"case": case, "passed": False, "status": "harness-failure", "error": str(failure)}
            summary["cases"].append(result)
            write_json(root / "summary.json", summary)
            if not result["passed"]:
                break
        summary["passed"] = all(row["passed"] for row in summary["cases"]) and len(summary["cases"]) == len(chosen)
        write_json(root / "summary.json", summary)
        if summary["passed"] and args.case is None:
            validate_evidence(root, head, candidate)
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError, ImportError) as failure:
        summary.update({"passed": False, "setup_error": str(failure)})
        print(failure, file=sys.stderr)
    finally:
        write_json(root / "summary.json", summary)
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    raise SystemExit(main())

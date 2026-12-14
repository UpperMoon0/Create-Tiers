"""Run the #4 regression in real NeoForge 1.21.1 clients on a dedicated Xvfb display.

The failure fixture and frame observer are different test-only mods. A successful
launch is not sufficient: a rendered error row must identify the original mod and
constructor exception, and the historical binary must exhibit the exact regression.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import signal
import subprocess
import sys
import time
import urllib.request
from dataclasses import dataclass


MC = "1.21.1"
NEOFORGE = "21.1.228"
CREATE_VERSION = "6.0.10"
SENTINEL = "CT_SENTINEL_CONSTRUCTOR_FAILURE"
FIXTURE_ID = "ct_acceptance_fixture"
SEED = "CT_ACCEPTANCE_TIER_SEEDED"
USER_AGENT = "UpperMoon0/Create-Tiers production regression harness"

# Immutable published inputs. Candidate is the explicit exact-head Gradle archive.
DOWNLOADS = {
    "create": (
        "https://cdn.modrinth.com/data/LNytGWDc/versions/UjX6dr61/create-1.21.1-6.0.10.jar",
        "sha512",
        "11cc8fc049d2f67f6548c7abfada6b82a3adb5c7ca410a742de04bbca76e03862c518721b88d806f6e6d768a4d68531fdb903a85859b25d1484d550cc7bafd4b",
    ),
    "historical": (
        "https://github.com/UpperMoon0/Create-Tiers/releases/download/v0.2.4/create-tiers-neoforge-1.21.1-0.2.4.jar",
        "sha256", "8f326dbe82e69641d8c0ad791ea36f5e861adf3f84cfc6fc9ff56ce48b3d0e55",
    ),
    "main": (
        "https://github.com/UpperMoon0/Create-Tiers/releases/download/v0.3.0/create-tiers-neoforge-1.21.1-0.3.0.jar",
        "sha256", "d2eecb252a6da27c13e0564d6199d642789e8f8ca9fe8cb1c7adfafbe0cdeafa",
    ),
}


@dataclass(frozen=True)
class Case:
    name: str
    tier_jar: str | None
    fail_constructor: bool
    expected: tuple[str, ...]


CASES = (
    Case("control", None, True, ("rendered-error",)),
    Case("historical", "historical", True, ("secondary-crash",)),
    Case("main-comparison", "main", True, ("rendered-error", "secondary-crash")),
    Case("candidate", "candidate", True, ("rendered-error",)),
    Case("healthy", "candidate", False, ("healthy-world",)),
)


def digest(path: Path, algorithm: str = "sha256") -> str:
    with path.open("rb") as stream:
        result = hashlib.new(algorithm)
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            result.update(chunk)
    return result.hexdigest()


def download(cache: Path, source: tuple[str, str, str]) -> Path:
    url, algorithm, expected = source
    path = cache / url.rsplit("/", 1)[-1]
    if path.is_file() and digest(path, algorithm) == expected:
        return path
    part = path.with_suffix(".part")
    request = urllib.request.Request(url, headers={"User-Agent": USER_AGENT})
    try:
        with urllib.request.urlopen(request, timeout=60) as response, part.open("wb") as output:
            shutil.copyfileobj(response, output)
        if digest(part, algorithm) != expected:
            raise ValueError(f"Checksum mismatch: {url}")
        part.replace(path)
    finally:
        part.unlink(missing_ok=True)
    return path


def secondary_crash(log: str) -> bool:
    # Do not count arbitrary bootstrap/display/dependency failures as reproduction.
    return bool(re.search(r"Trying to access unbound value:\s*ResourceKey\[minecraft:block\s*/\s*create:shaft\]", log)) and all(
        text in log for text in ("DeferredHolder.get", "CreateEncasingVariants.shaftVariants", "TieredModelGenerator")
    )


def classify(case: Case, log: str, error_row: str, healthy: str,
             screenshot_ok: bool, observer_failed: bool, timed_out: bool) -> str:
    if observer_failed or "CT_ACCEPTANCE_FIXTURE_SETUP_FAILED" in log:
        return "setup-failure"
    if case.tier_jar is not None and SEED not in log:
        return "setup-failure"
    if case.fail_constructor:
        if SENTINEL not in log:
            return "setup-failure"
        if secondary_crash(log):
            return "secondary-crash"
        if (screenshot_ok and SENTINEL in error_row
                and (FIXTURE_ID in error_row or "CT Acceptance Fixture" in error_row)):
            return "rendered-error"
    elif (screenshot_ok and healthy == "world joined; two resource reloads; placed and item models/tints valid"
          and SENTINEL not in log and not secondary_crash(log)):
        return "healthy-world"
    return "timeout" if timed_out else "unexpected-exit"


def text_file(path: Path) -> str:
    return path.read_text(encoding="utf-8", errors="replace") if path.is_file() else ""


def logs(directory: Path) -> str:
    paths = [directory / "process.log", directory / "logs" / "latest.log"]
    paths.extend(sorted((directory / "crash-reports").glob("*.txt")))
    return "\n".join(text_file(path) for path in paths)


def write_json(path: Path, data: dict) -> None:
    temporary = path.with_suffix(".tmp")
    temporary.write_text(json.dumps(data, indent=2) + "\n", encoding="utf-8")
    temporary.replace(path)


def screenshot(proc: subprocess.Popen, destination: Path) -> dict:
    if proc.poll() is not None:
        raise RuntimeError("Client exited before screenshot")
    # A dedicated Xvfb display contains only this test client. Match PID and
    # title first; GLFW may not expose a PID on all X11 configurations.
    search = ["xdotool", "search", "--onlyvisible", "--all", "--pid", str(proc.pid), "--name", "Minecraft"]
    windows = subprocess.run(search, capture_output=True, text=True, timeout=10)
    if windows.returncode:
        windows = subprocess.run(["xdotool", "search", "--onlyvisible", "--name", "Minecraft"],
                                 capture_output=True, text=True, timeout=10)
    if windows.returncode:
        raise RuntimeError("Rendered frame marker exists but no visible Minecraft window was found")
    for window in reversed(windows.stdout.splitlines()):
        if not window.isdecimal():
            continue
        captured = subprocess.run(["import", "-window", window, str(destination)],
                                  capture_output=True, text=True, timeout=15)
        if captured.returncode:
            continue
        image = subprocess.run(["identify", "-format", "%w %h %k", str(destination)],
                               capture_output=True, text=True, timeout=15, check=True)
        width, height, colors = map(int, image.stdout.split())
        if width >= 320 and height >= 240 and colors > 1 and proc.poll() is None:
            return {"width": width, "height": height, "colors": colors, "sha256": digest(destination)}
    raise RuntimeError("No nonblank Minecraft frame could be captured")


def stop_client(proc: subprocess.Popen, observations: Path, graceful: bool) -> None:
    if proc.poll() is not None:
        return
    if graceful:
        (observations / "stop-request").touch()
        try:
            proc.wait(timeout=30)
            return
        except subprocess.TimeoutExpired:
            pass
    if sys.platform == "win32":
        from graphics_platform import terminate
        terminate(proc)
        return
    try:
        os.killpg(proc.pid, signal.SIGTERM)
    except ProcessLookupError:
        return
    try:
        proc.wait(timeout=10)
    except subprocess.TimeoutExpired:
        os.killpg(proc.pid, signal.SIGKILL)
        proc.wait(timeout=10)


def run_case(case: Case, root: Path, install: Path, version: str,
             jars: dict[str, Path], fixture: Path, observer: Path, java: str,
             head: str, timeout: int, *, gpu: dict | None = None) -> dict:
    from minecraft_launcher_lib import command, utils

    directory = root / case.name
    directory.mkdir()
    observations = directory / "observations"
    observations.mkdir()
    mod_dir = directory / "mods"
    mod_dir.mkdir()
    inputs = [jars["create"], fixture, observer]
    if case.tier_jar:
        inputs.append(jars[case.tier_jar])
    for jar in inputs:
        shutil.copy2(jar, mod_dir / jar.name)

    (directory / "options.txt").write_text(
        "lang:en_us\nrenderDistance:4\nsimulationDistance:4\nguiScale:2\nmaxFps:30\n"
        "enableVsync:false\npauseOnLostFocus:false\ntutorialStep:none\nonboardAccessibility:false\n",
        encoding="utf-8",
    )
    result = {
        "case": case.name, "head": head, "minecraft": MC, "neoforge": NEOFORGE,
        "create": CREATE_VERSION, "fixture_version": "1.0", "observer_version": "1.0",
        "java": java, "installed_version": version,
        "jars": [{"file": jar.name, "sha256": digest(jar)} for jar in inputs],
        "expected": list(case.expected), "passed": False,
    }
    write_json(directory / "result.json", result)
    # Library-documented local test account only; no real credentials, no public
    # multiplayer connection, and each case has its own isolated game directory.
    env = os.environ.copy()
    env.update({"LIBGL_ALWAYS_SOFTWARE": "1", "ALSOFT_DRIVERS": "null"})
    hardware_args, process_flags, nonce = ["-Xmx3G"], {"start_new_session": True}, None
    if gpu is not None:
        from graphics_platform import launch_options, raw_frame, GPU
        hardware_args, env, process_flags, nonce = launch_options(gpu)
        write_json(observations / "gpu-qualification.json", gpu)
        result.update({"graphics_transport": GPU, "gpu": gpu, "graphics_nonce": nonce})
    options = utils.generate_test_options()
    options.update({
        "username": "CTAcceptance", "uuid": "00000000-0000-4000-8000-000000000042",
        "token": "", "gameDirectory": str(directory), "executablePath": java,
        "customResolution": True, "resolutionWidth": "1280", "resolutionHeight": "720",
        "disableMultiplayer": True, "disableChat": True,
        "jvmArguments": [
            "-Dct.acceptance.resultDir=" + str(observations),
            "-Dct.acceptance.mode=" + ("failure" if case.fail_constructor else "healthy"),
            "-Dct.acceptance.failConstructor=" + str(case.fail_constructor).lower(),
            "-Dct.acceptance.seedTier=" + str(case.tier_jar is not None).lower(),
            *hardware_args,
        ],
    })
    launch = command.get_minecraft_command(version, install, options)
    marker = observations / ("rendered-error.txt" if case.fail_constructor else "healthy-rendered.txt")
    observer_failure = observations / "observer-failure.txt"
    screen = None
    timed_out = False
    capture_error = None
    start = time.monotonic()
    with (directory / "process.log").open("wb") as output:
        proc = subprocess.Popen(launch, cwd=directory, env=env, stdout=output,
                                stderr=subprocess.STDOUT, **process_flags)
        try:
            while proc.poll() is None and not observer_failure.exists():
                if marker.exists():
                    # The marker is emitted after the real frame has been blitted.
                    # Capture while the window is still visible and the process alive.
                    try:
                        screen = (raw_frame(directory / "screen.png", nonce=nonce, pid=proc.pid) if gpu is not None
                                  else screenshot(proc, directory / "screen.png"))
                    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
                        capture_error = str(exc)
                    break
                if time.monotonic() - start >= timeout:
                    timed_out = True
                    break
                time.sleep(0.5)
        finally:
            stop_client(proc, observations, screen is not None)
        result["exit_code"] = proc.returncode
    log = logs(directory)
    row = text_file(observations / "rendered-error.txt")
    healthy = text_file(observations / "healthy-rendered.txt")
    status = classify(case, log, row, healthy, screen is not None, observer_failure.exists(), timed_out)
    result.update({
        "status": status, "passed": status in case.expected,
        "elapsed_seconds": round(time.monotonic() - start, 2), "screenshot": screen,
        "capture_error": capture_error, "sentinel_in_log": SENTINEL in log,
        "tier_seeded": SEED in log, "secondary_crash": secondary_crash(log),
        "rendered_error": row, "healthy_world": healthy,
        "observer_failure": text_file(observer_failure),
        "reload_observations": [text_file(observations / f"models-after-reload-{i}.txt") for i in range(3)],
    })
    if status == "healthy-world" and not all(result["reload_observations"]):
        result.update({"status": "missing-reload-evidence", "passed": False})
    write_json(directory / "result.json", result)
    print(f"{case.name}: {result['status']} (expected {case.expected})", flush=True)
    return result


def install_with_local_java(installation: Path, java: str, timeout: int, *,
                            loader_id: str, minecraft: str, loader_version: str,
                            java_major: int, java_component: str, _worker: bool = False) -> str:
    """Install the real game/loader, using the same verified JDK for install and launch.

    minecraft-launcher-lib 8.0 passes its java argument to loader processors
    but unconditionally installs Mojang's separate runtime in do_version_install.
    A dedicated client with executablePath set never uses that runtime. Limit
    the compatibility adapter to the pinned dependency, exact component and
    disposable installation; leave all other downloads and failures untouched.
    """
    if sys.platform == "win32" and not _worker:
        from graphics_platform import install_in_child
        return install_in_child(installation, java, timeout, loader_id=loader_id, minecraft=minecraft,
                                loader_version=loader_version, java_major=java_major, java_component=java_component)
    from importlib.metadata import version
    from unittest.mock import patch
    from minecraft_launcher_lib import install as launcher_install, runtime
    from minecraft_launcher_lib.mod_loader import get_mod_loader

    if version("minecraft-launcher-lib") != "8.0":
        raise ValueError("Unreviewed launcher library version")
    if launcher_install.install_jvm_runtime is not runtime.install_jvm_runtime:
        raise ValueError("Unexpected launcher runtime installation entrypoint")
    executable = shutil.which(java)
    if executable is None:
        raise ValueError("Missing explicit Java executable")
    executable = str(Path(executable).resolve(strict=True))
    details = subprocess.run([executable, "-XshowSettings:properties", "-version"],
                             capture_output=True, text=True, check=True, timeout=15)
    majors = re.findall(r"(?m)^\s*java\.specification\.version\s*=\s*(\d+)\s*$",
                        details.stdout + "\n" + details.stderr)
    if majors != [str(java_major)]:
        raise ValueError(f"Expected Java {java_major} for {minecraft}, got {majors}")
    if (minecraft, java_major, java_component) not in {
            ("1.20.1", 17, "java-runtime-gamma"), ("1.21.1", 21, "java-runtime-delta")}:
        raise ValueError("Unreviewed Minecraft runtime requirement")
    installation = installation.resolve()

    def use_local_runtime(component, path, callback=None, max_workers=None):
        if component != java_component or Path(path).resolve() != installation:
            raise ValueError("Unexpected launcher runtime component or destination")
        print(f"Using verified Java {java_major} instead of downloading {component}", flush=True)

    def expire(_signum, _frame):
        raise TimeoutError(f"{loader_id} client installation exceeded its deadline")

    previous = None
    if sys.platform != "win32":
        previous = signal.signal(signal.SIGALRM, expire)
        signal.setitimer(signal.ITIMER_REAL, timeout)
    try:
        with patch.object(launcher_install, "install_jvm_runtime", use_local_runtime):
            return get_mod_loader(loader_id).install(
                minecraft, installation, loader_version=loader_version, java=executable,
                callback={"setStatus": lambda status: print(status, flush=True)})
    finally:
        if previous is not None:
            signal.setitimer(signal.ITIMER_REAL, 0)
            signal.signal(signal.SIGALRM, previous)


def install_client(installation: Path, java: str, timeout: int) -> str:
    return install_with_local_java(installation, java, timeout, loader_id="neoforge",
                                   minecraft=MC, loader_version=NEOFORGE,
                                   java_major=21, java_component="java-runtime-delta")

def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--candidate", type=Path, required=True)
    parser.add_argument("--fixture", type=Path, required=True)
    parser.add_argument("--observer", type=Path, required=True)
    parser.add_argument("--head", required=True)
    parser.add_argument("--evidence", type=Path, required=True)
    parser.add_argument("--installation", type=Path, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--timeout", type=int, default=300)
    parser.add_argument("--install-timeout", type=int, default=1200)
    choices = [case.name for case in CASES]
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--prepare-only", action="store_true")
    mode.add_argument("--case", choices=choices)
    parser.add_argument("--prepared-installation", action="store_true")
    parser.add_argument("--launcher-tools", type=Path, help="Shared sealed launcher dependencies")
    parser.add_argument("--hardware", action="store_true", help="Require native Windows GPU and actual render-target evidence")
    args = parser.parse_args()
    if args.hardware and (args.prepare_only or args.prepared_installation) and args.launcher_tools is None:
        parser.error("Split hardware acceptance requires --launcher-tools")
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
        if head != args.head or not re.fullmatch(r"[0-9a-f]{40}", head):
            raise ValueError(f"Expected exact candidate head {args.head}, found {head}")
        for tool in ((args.java,) if args.hardware else ("xdotool", "import", "identify", args.java)):
            if not shutil.which(tool):
                raise ValueError(f"Missing executable {tool}")
        installation = args.installation.resolve()
        if installation == root or installation.is_relative_to(root):
            raise ValueError("Keep the launcher installation outside evidence")
        # Refuse existing game installations. The installer can reuse downloaded
        # libraries across the five cases but must never touch a player profile.
        if not args.prepared_installation:
            installation.mkdir(parents=True, exist_ok=False)
        elif args.prepare_only:
            raise ValueError("Cannot prepare an already prepared installation")
        candidate, fixture, observer = (path.resolve(strict=True)
                                        for path in (args.candidate, args.fixture, args.observer))
        java = shutil.which(args.java)
        summary["java_version"] = subprocess.run([java, "-version"], capture_output=True,
                                                  text=True, check=True, timeout=10).stderr
        if args.prepare_only or args.prepared_installation:
            from graphics_installation import seal, restore
        inputs = {"candidate": candidate, "fixture": fixture, "observer": observer}
        cache = installation / "acceptance-inputs"
        if args.prepared_installation:
            version = restore(installation, head if "head" in locals() else args.head,
                              "neoforge-1.21.1", inputs, summary["java_version"], args.launcher_tools)
            jars = {name: cache / spec[0].rsplit("/", 1)[-1] for name, spec in DOWNLOADS.items()}
            jars["candidate"] = candidate
        else:
            cache = installation / "acceptance-inputs"
            cache.mkdir()
            jars = {name: download(cache, spec) for name, spec in DOWNLOADS.items()}
            jars["candidate"] = candidate
            version = install_client(installation, java, args.install_timeout)
            if args.prepare_only:
                seal(installation, head if "head" in locals() else args.head,
                     "neoforge-1.21.1", version, inputs, summary["java_version"], args.launcher_tools)
                summary.update({"passed": True, "prepared": True})
                return 0
        chosen = [case for case in CASES if args.case is None or case.name == args.case]
        for case in chosen:
            try:
                result = run_case(case, root, installation, version, jars, fixture, observer,
                                  java, head, args.timeout, gpu=gpu)
            except (OSError, ValueError, RuntimeError, subprocess.SubprocessError) as exc:
                result = {"case": case.name, "passed": False, "status": "harness-failure", "error": str(exc)}
                print(f"{case.name}: {exc}", file=sys.stderr)
            summary["cases"].append(result)
            write_json(root / "summary.json", summary)
            if not result["passed"]:
                break
        summary["passed"] = all(case["passed"] for case in summary["cases"]) and len(summary["cases"]) == len(chosen)
    except (OSError, ValueError, RuntimeError, subprocess.SubprocessError, ImportError) as exc:
        summary["setup_error"] = str(exc)
        print(exc, file=sys.stderr)
    finally:
        write_json(root / "summary.json", summary)
    return 0 if summary["passed"] else 1


if __name__ == "__main__":
    if len(sys.argv) == 3 and sys.argv[1] == "--install-worker":
        from graphics_platform import installer_child
        installer_child(sys.argv[2])
    else:
        raise SystemExit(main())

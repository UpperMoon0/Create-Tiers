"""Seal reviewed installed pack inputs once and test exact candidate JARs on disposable copies.

The catalog pins official releases; a catalog row alone is not compatibility evidence.
Install through the provider's official mechanism in an isolated staging environment,
then seal and review the actual resolved bytes. Never run mutable pack installers during
a candidate acceptance campaign.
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
import tempfile
import zipfile

from profile_acceptance import inventory, mod_info, safe_rel, make_lock, verify_lock, smoke
from world_acceptance import digest

CATALOG = Path(__file__).with_name("profiles") / "catalog.json"
SHA = re.compile(r"[0-9a-f]{64}")
LOADER_VERSION = re.compile(r"[0-9]+\.[0-9]+\.[0-9]+(?:[-.][A-Za-z0-9]+)*")
STARTUP = """// Create Tiers compatibility profile; never modifies existing pack recipes.
CreateTiers.registerTiers([
  {name:'ct_profile_low',maxRPM:128,maxSU:512},
  {name:'ct_profile_high',maxRPM:1024,maxSU:4096}
])
CreateTiers.registerTierUpgrade('create:shaft','ct_profile_low',true)
CreateTiers.registerTierUpgrade('create:shaft','ct_profile_high',false)
console.info('CT_PROFILE_UPGRADES_REGISTERED')
"""


def catalog() -> dict:
    data = json.loads(CATALOG.read_text(encoding="utf-8"))
    profiles = {p["id"]: p for p in data["profiles"]}
    if data["schema"] != 1 or len(profiles) != len(data["profiles"]):
        raise ValueError("Malformed reviewed pack catalog")
    return profiles


def selected(profile: str) -> dict:
    try:
        return catalog()[profile]
    except KeyError as error:
        raise ValueError(f"Unknown installed profile {profile!r}") from error


def mod_entries(root: Path, mod: str) -> list[tuple[Path, dict]]:
    found = []
    for jar in sorted((root / "mods").glob("*.jar")):
        try:
            info = mod_info(jar, mod)
        except ValueError as error:
            if "does not declare mod" not in str(error):
                raise
            continue
        found.append((jar, info))
    return found


def single_mod(root: Path, mod: str) -> tuple[Path, dict]:
    found = mod_entries(root, mod)
    if len(found) != 1:
        raise ValueError(f"Expected exactly one {mod} JAR, got {len(found)}")
    return found[0]


def resolve_loader(root: Path, profile: dict) -> tuple[str, str]:
    target = profile["target"]
    if target == "forge-1.20.1":
        pattern = "libraries/net/minecraftforge/forge/1.20.1-*"
        prefix = "1.20.1-"
    else:
        pattern = "libraries/net/neoforged/neoforge/21.1.*"
        prefix = ""
    layouts = [folder for folder in root.glob(pattern)
               if any((folder / name).is_file() for name in ("unix_args.txt", "win_args.txt"))]
    if len(layouts) != 1:
        raise ValueError("Expected exactly one installed native loader directory")
    path = layouts[0] / "unix_args.txt"
    if not path.is_file():
        path = layouts[0] / "win_args.txt"
    version = path.parent.name.removeprefix(prefix)
    if not LOADER_VERSION.fullmatch(version) or (profile["loader"] and profile["loader"] != version):
        raise ValueError(f"Installed loader {version} does not match reviewed profile")
    return version, path.relative_to(root).as_posix()


def verify_base(root: Path, profile: dict) -> tuple[str, str, str, bool]:
    loader, launch = resolve_loader(root, profile)
    create, meta = single_mod(root, "create")
    expected = profile["create"]
    if meta["version"] != expected:
        raise ValueError(f"Create {meta['version']} is not the reviewed {expected} dependency")
    if mod_entries(root, "createtiers"):
        raise ValueError("Base pack already contains Create Tiers; candidate injection must be explicit")
    return loader, launch, create.relative_to(root).as_posix(), bool(mod_entries(root, "kubejs"))


def native_launch(lock: dict, *, windows: bool) -> str:
    # Both native argfiles ship side by side. Keep the sealed loader identity
    # portable, but never hand a colon-separated Unix classpath to Windows.
    path = Path(lock["launch"])
    name = path.with_name("win_args.txt" if windows else "unix_args.txt").as_posix()
    if name not in lock["files"]:
        raise ValueError(f"Missing locked native argument file {name}")
    return name


def base_lock(root: Path, profile_id: str, source_artifact: Path) -> dict:
    profile = selected(profile_id)
    if not source_artifact.is_file() or source_artifact.is_symlink():
        raise ValueError("Supply the actual official pack archive or versioned installer")
    loader, launch, create, scripted = verify_base(root, profile)
    files = inventory(root)
    if launch not in files or create not in files:
        raise ValueError("Native loader and Create must be locked")
    return {"schema": 1, "profile": profile, "source": {
        "file": source_artifact.name, "sha256": digest(source_artifact)},
        "loader": loader, "launch": launch, "create": create, "kubejs": scripted,
        "files": files}


def validate_base(root: Path, lock: dict, profile_id: str) -> None:
    profile = selected(profile_id)
    if lock.get("schema") != 1 or lock.get("profile") != profile:
        raise ValueError("Sealed pack is not the reviewed release")
    if not SHA.fullmatch(lock.get("source", {}).get("sha256", "")):
        raise ValueError("Missing captured source artifact digest")
    for path in lock["files"]:
        safe_rel(path)
    if inventory(root) != lock["files"]:
        raise ValueError("Installed pack differs from sealed immutable inputs")
    loader, launch, create, scripted = verify_base(root, profile)
    if (loader, launch, create, scripted) != (lock["loader"], lock["launch"], lock["create"], lock["kubejs"]):
        raise ValueError("Resolved loader or dependency identity changed")


def prepare(root: Path, lock: dict, profile_id: str, candidate: Path, destination: Path) -> dict:
    validate_base(root, lock, profile_id)
    meta = mod_info(candidate, "createtiers")
    expected_metadata = "META-INF/mods.toml" if lock["profile"]["target"].startswith("forge-") else "META-INF/neoforge.mods.toml"
    if meta["metadata"] != expected_metadata:
        raise ValueError("Candidate belongs to the wrong loader")
    # Never copy untracked world data, operator accounts, or provider installer caches.
    destination.mkdir(mode=0o700, parents=True, exist_ok=False)
    for name, expected in lock["files"].items():
        src, dst = root / safe_rel(name), destination / name
        dst.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src, dst)
        if digest(dst) != expected:
            raise ValueError(f"Immutable installed input changed during copy: {name}")
    path = "mods/" + candidate.name
    if (destination / path).exists():
        raise ValueError("Candidate filename collides with pack input")
    shutil.copy2(candidate, destination / path)
    if digest(destination / path) != digest(candidate):
        raise ValueError("Candidate changed while copying")
    if lock["kubejs"]:
        startup = destination / "kubejs/startup_scripts/ct_acceptance_profile.js"
        startup.parent.mkdir(parents=True, exist_ok=True)
        with startup.open("x", encoding="utf-8") as out:
            out.write(STARTUP)
    return make_lock(destination, name=profile_id, target=lock["profile"]["target"],
                     pack_version=lock["profile"]["version"], loader_version=lock["loader"],
                     candidate=path, create=lock["create"])


def write_json(path: Path, value: dict) -> None:
    with path.open("x", encoding="utf-8") as out:
        json.dump(value, out, indent=2, sort_keys=True)
        out.write("\n")


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="action", required=True)
    sub.add_parser("matrix")
    seal = sub.add_parser("seal")
    verify = sub.add_parser("verify")
    run = sub.add_parser("run")
    for command in (seal, verify, run):
        command.add_argument("--profile", choices=sorted(catalog()), required=True)
        command.add_argument("--installed", type=Path, required=True)
        command.add_argument("--base-lock", type=Path, required=True)
    seal.add_argument("--source-artifact", type=Path, required=True)
    run.add_argument("--candidate", type=Path, required=True)
    run.add_argument("--output", type=Path, required=True)
    run.add_argument("--java", type=Path, required=True)
    run.add_argument("--accept-eula", action="store_true", required=True)
    run.add_argument("--timeout", type=int, default=1800)
    args = parser.parse_args()
    try:
        if args.action == "matrix":
            print(json.dumps(list(catalog().values()), indent=2))
            return 0
        root = args.installed.resolve(strict=True)
        if args.action == "seal":
            write_json(args.base_lock, base_lock(root, args.profile, args.source_artifact))
        else:
            lock = json.loads(args.base_lock.read_text())
            validate_base(root, lock, args.profile)
            if args.action == "run":
                java = args.java.resolve(strict=True)
                args.output.mkdir(mode=0o700, parents=True, exist_ok=False)
                prepared = args.output / "prepared"
                exact = prepare(root, lock, args.profile, args.candidate.resolve(strict=True), prepared)
                write_json(args.output / "base.json", lock)
                write_json(args.output / "candidate.json", exact)
                verify_lock(prepared, exact)
                command = [str(java), "-Xmx" + str(lock["profile"]["heap_mib"]) + "m",
                           "@" + native_launch(lock, windows=os.name == "nt"), "nogui"]
                result = smoke(prepared, exact, args.output / "run", command, args.timeout)
                write_json(args.output / "profile-receipt.json", {
                    "schema": 1, "profile": args.profile, "base_lock_sha256": digest(args.output / "base.json"),
                    "candidate_lock_sha256": digest(args.output / "candidate.json"),
                    "receipt_sha256": digest(args.output / "run/result.json"),
                    "pass": result["pass"]})
                return 0 if result["pass"] else 1
        return 0
    except (OSError, ValueError, RuntimeError, KeyError, zipfile.BadZipFile, subprocess.TimeoutExpired) as error:
        print(str(error), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

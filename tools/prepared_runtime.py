"""Portable, exact-input native test runtime for independently admitted Linux shards.

Capture the loader-resolved classpaths, class directories and indirect argument
files after one real server launch. Transfer only referenced runtime inputs,
not Gradle's whole private cache, credentials or a previously run world.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import stat
import subprocess
import sys

from world_acceptance import TARGETS, digest

RUNTIME = "__CT_RUNTIME_ROOT__"
CASE = "__CT_RUNTIME_CASE__"
JAVA = "__CT_RUNTIME_JAVA__"
SHA = re.compile(r"[0-9a-f]{40}")
# Gradle's loader-generated paths have no delimiter within the relative
# Maven/build path. The root itself may contain spaces.
PATH_SUFFIX = r"(/[^\s\"':;,<>|(){}\[\]]*)"
TEXT = {".args", ".txt", ".xml"}
ENV = {"MOD_CLASSES", "MCP_MAPPINGS", "FORGE_SPEC", "MODDEV_CLASSES"}
MAX_FILES = 30000


def toolchain(java: Path) -> dict:
    java = java.resolve(strict=True)
    root = java.parent.parent
    inputs = ("release", "bin/java.exe", "bin/server/jvm.dll") if os.name == "nt" else (
        "release", "bin/java", "lib/server/libjvm.so")
    return {name: digest(root / name) for name in inputs}


def strip_capture(text: str) -> str:
    # Subsequent worlds must never overwrite the producer's capture.
    return "\n".join(line for line in text.split("\n")
                     if not line.strip().startswith("-Dct.worldAcceptanceLaunchFile="))


class Exporter:
    def __init__(self, output: Path, roots: dict[str, Path], origin: Path):
        self.output = output
        self.roots = {name: path.resolve(strict=True) for name, path in roots.items()}
        self.origin = origin
        self.files: dict[str, str] = {}
        self.text: set[str] = set()
        self.directories: set[str] = set()
        self.visiting: set[Path] = set()

    def copy(self, path: Path, name: str) -> str:
        base = self.roots[name]
        if not path.is_relative_to(base):
            raise ValueError(f"Runtime path escapes declared root: {path}")
        relative = (Path(name) / path.relative_to(base)).as_posix()
        dest = self.output / "files" / relative
        if path in self.visiting or relative in self.files or relative in self.directories:
            return f"{RUNTIME}/{relative}"
        if path.is_symlink():
            raise ValueError(f"Symlinked runtime input: {path}")
        self.visiting.add(path)
        try:
            if not path.exists():
                # Some loader MOD_CLASSES entries refer to an empty optional
                # resource output directory that Gradle never created.
                if name != "source" or not relative.endswith("/build/resources/worldAcceptance"):
                    raise ValueError(f"Missing runtime input: {path}")
                dest.mkdir(parents=True, exist_ok=True)
                self.directories.add(relative)
            elif path.is_dir():
                dest.mkdir(parents=True, exist_ok=True)
                self.directories.add(relative)
                for child in sorted(path.iterdir()):
                    self.copy(child, name)
            elif path.is_file():
                if len(self.files) >= MAX_FILES:
                    raise ValueError("Prepared runtime file inventory exceeds supported bound")
                dest.parent.mkdir(parents=True, exist_ok=True)
                if path.suffix in TEXT:
                    text = self.normalize(strip_capture(path.read_text(encoding="utf-8")))
                    dest.write_text(text, encoding="utf-8")
                    self.text.add(relative)
                else:
                    shutil.copyfile(path, dest)
                self.files[relative] = digest(dest)
            else:
                raise ValueError(f"Unsupported runtime input: {path}")
        finally:
            self.visiting.remove(path)
        return f"{RUNTIME}/{relative}"

    def normalize(self, text: str) -> str:
        if os.name == "nt":
            # Gradle may quote backslashes in @files or use slash-separated
            # paths. Only canonicalize paths rooted in this producer's inputs.
            for base in (self.origin, *self.roots.values()):
                for prefix in (str(base).replace("\\", "\\\\"), str(base)):
                    text = re.sub(re.escape(prefix) + r"""[^\s"':;,<>|(){}\[\]]*""",
                                  lambda m: Path(m.group()).as_posix(), text)
        text = text.replace(self.origin.as_posix(), CASE)
        # Resolve the most specific declared root first. The capture path is
        # inside its own root and must not be confused with the world.
        for name, root in sorted(self.roots.items(), key=lambda item: -len(str(item[1]))):
            pattern = re.compile(re.escape(root.as_posix()) + PATH_SUFFIX)
            text = pattern.sub(lambda match: self.copy(Path(match.group()), name), text)
        return text


def export(repo: Path, gradle: Path, capture: Path, output: Path, target: str,
           revision: str, shared: Path | None = None) -> dict:
    if not SHA.fullmatch(revision) or target not in TARGETS:
        raise ValueError("Invalid exact runtime identity")
    if subprocess.check_output(["git", "-C", str(repo), "rev-parse", "HEAD"], text=True).strip() != revision:
        raise ValueError("Runtime producer source differs")
    spec = json.loads(capture.read_text())
    if spec.get("schema") != 1 or spec.get("target") != target or set(spec["environment"]) - ENV:
        raise ValueError("Invalid loader capture")
    origin = Path(spec["cwd"])
    java = Path(spec["command"][0])
    if not origin.is_absolute() or not java.is_absolute():
        raise ValueError("Unresolved loader launch")
    output.mkdir(mode=0o700, parents=True, exist_ok=False)
    roots = {"source": repo, "gradle": gradle, "capture": capture.parent / ".prepared-runtime-args"}
    if not roots["capture"].exists():
        roots.pop("capture")
    if shared is not None and shared.is_dir():
        roots["shared"] = shared
    exporter = Exporter(output, roots, origin)
    command = [JAVA]
    for token in spec["command"][1:]:
        if token.startswith("-Dct.worldAcceptanceLaunchFile="):
            continue
        command.append(exporter.normalize(token))
    environment = {k: exporter.normalize(v) for k, v in spec["environment"].items()}
    if not any(CASE in arg for arg in command) and not any(
            CASE in (output / "files" / name).read_text() for name in exporter.text):
        raise ValueError("Portable invocation lost acceptance-directory identity")
    manifest = {"schema": 1, "revision": revision, "target": target,
                "toolchain": toolchain(java), "command": command, "environment": environment,
                "files": exporter.files, "text": sorted(exporter.text),
                "directories": sorted(exporter.directories)}
    (output / "manifest.json").write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")
    return manifest


def relative(value: str) -> Path:
    p = Path(value)
    if p.is_absolute() or ".." in p.parts or p.as_posix() != value or not p.parts:
        raise ValueError(f"Unsafe portable runtime path: {value}")
    if p.parts[0] not in {"source", "gradle", "capture", "shared"}:
        raise ValueError(f"Unknown runtime input category: {value}")
    return p


def materialize(bundle: Path, output: Path, *, target: str, revision: str, java: Path) -> Path:
    bundle = bundle.resolve(strict=True)
    data = json.loads((bundle / "manifest.json").read_text())
    if data.get("schema") != 1 or data.get("target") != target or data.get("revision") != revision:
        raise ValueError("Prepared runtime is stale or belongs to another loader")
    if data["toolchain"] != toolchain(java):
        raise ValueError("Prepared runtime Java toolchain differs")
    if set(data["environment"]) - ENV or not data["command"] or data["command"][0] != JAVA:
        raise ValueError("Invalid portable launch contract")
    files = data["files"]
    if len(files) > MAX_FILES or not set(data["text"]).issubset(files):
        raise ValueError("Invalid runtime file inventory")
    actual = {}
    for path in (bundle / "files").rglob("*"):
        if path.is_symlink():
            raise ValueError("Symlinked portable runtime input")
        if path.is_file():
            actual[path.relative_to(bundle / "files").as_posix()] = path
    if set(actual) != set(files):
        raise ValueError("Portable runtime file inventory differs")
    for name, expected in files.items():
        relative(name)
        if digest(actual[name]) != expected:
            raise ValueError(f"Prepared runtime digest mismatch: {name}")
    output.mkdir(mode=0o700, parents=True, exist_ok=False)
    runtime = (output / "files").resolve()
    origin = (output / "placeholder-world").resolve()

    def expand(value: str, *, argfile: bool = False) -> str:
        # Inside quoted Java @files, a single Windows backslash introduces
        # escapes (including newline and tab). Keep argv and other files native.
        if argfile:
            return value.replace(RUNTIME, runtime.as_posix()).replace(CASE, origin.as_posix()).replace(
                JAVA, java.resolve().as_posix())
        if os.name == "nt":
            value = re.sub(re.escape(RUNTIME) + PATH_SUFFIX,
                           lambda m: str(runtime / relative(m.group(1)[1:])), value)
        return value.replace(RUNTIME, str(runtime)).replace(CASE, str(origin)).replace(JAVA, str(java.resolve()))

    for name in data["directories"]:
        (runtime / relative(name)).mkdir(parents=True, exist_ok=True)
    for name, src in actual.items():
        dest = runtime / relative(name)
        dest.parent.mkdir(parents=True, exist_ok=True)
        if name in data["text"]:
            dest.write_text(expand(src.read_text(encoding="utf-8"), argfile=name.endswith(".args")), encoding="utf-8")
        else:
            # The producer archive has been independently rehashed. Hardlinks
            # avoid duplicating immutable classpath bytes on this shard.
            try:
                os.link(src, dest)
            except OSError:
                shutil.copyfile(src, dest)
    spec = {"schema": 1, "target": target, "cwd": str(origin),
            "command": [expand(arg) for arg in data["command"]],
            "environment": {k: expand(v) for k, v in data["environment"].items()}}
    prepared = output / ".prepared-runtime.json"
    prepared.write_text(json.dumps(spec))
    return prepared


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, required=True)
    parser.add_argument("--gradle-home", type=Path, required=True)
    parser.add_argument("--capture", type=Path, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--revision", required=True)
    parser.add_argument("--shared-cache", type=Path)
    args = parser.parse_args()
    try:
        result = export(args.repo, args.gradle_home, args.capture, args.output,
                        args.target, args.revision, args.shared_cache)
        print(f"Sealed {len(result['files'])} exact runtime inputs for {args.target}")
        return 0
    except (OSError, ValueError, KeyError, subprocess.SubprocessError) as error:
        print(str(error), file=sys.stderr)
        return 1


if __name__ == "__main__":
    raise SystemExit(main())

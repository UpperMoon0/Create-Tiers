import hashlib
import json
from pathlib import Path
import shutil
import sys
import platform

MANIFEST = "ct-graphics-installation.json"


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def inventory(root):
    files = {}
    for path in sorted(root.rglob("*")):
        if path.is_symlink():
            raise ValueError("Symlinked graphical installation input")
        if path.is_file() and path.relative_to(root).as_posix() != MANIFEST:
            files[path.relative_to(root).as_posix()] = digest(path)
    return files


def launcher_inventory(tools):
    if tools is None:
        return None
    from importlib.util import find_spec
    tools = tools.resolve(strict=True)
    spec = find_spec("minecraft_launcher_lib")
    if spec is None or spec.origin is None or not Path(spec.origin).resolve().is_relative_to(tools):
        raise ValueError("Launcher must be imported from shared prepared tools")
    return {"python": digest(Path(sys.executable)), "version": sys.version, "files": inventory(tools)}


def seal(root, head, target, version, inputs, java_version, tools=None):
    manifest = {"schema": 1, "head": head, "target": target, "version": version,
                "inputs": {name: digest(path) for name, path in inputs.items()},
                "java_version": java_version, "platform": [sys.platform, platform.machine()],
                "launcher_tools": launcher_inventory(tools), "files": inventory(root)}
    with (root / MANIFEST).open("x", encoding="utf-8") as out:
        json.dump(manifest, out, sort_keys=True)
    return manifest


def restore(root, head, target, inputs, java_version, tools=None):
    data = json.loads((root / MANIFEST).read_text(encoding="utf-8"))
    if (data.get("schema") != 1 or data.get("head") != head or data.get("target") != target
            or data.get("java_version") != java_version
            or data.get("platform") != [sys.platform, platform.machine()]
            or data.get("launcher_tools") != launcher_inventory(tools)
            or data.get("inputs") != {name: digest(path) for name, path in inputs.items()}
            or data.get("files") != inventory(root)):
        raise ValueError("Prepared graphical installation differs from exact producer")
    return data["version"]


def aggregate(source, destination, head, names):
    """Reassemble the existing canonical evidence format from individual case lanes."""
    if not names or len(names) != len(set(names)):
        raise ValueError("Invalid required graphical case roster")
    if {p.name for p in source.iterdir() if p.is_dir()} != set(names):
        raise ValueError("Missing or extra graphical shard")
    destination.mkdir(parents=True, exist_ok=False)
    summary = {"head": head, "passed": True, "cases": []}
    java_versions = set()
    transports = set()
    for name in names:
        shard = source / name
        row = json.loads((shard / "summary.json").read_text())
        result = json.loads((shard / name / "result.json").read_text())
        if (row.get("head") != head or row.get("passed") is not True
                or row.get("cases") != [result] or result.get("case") != name
                or result.get("head") != head or result.get("passed") is not True):
            raise ValueError(f"Graphical shard {name} failed or has stale evidence")
        java_versions.add(row.get("java_version"))
        transports.add(row.get("graphics_transport"))
        if row.get("graphics_transport") == "windows-gpu":
            from graphics_platform import verify_case
            verify_case(shard / name, result)
        summary["cases"].append(result)
        shutil.copytree(shard / name, destination / name)
    if None in java_versions or len(java_versions) != 1:
        raise ValueError("Graphical shards used different Java toolchains")
    summary["java_version"] = java_versions.pop()
    if len(transports) != 1:
        raise ValueError("Mixed graphical execution transports")
    transport = transports.pop()
    if transport is not None:
        summary["graphics_transport"] = transport
    (destination / "summary.json").write_text(json.dumps(summary, indent=2) + "\n")
    return summary


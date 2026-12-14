"""Check that the reobfuscated test observer cannot repair the historical mod."""
from __future__ import annotations

import argparse
import hashlib
import json
from pathlib import Path
import zipfile

MANIFEST = "META-INF/MANIFEST.MF"
RESOURCES = {"META-INF/mods.toml", "pack.mcmeta", "LICENSE"}
REQUIRED_CLASSES = {
    "ctacceptance/forgeobserver/ForgeProductionObserver.class",
    "ctacceptance/observer/PartialOrientationChecks.class",
}


def require(condition: bool, message: str) -> None:
    if not condition:
        raise ValueError(message)


def files(archive: zipfile.ZipFile) -> set[str]:
    names = [entry.filename for entry in archive.infolist() if not entry.is_dir()]
    require(len(names) == len(set(names)), "Duplicate observer archive entry")
    return set(names)


def observer_class(name: str) -> bool:
    return name.startswith("ctacceptance/") and name.endswith(".class") and ".." not in name.split("/")


def verify(observer: Path, intermediate: Path) -> str:
    with zipfile.ZipFile(observer) as final, zipfile.ZipFile(intermediate) as raw:
        source = files(raw)
        classes = {name for name in source if observer_class(name)}
        require(REQUIRED_CLASSES <= classes, "Missing reobfuscated observer class")
        expected = classes | RESOURCES | {MANIFEST}
        require(files(final) == expected, "Observer archive contains unexpected or missing entries")
        # A fresh manifest must not declare product mixin configurations,
        # launch agents, classpaths or any other transformer metadata.
        manifest = final.read(MANIFEST).decode("utf-8").replace("\r\n", "\n")
        require(manifest.strip() == "Manifest-Version: 1.0", "Unexpected observer manifest metadata")
        for name in sorted(classes | RESOURCES):
            require(name in source and final.read(name) == raw.read(name),
                    f"Reobfuscated observer content differs: {name}")
        pack = json.loads(final.read("pack.mcmeta"))["pack"]
        require(type(pack.get("pack_format")) is int and pack["pack_format"] == 15
                and isinstance(pack.get("description"), str) and bool(pack["description"].strip()),
                "Invalid Forge observer resource pack metadata")
    return hashlib.sha256(observer.read_bytes()).hexdigest()


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("observer", type=Path)
    parser.add_argument("intermediate", type=Path)
    args = parser.parse_args()
    print("Isolated reobfuscated Forge observer SHA-256:", verify(args.observer, args.intermediate))

"""Local graphics setup experiment. No release evidence is produced.

Compare repeated unpacking with a single read-only restore and per-case
copies. Use a trusted, local prepared installation as the benchmark input.
"""
import argparse
import json
from pathlib import Path
import shutil
import stat
import tempfile
import time
import zipfile

from graphics_installation import digest, inventory, MANIFEST


def copy_case(seed, destination, manifest_hash):
    """Materialize private writable files. Never use hard links."""
    if seed.is_symlink() or digest(seed / MANIFEST) != manifest_hash:
        raise ValueError("Rebuild installation: changed manifest")
    manifest = json.loads((seed / MANIFEST).read_text())
    if destination.resolve().is_relative_to(seed.resolve()):
        raise ValueError("Case must be outside seed")
    shutil.copytree(seed, destination, symlinks=True, copy_function=shutil.copyfile)
    if (digest(destination / MANIFEST) != manifest_hash or
            inventory(destination) != manifest["files"]):
        raise ValueError("Rebuild installation: changed files")


def benchmark(source, scratch, names):
    # A local archive models a transfer. No claim about network bandwidth.
    files = inventory(source)
    if not files or (source / MANIFEST).exists():
        raise ValueError("Use an unsealed, fresh loader installation")
    archive = scratch / "installation.zip"
    with zipfile.ZipFile(archive, "x", zipfile.ZIP_DEFLATED, compresslevel=1) as output:
        for name in files:
            output.write(source / name, name)
        output.writestr(MANIFEST, json.dumps({"files": files}, sort_keys=True))
    results = []
    for reverse in (False, True):
        for reuse in ((True, False) if reverse else (False, True)):
            start = time.monotonic()
            transferred = 0
            with tempfile.TemporaryDirectory(dir=scratch) as temp:
                base = Path(temp)
                seed = base / "seed"
                with zipfile.ZipFile(archive) as z:
                    if reuse:
                        z.extractall(seed)
                        transferred += archive.stat().st_size
                        if inventory(seed) != files:
                            raise ValueError("Bad initial restore")
                        trusted = digest(seed / MANIFEST)
                        for f in seed.rglob("*"):
                            if f.is_file():
                                f.chmod(stat.S_IREAD)
                    for name in reversed(names) if reverse else names:
                        case = base / name
                        if reuse:
                            copy_case(seed, case, trusted)
                        else:
                            z.extractall(case)
                            transferred += archive.stat().st_size
                            if inventory(case) != files:
                                raise ValueError("Bad case restore")
                        # Mutate a real library as well as creating new state.
                        (case / next(iter(files))).write_bytes(b"private")
                        (case / "case-only").touch()
                        shutil.rmtree(case)
                    if reuse and inventory(seed) != files:
                        raise ValueError("Case modified seed")
            row = dict(reverse=reverse, reuse=reuse, seconds=round(time.monotonic()-start, 3),
                       archive_bytes=transferred, files=len(files), cases=len(names))
            results.append(row)
            print(json.dumps(row), flush=True)
    return results


if __name__ == "__main__":
    from client_acceptance import CASES as neo
    from forge_production_acceptance import CASES as forge
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("target", choices=("forge-1.20.1", "neoforge-1.21.1"))
    parser.add_argument("source", type=Path)
    parser.add_argument("output", type=Path)
    args = parser.parse_args()
    names = forge if args.target == "forge-1.20.1" else [c.name for c in neo]
    args.output.mkdir(parents=True, exist_ok=False)
    with tempfile.TemporaryDirectory(dir=args.output) as tmp:
        rows = benchmark(args.source, Path(tmp), names)
    (args.output / "setup.json").write_text(json.dumps(rows, indent=2))

"""Reviewed hardware graphics transport and raw frame evidence.

The Windows runner already enforces its interactive session and Job Object.
The test-only client observer captures the rendered Minecraft target, never
another window. Linux/Xvfb remains available for older release contracts.
"""
from __future__ import annotations

import hashlib
import json
import os
from pathlib import Path
import re
import signal
import struct
import subprocess
import sys
import tempfile
import uuid
import zlib

GPU = "windows-gpu"
SOFTWARE = "linux-xvfb"
MAX_FRAME = 32 * 1024 * 1024
HEX = re.compile(r"[0-9a-f]{32}")


def require_hardware(renderer: str, version: str) -> None:
    match = re.match(r"(\d+)\.(\d+)", version)
    if (not match or tuple(map(int, match.groups())) < (3, 3)
            or not re.search(r"geforce|radeon|quadro|nvidia|intel|amd", renderer, re.I)
            or re.search(r"llvmpipe|swiftshader|gdi generic|softpipe|software|warp|swrast", renderer, re.I)):
        raise ValueError(f"Native OpenGL 3.3+ required: {renderer!r} {version!r}")


def validate_qualification(report: dict) -> None:
    if (type(report) is not dict or type(report.get("session")) is not int
            or report["session"] <= 0 or not isinstance(report.get("node"), str)
            or not report["node"] or report.get("budget_mib") not in (4096, 5632)):
        raise ValueError("Missing native interactive graphics allocation")
    require_hardware(report["renderer"], report["version"])


def qualify(hardware: bool) -> dict | None:
    if not hardware:
        if sys.platform != "linux" or not os.environ.get("DISPLAY"):
            raise ValueError("Software acceptance requires a dedicated Linux Xvfb display")
        return None
    if (sys.platform != "win32" or os.environ.get("CI_GRAPHICS_AGENT") != "1"
            or os.environ.get("LIBGL_ALWAYS_SOFTWARE")):
        raise ValueError("Hardware acceptance requires the native Windows GPU agent")
    # These are the same reviewed helpers used by Screens/Speakers.
    from minecraft_ci_graphics import interactive_windows_session
    from media_gpu import native_job_budget, probe
    report = dict(session=interactive_windows_session(), node=os.environ["NODE_NAME"],
                  budget_mib=native_job_budget(), **probe())
    validate_qualification(report)
    return report


def launch_options(gpu: dict | None) -> tuple[list[str], dict, dict, str | None]:
    env = os.environ.copy()
    env["ALSOFT_DRIVERS"] = "null"
    if gpu is None:
        env["LIBGL_ALWAYS_SOFTWARE"] = "1"
        return ["-Xmx3G"], env, {"start_new_session": True}, None
    validate_qualification(gpu)
    env.pop("LIBGL_ALWAYS_SOFTWARE", None)
    nonce = uuid.uuid4().hex
    # Leave native/driver/agent headroom within the existing enforced job budget.
    heap = min(3072, gpu["budget_mib"] - 1536)
    args = [f"-Xmx{heap}m", "-Dct.acceptance.hardware=true", "-Dct.acceptance.graphicsNonce=" + nonce]
    # Job Object enforcement remains in force; never detach or break away.
    return args, env, {"creationflags": getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x200)}, nonce


def terminate(proc: subprocess.Popen) -> None:
    """Stop only the exact launched process tree, not all Java processes."""
    if proc.poll() is not None:
        return
    if sys.platform == "win32":
        subprocess.run(["taskkill.exe", "/PID", str(proc.pid), "/T", "/F"],
                       check=False, capture_output=True, timeout=20)
        proc.wait(timeout=15)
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


def install_in_child(installation: Path, java: str, timeout: int, **settings) -> str:
    """Windows has no SIGALRM. Bound the whole installer and its child tree."""
    with tempfile.TemporaryDirectory(prefix="ct-installer-") as scratch:
        result = Path(scratch) / "result.json"
        payload = json.dumps(dict(installation=str(installation), java=java,
                                  timeout=timeout, result=str(result), **settings))
        script = Path(__file__).with_name("client_acceptance.py")
        proc = subprocess.Popen([sys.executable, str(script), "--install-worker", payload],
                                creationflags=getattr(subprocess, "CREATE_NEW_PROCESS_GROUP", 0x200))
        try:
            if proc.wait(timeout=timeout) != 0:
                raise RuntimeError("Windows loader installation failed")
            version = json.loads(result.read_text(encoding="utf-8"))["version"]
            if not isinstance(version, str) or not version:
                raise ValueError("Missing installed loader version")
            return version
        finally:
            terminate(proc)


def installer_child(payload: str) -> None:
    from client_acceptance import install_with_local_java
    args = json.loads(payload)
    result = Path(args.pop("result"))
    args["installation"] = Path(args["installation"])
    version = install_with_local_java(**args, _worker=True)
    result.write_text(json.dumps({"version": version}), encoding="utf-8")


def digest(path: Path) -> str:
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def png_frame(path: Path) -> dict:
    """Independently decode the standard 8-bit RGB(A) Minecraft PNG.
    
    Report two distinct pixels as a lower bound, not an exhaustive color count.
    No Pillow/display/driver dependency is needed for protected Linux readback.
    """
    if not path.is_file() or path.is_symlink() or not 8 < path.stat().st_size <= MAX_FRAME:
        raise ValueError("Missing or oversized Minecraft frame")
    data = path.read_bytes()
    if data[:8] != b"\x89PNG\r\n\x1a\n":
        raise ValueError("Invalid PNG signature")
    pos = 8
    dimensions = None
    compressed = bytearray()
    ended = False
    while pos + 12 <= len(data):
        size, kind = struct.unpack_from(">I4s", data, pos)
        end = pos + 12 + size
        if end > len(data):
            raise ValueError("Truncated PNG chunk")
        chunk = data[pos+8:pos+8+size]
        if zlib.crc32(kind+chunk) != struct.unpack_from(">I", data, pos+8+size)[0]:
            raise ValueError("PNG CRC mismatch")
        if kind == b"IHDR":
            if dimensions is not None or pos != 8 or size != 13:
                raise ValueError("Invalid PNG header")
            width,height,depth,color,compression,filtering,interlace = struct.unpack(">IIBBBBB", chunk)
            if not (320 <= width <= 8192 and 240 <= height <= 8192
                    and depth == 8 and color in (2, 6) and (compression,filtering,interlace) == (0,0,0)):
                raise ValueError("Unexpected framebuffer format")
            dimensions = width, height, 3 if color == 2 else 4
        elif kind == b"IDAT":
            compressed.extend(chunk)
        elif kind == b"IEND":
            ended = size == 0 and end == len(data)
            break
        pos = end
    if not ended or dimensions is None or not compressed:
        raise ValueError("Incomplete PNG")
    width,height,channels = dimensions
    stride = width*channels
    expected = height*(stride+1)
    if expected > MAX_FRAME:
        raise ValueError("Framebuffer exceeds supported decoded size")
    decoder = zlib.decompressobj()
    raw = decoder.decompress(bytes(compressed), expected+1)
    if len(raw) != expected or not decoder.eof or decoder.unused_data or decoder.unconsumed_tail:
        raise ValueError("Invalid PNG compressed payload")
    previous = bytearray(stride)
    first = None
    varied = False
    for y in range(height):
        offset = y*(stride+1)
        mode = raw[offset]
        if mode > 4:
            raise ValueError("Invalid PNG row filter")
        if varied:
            continue
        row = bytearray(raw[offset+1:offset+stride+1])
        for i in range(stride):
            a = row[i-channels] if i >= channels else 0
            b = previous[i]
            c = previous[i-channels] if i >= channels else 0
            if mode == 1:
                predictor = a
            elif mode == 2:
                predictor = b
            elif mode == 3:
                predictor = (a+b)//2
            elif mode == 4:
                p = a+b-c
                pa,pb,pc = abs(p-a),abs(p-b),abs(p-c)
                predictor = a if pa <= pb and pa <= pc else b if pb <= pc else c
            else:
                predictor = 0
            row[i] = (row[i] + predictor) & 255
        for i in range(0,stride,channels):
            # Alpha differences alone are not distinct rendered colors.
            pixel = bytes(row[i:i+3])
            if first is None:
                first = pixel
            elif pixel != first:
                varied = True
                break
        previous = row
    if not varied:
        raise ValueError("Blank Minecraft framebuffer")
    return {"width": width,"height": height,"colors": 2,"sha256": digest(path)}


def raw_frame(destination: Path, *, nonce: str, pid: int | None = None) -> dict:
    evidence = destination.parent / "observations" / "hardware-frame.json"
    if not evidence.is_file() or evidence.is_symlink():
        raise ValueError("Missing actual client hardware context")
    metadata = json.loads(evidence.read_text(encoding="utf-8"))
    if (set(metadata) != {"nonce","pid","vendor","renderer","version","width","height","sha256"}
            or not isinstance(nonce, str) or not HEX.fullmatch(nonce)
            or metadata["nonce"] != nonce or type(metadata["pid"]) is not int or metadata["pid"] <= 0
            or (pid is not None and metadata["pid"] != pid) or not metadata["vendor"]):
        raise ValueError("Stale or unrelated hardware frame")
    require_hardware(metadata["renderer"], metadata["version"])
    image = png_frame(destination)
    if any(metadata[k] != image[k] for k in ("width","height","sha256")):
        raise ValueError("Hardware frame bytes differ from render-thread witness")
    return dict(image, transport=GPU, context=metadata)


def verify_case(directory: Path, row: dict) -> None:
    if row.get("graphics_transport") != GPU:
        raise ValueError("Required graphical case did not run on Windows GPU")
    qualification = json.loads((directory/"observations/gpu-qualification.json").read_text(encoding="utf-8"))
    validate_qualification(qualification)
    if row.get("gpu") != qualification:
        raise ValueError("Native GPU qualification receipt differs")
    screen = row.get("screenshot")
    if row.get("status") in ("rendered-error","healthy-world","survival-drop-pass"):
        if screen != raw_frame(directory/"screen.png", nonce=row.get("graphics_nonce")):
            raise ValueError("Graphical result lacks exact native hardware frame evidence")
    elif screen is not None:
        raise ValueError("Historical crash case unexpectedly produced a successful frame")


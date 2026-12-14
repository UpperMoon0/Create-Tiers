"""Native graphics transport, real PNG decoding and exact frame lineage."""
import json
import os
from pathlib import Path
import struct
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch, Mock
import zlib

# Both app and protected central copies use the same test.
sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "minecraft-mods/create-tiers"))
import graphics_platform as gp
import graphics_installation as gi

GPU = {"session": 1, "node": "graphics-ci", "budget_mib": 5632,
       "renderer": "NVIDIA GeForce GTX 1050 Ti", "version": "4.6.0 NVIDIA 555"}
NONCE = "a"*32


def png(path, *, blank=False, invalid_crc=False):
    def chunk(kind, value):
        return (struct.pack(">I", len(value)) + kind + value
                + struct.pack(">I", zlib.crc32(kind+value) ^ int(invalid_crc)))
    width, height = 320, 240
    row = b"\0" + (b"\x11\x22\x33\xff"*width if blank else
                   b"\x11\x22\x33\xff" + b"\x77\x88\x99\xff"*(width-1))
    path.write_bytes(b"\x89PNG\r\n\x1a\n"
                     + chunk(b"IHDR", struct.pack(">IIBBBBB",width,height,8,6,0,0,0))
                     + chunk(b"IDAT",zlib.compress(row*height)) + chunk(b"IEND",b""))


class NativeGraphics(unittest.TestCase):
    def test_exact_rendered_frame_rejects_software_tamper_and_wrong_nonce(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            obs = root / "observations"
            obs.mkdir()
            frame = root / "screen.png"
            png(frame)
            metadata = dict(nonce=NONCE,pid=81,vendor="NVIDIA Corporation",
                            renderer=GPU["renderer"],version=GPU["version"],width=320,height=240,
                            sha256=gp.digest(frame))
            witness = obs/"hardware-frame.json"
            witness.write_text(json.dumps(metadata))
            screen = gp.raw_frame(frame,nonce=NONCE,pid=81)
            self.assertEqual(screen["transport"], gp.GPU)
            (obs/"gpu-qualification.json").write_text(json.dumps(GPU))
            row = dict(graphics_transport=gp.GPU,gpu=GPU,graphics_nonce=NONCE,
                       status="healthy-world",screenshot=screen)
            gp.verify_case(root,row)
            with self.assertRaises(ValueError):
                gp.raw_frame(frame,nonce="b"*32,pid=81)
            with self.assertRaises(ValueError):
                gp.raw_frame(frame,nonce=NONCE,pid=82)
            witness.write_text(json.dumps(dict(metadata,renderer="llvmpipe")))
            with self.assertRaises(ValueError):
                gp.verify_case(root,row)
            witness.write_text(json.dumps(metadata))
            png(frame,blank=True)
            with self.assertRaisesRegex(ValueError,"Blank"):
                gp.png_frame(frame)
            png(frame,invalid_crc=True)
            with self.assertRaisesRegex(ValueError,"CRC"):
                gp.png_frame(frame)
    
    def test_hardware_launch_does_not_force_software(self):
        with patch.dict(os.environ, {"LIBGL_ALWAYS_SOFTWARE":"1"}):
            args,env,flags,nonce=gp.launch_options(GPU)
            self.assertNotIn("LIBGL_ALWAYS_SOFTWARE",env)
            self.assertIn("-Dct.acceptance.hardware=true",args)
            self.assertIn("-Xmx3072m",args)
            self.assertEqual(len(nonce),32)
            self.assertEqual(set(flags),{"creationflags"})
            self.assertIn("-Xmx2560m",gp.launch_options(dict(GPU,budget_mib=4096))[0])
            self.assertEqual(gp.launch_options(None)[1]["LIBGL_ALWAYS_SOFTWARE"],"1")

    def test_reject_wrong_platform_and_non_native_context(self):
        with patch.object(sys,"platform","linux"), patch.dict(os.environ,{"CI_GRAPHICS_AGENT":"1"}):
            with self.assertRaises(ValueError):
                gp.qualify(True)
        for report in (dict(GPU,session=0),dict(GPU,renderer="GDI Generic"),
                       dict(GPU,version="2.1"),dict(GPU,budget_mib=8192)):
            with self.assertRaises(ValueError):
                gp.validate_qualification(report)

    def test_termination_is_exact_windows_process_tree(self):
        proc=Mock(pid=135)
        proc.poll.return_value=None
        with patch.object(sys,"platform","win32"), patch.object(subprocess,"run") as run:
            gp.terminate(proc)
            self.assertEqual(run.call_args.args[0],["taskkill.exe","/PID","135","/T","/F"])
            proc.wait.assert_called_once_with(timeout=15)
        proc.poll.return_value=0
        with patch.object(subprocess,"run") as run:
            gp.terminate(proc)
            run.assert_not_called()

    def test_sealed_installation_rejects_wrong_platform_and_tool_bytes(self):
        with tempfile.TemporaryDirectory() as tmp:
            root=Path(tmp)
            installed=root/"installed"; installed.mkdir()
            (installed/"game.jar").write_bytes(b"game")
            candidate=root/"candidate.jar"; candidate.write_bytes(b"candidate")
            tools=root/"tools"; tools.mkdir()
            module=tools/"minecraft_launcher_lib"; module.mkdir()
            package=module/"__init__.py"; package.write_bytes(b"launcher")
            spec=Mock(origin=str(package))
            with patch("importlib.util.find_spec",return_value=spec):
                gi.seal(installed,"a"*40,"forge","version",{"candidate":candidate},"java",tools)
                self.assertEqual(gi.restore(installed,"a"*40,"forge",{"candidate":candidate},"java",tools),"version")
                with patch.object(sys,"platform","other"):
                    with self.assertRaises(ValueError):
                        gi.restore(installed,"a"*40,"forge",{"candidate":candidate},"java",tools)
                package.write_bytes(b"changed")
                with self.assertRaises(ValueError):
                    gi.restore(installed,"a"*40,"forge",{"candidate":candidate},"java",tools)


if __name__=="__main__":
    unittest.main()


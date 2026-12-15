import json
import shutil
import subprocess
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import prepared_runtime as runtime
import world_acceptance as world


class PortableRuntime(unittest.TestCase):
    def test_indirect_classpath_and_new_workspace_are_verified_and_relocated(self):
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            repo, gradle = root / "original source", root / "original gradle"
            capture = root / "capture" / ".prepared-runtime.json"
            case = capture.parent / "seed"
            args = capture.parent / ".prepared-runtime-args" / "0.args"
            repo.mkdir()
            gradle.mkdir()
            case.mkdir(parents=True)
            args.parent.mkdir()
            jar = gradle / "create.jar"
            jar.write_bytes(b"jar")
            classes = repo / "build/classes"
            classes.mkdir(parents=True)
            (classes / "Main.class").write_bytes(b"class")
            legacy = repo / "legacyClasspath.txt"
            legacy.write_text(str(jar))
            args.write_text(f"-Dct.worldAcceptanceDir={case}\n-Dct.worldAcceptanceLaunchFile={capture}\n-DlegacyClassPath.file={legacy}\n")
            capture.write_text(json.dumps({"schema": 1, "target": "forge-1.20.1", "cwd": str(case),
                "command": [str(root / "jdk/bin/java"), "@" + str(args), "-cp", str(classes)],
                "environment": {"MOD_CLASSES": "createtiers%%" + str(classes)}}))
            with patch.object(runtime, "toolchain", return_value={"jdk": "test"}), \
                    patch.object(runtime.subprocess, "check_output", return_value="a"*40):
                bundle = root / "portable"
                manifest = runtime.export(repo, gradle, capture, bundle, "forge-1.20.1", "a"*40)
                self.assertIn("gradle/create.jar", manifest["files"])
                self.assertIn("source/build/classes/Main.class", manifest["files"])
                self.assertNotIn(str(repo), json.dumps(manifest))
                self.assertNotIn(str(gradle), json.dumps(manifest))
                output = root / "receiving machine"
                spec = runtime.materialize(bundle, output, target="forge-1.20.1", revision="a"*40,
                                           java=root / "new-jdk/bin/java")
                restored = json.loads(spec.read_text())
                self.assertEqual(restored["command"][0], str(root / "new-jdk/bin/java"))
                self.assertEqual((output / "files/source/legacyClasspath.txt").read_text(),
                                 str(output / "files/gradle/create.jar"))
                self.assertNotIn("ct.worldAcceptanceLaunchFile", (output / "files/capture/0.args").read_text())
                fresh = world.create_case(root, "next-case", eula=True)
                cmd, env = world.prepared_command(spec, fresh, "forge-1.20.1", "phase")
                self.assertIn(fresh.as_posix(), Path(cmd[1][1:]).read_text())
                self.assertEqual(env["MOD_CLASSES"], "createtiers%%" + str(output / "files/source/build/classes"))
                with self.assertRaisesRegex(ValueError, "stale"):
                    runtime.materialize(bundle, root / "stale", target="forge-1.20.1", revision="b"*40,
                                        java=root / "new-jdk/bin/java")
                (bundle / "files/gradle/create.jar").write_bytes(b"tampered")
                with self.assertRaisesRegex(ValueError, "digest mismatch"):
                    runtime.materialize(bundle, root / "bad", target="forge-1.20.1", revision="a"*40,
                                        java=root / "new-jdk/bin/java")

    @unittest.skipUnless(shutil.which("java"), "Requires a Java launcher")
    def test_quoted_argfiles_survive_real_java_parsing(self):
        java = Path(shutil.which("java")).resolve()
        target = "forge-1.20.1"
        with tempfile.TemporaryDirectory(prefix="new path ") as tmp:
            root = Path(tmp)
            args = root / ".prepared-runtime-args/0.args"
            args.parent.mkdir()
            repo, gradle, seed = root / "repo", root / "gradle", root / "seed"
            repo.mkdir()
            gradle.mkdir()
            jar = gradle / "create.jar"
            jar.touch()
            def quote(path):
                return str(path).replace("\\", "\\\\")
            args.write_text(f'"-Dct.worldAcceptanceDir={quote(seed)}"\n"-Dreview.jar={quote(jar)}"\n'
                            '-XshowSettings:properties\n-version\n')
            capture = root / "capture.json"
            capture.write_text(json.dumps(dict(schema=1, target=target, cwd=str(seed),
                                               command=[str(java), "@"+str(args)], environment={})))
            bundle, receiver = root / "bundle", root / "new receiver"
            with patch.object(runtime.subprocess, "check_output", return_value="a"*40), \
                    patch.object(runtime, "toolchain", return_value={"jdk": "test"}):
                runtime.export(repo, gradle, capture, bundle, target, "a"*40)
                spec = runtime.materialize(bundle, receiver, target=target, revision="a"*40, java=java)
            fresh = world.create_case(root, "next-world", eula=True)
            cmd, _ = world.prepared_command(spec, fresh, target, "phase")
            result = subprocess.run(cmd, capture_output=True, text=True, check=True)
            properties = dict(line.lstrip().split(" = ", 1) for line in result.stderr.splitlines() if " = " in line)
            self.assertEqual(Path(properties["ct.worldAcceptanceDir"]), fresh)
            self.assertEqual(Path(properties["review.jar"]), receiver / "files/gradle/create.jar")

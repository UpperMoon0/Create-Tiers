"""Three disposable dedicated server boots with real ticking and non-ticking chunks."""
import argparse
import os
from pathlib import Path
from world_acceptance import TARGETS, create_case, phase_run


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--target", choices=TARGETS, required=True)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--accept-eula", action="store_true", required=True)
    parser.add_argument("--offline", action="store_true")
    args = parser.parse_args()
    repo = Path(__file__).resolve().parent.parent
    root = args.output.resolve()
    root.mkdir(parents=True, exist_ok=False)
    case = create_case(root, "transmission", eula=args.accept_eula)
    gradle = [str(repo / "gradlew.bat")] if os.name == "nt" else ["bash", "./gradlew"]
    if args.offline:
        gradle.append("--offline")
    for phase in ("transmission-seed", "transmission-resave", "transmission-restart"):
        phase_run(repo, case, args.target, phase, gradle=gradle, timeout=600,
                  prepared=root / ".prepared-runtime.json", startup_script=repo / "examples/kubejs/transmission.js")


if __name__ == "__main__":
    main()

# CI and test evidence

[Build and test](../../TESTING.md) · [All guides](../README.md)

Run commands from the repository root.

## Verify test evidence

Keep the logs and reports from each run. The paths below use the standard
build directories. Substitute your chosen output directory for custom runs.

| Evidence | Archived path / identity |
| --- | --- |
| Production JARs | `forge-1.20.1/build/libs/create-tiers-forge-1.20.1-<version>.jar` and `neoforge-1.21.1/build/libs/create-tiers-neoforge-1.21.1-<version>.jar` |
| JVM tests | `**/build/test-results/test/*.xml` and `**/build/reports/tests/**`; inspect nonempty successful reports for both loaders |
| Reviewed runtime matrix | `build/runtime-matrix.json`; both targets and the complete reviewed scenario set |
| GameTest execution | `build/runtime-evidence/<target>/result.json` and `process.log`; `commit`, target, exit status and observed scenarios must match |
| GameTest receipts | `build/runtime-results/forge-1.20.1.pass` and `neoforge-1.21.1.pass`; JSON `head` and complete required/executed scenario sets must match |
| Forge artifact validation | Final production JAR, `forge-1.20.1/build/createMcpToSrg/output.tsrg`, and verifier/stripped-control results in the build log |
| Graphical acceptance | `build/client-acceptance/summary.json`, each case's `result.json`, process/latest logs, crash reports, `observations/*.txt` and `screen.png` |
| Production Forge acceptance | `build/forge-production-acceptance/summary.json`, each case's result/process/latest logs, observations and candidate `screen.png`; reobfuscated probe in `forge-1.20.1/build/forge-acceptance/ct-forge-production-observer.jar` |
| Native GPU qualification and framebuffer identity | `build/client-acceptance/<case>/observations/gpu-qualification.json`, `build/forge-production-acceptance/<case>/observations/gpu-qualification.json`; rendered cases retain `observations/hardware-frame.json` and `screen.png`. Both summaries must declare `windows-gpu` for extended acceptance. |
| Persisted-world shards | `build/world-shards/<shard>/result.json`, `build/world-shards/<shard>/<case>/.ct-acceptance`, `build/world-shards/<shard>/<case>/evidence/<phase>.json`, `<phase>.log` and `<phase>.startup.js`; exact SHA, unique nonce, observed save order, transaction and all required phases. |
| Dedicated handshake | `build/handshake/<target>/result.json`, `build/handshake/<target>/<case>/.ct-acceptance`, `result.properties`, `kubejs/startup_scripts/ct_acceptance.js` and `evidence/*.log`; require matching/reconnect and exact mismatch witnesses for both loaders. |

### CurseForge project description and license

Compare the published description with `curseforge.md` and check the project
license separately against `LICENSE` and the license included in each JAR.

## Sharded CI and native Windows graphics

Run the loader builds, GameTests, world shards and handshake checks on the
same revision. Use the resulting production JARs and test observers for the
Windows graphics checks. Keep a copy of each JAR's SHA-256 digest with the
results so the tested artifacts can be identified.

The graphical cases require a hardware GPU and an interactive Windows desktop.
Check the render target capture, GPU identity and frame digest for each case.
Keep software-rendered diagnostic results separate from hardware acceptance.

The 0.3.2+ suite includes world, handshake, visual, escrow command and
acknowledgement replay checks.

The native GameTest startup fixture includes a specialized attached-only tier,
a shaft-only tier, a cogwheel-only tier, and a gearbox/control-only tier.
The tier-upgrade recipe round-trip verifies actual block/item registry presence,
dependent powered/girder and vertical gearbox variants, absent disabled IDs,
and attached-only item identity independently on both loaders.

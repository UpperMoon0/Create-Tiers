# Forge production checks

[Build and test](../../TESTING.md) Â· [All guides](../README.md)

Run commands from the repository root.

## Forge production archive and gearbox regression

The Forge final reobfuscated archive is verified by
`:forge-1.20.1:verifyForgeArtifact` (also required by `buildAllTargets` and release packaging).
The check rejects missing or duplicate reference maps, missing vanilla block-drop
selectors, non-SRG mappings and wrong descriptors, and prints the candidate hash.
The harness tests also construct deliberately broken archives. Run the verifier
against the exact distributed Forge JAR independently of a development launch.

Both GameTest targets require signed gearbox output checks for all closed axes,
each of the four input faces and both input signs, against ordinary Create
gearboxes, plus disconnect/reconnect from another face, custom entity NBT round-trip and wrench rotation. They also require
tier preservation on both the simple and tool-aware drop paths.

The Gradle Forge verifier also compares refmap members against the generated named-to-SRG mappings. The separate production Forge acceptance below verifies boot/join and survival breaking against the exact packaged JAR; mapped GameTests cannot prove those paths. Full-pack compatibility remains a separate acceptance check.

## Production Forge packaged-JAR acceptance (#9)

The separate `tools/forge_production_acceptance.py` harness runs the actual
reobfuscated Forge release artifact in a fresh Minecraft 1.20.1 installation.
Its two cases use Forge **47.4.29**, matching issue #9, and released Create
**6.0.8**. This observation profile does not change the configured Forge 47.4.16
compilation/GameTest baseline.

The published Forge 0.3.0 JAR is pinned by SHA-256 and must reproduce the exact
`TierUpgradeBlockDropsMixin` missing-refmap selector failure. An unrelated
dependency, graphics or installation error does not satisfy that control.

The exact candidate then joins a disposable integrated **survival** world.
A separately packaged observer registers one ordinary shaft upgrade through the
public startup API. It places that upgraded item using the real server-player
interaction, checks the simple production drop overload, mines the block through
`ServerPlayerGameMode.destroyBlock`, and requires exactly one shaft item with the
same attached tier. It picks up that original entity through the real player's
inventory, verifies the complete item data, and places the recovered stack.
Placement must consume it with no shaft left in the inventory or as a world drop.
A nonblank world screenshot, all seven raw assertions, exact input hashes and a
clean candidate exit are required.
The observer itself is reobfuscated and repackaged from the intermediate into
an isolated, non-reobf archive. Its allowlisted contents are independently
checked by `tools/verify_forge_observer.py` against the reobfuscated class and
resource bytes. This prevents MixinGradle's global refmap and MixinConfigs
contribution from supplying the candidate's mappings to the published control.
The observer has its own valid Forge 1.20.1 resource-pack metadata so Forge does
not pause at a missing-metadata loading warning. The observer logs real screen
transitions and does not dismiss loader warning or error screens.

The observer has no dependency on compiled product classes,
and is written under `build/forge-acceptance`; it is never a release JAR.

Build the candidate and probe in one invocation for a manual run:

~~~sh
./gradlew :forge-1.20.1:verifyForgeArtifact :forge-1.20.1:forgeAcceptanceArtifacts
version="$(sed -n 's/^mod_version=//p' gradle.properties | tr -d '\r')"
xvfb-run -a -s '-screen 0 1440x900x24' /tmp/ct-acceptance-venv/bin/python \
  tools/forge_production_acceptance.py --head "$(git rev-parse HEAD)" \
  --candidate "forge-1.20.1/build/libs/create-tiers-forge-1.20.1-$version.jar" \
  --observer forge-1.20.1/build/forge-acceptance/ct-forge-production-observer.jar \
  --java /path/to/jdk17/bin/java \
  --installation "$(mktemp -d)/launcher" --evidence build/forge-production-acceptance
~~~

Use the same isolated graphical prerequisites as the NeoForge client harness.
The probe-only `forgeAcceptanceArtifacts` task leaves an already-built candidate
unchanged, so CI can run it after core verification without replacing the tested
JAR. The `--verify-only` mode rechecks archived raw logs, survival observations,
screen digest and both pinned/candidate artifact identities. Passing helper tests
alone does not constitute a successful native production run.

### Forge inherited production selectors

Owner build #11 at `8ca26d2` passed core verification but both native Forge clients
failed at `PoweredShaftBlockMixin.tick` before survival could run. The exact
published 0.3.0 binary lacks a refmap, while the candidate had a refmap for the
original reported Block.getDrops issue but omitted inherited Create overrides.
Compare the pinned Create 6.0.8-289 production bytecode with ForgeGradle's
Minecraft mappings: remap Minecraft override selectors and vanilla invocation
targets explicitly, leaving native Create method names unmapped. Archive
validation additionally requires all eight inherited selectors and three
vanilla invocation selectors in both namespaces, matches the generated vanilla
declaration, and rejects a missing or incorrect member. Targeted annotation
processing is not a substitute for actual production client acceptance. The
published control's first observed failure is a different selector from issue
#9; do not claim the original issue's exact log was reproduced.

The pinned launcher library installs only the required game and loader files during acceptance; Forge uses the qualified Java 17 executable and NeoForge uses Java 21. The scoped compatibility adapter validates the exact runtime component before reusing that JDK instead of downloading an unused Mojang runtime. Other installation failures remain failures. The Gradle wrapper distribution is SHA-256 pinned.

## Machine part checks

Run each mode separately with a graphical desktop.

```sh
./gradlew :forge-1.20.1:runClient -PforgePartsProbe=flywheel
./gradlew :forge-1.20.1:runClient -PforgePartsProbe=fallback
```

The disposable client loads [the startup fixture](../../common/src/clientAcceptance/parts.js),
checks legacy argument order, observes moving models on placed machines, and
checks casing and item sprites. Repeat with your own pack to assess artistic
fit and compatibility with additional renderers.

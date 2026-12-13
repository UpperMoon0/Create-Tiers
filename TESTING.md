# Create Tiers verification

Create Tiers uses layered verification. Cheap contract checks fail first; Minecraft
boots are reserved for behavior that cannot be certified by source or JVM tests.
A pull request is mergeable only when the exact final PR head has both required
gates green.

## Layers

| Layer | What it proves | What it does not prove |
| --- | --- | --- |
| Harness contracts | Supported targets, CI matrix generation, runtime scenario-evidence parsing, and exact-head receipt validation | Minecraft behavior itself |
| JVM tests | Loader-independent tier policy and render math on both targets, plus loader-owned API/resource/KubeJS regressions | Real kinetic graph behavior |
| Forge + NeoForge GameTests | Real Create kinetic propagation, overspeed semantics, stress caps, tier-upgrade/persistence behavior, native relay/control registration, adjustable Create components, and native tiered-shaft belt/steam-engine interoperability | Final rendered pixels, every third-party Create addon |
| Native NeoForge client regression | Actual constructor-error screen, known-bad published binary control, and healthy integrated-world model/tint checks after two reloads | Other loader/pack-specific behavior or pixel-perfect visual parity |
| Production Forge client | Published missing-refmap negative control; exact packaged candidate boot/join, production drop overload, real survival breaking and dropped-item re-placement | Full-pack compatibility or every Forge distribution |
| Release gate | The same core and runtime contract completed for the exact release commit before packaging | Behavior outside the declared contract |

The native client regression uses an independent post-render observer and screenshots of a real Xvfb client. It does not compare pixels against a golden image.

## Required runtime scenarios

Both forge-1.20.1 and neoforge-1.21.1 must cover tiered-to-tiered propagation,
high-tier to ordinary Create receivers, overspeed rejection, lowest-tier Max SU,
attached-tier apply/clear and NBT persistence, rebuilt-network behavior after tier changes,
registered tier-upgrade item data surviving placement and drops,
Rotation Speed Controller range, Creative Motor range, default native clutch/gearshift/chain-drive/controller registration, tiered-shaft belt creation/teardown, and tiered-shaft steam-engine powered-shaft conversion/recovery.

tools/runtime_verification.py owns the two-target CI matrix and required scenario set.
Each successful GameTest emits a `CREATE_TIERS_SCENARIO_PASS:<scenario>` marker only
after its assertions complete. The runtime harness parses those markers and fails
even after a zero Gradle exit if a required scenario is missing or undeclared
scenario evidence appears. Receipt creation then re-reads that exact run's
`result.json` and refuses to issue a pass receipt unless the observed scenario set
and commit match. Missing, extra, malformed, or stale receipts still fail the final
required runtime gate. Each runtime run also writes
`build/runtime-evidence/<target>/result.json` and `process.log`.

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

## Native NeoForge client acceptance (#4)

The required runtime workflow builds the exact candidate and two isolated test mods using `:neoforge-1.21.1:clientAcceptanceArtifacts`. The fixture seeds one tier through the public API and optionally throws `CT_SENTINEL_CONSTRUCTOR_FAILURE`. An independently packaged observer records the actual NeoForge error row after the frame reaches the display, without relying on fixture events. The harness captures a nonblank X11 screenshot while the client is alive; logs alone cannot satisfy the assertion.

All runs use a disposable NeoForge 21.1.228 installation, published Create 6.0.10, and distinct game directories:

| Case | Expected observation |
| --- | --- |
| Control (no Create Tiers) | Rendered original fixture error and screenshot |
| Historical 0.2.4 | Exact secondary unbound-holder/encasing crash, original sentinel and seeded tier |
| Published 0.3.0 | Record error screen or exact secondary crash |
| Exact-head candidate | Rendered original error and screenshot, no secondary crash |
| Healthy candidate | Integrated flat world, nine placed block families and inventory models/tints checked before and after two completed resource reloads, screenshot |

### Stable Create dependency baseline

The supported Minecraft targets stay unchanged. As verified on 13 December 2026,
the latest stable Create releases are 6.0.8 for Forge 1.20.1 and 6.0.10 for
NeoForge 1.21.1. Create's developer documentation maps each release to the Maven
build from the same source commit; a higher Maven build number is not a newer
stable release.

| Target | Stable release | Matching Maven build | Release source |
| --- | --- | --- | --- |
| Forge 1.20.1 / Forge 47.4.16 | [6.0.8](https://github.com/Creators-of-Create/Create/releases/tag/mc1.20.1-6.0.8) | [6.0.8-289](https://wiki.createmod.net/developers/depend-on-create/forge-1.20.1) | `1a1a9a2819b4f89f78caec41b55ed8cb222fa24b` |
| NeoForge 1.21.1 / NeoForge 21.1.228 | [6.0.10](https://github.com/Creators-of-Create/Create/releases/tag/mc1.21.1-6.0.10) | [6.0.10-280](https://wiki.createmod.net/developers/depend-on-create/neoforge-1.21.1) | `ac0c444d9828da3453ae8cc65338e8de063286fb` |

Both targets use the documented slim Maven artifact and explicit companion
dependencies. Forge uses Ponder 1.0.91, Flywheel 1.0.5, Registrate MC1.20-1.3.3
and MixinExtras 0.4.1. NeoForge uses Ponder 1.0.82+mc1.21.1, Flywheel 1.0.6
and Registrate MC1.21-1.3.0+67. These versions match the stable release JARs'
embedded dependency metadata.

The five graphical cases use the actual published NeoForge 6.0.10 release JAR,
whose SHA-256 is
`ef87fe5709f1ba1f5b8bb20a2925b5afb4669e178fd6d8bf10c167759eefe37a`.
The local and protected central harnesses verify its pinned SHA-512 before use
and record its SHA-256 in each case's result. Its embedded companions were
checked directly against the downloaded binary:

| Embedded dependency | Exact version | SHA-256 |
| --- | --- | --- |
| Registrate | `MC1.21-1.3.0+67` | `510f4041c41739f1d8ea8850ab8364d3e3a5fada8529beed5d9f479e2523db52` |
| Flywheel NeoForge 1.21.1 | `1.0.6` | `31dda15c205eb596d3b3449ef03f6af7363a6cd35b3da4bfe916b304f9e5337e` |
| Ponder NeoForge | `1.0.82+mc1.21.1` | `0cf4611ad853042b689ac386184c5bbe02950efcffddb49e5f604e82baddb0dc` |

The historical controls and the exact-head candidate/healthy cases therefore
use the same current stable Create dependency. No duplicate client launches or
additional 6.0.11 development-build profile are required. A passing run covers
the five listed assertions against released 6.0.10; it does not certify every
Create version accepted by the mod's metadata. Maven and released JARs share
the documented source revision but have distinct packaging and hashes.

Published [FTB Continuum 2 1.0.4](https://api.feed-the-beast.com/v1/modpacks/public/modpack/136/100677),
[ATM10 8.7](https://www.curseforge.com/minecraft/modpacks/all-the-mods-10/files/10130060)
and [Craftoria 1.37.0](https://www.curseforge.com/minecraft/modpacks/craftoria/files/8874369)
all ship released NeoForge Create 6.0.10. FTB and ATM10 use NeoForge 21.1.268;
Craftoria uses 21.1.249, while this isolated client harness uses 21.1.228.
[ATM9 1.1.1](https://www.curseforge.com/minecraft/modpacks/all-the-mods-9/files/7097953)
ships Forge Create 6.0.6 on Forge 47.4.0, so the baseline Create 6.0.8 tests do not
certify ATM9 compatibility. These observed pack dependencies guide separate pack
acceptance; the isolated tests do not establish full-pack compatibility, and no
pack smoke acceptance is claimed for this candidate.

Installation and each launch are bounded. Unrelated setup errors, absent historical reproduction, missing frames/screenshots or incomplete reload observations fail the gate. Healthy reloads call Minecraft's real `reloadResourcePacks()` (the same path as F3+T). Test-only mods are built under `build/client-acceptance`, not `build/libs`, and never ship in the main JAR.

To run locally on Linux with JDK 21, Xvfb, xauth, xdotool, ImageMagick and software OpenGL/OpenAL installed:

~~~sh
python3 -m venv /tmp/ct-acceptance-venv
/tmp/ct-acceptance-venv/bin/pip install -r tools/client_acceptance_requirements.txt
./gradlew :neoforge-1.21.1:clientAcceptanceArtifacts
version="$(sed -n 's/^mod_version=//p' gradle.properties | tr -d '\r')"
xvfb-run -a -s '-screen 0 1440x900x24' /tmp/ct-acceptance-venv/bin/python \
  tools/client_acceptance.py --head "$(git rev-parse HEAD)" \
  --candidate "neoforge-1.21.1/build/libs/create-tiers-neoforge-1.21.1-$version.jar" \
  --fixture neoforge-1.21.1/build/client-acceptance/ct-acceptance-fixture.jar \
  --observer neoforge-1.21.1/build/client-acceptance/ct-acceptance-observer.jar \
  --installation "$(mktemp -d)/launcher" --evidence build/client-acceptance
~~~

Use fresh evidence and installation paths for each run. Results record exact commit, versions, artifact SHA-256 values, rendered error text, reload assertions, screenshots and failure classifications. CI uploads these results, process logs and crash reports, not world saves or the launcher installation.

## Root commands

On Linux/macOS:

~~~sh
./gradlew harnessTest
./gradlew testAllTargets
./gradlew buildAllTargets
./gradlew gameTestAllTargets
./gradlew verify
~~~

On on-prem-1 Windows, run Gradle with JDK 21 (Forge compilation still uses its
Java 17 toolchain):

~~~powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
.\gradlew.bat harnessTest
.\gradlew.bat testAllTargets
.\gradlew.bat buildAllTargets
py -3 tools\runtime_verification.py --target forge-1.20.1
py -3 tools\runtime_verification.py --target neoforge-1.21.1
~~~

The direct loader commands remain available:

~~~powershell
.\gradlew.bat :forge-1.20.1:runGameTestServer
.\gradlew.bat :neoforge-1.21.1:runGameTestServer
~~~

## CI

pr-tests.yml runs the harness self-tests first, then both loader JVM tests and
builds. runtime-tests.yml runs a two-cell fail-fast:false matrix, preserves
logs/evidence on failures, writes exact-head receipts on success, and finishes
with Required runtime verification. release.yml is version-driven: pushes that touch
gradle.properties first compare mod_version with the previous main revision, and only an
actual version bump may reuse the same core/runtime gates before packaging and publishing
to CurseForge and GitHub Releases.

The merge rule is simple: Required core verification and Required runtime
verification must both be green for the exact final PR head. A green result from
an older commit is not acceptable evidence.


### Create-native transformation tier preservation

Runtime GameTests cover ordinary attached tiers across Create transformations that replace block-entity types:

- tier-upgraded vanilla shaft -> belt pulley -> the same vanilla shaft identity;
- tier-upgraded vanilla shaft -> steam powered shaft -> vanilla shaft;
- tier-upgraded vanilla shaft/cogwheel -> standard Create encasing -> the same vanilla decased identity.

Belt pulleys persist the exact source block ID in block-entity NBT. The intrinsic-shaft
belt regression explicitly serializes a pulley block entity, recreates it from that
NBT, emulates legacy saved data that duplicated the intrinsic tier as an attached
tier, clears that legacy attached copy, and then tears the belt down. The pulley must
remain effectively tiered from source provenance and restore the original intrinsic
tiered shaft identity.

The native relay family also verifies that generated clutch, gearshift, chain-drive, adjustable chain gearshift, and rotation-speed-controller variants are both axe- and pickaxe-mineable, matching Create's `axeOrPickaxe()` registrations.

Progression-bypass GameTests start from **untiered** vanilla shafts and verify that neither a belt pulley nor a powered shaft can acquire a tier merely because the state has no item form. Teardown/recovery must return an untiered vanilla shaft. Forged-NBT regressions also verify that unrelated kinetic block entities cannot borrow a registered or intrinsic shaft through `CreateTiersReplacementSourceBlock`, with or without an attached-tier key.

Interaction-path GameTests execute Create's real helpers on both loaders. They verify that recipe-produced upgraded shafts retain their tier through normal shaft-extension `PlacementOffset` placement and direct shaft-on-Steam-Engine placement. They also exercise both registered upgraded and intrinsic tiered shaft items on an existing middle belt, then wrench the resulting pulley back to `MIDDLE` and assert that runtime state **and persisted NBT** contain no stale tier/source provenance while the correct shaft item is returned.

Client-side JVM tests execute the numeric Rotation Speed Controller input validation directly at positive/negative tier limits and invalid values. Loader-specific model tests transform real `BakedQuad` instances through `TierUpgradeTintedItemModel`, asserting that attached-tier tinting uses reserved internal channels while pre-existing addon channels retain their original provider behavior. The healthy native NeoForge fixture installs addon providers at both registration priorities and checks ordinary channels, tier channels and both gearbox item aliases after initial loading and two resource reloads.


### Creative-tab upgrade entries

The Create Tiers creative tab exposes every registered `registerTierUpgrade(item, tier)` pair as a real tier-upgraded item stack using the same item data path as recipe outputs. Runtime GameTests verify the startup fixture's registered `create:shaft` upgrade appears with the expected tier.

Generated encased shaft, encased cogwheel, and encased large-cogwheel items are intentionally omitted from the mod creative tab. Resource-contract coverage prevents those generated encased item lists from being reintroduced there.


### Belt pulley lifecycle refunds

Runtime GameTests cover both registered-upgraded vanilla shafts and intrinsic tiered shafts through the remaining Create belt lifecycle paths:

- direct mining of a pulley must drop the exact source shaft item, not a plain `create:shaft`;
- BeltSlicer shortening must preserve endpoint tier/source provenance and refund the exact source shaft.

These scenarios run on Forge 1.20.1 and NeoForge 1.21.1 and are part of the required exact-head runtime evidence.

### Paid identity and resource semantics

The required scenario catalog also covers schematic payment and safe tier data, transformed source-item drops/re-placement, gearbox aliases on every axis, belt extension in both endpoint directions, merge, successful split and failed split. Each case emits its own pass marker only after the assertions complete; both loader receipts must include all seven markers.

Focused JVM tests cover effective source-texture metadata (including replacement PNG precedence, duplicate pack IDs, the kinetic source directory and reload), inherited geometry and texture-alias tint roles, saved generated-pack ordering and integer-capacity boundaries. The resource-order policy changes only this mod's generated defaults and preserves authored pack ordering. Runtime visual parity and the complete FTB/ATM/Craftoria profiles still require their own pack acceptance; unit/source conformance is not a screenshot comparison.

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
`ServerPlayerGameMode.destroyBlock`, requires exactly one shaft item with the
same attached tier, and places the dropped item again. A nonblank world screenshot,
all seven raw assertions, exact input hashes and a clean candidate exit are required.
The observer itself is reobfuscated, has no dependency on compiled product classes,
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

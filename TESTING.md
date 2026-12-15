# Create Tiers verification

Create Tiers uses layered verification. Cheap contract checks fail first; Minecraft
boots are reserved for behavior that cannot be certified by source or JVM tests.
A pull request is mergeable only when the complete verification contract has
passed for its exact final head through central Jenkins; see [CI status](#ci-status).

## Layers

| Layer | What it proves | What it does not prove |
| --- | --- | --- |
| Harness contracts | Supported targets, CI matrix generation, runtime scenario-evidence parsing, and exact-head receipt validation | Minecraft behavior itself |
| JVM tests | Loader-independent tier policy and selected model/data tests on both targets, plus loader-owned API/resource/KubeJS regressions | Real kinetic graph behavior or complete rendered correctness |
| Forge + NeoForge GameTests | Real Create kinetic propagation, overspeed semantics, stress caps, tier-upgrade/persistence behavior, native relay/control registration, adjustable Create components, and native tiered-shaft belt/steam-engine interoperability | Final rendered pixels, every third-party Create addon |
| Native NeoForge client regression | Actual constructor-error screen, known-bad published binary control, and healthy integrated-world model/tint checks after two reloads | Other loader/pack-specific behavior or pixel-perfect visual parity |
| Production Forge client | Published missing-refmap negative control; exact packaged candidate boot/join, production drop overload, real survival breaking and dropped-item re-placement | Full-pack compatibility or every Forge distribution |
| Release gate | The same core and runtime contract completed for the exact release commit before packaging | Behavior outside the declared contract |

The native client regression uses an independent post-render observer. Protected CI uses the native GPU render target; local legacy tests may use Xvfb.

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

The required native NeoForge stage builds the exact candidate and two isolated test mods using `:neoforge-1.21.1:clientAcceptanceArtifacts`. The fixture seeds one tier through the public API and optionally throws `CT_SENTINEL_CONSTRUCTOR_FAILURE`. An independently packaged observer records the actual NeoForge error row after the frame reaches the display, without relying on fixture events. The required distributed stage captures a nonblank native Windows GPU framebuffer while the client is alive, and validates the renderer and frame digest. X11/Xvfb capture is available only for local diagnostics and historical Linux pipelines; logs alone cannot satisfy either assertion.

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

### Coverage boundaries

The healthy NeoForge observer checks baked-model availability, tier/addon tint
callbacks and completed reloads. Both real client observers also check the actual
upstream partial transform against positive X/Y/Z axes and a fixed block center.
These transform checks require Flywheel's client Mixins on `PoseStack`; ordinary
JUnit does not apply those Mixins. Forge writes `partial-orientation.txt` before
survival success, and NeoForge writes `partial-orientation-after-reload-0/1/2.txt`
before each model/reload success observation. The helper is acceptance-only and
is included in both probe JARs, outside the production artifacts.

Focused JVM tests check directional math, metadata inheritance, model material
roles and pack ordering. NeoForge model tests initialize their own compatibility
factory and tier fixture, then clear the tier registry and partial-model map, so
execution order cannot supply missing test state. These checks do not certify
pixel-perfect animation or a complete FTB/ATM/Craftoria profile.
Production Forge boot/join/survival drops and the seven schematic, transformed-drop,
alias and belt-editing cases are required parts of the current central contract.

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

`verify` aggregates the harness, both loader builds (including their JVM tests)
and direct GameTest tasks. It does not launch the graphical client harness or
write and validate the exact-head runtime receipts. Use the runtime wrapper
commands and native-client procedure above when reproducing the full central
contract; an aggregate Gradle success alone is partial evidence.

## CI status

The central owner-PR route reports one combined GitHub status,
`jenkins/create-tiers/pr-<number>`. Canonical main reports
`jenkins/create-tiers`. The combined result is posted after the protected
artifact broker checks the current source revision and uploads and reads back
the numbered build evidence. Separate Jenkins stages named
`Required core verification`, `Required native Forge production verification`,
`Required native NeoForge client verification` and `Required runtime verification` are internal stages, not additional
GitHub status contexts.

The internal contract runs source/central-control validation, the Python harness
and reviewed matrix, both loader JVM/build targets, packaged Forge boot/drop acceptance, the graphical
NeoForge regression, and both loader GameTests with all 44 exact-head scenario receipts. Canonical main
also runs `Exact verified release bundle` once its central packaging dependency
is deployed. A green stage, an old commit's success, or a skipped native stage
does not satisfy the combined contract for the current candidate.

Central Jenkins is the only configured build and acceptance route. The
legacy GitHub Actions workflows have been removed; their historical check
results are not acceptance for a new revision. Repository Actions must remain
disabled. Publisher activation is a separate protected operation and requires
an independently verified, unchanged-version cleaned main baseline.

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

The required scenario catalog also covers schematic payment and safe tier data, transformed source-item drops/re-placement, gearbox aliases on every axis, belt extension in both endpoint directions, merge, successful split and failed split. Each case emits its own pass marker only after the assertions complete; both loader receipts must include all seven markers. The schematic scenario includes a deployed blueprint and ticking survival cannon with two adjacent chests: ordinary and wrong-tier stock must not satisfy upgraded shafts; the correct tier and gearbox alias must pay exactly; book and clipboard rows must report the same identities and extractable quantities; a mixed belt must wait for full payment, preserve all paid pulleys through flight serialization, and drop the same sources after placement. Incomplete or incompatible tiered belt plans are rejected before payment. The marker remains unchanged and is emitted only after the live cannon assertions finish.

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

## Central Jenkins operations and cutover

### Jobs and activation prerequisites

| Source | Canonical Jenkins job | GitHub status |
| --- | --- | --- |
| Reviewed owner PR | `UpperMoon0-main/Create-Tiers-owner-pr` | `jenkins/create-tiers/pr-<number>` |
| Canonical main | `UpperMoon0-main/Create-Tiers/main` | `jenkins/create-tiers` |

Owner-PR orchestration comes from the deployed central
[NsTut-CICD project contract](https://github.com/UpperMoon0/NsTut-CICD/tree/main/jenkins/minecraft-mods/create-tiers),
not from a PR-supplied Jenkinsfile. Admission binds canonical repository ID
`1183233144`, the current owner-PR head, a signed delivery and its worker lease.
External fork PRs cannot run on these private workers. Import reviewed changes
into a trusted branch and verify that replacement PR's own revision; its result
does not mark the original fork revision as tested.

The canonical-main migration, incorporated from PR #10 into product PR #5, depends on the bundle/publisher support
in [NsTut-CICD PR #1470](https://github.com/UpperMoon0/NsTut-CICD/pull/1470), plus
the production Forge/identity acceptance in [PR #1482](https://github.com/UpperMoon0/NsTut-CICD/pull/1482)
and the inherited Forge remap validation and exact historical control in
[PR #1490](https://github.com/UpperMoon0/NsTut-CICD/pull/1490).
That support must be reviewed and deployed before the main Jenkinsfile calls
`packageRelease()` and `finishVerification(true)`. These instructions describe
the intended complete contract, not proof that rollout or publisher activation
has already occurred. The old main JVM-only route cannot authorize a release.

### Find and verify the evidence

Use the artifacts of the exact numbered Jenkins build. Workspaces and disposable
Gradle/client installations are cleaned after execution and are not the evidence
store.

| Evidence | Archived path / identity |
| --- | --- |
| Owner-PR production JARs | `forge-1.20.1/build/libs/create-tiers-forge-1.20.1-<version>.jar` and `neoforge-1.21.1/build/libs/create-tiers-neoforge-1.21.1-<version>.jar` |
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
| Canonical-main bundle, after activation | `release-output/create-tiers-forge-1.20.1-<version>.jar`, `release-output/create-tiers-neoforge-1.21.1-<version>.jar`, `release-output/SHA256SUMS` and `release-output/provenance.json` |
| Protected immutable readback | Broker success for the same job/build and its `ci-build.json` repository, source SHA, job/build identity and file hashes |

For an owner PR, compare the build's `SOURCE_SHA` and `PR_NUMBER` with the
current GitHub PR head, and `CONTROL_SHA` with the admitted central revision and
actual central checkout shown in the console. Record the loaded shared-library
revision as well. Require the source checkout to equal `SOURCE_SHA`; a synthetic
merge commit is not exact-head PR evidence. Do not substitute whatever central
`main` points to later for the control revision that actually ran.

For canonical main, compare the source checkout and admission identity with the
bundle's `source_sha`, `control_sha`, `job`, `build`, `version` and
`targets` fields. Verify both JAR hashes and sizes against `provenance.json`
and `SHA256SUMS`, then compare the protected immutable readback to that same
numbered run. The broker independently checks this evidence; a worker-generated
manifest alone does not authorize publishing. Production bytes are reused after
validation rather than rebuilt by the publisher.

### Retry a source failure or recover infrastructure

- **Source, compiler, test or artifact-verifier failure:** fix the same PR and
  push the correction normally. A supported `synchronize` delivery requests
  verification of the new exact head through central admission. Inspect the
  new build and combined status; an earlier passing SHA cannot
  satisfy it. Do not create an empty commit merely to retrigger infrastructure.
- **Queue/capacity delay:** inspect the admitted delivery, queue and allocation
  state. A waiting stage has not failed its tests. Preserve its identity and
  resource budget while normal scheduling/recovery proceeds.
- **Infrastructure or delivery failure with unchanged source:** record the
  signed delivery ID, repository/PR and source SHA, control SHA, Jenkins job/build
  or queue ID, and failure classification. After a route repair, authenticated
  redelivery can re-evaluate a delivery that was previously ignored. An event
  already admitted to a terminal build remains deduplicated: replaying that
  event does not rerun the build. There is no generic same-source owner-PR build
  retry implied by this redelivery path. Ask the central maintainer to identify
  an implemented recovery operation for the specific failure; report a missing
  retry capability explicitly. Do not substitute arbitrary `Build with Parameters`
  values, unsigned events, edited queue/lease records or an empty source commit.
- **Ambiguous trigger timeout:** first reconcile whether the delivery already
  has a queue item or build. Resume/recover that identity before any retrigger,
  so an accepted POST cannot create a duplicate run. If the PR advanced, the
  old delivery cannot be used as current-head evidence.
- **Publication interruption:** preserve the original successful build and
  durable provider receipts. Reconcile which CurseForge files or GitHub assets
  already exist, then resume only missing writes. Do not rebuild, move a
  published tag, overwrite a released version or repeat an ambiguous upload.

The central operator owns dispatch and publisher recovery. Source jobs have no
publisher/status credentials and must not reconstruct signed delivery envelopes
or call provider upload APIs themselves.

### Single-publisher cutover and the next release

1. Deploy the reviewed central owner-PR, canonical-main/bundle and production
   client contracts. Pass owner-PR verification on the final consolidated PR #5
   head, including the product fixes and incorporated PR #10 migration. Require
   the separately identified production-dependency and packaged-runtime evidence.
2. Land that consolidated source without a version bump only after acceptance;
   close PR #10 as incorporated. Require a successful canonical-main build,
   the complete two-JAR bundle and immutable readback. Confirm the signed main
   predecessor/head pair is retained and an unchanged version causes no release.
3. Complete the protected publisher dry run with external writes disabled.
   Keep release versions frozen while reconciling any active or queued legacy
   release and any incomplete provider receipt.
4. Disable Actions for this repository and read back that setting. Remove
   `pr-tests.yml`, `runtime-tests.yml` and `release.yml` in the reviewed
   cleanup change, without changing the version. Verify the Jenkins-only
   cleanup head and canonical main, with zero release writes.
5. Record that exact successful cleaned main revision as the protected
   publisher's `cutover_sha`; activate the central release policy only after
   the old publisher is disabled. Confirm one active release authority and
   that replaying the unchanged baseline cannot publish. Retire obsolete
   repository credentials only after checking for other consumers.
6. For a genuinely intended release, make a new stable, monotonic
   `mod_version` increase in root `gradle.properties`. Move the applicable
   Unreleased notes into exactly one nonempty `## <version>` section in
   `CHANGELOG.md`, matching the version value without a `v` prefix.
   Run the complete contract on that exact main source. The publisher must
   use its already tested Forge and NeoForge JARs; do not replay published
   0.3.0 or create a throwaway release to test automation.
7. Verify both CurseForge file identities and downloaded hashes, the GitHub
   `v<version>` tag's source, both release assets and completed durable
   receipts. CI cutover, publisher activation and a real release are separate
   outcomes; a successful dry run does not claim live publication.

Workflow retirement does not itself authorize a version change, provider
upload or issue closure. Only the verified single-publisher policy may
publish the exact tested canonical-main bundle for a subsequent version increase.

### CurseForge project description and license

The canonical description source is the lowercase repository file
`curseforge.md`. Description synchronization is separate from JAR publication:
after the reviewed `create-tiers` enrollment is deployed, the protected central
service reads that file from exact canonical `main`, validates repository ID
`1183233144` and CurseForge project `1487875`, and skips an unchanged content
digest. A documentation-only main change can update the description without a
mod-version bump. PR content is not a provider description source.

Create Tiers enrollment must be present in all three central boundaries:
`mod-releases.json`, `curseforge_description_sync.py`'s approved source map,
and the dispatch description-source route. Until that reviewed enrollment is
deployed and verified, the file's existence does not imply automatic updates.
The retained Cloud description timer is the sole writer, with a five-minute
fallback; do not start a second controller-side writer.

For an accepted update, inspect the service result and
`/opt/nstut-jenkins/curseforge-descriptions/create-tiers.json`.
Its `identity` must identify the approved repository/project/path, and its
`digest` must equal the UTF-8 file's SHA-256. `source_sha` records the commit
used for the last accepted write; when identical description bytes exist on a
newer main commit, an unchanged result need not rewrite that stored SHA.
Check the visible project description too before declaring provider readback
complete. A superseded-source result or failed provider response is not success.

This route updates Markdown description text only. It does not update
CurseForge's separate **License** field/tab. Repository `LICENSE`, packaged
license text, the description's MIT paragraph, and the provider's selected
license must agree, but the provider license is a separate owner-admin change.

### Schematic payment failure and addon allocation

The shared survival cannon scenario additionally exercises overlapping addon consume/damage predicates in both requirement orders, checks book and clipboard allocation, rejects an underfunded shot without mutation, and verifies rollback when simulated extraction succeeds but real extraction fails. It round-trips a paid belt while its destination is unloaded, resumes placement at the original loaded target, and changes a second paid flight's destination to bedrock before arrival. The failed flight must leave the destination intact and recover the actual extracted shaft/connector identities once. Tiered belt replacement over pre-existing block entities and belt-specific durability costs are explicitly refused before payment because they cannot be safely rolled back as physical belt escrow. Ordinary Create shots retain consume/damage support.

### Bounded allocation and cannon removal recovery

The same native survival scenario now checks the reviewer's 32 nearly worn tool / 17 consume / 34 durability-use case (one interchangeable group, exact partial maximum of 49, bounded search work), then proves a sufficient 34-tool inventory prints with the same material checklist. It also checks an over-budget input fails closed. Paid belt removal tests exercise both an unloaded pending flight and an already refused refund, including actual canceled entity spawns, refused inventory rollback insertion, breaking/replacing the cannon, compressed SavedData save/reload, and replacement of the cannon at the same position before recovery. Exact original receipts are delivered once, and a second save/reload cannot replay them. Detached partial construction remains pending until rollback is possible. The work budget is deterministic and exhausted allocation is explicitly reported by both the checklist and cannon; it is not treated as ordinary missing stock.

### Deferred rollback ownership and checklist preparation

The survival schematic scenario now constructs the native MaterialChecklist with 50,000 freshly created arbitrary addon predicates, checking warning-only book/clipboard output and bounded preparation. It also checks 50,000 equivalent ordinary requirements aggregate into one row, and strict metadata variants remain separate. Known predicates use indexed semantic identities; the shared work budget includes preparation, and distinct output is limited by the native written-book page capacity.

A fully paid native cannon flight is partially staged with the production segment primitive, then a second write is refused by an existing block entity. The original staged pulley is serialized/recreated through block-entity NBT; breaking the cannon defers rollback into dimension SavedData. The owned case restores before a deliberately denied refund and proves the restored journal survives reload. Separate cases replace the staged segment with a same-state unrelated connected belt, remove it to its original air state, or replace it with stone. Recovery must leave external blocks intact, issue no additional refund, and retain a persistent conflict record across reload. A conflict is quarantined in createtiers_schematic_recovery's Conflicts list with its position, reason and original receipts; it requires operator reconciliation rather than automatic deletion or payout. Ownership is saved only with the actual staged block entity, not in schematic-safe data.

### Staged belt lifecycle

The same native survival scenario now stages two paid pulley block entities, rejects the following segment, round-trips both leases, and detaches the failed flight. The fixture temporarily substitutes an unloaded coordinate for the second serialized recovery position to exercise the real rollback WAIT branch while leaving the native test chunk ticking; this is fault injection, not a real chunk unload/reload test. Eight ordinary server ticks must preserve both leases, zero belt length, the pending escrow and exact drop counts. Restoring the actual journal coordinate permits rollback, followed by a deliberately denied refund, compressed save/reload and exactly-once full repayment. Committed complete belts must still have their native length and no lease after subsequent normal ticks. Both loaders use the same assertions.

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

## Persisted dedicated-world and modpack acceptance

The opt-in world-acceptance source set is separate from the production mod and
ordinary GameTest source set. Its server/client fixtures are loaded only when
the local development launch receives the acceptance directory property. The
abrupt-process-exit probe lives in that fixture, not in a published JAR.
Every run uses a newly created disposable world; never supply a live server
directory. Read the Minecraft EULA before passing the explicit acceptance flag.
Use the pinned Gradle distribution and loader-appropriate Java toolchains.

### Additional checks in the existing cases

The two healthy client observers open Create's native value board on an ordinary
motor and rotation speed controller. They use the signed editor on the upgraded
pair, reject 1025 RPM, preserve pending edits across resize and confirm 16
submitted values on the integrated server. The observer supplies the hit and
key events programmatically. It writes `observations/signed-rpm.txt` only
after the real packet round trips. This covers the actual screens and network
handler, without measuring physical mouse or keyboard input.

The native cannon GameTest logs `CT_SPARSE_DISCOVERY` for a virtual inventory
of 131072 slots with one extractable stack in its last slot. It checks exact
read and simulation counts, duplicate handler references and zero consumption.
The heap delta samples the whole JVM and can include garbage collection.
Treat it as diagnostic data. The counted operations enforce the work bound.

The `benchmark` case places 256 shafts in four chunks at each registry size.
It waits for actual eviction, forces the chunks again and compares both active
and saved tier identities, including 64 ordinary controls. Compare the two
`CT_WORLD_BULK_BENCHMARK` records alongside the median lookup times. The two
placement samples include JVM warmup effects and have no timing threshold.

The `network` case moves the limiting tier to the receiver and unloads it.
Adding and removing an ordinary shaft must preserve the cap on the live source.
The fixture removes the generator while the receiver remains unloaded. A third
boot loads the receiver first and checks for zero capacity before loading the source chunk. Two native millstones then process wheat into flour at 64 and 512 RPM.
The `clean` recovery boot uses a spawned bearing contraption, sets its final
position and angle, and disassembles it through the bearing. It checks rotated
powered shaft recovery, exactly one paid shaft at an obstruction and zero
items with block drops disabled. The pose is deterministic within one tick.

Plan the required persisted-world matrix without launching:

```sh
python3 tools/world_acceptance.py --target forge-1.20.1 --output build/world-plan --matrix
```

Run the entire matrix independently on both targets:

```sh
python3 tools/world_acceptance.py --target forge-1.20.1 --output build/world-forge --accept-eula
python3 tools/world_acceptance.py --target neoforge-1.21.1 --output build/world-neo --accept-eula
```

There are 28 cases per loader: three-stage authorization migration, physical
network unload/restart, clean journal checkpoint/restart, frozen registry
benchmark, and six paid-operation crash boundaries under four save orderings.
The `staging-all` and `escrow-publication-all` cases include a third boot per
loader. Preserve the first hard-stop world, acknowledge its original
transaction on the second boot, then reopen the stale chunks and SavedData
with the durable acknowledgement journal. Require the original paid flight or
pending refund to exist before acknowledgement, verify the tombstone on the
third boot, and assert no inventory, placement or refund-entity mutation.
The clean recovery case exercises the real escrow list/inspect/acknowledge
commands, wrong fingerprint and permission rejection, and sibling isolation.
To reproduce a single crash case, append
`--family crash --boundary extraction --save all`; to reproduce the network
case, use `--family network`. Other boundary and save-order names are shown by
`--help`.

For distributed execution, give each isolated executor a unique output directory
and the same exact checkout, using zero-based shard indexes:
```sh
python3 tools/world_acceptance.py --target forge-1.20.1 --output build/world-forge-0 --shard-index 0 --shard-count 4 --accept-eula
```
Run indexes 0–3 for each loader, or choose the shard count from available worker
capacity. All phases of a crash/restart case (including a third acknowledgement
replay boot where required) stay in the same shard. Each shard uses a separate
checkout/build directory; Gradle task outputs must not be mutated concurrently
by different shards. Preserve each shard's result.json and each case's
.ct-acceptance nonce and evidence directory (logs, phase JSON and startup
scripts); world saves themselves are not required for receipt aggregation.
On the aggregation worker, validate the complete matrix against the exact SHA:
```sh
python3 tools/world_acceptance.py --merge-results build/world-*/result.json --revision "$(git rev-parse HEAD)" --output build/world-merged.json
```
The merge rejects missing/duplicate cases, stale revisions, invalid phase
order, wrong crash exits, mismatched recovery transaction IDs and changed
evidence hashes. The reviewed central contract must use its own pinned copy
of this validator rather than trusting an application-supplied merge result.

A phase marker alone is not sufficient: the runner requires the
expected actual child exit and validates the persisted recovery phase before
writing a passing result. Preserve each output's result.json and evidence
directory, including logs, hashes and startup profile. A hung native shutdown
is a failed case, even if its in-world assertions already emitted a pass marker.

For dedicated matching/reconnecting and mismatched-registry clients, execute
the independent handshake runner on a Linux worker using local Xvfb for
non-graphical protocol assertions:

```sh
python3 tools/handshake_acceptance.py --target forge-1.20.1 --output build/handshake-forge --xvfb --accept-eula
python3 tools/handshake_acceptance.py --target neoforge-1.21.1 --output build/handshake-neo --xvfb --accept-eula
```

The server and clients use isolated loopback launches and matching code
checkouts; the negative client deliberately omits a registered tier. A
generic connection error is not a registry-mismatch result. The client closes
the network connection before returning to the title screen. Both server joins
must be distinct and a duplicate-login kick fails verification. The handshake
runner is additional to, not a replacement for, the packaged client and
native production artifact acceptance described earlier.

To test an installed modpack, create a profile lock with
`python3 tools/profile_acceptance.py lock --help` using the actual pack name,
pack/loader versions and relative candidate/Create JAR paths. Verify it with
the `verify` subcommand and run `smoke` with a fresh output directory and
the profile's actual local server launcher command after the arguments.
For the four catalog profiles use `tools/pack_matrix.py matrix`, then
`seal`, `verify` and `run` with the same reviewed base lock. Include both
native loader argument files when staging a cross-platform run. A Windows-only
installation can seal just `win_args.txt`. The smoke runner sets a fresh
CT_PROFILE_RELOAD_NONCE for the child process, enabling the level-4 console
command ct_profile_reload only for that launch. Its success marker is emitted
after the server reload future completes. Scripted runs also check both live
shaft authorizations, the low-tier recipe and absence of the high-tier fallback.
A successful run
must produce the world registry manifest. When KubeJS is present the smoke
test also requires the two scripted shaft block and item IDs and the successful
upgrade registration marker.

The smoke runner verifies file hashes and metadata, copies locked inputs,
boots a disposable server, requires completion of a real datapack reload,
and shuts down. Exact installed profiles and their receipts are required
before claiming compatibility; the existence of a lock or a smoke runner
does not establish support for FTB, ATM, Craftoria or other pack releases.
Report the precise tested loader/Create build and profile hash.

## Sharded CI and native Windows graphics

The shared CI-only contract from [NsTut-CICD #1510](https://github.com/UpperMoon0/NsTut-CICD/pull/1510)
and [Create-Tiers #33](https://github.com/UpperMoon0/Create-Tiers/pull/33) is
already merged and integrated into [0.3.2 #32](https://github.com/UpperMoon0/Create-Tiers/pull/32).
Central control revision `9fa31f08b48a5ba1c66c18ba02a9ddbcc0018257` was deployed;
that source activation is not a successful native acceptance receipt. Qualify
each exact candidate with the admitted reviewed control revision and numbered
Jenkins result. A newer central evidence contract must be deployed before
running a candidate whose required phase roster it changes. The CI-only merge
did not publish a new mod release.

- Linux: exact source/matrix setup, two independent loader JVM/build/native
  GameTest lanes, shared runtime preparation and capacity-based world shards
  for the extended (0.3.2+) fixture roster, networking/handshake verification
  and final receipt aggregation.
- Windows: only the two platform-specific client preparations and seven
  independent graphical cases, using the existing interactive graphics/GPU
  capability selector. Use the Linux-built production JAR and test-only
  observers; never rebuild the candidate on the graphics runner. Prepare and
  seal the real launcher installation and its Python dependencies once per
  loader, then verify those exact bytes on every consumer.
- The native GPU harness captures the actual Minecraft render target from
  its render thread on the private CI desktop, verifies the GPU context and
  frame digest/nonblank image, and stops only its own processes. No silent
  software-rendering fallback. The older Xvfb route is retained for local
  diagnostics and historical release sources.
- All required parallel groups use the fleet-wide fail-fast contract. The
  first required failure aborts siblings and prevents dependent work and
  release packaging. Preparation executors are released before fan-out.

The 0.3.1 baseline retains its complete historical acceptance; extended
0.3.2+ candidates require the world, handshake, visual, escrow command and
acknowledgement replay witnesses. This does not implement cross-commit PR/main
task reuse or artifact promotion (KAN-576).


The native GameTest startup fixture includes a specialized attached-only tier,
a shaft-only tier, a cogwheel-only tier, and a gearbox/control-only tier.
The tier-upgrade recipe round-trip verifies actual block/item registry presence,
dependent powered/girder and vertical gearbox variants, absent disabled IDs,
and attached-only item identity independently on both loaders.


## Optional prepared runtime and addon acceptance

The persisted-world runner accepts `--reuse-runtime` to perform one Gradle
server launch per shard and reuse its exact executable, JVM arguments,
loader environment and snapshotted argument files in subsequent isolated
case directories. Every recovery launch still requires a real native exit
and independently checked receipt. Omit the option to use the original
Gradle launch per phase. Example:

```sh
python3 tools/world_acceptance.py --target forge-1.20.1 --output build/reuse-clean --family clean --reuse-runtime --accept-eula
```

The independent addon test mod `ct_adapter_fixture` is loaded only by the
native GameTest server; it is not included in either published JAR. Its
42nd native test exercises the explicit addon adapter through real placement,
transformation, source identity, authored loot and rejection of an
undeclared destination. Both loader logs must contain
`CT_ADDON_ACCEPTANCE_PASS:explicit-adapter` in addition to the existing
44 scenario markers. The separate fixture pack descriptors ensure real
Minecraft loot-table loading rather than synthetic drops.

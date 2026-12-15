# NeoForge client and compatibility

[Build and test](../../TESTING.md) Â· [All guides](../README.md)

Run commands from the repository root.

## Renderer migration probes

Use JDK 21 and a graphical desktop. Each command creates a fresh instance in
`neoforge-1.21.1/build/renderer-probe/<mode>/<uuid>`. Test mods stay out of the
release JAR. See [mixin guidance](../addons.md#migrating-renderer-mixins-for-032).

~~~sh
./gradlew :neoforge-1.21.1:runClient -PrendererProbe=legacy
./gradlew :neoforge-1.21.1:runClient -PrendererProbe=flywheel
./gradlew :neoforge-1.21.1:runClient -PrendererProbe=fallback
~~~

The legacy client intentionally crashes. Gradle checks the nonzero exit and
`logs/latest.log` for `ModClient.registerRenderers` and the fixture's
`legacyPartial` injection error with `(0/1) succeeded`. To check a historical
build, put only `build/client-acceptance/ct-acceptance-legacy.jar` from the
NeoForge subproject into that build's clean client mods folder.

The two healthy runs require the requested visualization state, a joined world,
and `healthy-rendered.txt` after two resource reloads. At join and after each
reload the observer checks positive X/Y/Z partial orientation, model centers,
and client speeds on six gearboxes and eighteen output shafts. Each casing axis
has a +16 and a -16 RPM input. These assertions check transforms and kinetic
state. The observer also renders shaft and cogwheel inventory models into a separate
target and checks for highlights near the configured colors in `tints-0.png`
through `tints-2.png`. It does not measure in-world animation frame angles.

### Historical local checks on 0.3.2 and 0.3.3 development builds

On Minecraft 1.21.1, NeoForge 21.1.228, Create 6.0.10-280, Flywheel 1.0.6 and
legacy fixture 1.0, both Create Tiers 0.3.2 (`c4020b7`) and the 0.3.3 development
build failed as expected during renderer registration before world join.
The 0.3.3 development build passed both healthy modes with fixture and observer
1.0. The failure reproduction uses a minimal addon with the reported redirect.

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
The verification harnesses verify its pinned SHA-512 before use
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
alias and belt-editing cases are required parts of the current test suite.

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

## Machine part checks

Run each mode separately with a graphical desktop.

```sh
./gradlew :neoforge-1.21.1:runClient -PrendererProbe=flywheel
./gradlew :neoforge-1.21.1:runClient -PrendererProbe=fallback
```

The disposable client loads [the startup fixture](../../common/src/clientAcceptance/parts.js),
checks legacy argument order, observes moving models on placed machines, and
checks casing and item sprites. Repeat with your own pack to assess artistic
fit and compatibility with additional renderers.

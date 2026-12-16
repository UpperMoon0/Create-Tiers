# Create Tiers verification

Create Tiers uses layered verification. Cheap contract checks fail first; Minecraft
boots are reserved for behavior that cannot be certified by source or JVM tests.
A pull request is mergeable only when the complete verification contract has
passed for its exact final head; see [CI status](#ci-status).

## Verification guides

- [Runtime scenarios and transformations](docs/testing/runtime.md)
- [Forge production checks](docs/testing/forge.md)
- [NeoForge client and compatibility](docs/testing/neoforge.md)
- [Dedicated worlds and modpacks](docs/testing/worlds.md)
- [CI and test evidence](docs/testing/evidence.md)
- [CI setup and shared restart experiment](docs/testing/ci-experiment.md)

## Build and test from the repository root

On Linux/macOS:

~~~sh
./gradlew harnessTest
./gradlew testAllTargets
./gradlew buildAllTargets
./gradlew gameTestAllTargets
./gradlew verify
~~~

On Windows, run Gradle with JDK 21 (Forge compilation still uses its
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
commands and linked client guides when reproducing the full
test suite; an aggregate Gradle success alone is partial evidence.

## CI status

Compare the revision in each test report with `git rev-parse HEAD`. Run the
commands above from a clean checkout. Record the loader, Create version and
test results for that revision. Report any skipped graphical or dedicated-server
checks separately.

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

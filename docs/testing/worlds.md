# Dedicated worlds and modpacks

[Build and test](../../TESTING.md) · [All guides](../README.md)

Run commands from the repository root.

## Persisted dedicated-world and modpack acceptance

The opt-in world-acceptance source set is separate from the production mod and
ordinary GameTest source set. Its server/client fixtures are loaded only when
the local development launch receives the acceptance directory property. The
abrupt-process-exit probe lives in that fixture, not in a published JAR.
Every run uses a newly created disposable world; never supply a live server
directory. Read the Minecraft EULA before passing the explicit acceptance flag.
Use the pinned Gradle distribution and loader-appropriate Java toolchains.

### What the tests cover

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

## Transmission checks

The `mechanical-transmission` GameTest in [runtime verification](runtime.md)
checks a loaded pair, including efficiency, a downstream SU bottleneck and
recovery, redstone, manual trips, immediate cartridge replacement, reverse
drive and zero borrowed capacity in offline snapshots.

[TransmissionBoundaryChecks](../../common/src/main/java/com/createtiers/gametest/TransmissionBoundaryChecks.java)
then pauses only the clutch ticker or both block entity tickers for two ticks.
The level and receiving shaft keep ticking. The test requires zero input draw,
zero output capacity and stopped rotation, then checks that restoring the tickers
and demand brings back 128 RPM and 512 SU. It also pauses both halves with a
spinning shaft at zero demand. The shaft must stop and resume without drawing SU.
This deterministic check leaves the chunks loaded and their tickets unchanged.

The [client probe](forge.md#machine-part-checks)
prints `CT_TRANSMISSION_PONDER_PASS` after checking automatic cartridge scenes
and the flipped mount. Test the actual simulation boundary separately below.

### Dedicated transmission restart regression

Run both commands from the repository root with fresh output directories.
Pass the acceptance flag only if you accept the Minecraft EULA.

```sh
python3 tools/transmission_restart.py --target forge-1.20.1 --output build/restart-forge --accept-eula
python3 tools/transmission_restart.py --target neoforge-1.21.1 --output build/restart-neo --accept-eula
```

Each run starts three separate dedicated server processes using the same disposable
world and the [mill reducer startup script](../../examples/kubejs/transmission.js).
Eight assemblies cover forward and reverse drive, a bare shaft and a simulated
4 SU per RPM load, and either one or both halves beyond block-ticking range.
The first process saves the running assemblies. The second starts with a
temporary region ticket that keeps the receiving shafts ticking while the
drive chunk stays loaded at `FULL`. It checks for zero speed, capacity and
billing for 40 ticks on a two-shaft line, then saves again without waking the drive.
The third boot repeats the stopped checks before restoring ticking and checking
speed and input draw.
The load is reapplied after reconnection because a bare shaft has no intrinsic
stress cost. Look for `CT_RESTART` in each phase log under
`transmission/evidence/`. The manual check below also covers player movement
and the goggle display.

### Manual simulation-distance and restart check

Run separately on each loader in a disposable dedicated world. Install the
[mill reducer](../../examples/kubejs/transmission.js) on both sides. Set view
distance above simulation distance, stay clear of spawn and forced chunks,
and use one player so another ticket cannot keep the assembly ticking.

1. Drive a clutch and cartridge at 64 RPM with a load of 4 SU per RPM.
   Verify 32 RPM at the load and 160 SU of input draw with goggles.
2. Place the clutch and cartridge across a chunk edge. Move toward the load
   until the clutch is loaded outside block-ticking range while the cartridge
   and load still tick. Verify the load stops and input billing clears.
   Repeat with the drive reversed so the cartridge is the half outside range.
   Driving the cartridge at 32 RPM should give 64 RPM and 320 SU of input
   draw with the same load before the interruption.
3. Place both halves together just outside the load’s chunk. Move until both
   halves are loaded outside block-ticking range while the adjacent load
   still ticks. Confirm the load stops and no borrowed SU remains available.
4. Repeat both boundary cases with just a shaft on the output, drawing 0 SU.
   Confirm it spins at 32 RPM in forward drive before crossing the boundary,
   then stops at **0 RPM** while the shaft still ticks. A zero SU reading
   alone cannot establish that rotation stopped.
5. Return to ticking range after each case. Verify the original speed and
   draw resume once, without duplicate billing. Repeat after saving and
   restarting with only the load in ticking range. It must stay stopped
   until the pair and its source are active again.

Record the build, chunk positions, server-side ticking status for each half,
observed RPM and SU, and restart results. Seeing a chunk on screen alone
does not establish that its block entities are ticking.

## Run the restart matrix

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
case, use `--family network`. The network test starts with both tiered and
untiered shafts, unloads the receivers, adds a 512 SU limit, and reloads the
receivers before the motors. It checks zero offline power and the 512 SU cap
while the limiter remains unloaded. Two additional networks add and remove
fans while their motors are unloaded. The first restart must reflect both
changes in stress before the fan chunks return.

The fourth network boot repeats the chunk loads in reverse order. Check
`CT_WORLD_PRETIER_RETURN` for stable member counts, 32 SU of demand and a
512 SU cap while the limiter is unloaded. After full restoration the test
removes the limiter, verifies the fan contributes exactly once and checks that
a replacement motor at the removed generator's position can supply power.
Both loaders must emit `CT_WORLD_NETWORK_REPEAT_PASS:reverse-order`.

Use `--help` to list the other boundaries and save orders.

## Split the matrix across workers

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
evidence hashes. Run the merge command against the original shard outputs.

A phase marker alone is not sufficient: the runner requires the
expected actual child exit and validates the persisted recovery phase before
writing a passing result. Preserve each output's result.json and evidence
directory, including logs, hashes and startup profile. A hung native shutdown
is a failed case, even if its in-world assertions already emitted a pass marker.

## Check login and reconnects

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
[production artifact checks](forge.md).

## Verify installed packs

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
native test exercises the explicit addon adapter through real placement,
transformation, source identity, authored loot and rejection of an
undeclared destination. Both loader logs must contain
`CT_ADDON_ACCEPTANCE_PASS:explicit-adapter` in addition to all scenario markers
in [the runtime harness](../../tools/runtime_verification.py). The separate fixture pack descriptors ensure real
Minecraft loot-table loading rather than synthetic drops.

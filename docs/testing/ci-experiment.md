# CI setup and persisted-world experiment

Keep the isolated release matrix. A shared stop lets earlier transactions advance, even with distinct inventories, chunk areas and IDs. Use Gradle's normal input tracking and rerun the test tasks. Keep the handshake switch opt-in pending repeated measurements on Jenkins.

## Shared world

The baseline is the reconciled PR at `0afc60b`. The diagnostic runs at `976bccb` add an acceptance-only probe without changing production sources. Each loader runs a separate world for each save mode in each order. Six native factories are spaced eight chunks apart with distinct chests and transactions. After one common pre-save the observer releases one cannon at a time. Automatic saving stays disabled. The final callback applies the selected save operation and halts the JVM with exit 17.

Each cell counts transactions with a later callback **and** changed inventory, placement or drops before the halt. Each column covers four save modes on each of two loaders.

| Requested boundary | Forward | Reverse |
| --- | ---: | ---: |
| Extraction | 8/8 | 0/8 |
| Escrow publication | 8/8 | 8/8 |
| Staging | 8/8 | 8/8 |
| Commit | 0/8 | 0/8 |
| Refund spawn | 8/8 | 8/8 |
| Receipt retirement | 0/8 | 8/8 |

All 96 remained admitted. Extraction reached commit in the forward order. In reverse, receipt retirement reached another refund. A matching snapshot at commit cannot establish equivalent journal recovery. The prototype failed before recovery, so no shared recovery or replay gets credit. The eight-launch proposal is rejected. The measured count of changed snapshots is not a code coverage percentage.

## Isolated baseline

The canonical evidence merger verified all 56 cases and 120 phases, including abrupt exit 17 at each fault, the exact transaction on recovery, quarantine and operator acknowledgement checks, and both stale-world replays on each loader. All 96 starting snapshots matched the corresponding isolated boundary. The table reports summed phase seconds, including initial Gradle setup in the network case. Both loaders ran concurrently.

| Case | JVMs per loader | Forge seconds | NeoForge seconds |
| --- | ---: | ---: | ---: |
| network | 4 | 219.39 | 150.51 |
| migration | 3 | 101.28 | 59.93 |
| escrow-publication-all | 3 | 110.39 | 83.63 |
| staging-all | 3 | 109.15 | 82.34 |
| clean | 2 | 78.11 | 50.40 |
| extraction-none | 2 | 74.94 | 52.16 |
| extraction-chunks | 2 | 77.88 | 55.69 |
| extraction-data | 2 | 81.00 | 54.20 |
| extraction-all | 2 | 82.29 | 57.80 |
| escrow-publication-none | 2 | 74.44 | 57.32 |
| escrow-publication-chunks | 2 | 84.57 | 66.33 |
| escrow-publication-data | 2 | 80.40 | 60.92 |
| staging-none | 2 | 84.38 | 63.38 |
| staging-chunks | 2 | 81.07 | 61.48 |
| staging-data | 2 | 71.73 | 60.78 |
| commit-none | 2 | 60.31 | 64.79 |
| commit-chunks | 2 | 66.27 | 62.27 |
| commit-data | 2 | 65.47 | 60.22 |
| commit-all | 2 | 66.28 | 61.03 |
| refund-spawn-none | 2 | 59.64 | 64.64 |
| refund-spawn-chunks | 2 | 51.82 | 58.86 |
| refund-spawn-data | 2 | 54.90 | 45.98 |
| refund-spawn-all | 2 | 53.82 | 48.88 |
| receipt-retirement-none | 2 | 54.03 | 54.30 |
| receipt-retirement-chunks | 2 | 50.63 | 52.10 |
| receipt-retirement-data | 2 | 48.76 | 51.11 |
| receipt-retirement-all | 2 | 49.48 | 47.86 |
| benchmark | 1 | 29.32 | 28.29 |
| **All passed** | **60** | **2121.75** | **1717.20** |

## Local setup measurements

Windows, JDK 21 running Gradle, Java 17 for Forge and 21 for NeoForge. Concurrent trials shared this machine. These are single observations, with no Jenkins queue or remote transfer timings. The central release pipeline and its evidence checks are unchanged.

### Gradle

Each target gets a fresh local clone, offline dependencies, no build cache and no persistent daemon. Both runs request the real test task with `--rerun` and world fixture compilation. The first XML directory is moved away before the second execution. Class, test name and skipped status must match. A damaged class and then a modified fixture source each force recompilation. No remote cache or cross-loader binary reuse is proposed.

| Loader | Cold project | Warm project | Tests per run | Skipped | Damaged output | Changed source |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| Forge | 99.51 s | 24.03 s | 130 | 0 | 18.69 s | 21.11 s |
| NeoForge | 61.10 s | 41.79 s | 135 | 0 | 22.33 s | 21.27 s |

The warm run in each case executed the tests and reused up-to-date main and fixture compilation. Keep the normal Gradle graph and test reports, separately per target. Treat these numbers as local measurements. Parallel workers can have a different critical path.

### Handshake

Both runs used the same revision within each pair (Forge `7312b37`, NeoForge `f1367fa`). Each used one dedicated server, two complete sessions for the same player, a separate mismatched JVM, and the native loader's registry rejection. Matching and mismatching startup profile hashes were identical between arms. The prepared arm checks the captured argument files, target, source directory and Java executable before relocating the second launch. The capture is private to the run. This does not validate a portable classpath cache.

| Loader | Mismatch via Gradle | Prepared mismatch | Total stock Ã¢â€ â€™ prepared | Peak tree RSS stock Ã¢â€ â€™ prepared |
| --- | ---: | ---: | ---: | ---: |
| Forge | 47.48 s | 38.24 s | 255.30 Ã¢â€ â€™ 239.03 s | 6252 Ã¢â€ â€™ 6079 MiB |
| NeoForge | 47.97 s | 31.62 s | 176.30 Ã¢â€ â€™ 170.88 s | 3989 Ã¢â€ â€™ 3957 MiB |

The two mismatch launches saved 25.59 seconds combined. Matching launch times also varied. Peak memory is sampled resident memory summed across the local process tree every 300 ms, so shared pages may count twice.

### Graphics installation

Each trial used real loader files and a locally created compressed ZIP with a file inventory. The control unpacked once per case. The prototype unpacked once per loader, made the files read-only, copied into fresh writable directories, checked every file and deliberately changed one file and created a second file in every copy. Both case orders required a clean inventory for every new case and an unchanged seed. The probe checks for changed files and manifests. Invalid inputs require a new restore.

| Loader | Cases | Repeated unpack, forward / reverse | Private copies, forward / reverse | Archive bytes avoided per order |
| --- | ---: | ---: | ---: | ---: |
| Forge | 2 | 99.02 / 123.50 s | 156.57 / 182.15 s | 735,205,063 |
| NeoForge | 5 | 332.63 / 148.82 s | 288.61 / 211.91 s | 3,719,473,052 |

This models 4.15 GiB less archive traffic per complete order if a worker would otherwise fetch each archive per case. It excludes archive creation. Disk load varied during the runs. The dedicated Windows graphics agent was unavailable here. No rendered outcome, Jenkins queue time or network transfer was measured. Keep the seven existing graphics processes and their independent evidence. Test fetching the archive once and unpacking it separately per case on the actual worker before adopting extra file copies.

### Negative control and separate checks

For both targets a real `refund-spawn/all` fault saved two shafts. Changing the expected quantity to three caused the next boot to fail with the exact refund snapshot assertion. The unmodified case passed. The separate `transmission-seed`, `transmission-resave` and `transmission-restart` JVMs also passed for each loader. The reconciled checkout used its existing prepared Java command in fresh directories. The dedicated negative runner at `94bee7f` repeated the fault and rejection on each loader with a fresh capture.

### Reproduction

Use fresh directories outside the checkout for every run. Use `--accept-eula` only where already accepted. In the reconciled checkout run `tools/world_acceptance.py` with `--reuse-runtime` for each target. Run the diagnostic and setup commands from the experiment branch. The scripts accept `forge-1.20.1` and `neoforge-1.21.1`.

~~~sh
python tools/group_probe.py --target "$target" --output "$probe" --accept-eula
python tools/refund_negative_probe.py --target "$target" --output "$negative" --accept-eula
python tools/gradle_setup_probe.py "$target" "$gradle_out"
python tools/graphics_setup_probe.py "$target" "$fresh_loader_install" "$copy_out"
python tools/handshake_acceptance.py --target "$target" --output "$control" --accept-eula
python tools/handshake_acceptance.py --target "$target" --output "$prepared" --accept-eula --reuse-client
python tools/compare_restarts.py --baseline "$baseline_sha" --probe "$probe_sha" \
  --isolated "$forge_base" "$neo_base" --grouped "$forge_probe" "$neo_probe" --output "$comparison"
~~~

For the local group probes only, the JVM used `-XX:TieredStopAtLevel=1 -XX:ActiveProcessorCount=4`. Do not compare probe timings against isolated runtime or infer time saved from the number of launches. For the handshake pairs both arms used `-XX:ActiveProcessorCount=4 -Xmx2G`. Gradle setup used four active processors. Gradle was invoked offline. Loader asset downloads were outside the Gradle dependency cache. The group comparison requires complete original logs and transaction-bound receipts. Supply the full Git SHAs recorded by the respective runs.

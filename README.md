# Optimized

A lightweight custom loader plus a performance mod for **Minecraft: Java Edition 26.3** (unobfuscated, Java 25).
The plan, the reasoning for every optimization, and the Stage 1/2 reports are in [`docs/PLAN.md`](docs/PLAN.md).

## Layout

| Path | What |
|---|---|
| `build-logic/` | Gradle plugins: resolve and verify 26.3 from Mojang (`optimized.minecraft`), dev run, launcher profile, `scanHotspots` audit (`optimized.client-run`) |
| `loader/` | The loader: `GameClassLoader`, mod discovery (`optimized.mod.json`), Mixin service, entrypoints |
| `mod/` | The optimization mod: one mixin per optimization, each one can be switched off |
| `installer/` | Windows installer (Go, no dependencies): embeds the launcher bundle and installs it |
| `tools/bench/` | Benchmark scene (datapack) and JFR analysis scripts |

## Requirements

* JDK 25 (Gradle toolchains and the Gradle daemon both use it, see `gradle/gradle-daemon-jvm.properties`)
* Go 1.24+ on PATH, only for building the Windows installer
* Network access to `piston-meta.mojang.com`, `piston-data.mojang.com`, `libraries.minecraft.net`, `resources.download.minecraft.net` and Maven Central

## Build and run

```bash
./gradlew build
```

```bash
./gradlew runClient
```

The dev run uses the `run/` directory (offline player `Dev`). To install into the official launcher (adds the
`optimized-26.3` profile, copies the loader libraries and the mod into the Minecraft directory):

```bash
./gradlew installLauncherProfile
```

Use `-PminecraftDir=<path>` for a non-default Minecraft directory.

The loader finds mods on the classpath (the installed profile ships the mod as a library, so it works whatever
`--gameDir` a launcher passes, e.g. Legacy Launcher's "Subfolders") and in `<game dir>/optimized-mods` (dev run, extra
mods). It never reads the shared `mods` folder, so the game directory can be shared with Fabric or NeoForge.

## Windows installer

```bash
./gradlew windowsZip
```

Produces `build/distributions/Optimized-<version>-windows.zip` with `Optimized-Setup-<version>.exe`, a Russian
`Установка.txt` and `Удалить Optimized.cmd`. The installer is a single console executable (no Java, no admin rights)
for the **official launcher and Legacy Launcher**. It installs into every game directory it finds: `%APPDATA%\.minecraft`
and the `minecraft.gamedir` of Legacy Launcher (`%APPDATA%\.tlauncher\legacy.properties` or
`...\.tlauncher\legacy\Minecraft\tl.properties`); if none is found it asks for a path. In each directory it:

1. copies the launcher bundle (`gradlew launcherBundle`: version JSON with `inheritsFrom`, explicit `javaVersion` and
   `family`, loader and mod libraries), verified by SHA-1, removing files of older versions;
2. downloads vanilla Minecraft (version JSON and client jar, SHA-1 checked) if missing, once for all directories;
3. copies the client jar as `versions/optimized-<mc>/optimized-<mc>.jar` — Legacy Launcher only lists versions that
   have a jar next to the JSON;
4. registers the profile in `launcher_profiles.json` and `launcher_profiles_microsoft_store.json` (whichever exist),
   keeping all other profiles and settings, with a one-time `.optimized-backup` copy.

Options: `-dir <path>` (only this directory), `-offline`, `-yes`, `-uninstall`. The executable is not code-signed, so SmartScreen warns on
first start.

## Settings: optimization strength

In game: **Options → Video Settings → "Optimized: …"**. The screen has a preset ("Режим") and a switch per optimization,
with tooltips. Live features apply immediately (FPS can be compared on the spot), the others after a restart.

| Preset | Meaning |
|---|---|
| `off` | everything off — vanilla behaviour, for comparison |
| `safe` | only optimizations with a picture identical to vanilla |
| `balanced` | plus practically invisible changes |
| `aggressive` (default) | plus noticeable changes for FPS (e.g. hidden entities/block entities are not drawn) |

The same is stored in `<game dir>/config/optimized.properties`:

```properties
preset=aggressive
feature.occlusion_culling=false
```

Feature ids: see `mod/src/main/java/dev/optimized/mod/config/Feature.java`. For bisecting, a single mixin can still be
removed with `mixin.<name>=false` (names relative to `dev.optimized.mod.mixin`).

Debug switches (JVM properties): `-Doptimized.debug.timing=true` (per-phase frame timings and server timings —
neighbour updates, mob AI, whole tick — in the log), `-Doptimized.debug.verifyDrawLists=true` (rebuilds cached chunk
draw lists and compares with vanilla), `-Doptimized.debug.verifyModels=true` (rebuilds parallel-built entity models
the vanilla way and compares the bytes), `-Doptimized.debug.faceCulling=true` (share of terrain quads drawn), `-Doptimized.debug.verifyExplosions=true`
(recomputes cached explosion exposure the vanilla way and compares),
`-Doptimized.debug.culling=true` (occlusion culling statistics). `-Doptimized.modelThreads=<n>` forces the number of
helper threads for parallel model building (default: cores − 3, the feature is skipped below 2).

Threads the mod adds: `Optimized-Models-N` (entity vertex building, only while a frame prepares entities) and
`Optimized-Culling` (occlusion rays; reads only the opacity snapshots recorded by the chunk compiler, never the live
world).

## Benchmark

1. Create a world named `bench` (Creative, commands on), copy `tools/bench/datapack` to `run/saves/bench/datapacks/bench`,
   then in game: `/reload`, `/function bench:setup` (once), `/function bench:camera`.
2. Record with JFR while the camera is fixed, e.g. `jcmd <pid> JFR.start settings=profile duration=60s filename=run.jfr`
   (start the client with `--jfrProfile` so that Minecraft's own `minecraft.ClientFps`/`minecraft.ServerTickTime` events are registered).
3. Server-side scenes: `/function bench:rs_setup` then `bench:rs_cam` (a 48×48 redstone dust grid toggled every
   4 ticks; `bench:rs_stop` stops it) and `/function bench:ai_setup` then `bench:ai_cam` (300 mobs with AI in a pen).
   `/function bench:tnt_setup`, `bench:tnt_go` (600 primed TNT in one spot), `bench:tnt_reset`.
   Run with `-Doptimized.debug.timing=true` and read the `Server timings` / `Explosions this tick` lines.
4. `python3 tools/bench/analyze_jfr.py run.jfr` — FPS, MSPT, allocated bytes per thread, GC, top allocation sites and hot methods.

<div align="center">

<img src="docs/readme/logo.svg" width="96" alt="Forza Optimizer logo">

# Forza Optimizer

A performance mod for Minecraft: Java Edition 26.3, with its own small loader and a Windows installer.

<img src="docs/readme/trailer.gif" width="720" alt="Forza Optimizer trailer">

[Download](https://github.com/nikita-collab-coder/Forza-Optimizer/releases/latest) ·
[What it does](#what-it-does) ·
[Numbers](#numbers) ·
[Install](#install) ·
[Build](#building-from-source) ·
[Contact](#contact)

</div>

## Stack

<p>
<img src="https://img.shields.io/badge/Java_25-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white" alt="Java 25">
<img src="https://img.shields.io/badge/Minecraft_26.3-3C8527?style=for-the-badge&logo=mojangstudios&logoColor=white" alt="Minecraft 26.3">
<img src="https://img.shields.io/badge/Mixin-7B2FBE?style=for-the-badge" alt="Mixin">
<img src="https://img.shields.io/badge/MixinExtras-9D4EDD?style=for-the-badge" alt="MixinExtras">
<img src="https://img.shields.io/badge/ASM-B91C1C?style=for-the-badge" alt="ASM">
<img src="https://img.shields.io/badge/Fabric-DBB68B?style=for-the-badge" alt="Fabric">
<img src="https://img.shields.io/badge/Vulkan-AC162C?style=for-the-badge&logo=vulkan&logoColor=white" alt="Vulkan">
<img src="https://img.shields.io/badge/OpenGL-5586A4?style=for-the-badge&logo=opengl&logoColor=white" alt="OpenGL">
<img src="https://img.shields.io/badge/Gradle-02303A?style=for-the-badge&logo=gradle&logoColor=white" alt="Gradle">
<img src="https://img.shields.io/badge/Go-00ADD8?style=for-the-badge&logo=go&logoColor=white" alt="Go">
<img src="https://img.shields.io/badge/WebView2-0078D4?style=for-the-badge" alt="WebView2">
<img src="https://img.shields.io/badge/JavaScript-F7DF1E?style=for-the-badge&logo=javascript&logoColor=black" alt="JavaScript">
<img src="https://img.shields.io/badge/HTML5-E34F26?style=for-the-badge&logo=html5&logoColor=white" alt="HTML5">
<img src="https://img.shields.io/badge/CSS-663399?style=for-the-badge&logo=css&logoColor=white" alt="CSS">
</p>

The mod is plain Java 25 with Mixin, written against Mojang's own names (26.3 ships unobfuscated). The same jar runs
on our loader or on Fabric. The installer is a Go program with an HTML/JS window in WebView2.

## What it does

Most of the work goes into the client frame and the world tick, plus loading new terrain without hitches.

Rendering
- caches chunk draw lists instead of rebuilding them every frame
- skips terrain faces that point away from the camera
- hides mobs, chests and signs behind walls (ray checks run on their own thread), and particles in hidden parts of the
  world
- skips what fog hides: under water, in lava, in the Nether, with blindness
- skips leaf faces deep inside tree crowns
- builds entity models on spare CPU cores
- draws closed chests and shulker boxes as baked block models
- an optional Nvidium-style terrain path on NVIDIA cards (Vulkan)

Distant terrain (LOD)
- simplified terrain past your render distance, up to 256 chunks
- stored on disk and uploaded to the GPU in small pieces, so it doesn't stutter

World and loading
- more chunk loads in flight at once, light updates processed on a time budget
- network packets with new chunks are handled within a time budget per frame, so flying over new terrain stutters less
- faster redstone, mob AI, explosions, collisions and POI lookups (villagers, portals)
- block entities with nothing to do stop ticking (furnaces, campfires, brewing stands, crafters)
- faster world generation and world loading: the terrain noise and the stronghold search do less work, and the world
  generates exactly as in vanilla
- Save and Quit returns to the menu at once while the world finishes saving in the background

Shaders and zoom
- screen shaders built in: Vivid, Sharpen (contrast-adaptive), Ambient occlusion (from the depth buffer), Cinematic
- your own shaders in the `shaderpacks` folder: the game's post effect format (`post_effect/*.json` + GLSL), switched
  live in Options → Optimizer → Shaders. OptiFine and Iris shader packs don't work: they need a different renderer
- zoom on C like OptiFine: mouse wheel changes the zoom, optional smooth camera, the key can be changed in Controls
- dynamic lights (experimental, off by default): a torch in your hand, dropped glowing items and burning mobs light up
  the blocks around them

Other
- the installer sets ZGC, compact object headers and a heap size based on your RAM, which removes most GC freezes and
  uses less memory
- four presets (Off / Safe / Balanced / Max), and every optimization can be turned off on its own
- settings in game: Options → Optimizer
- English, Ukrainian and Russian
- if Sodium, Lithium, C2ME and similar mods are installed, the overlapping features step aside

## Numbers

Measured against vanilla on the same scenes, with the preset set to Off and then to Max. Values are medians of the
CPU part of a frame, recorded with JFR. Your FPS gain depends on whether your PC is limited by the CPU or the GPU.

| Scene | Vanilla | Forza Optimizer |
|---|---:|---:|
| 200 mobs and 800 block entities in view | 5.1 ms | 3.0 ms |
| Mobs behind a wall | 4.9 ms | 2.9 ms |
| Open terrain | 1.9 ms | 1.0 ms |
| 400 chests and 400 signs in view | 3.4 ms | 2.3 ms |
| Mob AI, 300 mobs, per tick | 3.73 ms | 2.88 ms |
| Six teleports until everything is drawn | 68.3 s | 56.2 s |
| GC pauses while flying over new terrain | up to 47 ms | under 1 ms |

### Compared to OptiFine and Sodium

This is a feature comparison, not a benchmark.

| | Forza Optimizer | OptiFine | Sodium |
|---|:---:|:---:|:---:|
| Runs without Fabric or Forge | yes | yes | no |
| Runs as a Fabric mod | yes | no | yes |
| Installer for the official launcher and Legacy Launcher | yes | official only | no |
| Desktop shortcut and updates from the app | yes | no | no |
| Built-in distant terrain (LOD) | yes | no | separate mod |
| Culls entities behind walls | yes | no | separate mod |
| Redstone, mob AI and explosion optimizations | yes | no | Lithium |
| Faster chunk loading | yes | no | C2ME |
| Sets up the garbage collector and memory | yes | no | no |
| Zoom | yes | yes | separate mod |
| Shaders | screen effects only | yes | Iris |
| Open source | yes | no | yes |

What we don't have: OptiFine/Iris shader packs (shadows, waving plants) and OptiFine's other cosmetic features
(connected textures, custom skies). Dynamic lights are built in as an experimental option.

## The installer

<p>
<img src="docs/readme/installer.png" width="49%" alt="Installer, home page">
<img src="docs/readme/installer-optimization.png" width="49%" alt="Installer, optimization page">
</p>

It finds the game folders of the official launcher and Legacy Launcher (Subfolders mode included). You choose
Standalone (its own launcher profile), Fabric Mod, or both. It downloads Minecraft 26.3 and Fabric Loader if they're
missing and checks them against Mojang's and Fabric's hashes. After installing, it puts a Forza Optimizer shortcut on
the desktop and in the Start menu.

On start it checks this repository's releases. When there's a newer one, it downloads the jar, verifies it (SHA-256,
mod id, version, Minecraft version) and updates every folder that has the mod. Uninstalling leaves your worlds,
settings and regular Minecraft alone.

## Install

1. Download `ForzaOptimizer-<version>-windows.zip` from [Releases](https://github.com/nikita-collab-coder/Forza-Optimizer/releases/latest) and unzip it.
2. Close the Minecraft launcher and run `ForzaOptimizer-Setup-<version>.exe`.
3. Pick a mode and the game folders, then click Install.
4. In the launcher, choose "Forza Optimizer 26.3" or "Forza Optimizer (Fabric) 26.3" and press Play.

You need Windows 10 or 11 and Minecraft: Java Edition 26.3. No admin rights and no separate Java install: the launcher
brings Java 25 for this version. If the window doesn't open, install the Microsoft Edge WebView2 Runtime or run the
installer with `-console`.

Fabric only: put `forza-optimizer-<version>.jar` from the release into `.minecraft/mods` (Fabric Loader 0.20 or newer).

## Building from source

You need JDK 25, Go 1.24+ (only for the installer), and access to Mojang's servers, Maven Central and Fabric Meta.

```bash
./gradlew build
```

```bash
./gradlew runClient
```

```bash
./gradlew windowsZip
```

| Folder | Contents |
|---|---|
| `build-logic/` | Gradle plugins: download and verify 26.3, run the game, build the launcher profile |
| `loader/` | The loader: class loader, mod discovery, Mixin service, entry points |
| `mod/` | The mod: one mixin set per optimization, config and settings screen, LOD, Fabric entry point |
| `installer/` | The Windows installer (Go + WebView2) |
| `docs/readme/` | Images used in this file |

Outputs: `mod/build/libs/optimized-<version>.jar` (also the Fabric mod) and
`build/distributions/ForzaOptimizer-<version>-windows.zip`.

### Releasing

1. Bump `project_version` in `gradle.properties`, for example to `1.0.1`, and run `./gradlew build windowsZip`.
2. Create a release tagged `v1.0.1`. Attach `optimized-1.0.1.jar` renamed to `forza-optimizer-1.0.1.jar`, and the installer zip.
3. Installed copies of the app will offer the update on their next start.

The in-app update only replaces the mod jar. If the loader or the Minecraft version changes, ship a new installer too.
The app refuses a jar built for another Minecraft version and points the player to the release page.

## Contact

Bug reports and ideas: [open an issue](https://github.com/nikita-collab-coder/Forza-Optimizer/issues).
For collaboration, email [nikitafix805@gmail.com](mailto:nikitafix805@gmail.com).

<sub>Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.</sub>

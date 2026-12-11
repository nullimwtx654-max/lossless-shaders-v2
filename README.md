# Lossless Shaders (NeoForge 1.21.1) — TEST

Test builds of Lossless Shaders: standalone native 1/9th-resolution, 64-tree ray-traced shadows, sub-voxel detail, and ACES color grading for NeoForge on Minecraft 1.21.1. Compatible with Sodium.

This repo is the **test** line — the newest, least-tested work. For stable use `LosslessShaders-neoforge`; for the beta line use `LosslessShaders-neoforge-beta`.

Current test version: **2.1.6** — Full-res depth toggle, grass anti-leak, adaptive Vogel, INV_PROJ_VIEW_BUF reuse.

## What's new in 2.1.6

- **Full-resolution depth toggle** (`useFullResDepth`) — switch between 1/9th-res (fast) and full-res (accurate) voxel depth sampling
- **Grass anti-leak** — foliage blocks (grass, fern, flowers) now correctly register as occluders to prevent light leaks through thin vegetation
- **Adaptive Vogel sampling** — improved ray distribution for softer, more natural shadow penumbras at lower sample counts
- **INV_PROJ_VIEW_BUF reuse** — avoids redundant matrix uploads per frame; measurable CPU-side savings
- **VoxelRayRenderer** — cleaned up GL20.glGetUniformLocation direct calls, reduced driver overhead
- **VoxelRayShaderProgram** — enhanced shader management, better uniform caching
- **VoxelTreeBuilder** — optimized tree construction for faster voxel world scans
- **AtmosphereLayeredEngine** — refinements to layered atmosphere rendering
- **VoxelRayConfig / VoxelRayConfigScreen** — new options exposed for full-res depth and grass anti-leak

## What's new in 2.1.5

- **AtmosphereLayeredEngine** — new layered atmosphere rendering for volumetric fog, height fog, and cloud shadows
- **BlockTileAtlas** — block tile management system for texture atlasing
- **logo.png** and **player_silhouette.png** assets added
- **VoxelRayRenderer** — major refactor with direct GL20 uniform location calls
- **VoxelRayShaderProgram** — complete shader program overhaul
- **VoxelTreeBuilder** — improved voxel tree building performance
- **VoxelRayConfig** and **VoxelRayConfigScreen** — entirely rewritten configuration system
- **AsyncWorldScanner**, **CloudShadowGridBuilder**, **DynamicLightScanner** — updates for new engine
- **neoforge.mods.toml** and **gradle.properties** — updated for 2.1.5
- **Removed** `VoxelRayWarmupScreen.java`

## What's new in 2.0.0 (2025-12-05) — "Atmosphere Layered Engine"

- Add **AtmosphereLayeredEngine** for layered atmosphere rendering
- Add **BlockTileAtlas** for block tile management
- Add **logo.png** and **player_silhouette.png** assets
- Update **VoxelRayRenderer** with GL20.glGetUniformLocation direct calls
- Update **VoxelRayShaderProgram** with enhanced shader management
- Update **VoxelTreeBuilder** for improved voxel tree building
- Update **VoxelRayConfig** and **VoxelRayConfigScreen** configuration system
- Update **AsyncWorldScanner**, **CloudShadowGridBuilder**, **DynamicLightScanner**
- Update **neoforge.mods.toml** and **gradle.properties**
- Remove **VoxelRayWarmupScreen.java**

## v1.7.0 (2025-11-30) — "No Hard Cutoff / No Light Pooling"

- No hard shadow cutoff: smooth 48→10 block feather instead of a step
- Foliage and thin blocks keep 15% floor in direct sun, 22% in shade
- Shadow map sampled with 12 fixed taps (4×4 sub-texel rotated grid + center)
- No light pooling: dynamic lights reset voxel shadow to fully lit
- Light attenuation: `1/(1 + 0.10·d + 0.085·d²)` with smooth 7→2 block cutoff
- Torch flame lifted to +0.85 blocks; held-item silhouette is 64×64 outline
- Water reflections always interlaced; `enableWaterInterlacing` removed
- Fixed leaves not registering as occluders
- Fixed `pollWaterGridResult()` null-return leak paths

## v1.6.0 and earlier

- Initial NeoForge 1.21.1 port
- Standalone native 1/9th-resolution rendering
- 64-tree ray-traced shadows
- Sub-voxel detail
- ACES color grading
- Sodium compatibility

## Install

1. Install **NeoForge 21.1.248** for Minecraft **1.21.1**.
2. (Optional but recommended) Install **Sodium** for 1.21.1.
3. Put the **Lossless Shaders** JAR in your `mods` folder.
4. Launch and tune in **Options → Lossless Shaders**.

## Build from source

Requires JDK 21.

```bash
gradle build --no-daemon
```

Output: `build/libs/`.

## License

MIT.

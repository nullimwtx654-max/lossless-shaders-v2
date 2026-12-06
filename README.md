if newest version isn't working use the version before it.

# lossless shaders

Lossless shaders is a shaderpack aimed to allow low end GPUs or CPUs to use shaders.

it draws a line from each pixel on your screen to the sun to find out if it should be shaded.

it divides the world into large boxes of either fully empty or fully filled space. this allows ray tracing to be done with only 10 to 15 steps per pixel.

lowest graphics (ie only shadows at 4x4) reduces your fps by 1 or 2. highest graphics (everything, reflection and shadows at 3x3) reduces it by 15.

this shader uses realtime approximate cube map reflection for the reflections.

currently only supports neoforge.

uses inspiration from histeria and complementary.

# Lossless Shaders (NeoForge 1.21.1) — TEST

Test builds of Lossless Shaders: standalone native 1/9th-resolution, 64-tree ray-traced shadows, sub-voxel detail, and ACES color grading for NeoForge on Minecraft 1.21.1. Compatible with Sodium.

This repo is the **test** line — the newest, least-tested work. For stable use `LosslessShaders-neoforge`; for the beta line use `LosslessShaders-neoforge-beta`.

Current test version: **2.0.1** — Composite feedback-free full-res depth, expanded config ranges, fog tuning.

## What's new in 2.0.1

- **VoxelRayRenderer**: Added `compositeOutFbo` for feedback-free full-res `u_SceneDepth` sampling (fixes depth read-after-write)
- **VoxelRayShaderProgram**: New `u_SceneDepth` uniform; shadow encoding uses `encDist` (sqrt-scaled) instead of raw depth; fog rendering preserves full-res fog on surfaces; horror/normal march starts adjusted
- **VoxelRayConfig**: `shadowGradientNearPixels` default 7→4; `downscaleFactor` range 1–8 (was 1–4); `shadowGradientChunks` range 1–12 (was 1–8); `shadowGradientFarPixels` min 0 (razor sharp)
- **VoxelRayConfigScreen**: Updated UI for new ranges (ray grid 1,2,3,4,5,6,8; near 1–32 px; far 0–12 px; grad distance 1–12 chunks)
- **AtmosphereLayeredEngine**: Fog start/density/bloom re-tuned across biomes/weathers (higher fogStart floors, softer density, storm/stormy blends adjusted)

## Install

1. Install **NeoForge 21.1.248** for Minecraft **1.21.1**.
2. (Optional but recommended) Install **Sodium** for 1.21.1.
3. Put the **Lossless Shaders 2.0.1** JAR in your `mods` folder.
4. Launch and tune in **Options → Lossless Shaders**.

## Build from source

Requires JDK 21.

```bash
gradle build --no-daemon
```

Output: `build/libs/`.

## License

MIT.

---

# Changelog

## v2.0.1 (2025-12-06) — "Composite Feedback-Free Depth"
- **VoxelRayRenderer**: Added `compositeOutFbo` for feedback-free full-res `u_SceneDepth` sampling
- **VoxelRayShaderProgram**: New `u_SceneDepth` uniform; `encDist` sqrt-scaled depth encoding; fog preserves full-res on surfaces; adjusted march starts (horror: 10→3, normal: 18→4)
- **VoxelRayConfig**: `shadowGradientNearPixels` default 7; `downscaleFactor` 1–8; `shadowGradientChunks` 1–12; `shadowGradientFarPixels` 0–24
- **VoxelRayConfigScreen**: UI updated for expanded ranges (ray grid 1/2/3/4/5/6/8; near px 1–32; far px 0–12; grad distance 1–12 ch)
- **AtmosphereLayeredEngine**: Fog re-tune — higher `fogStart` floors (0.22–0.88), softer densities, storm/blizzard blends adjusted

## v2.0.0 (2025-12-05) — "Atmosphere Layered Engine"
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

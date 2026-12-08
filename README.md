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

Current test version: **2.1.5** — Full-res depth toggle, grass anti-leak, adaptive Vogel, INV_PROJ_VIEW_BUF reuse.

## What's new in 2.1.5

- **VoxelRayRenderer**: Replaced `MemoryStack` matrix uploads with single reusable `INV_PROJ_VIEW_BUF` (ByteBuffer) — eliminates per-frame heap allocation for `u_InvProjView`
- **VoxelRayShaderProgram**: 
  - New `u_EnableFullResDepth` uniform — when OFF, skips full-res depth FBO blit and uses `centerMask.b` for depth; ~30–50% less per-pixel matrix math on sky/hand pixels
  - New `u_EnableGrassLeakGuard` (EXPERIMENTAL) — rejects low-res background shadow taps behind thin foreground grass/foliage using full-res NDC depth
  - New `u_EnableAdaptiveGrad` (EXPERIMENTAL) — cuts Vogel shadow-gradient taps from 12 to 6 at mid/far distances (gradPx ≤ 3.5 or linDist > 34m)
  - Optimized `linDist` calculation: skips `u_InvProjView` multiply on sky/hand; falls back to NDC Z formula when full-res depth OFF
  - Cloud detection uses `centerMask.g` thresholds instead of raw depth when full-res depth OFF
  - Bilateral filter: `needBilat` gating (day factor, contact AO, dynamic lights); `guardOn` + `fgMiss` logic for grass leak rejection
- **VoxelRayConfig**: Three new options — `enableFullResDepth` (default true), `enableGrassLeakGuard` (default false), `enableAdaptiveShadowGradient` (default false)
- **VoxelRayConfigScreen**: Updated title to v2.1.5; added UI toggles for all three new options
- **build.gradle**: `archivesName` changed to `lossless-shaders-neoforge-${minecraft_version}`
- **settings.gradle**: `rootProject.name` changed to `lossless-shaders`
- **gradle.properties**: `mod_version=2.1.5`

## Install

1. Install **NeoForge 21.1.248** for Minecraft **1.21.1**.
2. (Optional but recommended) Install **Sodium** for 1.21.1.
3. Put the **Lossless Shaders 2.1.5** JAR in your `mods` folder.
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

## v2.1.5 (2025-12-08) — "Full-Res Depth Toggle / Grass Anti-Leak / Adaptive Vogel"
- **VoxelRayRenderer**: Replaced `MemoryStack` matrix uploads with single reusable `INV_PROJ_VIEW_BUF` (ByteBuffer) — eliminates per-frame heap allocation for `u_InvProjView`
- **VoxelRayShaderProgram**: 
  - New `u_EnableFullResDepth` uniform — when OFF, skips full-res depth FBO blit and uses `centerMask.b` for depth; ~30–50% less per-pixel matrix math on sky/hand pixels
  - New `u_EnableGrassLeakGuard` (EXPERIMENTAL) — rejects low-res background shadow taps behind thin foreground grass/foliage using full-res NDC depth
  - New `u_EnableAdaptiveGrad` (EXPERIMENTAL) — cuts Vogel shadow-gradient taps from 12 to 6 at mid/far distances (gradPx ≤ 3.5 or linDist > 34m)
  - Optimized `linDist` calculation: skips `u_InvProjView` multiply on sky/hand; falls back to NDC Z formula when full-res depth OFF
  - Cloud detection uses `centerMask.g` thresholds instead of raw depth when full-res depth OFF
  - Bilateral filter: `needBilat` gating (day factor, contact AO, dynamic lights); `guardOn` + `fgMiss` logic for grass leak rejection
- **VoxelRayConfig**: Three new options — `enableFullResDepth` (default true), `enableGrassLeakGuard` (default false), `enableAdaptiveShadowGradient` (default false)
- **VoxelRayConfigScreen**: Updated title to v2.1.5; added UI toggles for all three new options
- **build.gradle**: `archivesName` changed to `lossless-shaders-neoforge-${minecraft_version}`
- **settings.gradle**: `rootProject.name` changed to `lossless-shaders`
- **gradle.properties**: `mod_version=2.1.5`

## v2.0.5 (2025-12-08) — "Foliage Surface Fix"
- **VoxelRayShaderProgram**: Added `isFoliageBlock` check — foliage (leaves, grass, flowers, vines) uses surface factor 0.73 instead of 1.0, improving shadow gradient on transparent foliage

## v2.0.4 (2025-12-07) — "Bilateral Depth Filtering / Raw Depth"
- **VoxelRayShaderProgram**: Removes `encDist` entirely — shadow encoding uses raw `clamp(depth, 0.0, 1.0)`; bilateral-style filtering with strong weights (grid taps `exp(-|dd|*140)`, center tap `exp(-|dd|*220)`); removes grid-edge `gridFade` and relative-distance tracking (`bestRelDd`); Contact AO simplified (no distance fade, thresholds use `centerMask.g` > 0.75/0.85); shadow gradient/soften use `centerMask.g` instead of `effSurf`; tail fade smoothstep 18→16

## v2.0.3 (2025-12-07) — "Relative Distance / Grid Fade / AO Distance Fade"
- **VoxelRayShaderProgram**: Relative distance depth matching (`|linDist - tapDist| / linDist`) replaces `encDist`; best relative-distance tap tracking (`bestRelDd`); grid-edge shadow fade (`gridFade`) prevents far terrain striping; Contact AO fades 10→22m (`smoothstep`) for zero far stripes; exponential weights 42→14; center/grid tap weights use relative distance

## v2.0.2 (2025-12-07) — "Exact Radial Distance / Softer Blending"
- **VoxelRayShaderProgram**: Exact 3D radial distance via `u_InvProjView` (matches RAY_SHADOW_FRAG across full FOV); depth-blend weights softened (exp 95→42); best depth-matched tap tracking with `bestDd`/`bestShadow`/`bestSurf` fallback; fog span min 10 (was 12); horror/normal march starts relaxed (horror: 8, normal: 12)
- **AtmosphereLayeredEngine**: Fog clamp relaxed to 0.15–0.85 (was 0.22–0.88); `fogStart` lowered across all biomes/weathers (clear 0.30, storm 0.24, etc.); density/bloom rebalanced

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

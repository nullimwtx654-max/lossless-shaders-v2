package com.voxelray.render;

import com.voxelray.config.VoxelRayConfig;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

/**
 * Ultra Layered Atmosphere & Post-Processing Engine for Lossless Shaders v2.
 *
 * Features:
 *   - 5-point spatial biome sampling (center + +/-12 blocks X/Z) so standing on a biome
 *     border produces a true physical blend between neighboring biomes.
 *   - Smooth continuous time-of-day (Dawn, Noon, Sunset, Twilight, Night) & weather
 *     (Clear, Rain, Thunderstorm) curves.
 *   - Dedicated Sunlight Strength modulated by preset, biome, time, and strongly damped
 *     by rain and thunder.
 *   - Calibrated Ultra Post-Processing profiles for all 7 Feel presets x biomes x times x weathers.
 */
public final class AtmosphereLayeredEngine {

    public static final class ResolvedAtmosphere {
        public float litR, litG, litB;
        public float shdR, shdG, shdB;
        public float hazeR, hazeG, hazeB;
        public float cloudTopR, cloudTopG, cloudTopB;
        public float cloudBotR, cloudBotG, cloudBotB;

        // Ultra layered post-processing uniforms
        public float sunlightStrength; // 0.35 .. 1.35 (attenuated by rain & thunder)
        public float fogStartFrac;     // 0.08 .. 0.82
        public float fogDensity;       // 0.08 .. 0.88
        public float fogBloom;         // 0.00 .. 0.40
        public float blackLiftR, blackLiftG, blackLiftB;
        public float splitShdR, splitShdG, splitShdB;
        public float splitHiR, splitHiG, splitHiB;
        public float vigStrength;      // 0.00 .. 0.75
        public float grainStrength;    // 0.00 .. 0.035
        public float godRayBoost;      // 0.20 .. 1.60
    }

    private enum BiomeKind {
        PLAINS, FOREST, JUNGLE, DESERT, SNOWY, SWAMP, CHERRY, NETHER, END, TBS_HORROR
    }

    // 9-point 3x3 spatial kernel (center + cardinals + diagonals) for smooth 50/50 biome-border blending
    private static final int[][] SPATIAL_OFFSETS = {
            {  0,   0 },
            { 12,   0 }, {-12,   0 }, {  0,  12 }, {  0, -12 },
            { 10,  10 }, {-10,  10 }, { 10, -10 }, {-10, -10 }
    };
    private static final float[] SPATIAL_WEIGHTS = {
            0.20f,
            0.12f, 0.12f, 0.12f, 0.12f,
            0.08f, 0.08f, 0.08f, 0.08f
    };

    private static final ResolvedAtmosphere SCRATCH = new ResolvedAtmosphere();

    private AtmosphereLayeredEngine() {}

    private static BiomeKind classifyBiome(ClientLevel level, BlockPos pos) {
        String dimNs = level.dimension().location().getNamespace();
        if ("thebrokenscript".equals(dimNs)) return BiomeKind.TBS_HORROR;
        if (level.dimension().equals(Level.NETHER)) return BiomeKind.NETHER;
        if (level.dimension().equals(Level.END)) return BiomeKind.END;

        Holder<Biome> bh = level.getBiome(pos);
        String bPath = bh.unwrapKey().map(k -> k.location().getPath()).orElse("");
        float temp = bh.value().getBaseTemperature();

        if (bPath.contains("cherry") || bPath.contains("meadow")) return BiomeKind.CHERRY;
        if (bPath.contains("swamp") || bPath.contains("mangrove") || bPath.contains("dark_forest")) return BiomeKind.SWAMP;
        if (temp <= 0.18f || bh.is(BiomeTags.IS_TAIGA) || bPath.contains("snow") || bPath.contains("frozen") || bPath.contains("ice")) {
            return BiomeKind.SNOWY;
        }
        if (temp >= 1.45f || bh.is(BiomeTags.IS_BADLANDS) || bh.is(BiomeTags.IS_SAVANNA) || bPath.contains("desert")) {
            return BiomeKind.DESERT;
        }
        if (bh.is(BiomeTags.IS_JUNGLE)) return BiomeKind.JUNGLE;
        if (bh.is(BiomeTags.IS_FOREST)) return BiomeKind.FOREST;
        return BiomeKind.PLAINS;
    }

    public static void resolve(ClientLevel level, BlockPos pos, float sunY, float rainLevel, float thunderLevel,
                               ResolvedAtmosphere out) {
        // Non-overworld dimensions don't need multi-biome spatial sampling
        if (!level.dimension().equals(Level.OVERWORLD)) {
            resolveForSingleBiome(level, classifyBiome(level, pos), sunY, rainLevel, thunderLevel, out);
            return;
        }

        // Spatial 5-point biome edge blending (standing right on a border mixes both biomes smoothly!)
        BiomeKind centerKind = classifyBiome(level, pos);
        boolean allSame = true;
        BiomeKind[] kinds = new BiomeKind[SPATIAL_OFFSETS.length];
        kinds[0] = centerKind;
        for (int i = 1; i < SPATIAL_OFFSETS.length; i++) {
            kinds[i] = classifyBiome(level, pos.offset(SPATIAL_OFFSETS[i][0], 0, SPATIAL_OFFSETS[i][1]));
            if (kinds[i] != centerKind) allSame = false;
        }
        if (allSame) {
            resolveForSingleBiome(level, centerKind, sunY, rainLevel, thunderLevel, out);
            return;
        }

        // Weighted blend across all 5 spatial biome samples
        zero(out);
        for (int i = 0; i < kinds.length; i++) {
            resolveForSingleBiome(level, kinds[i], sunY, rainLevel, thunderLevel, SCRATCH);
            accumulate(out, SCRATCH, SPATIAL_WEIGHTS[i]);
        }
    }

    private static void zero(ResolvedAtmosphere o) {
        o.litR = o.litG = o.litB = 0;
        o.shdR = o.shdG = o.shdB = 0;
        o.hazeR = o.hazeG = o.hazeB = 0;
        o.cloudTopR = o.cloudTopG = o.cloudTopB = 0;
        o.cloudBotR = o.cloudBotG = o.cloudBotB = 0;
        o.sunlightStrength = 0;
        o.fogStartFrac = o.fogDensity = o.fogBloom = 0;
        o.blackLiftR = o.blackLiftG = o.blackLiftB = 0;
        o.splitShdR = o.splitShdG = o.splitShdB = 0;
        o.splitHiR = o.splitHiG = o.splitHiB = 0;
        o.vigStrength = o.grainStrength = o.godRayBoost = 0;
    }

    private static void accumulate(ResolvedAtmosphere dst, ResolvedAtmosphere src, float w) {
        dst.litR += src.litR * w; dst.litG += src.litG * w; dst.litB += src.litB * w;
        dst.shdR += src.shdR * w; dst.shdG += src.shdG * w; dst.shdB += src.shdB * w;
        dst.hazeR += src.hazeR * w; dst.hazeG += src.hazeG * w; dst.hazeB += src.hazeB * w;
        dst.cloudTopR += src.cloudTopR * w; dst.cloudTopG += src.cloudTopG * w; dst.cloudTopB += src.cloudTopB * w;
        dst.cloudBotR += src.cloudBotR * w; dst.cloudBotG += src.cloudBotG * w; dst.cloudBotB += src.cloudBotB * w;
        dst.sunlightStrength += src.sunlightStrength * w;
        dst.fogStartFrac += src.fogStartFrac * w;
        dst.fogDensity += src.fogDensity * w;
        dst.fogBloom += src.fogBloom * w;
        dst.blackLiftR += src.blackLiftR * w; dst.blackLiftG += src.blackLiftG * w; dst.blackLiftB += src.blackLiftB * w;
        dst.splitShdR += src.splitShdR * w; dst.splitShdG += src.splitShdG * w; dst.splitShdB += src.splitShdB * w;
        dst.splitHiR += src.splitHiR * w; dst.splitHiG += src.splitHiG * w; dst.splitHiB += src.splitHiB * w;
        dst.vigStrength += src.vigStrength * w;
        dst.grainStrength += src.grainStrength * w;
        dst.godRayBoost += src.godRayBoost * w;
    }

    private static void resolveForSingleBiome(ClientLevel level, BiomeKind biome, float sunY,
                                              float rainLevel, float thunderLevel, ResolvedAtmosphere out) {
        String feel = VoxelRayConfig.CLIENT.feelPreset.get().toLowerCase();
        boolean isOverhaul = "overhaul".equalsIgnoreCase(VoxelRayConfig.CLIENT.postProcessMode.get())
                || "overhaul".equals(feel);
        boolean isHorror = "horror".equals(feel);
        float tintStrength = VoxelRayConfig.CLIENT.dynamicTintIntensity.get().floatValue();
        float underDepth = VoxelRayConfig.CLIENT.cloudUndersideDepth.get().floatValue();

        // Smooth continuous time-of-day weights
        long dayTick = Math.floorMod(level.getDayTime(), 24000L);
        float dawnDist = (dayTick >= 22600L) ? (24000L - dayTick) : dayTick;
        float dawnW = (dayTick >= 22600L || dayTick <= 2400L)
                ? Mth.clamp(1.0f - Math.abs(dawnDist - 400.0f) / 2000.0f, 0.0f, 1.0f) : 0.0f;
        float sunsetW = (dayTick >= 11200L && dayTick <= 13400L)
                ? Mth.clamp(1.0f - Math.abs(dayTick - 12300.0f) / 1100.0f, 0.0f, 1.0f) : 0.0f;
        float twilightW = (dayTick >= 13000L && dayTick <= 14600L)
                ? Mth.clamp(1.0f - Math.abs(dayTick - 13700.0f) / 850.0f, 0.0f, 1.0f) : 0.0f;
        float nightW = Mth.clamp((-sunY + 0.04f) * 3.2f, 0.0f, 1.0f);
        float dayW = Mth.clamp(1.0f - nightW - 0.55f * (dawnW + sunsetW), 0.0f, 1.0f);

        float rainW = Mth.clamp(rainLevel, 0.0f, 1.0f);
        float thunderW = Mth.clamp(thunderLevel, 0.0f, 1.0f);
        float stormW = Mth.clamp(rainW * 0.72f + thunderW * 0.40f, 0.0f, 1.0f);

        // =========================================================================
        // LAYER 1: BIOME BASE PALETTE & SUNLIGHT STRENGTH
        // =========================================================================
        float litR = 1.05f, litG = 1.03f, litB = 0.98f;
        float shdR = 0.78f, shdG = 0.88f, shdB = 1.10f;
        float hazeR = 0.72f, hazeG = 0.84f, hazeB = 0.96f;
        float fogStart = 0.70f, fogDens = 0.18f, fogBloom = 0.06f;
        float sunStrength = 1.04f;

        switch (biome) {
            case TBS_HORROR -> {
                litR = 0.95f; litG = 0.96f; litB = 0.98f;
                shdR = 0.84f; shdG = 0.86f; shdB = 0.92f;
                hazeR = 0.08f; hazeG = 0.09f; hazeB = 0.12f;
                fogStart = 0.30f; fogDens = 0.52f; fogBloom = 0.12f;
                sunStrength = 0.78f;
            }
            case NETHER -> {
                litR = 1.09f; litG = 0.90f; litB = 0.82f;
                shdR = 0.86f; shdG = 0.72f; shdB = 0.72f;
                hazeR = 0.40f; hazeG = 0.15f; hazeB = 0.11f;
                fogStart = 0.38f; fogDens = 0.42f; fogBloom = Math.max(fogBloom, 0.14f);
                sunStrength = 0.92f;
            }
            case END -> {
                litR = 0.97f; litG = 0.94f; litB = 1.07f;
                shdR = 0.82f; shdG = 0.80f; shdB = 0.98f;
                hazeR = 0.16f; hazeG = 0.11f; hazeB = 0.24f;
                fogStart = 0.42f; fogDens = 0.38f; fogBloom = 0.16f;
                sunStrength = 0.88f;
            }
            case SNOWY -> {
                litR = 1.02f; litG = 1.04f; litB = 1.07f;
                shdR = 0.74f; shdG = 0.87f; shdB = 1.14f;
                hazeR = 0.78f; hazeG = 0.88f; hazeB = 0.99f;
                fogStart = 0.60f; fogDens = 0.24f; fogBloom = 0.10f;
                sunStrength = 1.06f; // Crisp alpine snow bounce
            }
            case DESERT -> {
                // Softened Desert & Badlands palette so bright sand/terracotta never clips or over-sharpens
                litR = 1.01f; litG = 0.99f; litB = 0.96f;
                shdR = 0.85f; shdG = 0.84f; shdB = 1.02f;
                hazeR = 0.86f; hazeG = 0.80f; hazeB = 0.70f;
                fogStart = 0.64f; fogDens = 0.22f; fogBloom = 0.08f;
                sunStrength = 0.92f;
            }
            case JUNGLE -> {
                litR = 1.04f; litG = 1.06f; litB = 0.96f;
                shdR = 0.74f; shdG = 0.92f; shdB = 1.04f;
                hazeR = 0.64f; hazeG = 0.80f; hazeB = 0.78f;
                fogStart = 0.48f; fogDens = 0.28f; fogBloom = 0.12f;
                sunStrength = 1.02f;
            }
            case FOREST -> {
                litR = 1.04f; litG = 1.05f; litB = 0.97f;
                shdR = 0.76f; shdG = 0.90f; shdB = 1.08f;
                hazeR = 0.68f; hazeG = 0.82f; hazeB = 0.88f;
                fogStart = 0.64f; fogDens = 0.22f; fogBloom = Math.max(fogBloom, 0.08f);
                sunStrength = 1.02f;
            }
            case SWAMP -> {
                litR = 1.00f; litG = 1.03f; litB = 0.94f;
                shdR = 0.72f; shdG = 0.82f; shdB = 0.86f;
                hazeR = 0.50f; hazeG = 0.58f; hazeB = 0.54f;
                fogStart = 0.40f; fogDens = 0.36f; fogBloom = Math.max(fogBloom, 0.14f);
                sunStrength = 0.92f; // Humid overcast canopy
            }
            case CHERRY -> {
                litR = 1.06f; litG = 1.02f; litB = 1.03f;
                shdR = 0.84f; shdG = 0.85f; shdB = 1.08f;
                hazeR = 0.86f; hazeG = 0.82f; hazeB = 0.92f;
                fogStart = 0.66f; fogDens = 0.20f; fogBloom = 0.12f;
                sunStrength = 1.06f;
            }
            case PLAINS -> {
                sunStrength = 1.05f;
            }
        }

        // =========================================================================
        // LAYER 2: TIME-OF-DAY MODULATION
        // =========================================================================
        if (biome != BiomeKind.NETHER && biome != BiomeKind.END) {
            litR = Mth.lerp(dawnW, litR, litR * 1.07f);
            litG = Mth.lerp(dawnW, litG, litG * 1.03f);
            litB = Mth.lerp(dawnW, litB, litB * 0.92f);
            shdR = Mth.lerp(dawnW, shdR, 0.84f);
            shdG = Mth.lerp(dawnW, shdG, 0.82f);
            shdB = Mth.lerp(dawnW, shdB, 1.04f);
            hazeR = Mth.lerp(dawnW, hazeR, 0.92f);
            hazeG = Mth.lerp(dawnW, hazeG, 0.78f);
            hazeB = Mth.lerp(dawnW, hazeB, 0.68f);
            sunStrength = Mth.lerp(dawnW, sunStrength, sunStrength * 0.94f);

            litR = Mth.lerp(sunsetW, litR, litR * 1.11f);
            litG = Mth.lerp(sunsetW, litG, litG * 0.97f);
            litB = Mth.lerp(sunsetW, litB, litB * 0.85f);
            shdR = Mth.lerp(sunsetW, shdR, 0.78f);
            shdG = Mth.lerp(sunsetW, shdG, 0.76f);
            shdB = Mth.lerp(sunsetW, shdB, 1.06f);
            hazeR = Mth.lerp(sunsetW, hazeR, 0.90f);
            hazeG = Mth.lerp(sunsetW, hazeG, 0.58f);
            hazeB = Mth.lerp(sunsetW, hazeB, 0.48f);
            sunStrength = Mth.lerp(sunsetW, sunStrength, sunStrength * 0.92f);

            litR = Mth.lerp(twilightW, litR, 0.94f);
            litG = Mth.lerp(twilightW, litG, 0.91f);
            litB = Mth.lerp(twilightW, litB, 1.06f);
            hazeR = Mth.lerp(twilightW, hazeR, 0.30f);
            hazeG = Mth.lerp(twilightW, hazeG, 0.32f);
            hazeB = Mth.lerp(twilightW, hazeB, 0.50f);
            sunStrength = Mth.lerp(twilightW, sunStrength, 0.78f);

            litR = Mth.lerp(nightW, litR, 0.90f);
            litG = Mth.lerp(nightW, litG, 0.94f);
            litB = Mth.lerp(nightW, litB, 1.07f);
            shdR = Mth.lerp(nightW, shdR, 0.74f);
            shdG = Mth.lerp(nightW, shdG, 0.80f);
            shdB = Mth.lerp(nightW, shdB, 1.02f);
            hazeR = Mth.lerp(nightW, hazeR, 0.09f);
            hazeG = Mth.lerp(nightW, hazeG, 0.13f);
            hazeB = Mth.lerp(nightW, hazeB, 0.22f);
            sunStrength = Mth.lerp(nightW, sunStrength, 0.72f);
        }

        // =========================================================================
        // LAYER 3: WEATHER MODULATION (RAIN & THUNDER DIRECTLY ATTENUATE SUNLIGHT STRENGTH)
        // =========================================================================
        if (stormW > 0.001f && biome != BiomeKind.NETHER && biome != BiomeKind.END) {
            litR = Mth.lerp(stormW, litR, 0.93f);
            litG = Mth.lerp(stormW, litG, 0.96f);
            litB = Mth.lerp(stormW, litB, 1.02f);
            shdR = Mth.lerp(stormW, shdR, 0.78f);
            shdG = Mth.lerp(stormW, shdG, 0.83f);
            shdB = Mth.lerp(stormW, shdB, 0.92f);
            hazeR = Mth.lerp(stormW, hazeR, Mth.lerp(nightW, 0.50f, 0.09f));
            hazeG = Mth.lerp(stormW, hazeG, Mth.lerp(nightW, 0.56f, 0.11f));
            hazeB = Mth.lerp(stormW, hazeB, Mth.lerp(nightW, 0.64f, 0.17f));
            fogStart = Mth.lerp(stormW, fogStart, fogStart * 0.68f);
            fogDens = Mth.lerp(stormW, fogDens, fogDens + 0.20f + thunderW * 0.12f);
            fogBloom += stormW * 0.08f;

            // Rain dims sunlight by up to 36%; thunder dims it further by up to 28%
            float weatherSunMult = (1.0f - rainW * 0.28f) * (1.0f - thunderW * 0.22f);
            sunStrength *= Mth.clamp(weatherSunMult, 0.56f, 1.0f);
        }

        // =========================================================================
        // LAYER 4: COMBINATION SYNERGIES (Biome x Time, Biome x Weather)
        // =========================================================================
        if (biome == BiomeKind.DESERT && sunsetW > 0.05f) {
            hazeR = Mth.lerp(sunsetW * 0.6f, hazeR, 0.96f);
            hazeG = Mth.lerp(sunsetW * 0.6f, hazeG, 0.60f);
            hazeB = Mth.lerp(sunsetW * 0.6f, hazeB, 0.38f);
            fogBloom += 0.08f * sunsetW;
        } else if (biome == BiomeKind.DESERT && stormW > 0.05f) {
            hazeR = Mth.lerp(stormW * 0.7f, hazeR, 0.78f);
            hazeG = Mth.lerp(stormW * 0.7f, hazeG, 0.70f);
            hazeB = Mth.lerp(stormW * 0.7f, hazeB, 0.50f);
            fogStart *= (1.0f - 0.28f * stormW);
        } else if (biome == BiomeKind.SNOWY && nightW > 0.05f) {
            litB = Mth.lerp(nightW * 0.5f, litB, 1.10f);
            hazeR = Mth.lerp(nightW * 0.6f, hazeR, 0.12f);
            hazeG = Mth.lerp(nightW * 0.6f, hazeG, 0.19f);
            hazeB = Mth.lerp(nightW * 0.6f, hazeB, 0.30f);
        } else if (biome == BiomeKind.SNOWY && stormW > 0.05f) {
            hazeR = Mth.lerp(stormW * 0.8f, hazeR, Mth.lerp(nightW, 0.74f, 0.16f));
            hazeG = Mth.lerp(stormW * 0.8f, hazeG, Mth.lerp(nightW, 0.80f, 0.21f));
            hazeB = Mth.lerp(stormW * 0.8f, hazeB, Mth.lerp(nightW, 0.88f, 0.28f));
            fogStart *= (1.0f - 0.36f * stormW);
            fogDens += 0.18f * stormW;
        } else if (biome == BiomeKind.SWAMP && (nightW > 0.05f || stormW > 0.05f)) {
            float swW = Math.max(nightW, stormW);
            hazeR = Mth.lerp(swW * 0.65f, hazeR, Mth.lerp(nightW, 0.34f, 0.08f));
            hazeG = Mth.lerp(swW * 0.65f, hazeG, Mth.lerp(nightW, 0.42f, 0.13f));
            hazeB = Mth.lerp(swW * 0.65f, hazeB, Mth.lerp(nightW, 0.38f, 0.13f));
            fogStart *= (1.0f - 0.25f * swW);
            fogDens += 0.14f * swW;
        } else if (biome == BiomeKind.CHERRY && dawnW > 0.05f) {
            hazeR = Mth.lerp(dawnW * 0.6f, hazeR, 0.96f);
            hazeG = Mth.lerp(dawnW * 0.6f, hazeG, 0.80f);
            hazeB = Mth.lerp(dawnW * 0.6f, hazeB, 0.86f);
            fogBloom += 0.10f * dawnW;
        } else if (biome == BiomeKind.JUNGLE && stormW > 0.05f) {
            hazeR = Mth.lerp(stormW * 0.65f, hazeR, Mth.lerp(nightW, 0.44f, 0.07f));
            hazeG = Mth.lerp(stormW * 0.65f, hazeG, Mth.lerp(nightW, 0.58f, 0.14f));
            hazeB = Mth.lerp(stormW * 0.65f, hazeB, Mth.lerp(nightW, 0.54f, 0.13f));
            fogDens += 0.14f * stormW;
        }

        // Cloud upper-side & underside base colors
        float cTopR = Mth.clamp(litR * 0.97f, 0.72f, 1.12f);
        float cTopG = Mth.clamp(litG * 0.98f, 0.72f, 1.12f);
        float cTopB = Mth.clamp(litB * 1.02f, 0.72f, 1.12f);
        float cBotR = Mth.clamp(shdR * 0.86f, 0.45f, 0.96f);
        float cBotG = Mth.clamp(shdG * 0.88f, 0.48f, 0.98f);
        float cBotB = Mth.clamp(shdB * 0.92f, 0.56f, 1.05f);

        cTopR = Mth.lerp(dawnW, cTopR, 1.16f); cTopG = Mth.lerp(dawnW, cTopG, 0.96f); cTopB = Mth.lerp(dawnW, cTopB, 0.78f);
        cBotR = Mth.lerp(dawnW, cBotR, 0.82f); cBotG = Mth.lerp(dawnW, cBotG, 0.72f); cBotB = Mth.lerp(dawnW, cBotB, 0.84f);
        cTopR = Mth.lerp(sunsetW, cTopR, 1.22f); cTopG = Mth.lerp(sunsetW, cTopG, 0.78f); cTopB = Mth.lerp(sunsetW, cTopB, 0.58f);
        cBotR = Mth.lerp(sunsetW, cBotR, 0.66f); cBotG = Mth.lerp(sunsetW, cBotG, 0.50f); cBotB = Mth.lerp(sunsetW, cBotB, 0.70f);
        cTopR = Mth.lerp(nightW, cTopR, 0.56f); cTopG = Mth.lerp(nightW, cTopG, 0.64f); cTopB = Mth.lerp(nightW, cTopB, 0.82f);
        cBotR = Mth.lerp(nightW, cBotR, 0.30f); cBotG = Mth.lerp(nightW, cBotG, 0.36f); cBotB = Mth.lerp(nightW, cBotB, 0.48f);
        cTopR = Mth.lerp(stormW, cTopR, Mth.lerp(nightW, 0.74f, 0.36f));
        cTopG = Mth.lerp(stormW, cTopG, Mth.lerp(nightW, 0.78f, 0.40f));
        cTopB = Mth.lerp(stormW, cTopB, Mth.lerp(nightW, 0.84f, 0.46f));
        cBotR = Mth.lerp(stormW, cBotR, Mth.lerp(nightW, 0.44f, 0.20f));
        cBotG = Mth.lerp(stormW, cBotG, Mth.lerp(nightW, 0.48f, 0.23f));
        cBotB = Mth.lerp(stormW, cBotB, Mth.lerp(nightW, 0.55f, 0.28f));

        // =========================================================================
        // LAYER 5: ULTRA POST-PROCESSING PER FEEL PRESET
        // =========================================================================
        float blR = 0.0f, blG = 0.0f, blB = 0.0f;
        float spShdR = 0.97f, spShdG = 0.99f, spShdB = 1.03f;
        float spHiR = 1.03f, spHiG = 1.01f, spHiB = 0.96f;
        float vigStr = VoxelRayConfig.CLIENT.enableVignette.get() ? 0.48f : 0.0f;
        float grainStr = 0.0f;
        float godRayBoost = 1.0f * (1.0f - rainW * 0.55f) * (1.0f - thunderW * 0.45f);

        switch (feel) {
            case "horror" -> {
                if (biome != BiomeKind.NETHER && biome != BiomeKind.END) {
                float hLitR = Mth.lerp(nightW, 0.97f, 0.86f);
                float hLitG = Mth.lerp(nightW, 0.99f, 0.92f);
                float hLitB = Mth.lerp(nightW, 1.02f, 1.04f);
                hLitR = Mth.lerp(sunsetW, hLitR, 1.05f);
                hLitG = Mth.lerp(sunsetW, hLitG, 0.92f);
                hLitB = Mth.lerp(sunsetW, hLitB, 0.94f);
                litR = Mth.lerp(0.68f, litR, hLitR);
                litG = Mth.lerp(0.68f, litG, hLitG);
                litB = Mth.lerp(0.68f, litB, hLitB);

                shdR = Mth.lerp(0.70f, shdR, 0.72f);
                shdG = Mth.lerp(0.70f, shdG, 0.80f);
                shdB = Mth.lerp(0.70f, shdB, 0.88f);

                float hFogR = Mth.lerp(nightW, 0.25f, 0.08f);
                float hFogG = Mth.lerp(nightW, 0.30f, 0.11f);
                float hFogB = Mth.lerp(nightW, 0.34f, 0.15f);
                float duskW = Math.max(sunsetW, twilightW);
                hFogR = Mth.lerp(duskW * 0.7f, hFogR, 0.38f);
                hFogG = Mth.lerp(duskW * 0.7f, hFogG, 0.32f);
                hFogB = Mth.lerp(duskW * 0.7f, hFogB, 0.40f);
                if (biome == BiomeKind.SWAMP) { hFogR *= 0.86f; hFogG *= 1.02f; hFogB *= 0.90f; }
                else if (biome == BiomeKind.DESERT) { hFogR *= 1.12f; hFogG *= 1.04f; hFogB *= 0.88f; }
                else if (biome == BiomeKind.SNOWY) { hFogR *= 1.14f; hFogG *= 1.18f; hFogB *= 1.24f; }
                hazeR = Mth.lerp(0.78f, hazeR, hFogR);
                hazeG = Mth.lerp(0.78f, hazeG, hFogG);
                hazeB = Mth.lerp(0.78f, hazeB, hFogB);
                }

                sunStrength *= 0.82f;
                fogStart = Mth.lerp(stormW, 0.24f, 0.16f);
                fogDens = Mth.lerp(stormW, 0.62f, 0.78f);
                fogBloom = Mth.lerp(nightW, 0.14f, 0.10f);
                blR = Mth.lerp(nightW, 0.010f, 0.006f);
                blG = Mth.lerp(nightW, 0.013f, 0.009f);
                blB = Mth.lerp(nightW, 0.017f, 0.013f);
                spShdR = 0.88f; spShdG = 0.96f; spShdB = 1.05f;
                spHiR = 1.02f; spHiG = 1.00f; spHiB = 0.94f;
                vigStr = VoxelRayConfig.CLIENT.enableVignette.get() ? 0.72f : 0.0f;
                grainStr = 0.022f;
                godRayBoost *= 1.25f;

                cTopR = Mth.lerp(nightW, 0.66f, 0.30f); cTopG = Mth.lerp(nightW, 0.71f, 0.34f); cTopB = Mth.lerp(nightW, 0.76f, 0.40f);
                cBotR = Mth.lerp(nightW, 0.38f, 0.16f); cBotG = Mth.lerp(nightW, 0.42f, 0.19f); cBotB = Mth.lerp(nightW, 0.47f, 0.24f);
            }
            case "realistic" -> {
                litR = Mth.lerp(dayW * 0.45f, litR, 1.02f); litG = Mth.lerp(dayW * 0.45f, litG, 1.01f); litB = Mth.lerp(dayW * 0.45f, litB, 0.99f);
                shdR = Mth.lerp(0.35f, shdR, 0.86f); shdG = Mth.lerp(0.35f, shdG, 0.90f); shdB = Mth.lerp(0.35f, shdB, 0.98f);
                spShdR = 0.98f; spShdG = 0.99f; spShdB = 1.02f;
                spHiR = 1.01f; spHiG = 1.00f; spHiB = 0.99f;
                sunStrength *= 0.98f;
                fogStart = Math.min(fogStart, 0.54f); fogDens = Math.max(fogDens, 0.24f); fogBloom = Math.max(fogBloom, 0.08f);
                cTopR = Mth.lerp(0.35f, cTopR, 1.0f); cTopG = Mth.lerp(0.35f, cTopG, 1.0f); cTopB = Mth.lerp(0.35f, cTopB, 1.0f);
            }
            case "vibrant" -> {
                litR *= 1.03f; litG *= 1.02f; litB *= 0.97f;
                shdR *= 0.94f; shdG *= 1.00f; shdB *= 1.08f;
                spShdR = 0.94f; spShdG = 0.98f; spShdB = 1.06f;
                spHiR = 1.05f; spHiG = 1.02f; spHiB = 0.94f;
                sunStrength *= 1.12f;
                fogBloom = Math.max(fogBloom, 0.14f); godRayBoost *= 1.20f;
                cTopR *= 1.05f; cTopG *= 1.03f; cTopB *= 0.98f;
                cBotR *= 0.92f; cBotG *= 0.96f; cBotB *= 1.08f;
            }
            case "cinematic" -> {
                litR *= 1.04f; litG *= 1.00f; litB *= 0.95f;
                shdR *= 0.90f; shdG *= 0.96f; shdB *= 1.06f;
                blR = 0.008f; blG = 0.011f; blB = 0.014f;
                spShdR = 0.92f; spShdG = 0.98f; spShdB = 1.05f;
                spHiR = 1.06f; spHiG = 1.00f; spHiB = 0.92f;
                sunStrength *= 1.06f;
                vigStr = VoxelRayConfig.CLIENT.enableVignette.get() ? 0.42f : 0.0f; grainStr = 0.010f;
                fogStart = Math.min(fogStart, 0.50f); fogDens = Math.max(fogDens, 0.26f); fogBloom = Math.max(fogBloom, 0.14f); godRayBoost *= 1.30f;
                cTopR *= 1.06f; cTopG *= 1.00f; cTopB *= 0.92f;
                cBotR *= 0.84f; cBotG *= 0.90f; cBotB *= 1.02f;
            }
            case "dreamy" -> {
                litR = Mth.lerp(0.28f, litR, 1.07f); litG = Mth.lerp(0.28f, litG, 1.02f); litB = Mth.lerp(0.28f, litB, 1.04f);
                shdR = Mth.lerp(0.28f, shdR, 0.88f); shdG = Mth.lerp(0.28f, shdG, 0.86f); shdB = Mth.lerp(0.28f, shdB, 1.08f);
                blR = 0.018f; blG = 0.015f; blB = 0.022f;
                spShdR = 0.98f; spShdG = 0.96f; spShdB = 1.06f;
                spHiR = 1.05f; spHiG = 1.01f; spHiB = 0.98f;
                sunStrength *= 1.08f;
                fogStart = Math.min(fogStart, 0.46f); fogDens = Math.max(fogDens, 0.28f); fogBloom = Math.max(fogBloom, 0.22f); godRayBoost *= 1.15f;
                cTopR = Mth.lerp(0.30f, cTopR, 1.12f); cTopG = Mth.lerp(0.30f, cTopG, 1.04f); cTopB = Mth.lerp(0.30f, cTopB, 1.08f);
                cBotR = Mth.lerp(0.35f, cBotR, 0.92f); cBotG = Mth.lerp(0.35f, cBotG, 0.88f); cBotB = Mth.lerp(0.35f, cBotB, 1.04f);
            }
            case "overhaul" -> {
                litR = Mth.lerp(dayW * 0.45f, litR, 1.08f); litG = Mth.lerp(dayW * 0.45f, litG, 1.04f); litB = Mth.lerp(dayW * 0.45f, litB, 0.94f);
                spShdR = 0.95f; spShdG = 0.99f; spShdB = 1.05f;
                spHiR = 1.04f; spHiG = 1.01f; spHiB = 0.95f;
                sunStrength *= 1.08f;
                fogStart = Math.min(fogStart, 0.50f); fogDens = Math.max(fogDens, 0.25f); fogBloom = Math.max(fogBloom, 0.14f); godRayBoost *= 1.25f;
            }
            default -> {
                if (isOverhaul && !isHorror) {
                    fogStart = Math.min(fogStart, 0.52f); fogDens = Math.max(fogDens, 0.23f); fogBloom = 0.12f;
                }
            }
        }

        cBotR = Mth.lerp(underDepth, cTopR, cBotR);
        cBotG = Mth.lerp(underDepth, cTopG, cBotG);
        cBotB = Mth.lerp(underDepth, cTopB, cBotB);

        float sunTintW = Mth.clamp(tintStrength * 0.72f, 0.0f, 1.10f);
        float shdTintW = Mth.clamp(tintStrength, 0.0f, 1.35f);

        out.litR = Mth.lerp(sunTintW, 1.0f, litR);
        out.litG = Mth.lerp(sunTintW, 1.0f, litG);
        out.litB = Mth.lerp(sunTintW, 1.0f, litB);
        out.shdR = Mth.lerp(shdTintW, 1.0f, shdR);
        out.shdG = Mth.lerp(shdTintW, 1.0f, shdG);
        out.shdB = Mth.lerp(shdTintW, 1.0f, shdB);
        out.hazeR = Mth.clamp(hazeR, 0.02f, 1.0f);
        out.hazeG = Mth.clamp(hazeG, 0.02f, 1.0f);
        out.hazeB = Mth.clamp(hazeB, 0.02f, 1.0f);
        out.cloudTopR = cTopR; out.cloudTopG = cTopG; out.cloudTopB = cTopB;
        out.cloudBotR = cBotR; out.cloudBotG = cBotG; out.cloudBotB = cBotB;
        out.sunlightStrength = Mth.clamp(sunStrength, 0.35f, 1.35f);
        out.fogStartFrac = Mth.clamp(fogStart, 0.15f, 0.85f);
        out.fogDensity = Mth.clamp(fogDens, 0.08f, 0.90f);
        out.fogBloom = Mth.clamp(fogBloom, 0.0f, 0.45f);
        out.blackLiftR = blR; out.blackLiftG = blG; out.blackLiftB = blB;
        out.splitShdR = spShdR; out.splitShdG = spShdG; out.splitShdB = spShdB;
        out.splitHiR = spHiR; out.splitHiG = spHiG; out.splitHiB = spHiB;
        out.vigStrength = vigStr;
        out.grainStrength = grainStr;
        out.godRayBoost = Mth.clamp(godRayBoost, 0.15f, 1.60f);
    }
}

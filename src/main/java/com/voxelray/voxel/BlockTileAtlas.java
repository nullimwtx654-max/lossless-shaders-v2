package com.voxelray.voxel;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.system.MemoryUtil;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Extracts real 16x16 Minecraft block textures from SpriteContents into a 256x256 GL_RGBA8 atlas
 * (16x16 grid of 256 block tiles) for crisp 1:1 block texture reconstruction in water reflections.
 * Main-thread extraction is queued lazily once per unique BlockState and cached permanently.
 */
public final class BlockTileAtlas {
    public static final int ATLAS_TILES_PER_ROW = 16;
    public static final int TILE_SIZE = 16;
    public static final int ATLAS_SIZE = ATLAS_TILES_PER_ROW * TILE_SIZE; // 256x256

    private static final ConcurrentHashMap<BlockState, Integer> TILE_IDS = new ConcurrentHashMap<>(256);
    private static final ConcurrentLinkedQueue<BlockState> PENDING_EXTRACT = new ConcurrentLinkedQueue<>();
    private static final byte[] ATLAS_BYTES = new byte[ATLAS_SIZE * ATLAS_SIZE * 4];
    private static int nextTileId = 1; // 0 = fallback solid
    private static volatile boolean atlasDirty = true;
    private static int glTexId = 0;
    private static boolean texAllocated = false;
    private static ByteBuffer uploadBuf = null;

    private static Field originalImageField = null;
    private static Method getOriginalImageMethod = null;
    private static boolean reflectionChecked = false;

    private BlockTileAtlas() {
    }

    public static int getOrQueueTileId(BlockState state) {
        if (state == null || state.isAir()) return 0;
        Integer id = TILE_IDS.get(state);
        if (id != null) return id;
        synchronized (TILE_IDS) {
            id = TILE_IDS.get(state);
            if (id != null) return id;
            if (nextTileId >= 255) return 0;
            int assigned = nextTileId++;
            TILE_IDS.put(state, assigned);
            PENDING_EXTRACT.add(state);
            return assigned;
        }
    }

    public static int getTintMode(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        if (state.getBlock() == Blocks.GRASS_BLOCK || path.contains("short_grass") || path.contains("tall_grass")
                || path.contains("fern") || path.contains("vine") || path.contains("lily_pad")) {
            return 1; // Grass/foliage green
        }
        if (state.is(BlockTags.LEAVES)) {
            if (path.contains("cherry")) return 5;
            if (path.contains("spruce")) return 3;
            if (path.contains("birch")) return 4;
            return 2; // Oak/jungle/dark oak leaves
        }
        return 0; // Untinted: use exact texture RGB
    }

    /**
     * Called on the main client tick thread to sample real 16x16 pixels from newly discovered BlockStates.
     */
    public static void processPendingOnMainThread() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getBlockRenderer() == null) return;
        int processed = 0;
        BlockState state;
        while (processed < 16 && (state = PENDING_EXTRACT.poll()) != null) {
            Integer tileId = TILE_IDS.get(state);
            if (tileId == null || tileId <= 0 || tileId >= 256) continue;
            extractTile(mc, state, tileId);
            processed++;
        }
    }

    private static NativeImage getSpriteImage(SpriteContents contents) {
        if (!reflectionChecked) {
            reflectionChecked = true;
            try {
                getOriginalImageMethod = SpriteContents.class.getDeclaredMethod("getOriginalImage");
                getOriginalImageMethod.setAccessible(true);
            } catch (Exception ignored) {
            }
            if (getOriginalImageMethod == null) {
                for (Field f : SpriteContents.class.getDeclaredFields()) {
                    if (NativeImage.class.isAssignableFrom(f.getType())) {
                        f.setAccessible(true);
                        originalImageField = f;
                        break;
                    }
                }
            }
        }
        try {
            if (getOriginalImageMethod != null) {
                return (NativeImage) getOriginalImageMethod.invoke(contents);
            }
            if (originalImageField != null) {
                return (NativeImage) originalImageField.get(contents);
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    private static void extractTile(Minecraft mc, BlockState state, int tileId) {
        int tx = (tileId % ATLAS_TILES_PER_ROW) * TILE_SIZE;
        int ty = (tileId / ATLAS_TILES_PER_ROW) * TILE_SIZE;

        TextureAtlasSprite sprite = null;
        try {
            BakedModel model = mc.getBlockRenderer().getBlockModel(state);
            List<BakedQuad> quads = model.getQuads(state, Direction.UP, RandomSource.create(42L));
            if (quads.isEmpty()) {
                quads = model.getQuads(state, Direction.NORTH, RandomSource.create(42L));
            }
            if (quads.isEmpty()) {
                quads = model.getQuads(state, null, RandomSource.create(42L));
            }
            if (!quads.isEmpty()) {
                sprite = quads.get(0).getSprite();
            } else {
                sprite = model.getParticleIcon();
            }
        } catch (Exception ignored) {
        }

        NativeImage img = (sprite != null) ? getSpriteImage(sprite.contents()) : null;
        if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
            int sw = img.getWidth();
            int sh = Math.min(sw, img.getHeight()); // first frame for animated textures
            for (int py = 0; py < TILE_SIZE; py++) {
                int sy = Math.min(sh - 1, (py * sh) / TILE_SIZE);
                for (int px = 0; px < TILE_SIZE; px++) {
                    int sx = Math.min(sw - 1, (px * sw) / TILE_SIZE);
                    int abgr = img.getPixelRGBA(sx, sy);
                    int r = abgr & 0xFF;
                    int g = (abgr >>> 8) & 0xFF;
                    int b = (abgr >>> 16) & 0xFF;
                    int a = (abgr >>> 24) & 0xFF;
                    if (a < 20) {
                        r = 90; g = 130; b = 70;
                    }
                    int dst = ((ty + py) * ATLAS_SIZE + (tx + px)) * 4;
                    ATLAS_BYTES[dst] = (byte) r;
                    ATLAS_BYTES[dst + 1] = (byte) g;
                    ATLAS_BYTES[dst + 2] = (byte) b;
                    ATLAS_BYTES[dst + 3] = (byte) 255;
                }
            }
        } else {
            int col = state.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
            int r = Math.max(28, (col >> 16) & 0xFF);
            int g = Math.max(28, (col >> 8) & 0xFF);
            int b = Math.max(28, col & 0xFF);
            for (int py = 0; py < TILE_SIZE; py++) {
                for (int px = 0; px < TILE_SIZE; px++) {
                    int dst = ((ty + py) * ATLAS_SIZE + (tx + px)) * 4;
                    ATLAS_BYTES[dst] = (byte) r;
                    ATLAS_BYTES[dst + 1] = (byte) g;
                    ATLAS_BYTES[dst + 2] = (byte) b;
                    ATLAS_BYTES[dst + 3] = (byte) 255;
                }
            }
        }
        atlasDirty = true;
    }

    public static int uploadIfDirty() {
        if (glTexId == 0) {
            int prevAct = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
            GL13.glActiveTexture(GL13.GL_TEXTURE0);
            int prevT0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            glTexId = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, glTexId);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevT0);
            GL13.glActiveTexture(prevAct);
        }
        if (!atlasDirty && texAllocated) {
            return glTexId;
        }
        if (uploadBuf == null) {
            uploadBuf = MemoryUtil.memAlloc(ATLAS_SIZE * ATLAS_SIZE * 4);
        }
        uploadBuf.clear();
        uploadBuf.put(ATLAS_BYTES).flip();

        int prevPbo = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
        int prevRowLen = GL11.glGetInteger(GL11.GL_UNPACK_ROW_LENGTH);
        int prevSkipRows = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_ROWS);
        int prevSkipPixels = GL11.glGetInteger(GL11.GL_UNPACK_SKIP_PIXELS);
        int prevAlign = GL11.glGetInteger(GL11.GL_UNPACK_ALIGNMENT);
        int prevAct = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int prevTex0 = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);

            GL11.glBindTexture(GL11.GL_TEXTURE_2D, glTexId);
            if (!texAllocated) {
                GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8,
                        ATLAS_SIZE, ATLAS_SIZE, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, uploadBuf);
                texAllocated = true;
            } else {
                GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0,
                        ATLAS_SIZE, ATLAS_SIZE, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, uploadBuf);
            }
            atlasDirty = false;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, prevTex0);
            GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, prevRowLen);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, prevSkipRows);
            GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, prevSkipPixels);
            GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, prevAlign);
            GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, prevPbo);
            GL13.glActiveTexture(prevAct);
        }
        return glTexId;
    }

    public static void destroy() {
        if (glTexId != 0) {
            GL11.glDeleteTextures(glTexId);
            glTexId = 0;
        }
        if (uploadBuf != null) {
            MemoryUtil.memFree(uploadBuf);
            uploadBuf = null;
        }
        texAllocated = false;
        atlasDirty = true;
    }
}

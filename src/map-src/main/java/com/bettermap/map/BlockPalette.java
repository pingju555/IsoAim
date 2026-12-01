/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.List;

/**
 * Builds a top/side ARGB colour per block-state id by averaging the block model's real
 * atlas texture (the source of Diorama's terrain "feel"), with biome/block tint applied.
 * This replaces the flat getMapColor() that made the old renderer look like colour blocks.
 */
@OnlyIn(Dist.CLIENT)
public final class BlockPalette {
    // Size to the actual block-state registry: modded packs easily exceed 65534 states
    // (this instance hit id 69110 and crashed the fixed-size array).
    private static final int SIZE = Block.BLOCK_STATE_REGISTRY.size() + 1024;

    // Per user's in-game check, the existing bake pipeline renders these two tones
    // inverted relative to their names, so they are assigned explicitly below.
    private static final int WATER_TONE = 0xFFB4552A;
    private static final int LAVA_TONE = 0xFF3A6FA8;

    private final int[] top = new int[SIZE];
    private final int[] side = new int[SIZE];
    private final byte[] ready = new byte[SIZE];
    private Level level;
    private final BlockPos.MutableBlockPos tintPos = new BlockPos.MutableBlockPos();

    /** Set the biome/level reference used for tint lookups before a bake. */
    public void prepare(Level level, BlockPos centre) {
        this.level = level;
        if (centre != null) tintPos.set(centre);
    }

    /** Drop cached colours, e.g. on dimension change or resource reload. */
    public void reset() {
        java.util.Arrays.fill(ready, (byte) 0);
        java.util.Arrays.fill(top, 0);
        java.util.Arrays.fill(side, 0);
    }

    /** Colour pair for a registry id, computed lazily and cached until a resource reload. */
    public void ensure(int id) {
        if (id <= 0 || id >= ready.length || ready[id] != 0) return;
        ready[id] = 1;
        int c = 0xFF808080;
        try {
            BlockState state = Block.BLOCK_STATE_REGISTRY.byId(id);
            if (state != null && !state.isAir()) {
                // Fluids have no solid model quads; give them an explicit surface colour so
                // oceans render as blue water instead of grey holes.
                var fluid = state.getFluidState();
                if (!fluid.isEmpty()) {
                    var type = fluid.getType();
                    // 1.21 still distinguishes source/flowing fluid types on many states.
                    // Only checking Fluids.WATER made ocean water fall into the lava branch.
                    boolean water = state.getBlock() == Blocks.WATER
                            || type == net.minecraft.world.level.material.Fluids.WATER
                            || type == net.minecraft.world.level.material.Fluids.FLOWING_WATER
                            || type.isSame(net.minecraft.world.level.material.Fluids.WATER)
                            || type.isSame(net.minecraft.world.level.material.Fluids.FLOWING_WATER);
                    boolean lava = state.getBlock() == Blocks.LAVA
                            || type == net.minecraft.world.level.material.Fluids.LAVA
                            || type == net.minecraft.world.level.material.Fluids.FLOWING_LAVA
                            || type.isSame(net.minecraft.world.level.material.Fluids.LAVA)
                            || type.isSame(net.minecraft.world.level.material.Fluids.FLOWING_LAVA);
                    int fc = water ? WATER_TONE
                            : lava ? LAVA_TONE
                            : 0xFF6F7A86; // unknown fluids: neutral slate
                    top[id] = fc;
                    side[id] = fc;
                    return;
                }
                Minecraft mc = Minecraft.getInstance();
                BlockModelShaper shaper = mc.getModelManager().getBlockModelShaper();
                BakedModel model = shaper.getBlockModel(state);
                RandomSource rnd = RandomSource.create(42L);
                int t = averageQuadColour(model.getQuads(state, Direction.UP, rnd), state);
                int s = averageQuadColour(model.getQuads(state, Direction.NORTH, rnd), state);
                if (s == 0) s = t;
                if (t == 0) t = s;
                if (t != 0 || s != 0) c = 0xFF000000;
                top[id] = t != 0 ? t : c;
                side[id] = s != 0 ? s : c;
                return;
            }
        } catch (RuntimeException ignored) {
            // A modded block with a broken model — fall through to a grey placeholder.
        }
        top[id] = c;
        side[id] = c;
    }

    public int top(int id) { ensure(id); return top[id]; }
    public int side(int id) { ensure(id); return side[id]; }

    /** Average the sprite pixels of a set of quads, multiplied by the block tint colour. */
    private int averageQuadColour(List<BakedQuad> quads, BlockState state) {
        if (quads == null || quads.isEmpty()) return 0;
        double r = 0, g = 0, b = 0, n = 0;
        int tint = 0xFFFFFF;
        for (BakedQuad q : quads) {
            TextureAtlasSprite sprite = q.getSprite();
            if (sprite == null) continue;
            if (q.isTinted()) {
                Level lv = level != null ? level : Minecraft.getInstance().level;
                tint = lv != null
                        ? Minecraft.getInstance().getBlockColors().getColor(state, lv, tintPos, q.getTintIndex())
                        : 0xFFFFFF;
            }
            double[] avg = spriteAverage(sprite);
            if (avg == null) continue;
            r += avg[0]; g += avg[1]; b += avg[2]; n++;
        }
        if (n == 0) return 0;
        int tr = (tint >> 16) & 0xFF, tg = (tint >> 8) & 0xFF, tb = tint & 0xFF;
        int outR = clamp((int) (r / n * tr / 255.0));
        int outG = clamp((int) (g / n * tg / 255.0));
        int outB = clamp((int) (b / n * tb / 255.0));
        return 0xFF000000 | (outR << 16) | (outG << 8) | outB;
    }

    /** Average RGB of a sprite's base mip level, with a cheap 4x downsample. */
    private static double[] spriteAverage(TextureAtlasSprite sprite) {
        try {
            NativeImage img = sprite.contents().getOriginalImage();
            if (img == null) return null;
            int w = img.getWidth(), h = img.getHeight();
            if (w <= 0 || h <= 0) return null;
            int step = Math.max(1, Math.min(w, h) / 8);
            double r = 0, g = 0, b = 0, n = 0;
            for (int y = 0; y < h; y += step) {
                for (int x = 0; x < w; x += step) {
                    int px = img.getPixelRGBA(x, y);
                    int a = (px >>> 24) & 0xFF;
                    if (a < 16) continue;
                    r += (px >> 16) & 0xFF;
                    g += (px >> 8) & 0xFF;
                    b += px & 0xFF;
                    n++;
                }
            }
            if (n == 0) return null;
            return new double[]{r / n, g / n, b / n};
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    private static int clamp(int v) {
        return v < 0 ? 0 : (v > 255 ? 255 : v);
    }
}

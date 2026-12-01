/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * An unbounded voxel source: block ids are cached in small 16x64x16 tiles loaded on demand
 * from the Level as the raycaster touches them. This removes the old fixed ~96-block window
 * (which caused the empty-map and "one small patch" symptoms) and lets the map cover the
 * whole world without scanning millions of blocks up front.
 *
 * The minX/minY/minZ + sizeX/sizeY/sizeZ fields still describe the CURRENT raycast AABB,
 * set by BakedMapTexture before each bake; get() itself is not limited to that box.
 */
@OnlyIn(Dist.CLIENT)
public final class VoxelGrid {
    private static final int CX = 16, CY = 64, CZ = 16;   // tile dimensions in blocks
    private static final int MIN_WORLD_Y = -64, MAX_WORLD_Y = 320;
    private static final int MAX_TILES = 768;   // ~12 MB bound; enough for one bake's frustum
    private static final int[] OFF_2 = {0, 1};
    private static final int[] OFF_4 = {0, 2, 3};
    private static final int[] OFF_8 = {0, 4, 7};

    public int minX, minY, minZ;
    public int sizeX, sizeY, sizeZ;

    // LRU so a large-zoom bake can't grow the cache without bound.
    private final Map<Long, int[]> tiles = new LinkedHashMap<Long, int[]>(256, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, int[]> eldest) {
            return size() > MAX_TILES;
        }
    };
    private Level level;

    public void setLevel(Level level) {
        this.level = level;
    }

    /** Set the world-space raycast AABB (for DDA clipping) centred on (cx,cz). */
    public void setBounds(int cx, int cz, int halfXZ, int minY, int height) {
        this.minX = cx - halfXZ;
        this.minZ = cz - halfXZ;
        this.minY = minY;
        this.sizeX = halfXZ * 2;
        this.sizeZ = halfXZ * 2;
        this.sizeY = height;
    }

    private static long key(int tx, int ty, int tz) {
        return (((long) tx & 0xFFFFFF) << 40) | (((long) ty & 0xFFF) << 24) | ((long) tz & 0xFFFFFF);
    }

    /** Registry id at a world position (0 = air). Tiles load lazily on first touch. */
    public int get(int x, int y, int z) {
        if (y < MIN_WORLD_Y || y >= MAX_WORLD_Y) return 0;
        int tx = x >> 4, ty = y >> 6, tz = z >> 4;
        long k = key(tx, ty, tz);
        int[] tile = tiles.get(k);
        if (tile == null) {
            tile = load(tx, ty, tz);
            tiles.put(k, tile);
        }
        int lx = x & 15, ly = y & 63, lz = z & 15;
        return tile[(ly * CZ + lz) * CX + lx];
    }

    /**
     * Representative block id for a 1³/2³/4³/8³ cell. The coarse cell starts at
     * (x,y,z); a small top-biased column sample keeps terrain/water surfaces while
     * avoiding a full step³ scan per DDA cell.
     */
    public int getLod(int x, int y, int z, int step) {
        if (step <= 1) return get(x, y, z);
        int[] offsets = step == 2 ? OFF_2 : step == 4 ? OFF_4 : OFF_8;
        int best = 0;
        for (int ox : offsets) {
            for (int oz : offsets) {
                int sx = x + ox, sz = z + oz;
                for (int wy = y + step - 1; wy >= y; wy--) {
                    int id = get(sx, wy, sz);
                    if (id == 0) continue;
                    if (best == 0) best = id;
                    break;
                }
            }
        }
        return best;
    }

    public boolean solid(int x, int y, int z) {
        return get(x, y, z) != 0;
    }

    private int[] load(int tx, int ty, int tz) {
        int[] arr = new int[CX * CY * CZ];
        Level lv = this.level != null ? this.level : Minecraft.getInstance().level;
        if (lv == null) return arr;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int ly = 0; ly < CY; ly++) {
            int wy = (ty << 6) | ly;
            if (wy < MIN_WORLD_Y || wy >= MAX_WORLD_Y || wy >= lv.dimensionType().height() + MIN_WORLD_Y) continue;
            for (int lz = 0; lz < CZ; lz++) {
                int wz = (tz << 4) | lz;
                for (int lx = 0; lx < CX; lx++) {
                    int wx = (tx << 4) | lx;
                    pos.set(wx, wy, wz);
                    BlockState state = lv.getBlockState(pos);
                    if (state.isAir()) continue;
                    // Keep fluids as solid surface so oceans render as water instead of holes.
                    arr[(ly * CZ + lz) * CX + lx] = Block.BLOCK_STATE_REGISTRY.getId(state);
                }
            }
        }
        return arr;
    }

    /** Drop cached tiles (e.g. on dimension change) to bound memory. */
    public void clear() {
        tiles.clear();
    }
}

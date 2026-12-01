/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.mask;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.List;

/**
 * Stateless cutaway classifier shared by view and map. Both sides hold their own
 * {@link Geometry} snapshot and decide when to re-scan; this class keeps no cache.
 *
 * <p>Three ideas are borrowed from WSS's ShopCutawayMask (VoxelShape sizing, floor voting,
 * floor+N layering) but reimplemented from scratch — no WSS classes are referenced.
 */
public final class MaskBuilder {
    private MaskBuilder() {}

    private static final LongSet EMPTY = LongSet.of();
    private static final int MAX_SCAN_VOLUME = 256 * 64 * 256;
    private static final double FLAT_MIN_SPAN = 0.75;
    private static final double FLAT_MAX_HEIGHT = 0.35;
    private static final double TALL_MIN_HEIGHT = 0.75;
    private static final double TALL_MAX_SPAN = 0.40;

    /** Vanilla block tags that behave as attached decorations (parent hidden => hidden). */
    private static final List<TagKey<Block>> ATTACHMENT_TAGS = List.of(
            tag("banners"), tag("ceiling_hanging_signs"), tag("chains"),
            tag("lanterns"), tag("signs"), tag("trapdoors"),
            tag("iron_bars"), tag("fences"), tag("walls")
    );

    private static final int[][] NEIGHBORS = {
            {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}
    };

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.parse(path));
    }

    /**
     * Scans the given box and classifies blocks. Bounds are
     * {@code {minX, minY, minZ, maxX, maxY, maxZ}} (inclusive).
     *
     * @return a snapshot; empty geometry with floor=64 on invalid input
     */
    public static Geometry inspect(Level level, int[] bounds) {
        if (level == null || bounds == null || bounds.length < 6) {
            return new Geometry(64, EMPTY, EMPTY, EMPTY);
        }
        int minX = Math.min(bounds[0], bounds[3]);
        int maxX = Math.max(bounds[0], bounds[3]);
        int minY = Math.min(bounds[1], bounds[4]);
        int maxY = Math.max(bounds[1], bounds[4]);
        int minZ = Math.min(bounds[2], bounds[5]);
        int maxZ = Math.max(bounds[2], bounds[5]);

        long volume = (long) (maxX - minX + 1) * (maxY - minY + 1) * (maxZ - minZ + 1);
        if (volume <= 0 || volume > MAX_SCAN_VOLUME) {
            return new Geometry(64, EMPTY, EMPTY, EMPTY);
        }

        LongSet flatPositions = new LongOpenHashSet();
        LongSet structures = new LongOpenHashSet();
        LongSet attachments = new LongOpenHashSet();
        Int2IntOpenHashMap votes = new Int2IntOpenHashMap();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        for (int y = minY; y <= maxY; y++) {
            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    pos.set(x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if (state.isAir()) continue;

                    boolean attached = false;
                    for (TagKey<Block> tag : ATTACHMENT_TAGS) {
                        if (state.is(tag)) {
                            attached = true;
                            break;
                        }
                    }
                    long packed = pos.asLong();
                    if (attached) {
                        attachments.add(packed);
                        continue;
                    }

                    VoxelShape shape = state.getShape(level, pos);
                    if (shape.isEmpty()) continue;
                    AABB bb = shape.bounds();
                    double sx = bb.maxX - bb.minX;
                    double sy = bb.maxY - bb.minY;
                    double sz = bb.maxZ - bb.minZ;

                    boolean flat = sx >= FLAT_MIN_SPAN && sz >= FLAT_MIN_SPAN && sy <= FLAT_MAX_HEIGHT;
                    boolean tall = sy >= TALL_MIN_HEIGHT && (sx <= TALL_MAX_SPAN || sz <= TALL_MAX_SPAN);
                    if (flat) {
                        flatPositions.add(packed);
                        votes.put(y, votes.get(y) + 1);
                    } else if (tall) {
                        structures.add(packed);
                    }
                }
            }
        }

        int floor = voteFloor(votes, minY);
        LongSet overhead = new LongOpenHashSet();
        for (long packed : flatPositions) {
            if (BlockPos.getY(packed) > floor) {
                overhead.add(packed);
            }
        }
        return new Geometry(floor, structures, overhead, attachments);
    }

    /** Most-voted flat surface, lowest Y on ties; falls back to minY. */
    private static int voteFloor(Int2IntOpenHashMap votes, int fallback) {
        int bestY = fallback;
        int bestCount = -1;
        for (var entry : votes.int2IntEntrySet()) {
            int y = entry.getIntKey();
            int count = entry.getIntValue();
            if (count > bestCount || (count == bestCount && y < bestY)) {
                bestY = y;
                bestCount = count;
            }
        }
        return bestY;
    }

    /**
     * Layering test: top = floor + clamp(retained, 0, 10). Overhead is always hidden;
     * structure above top is hidden; attachments hide when themselves or a neighbouring
     * structure is above top.
     */
    public static boolean hidden(Geometry g, int retained, int x, int y, int z) {
        long packed = BlockPos.asLong(x, y, z);
        if (g.overhead().contains(packed)) return true;
        int top = g.floor() + Math.max(0, Math.min(10, retained));
        if (y > top && g.structure().contains(packed)) return true;
        if (!g.attachments().contains(packed)) return false;
        if (y > top) return true;
        for (int[] d : NEIGHBORS) {
            long np = BlockPos.asLong(x + d[0], y + d[1], z + d[2]);
            if (y + d[1] > top && g.structure().contains(np)) return true;
        }
        return false;
    }
}

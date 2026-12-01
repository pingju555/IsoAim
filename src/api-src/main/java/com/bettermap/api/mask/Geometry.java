/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.mask;

import it.unimi.dsi.fastutil.longs.LongSet;

/**
 * Classification result of {@link MaskBuilder#inspect(net.minecraft.world.level.Level, int[])}.
 * Positions are packed with {@link net.minecraft.core.BlockPos#asLong(int, int, int)}.
 *
 * <p>Immutable snapshot: each side (view / map) holds its own copy and may re-scan when
 * chunks change. The api itself keeps no state.
 */
public record Geometry(
        int floor,
        LongSet structure,
        LongSet overhead,
        LongSet attachments
) {
    public Geometry {
        structure = LongSet.of(structure.toLongArray());
        overhead = LongSet.of(overhead.toLongArray());
        attachments = LongSet.of(attachments.toLongArray());
    }
}

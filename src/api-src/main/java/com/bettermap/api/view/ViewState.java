/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.view;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.joml.Matrix4f;

/**
 * Immutable view state published by the view mod and consumed by the map mod.
 * The projection matrix is a snapshot; consumers must not mutate it.
 */
public record ViewState(
        boolean active,
        float yaw,
        float pitch,
        float span,
        double centerX,
        double centerY,
        double centerZ,
        ResourceKey<Level> dimension,
        float progress,
        Matrix4f projection
) {
    /** Fixed isometric fallback used when the view mod is absent. */
    public static final ViewState FALLBACK = new ViewState(
            false, 45.0f, 35.26439f, 48.0f,
            0.0, 64.0, 0.0, Level.OVERWORLD,
            0.0f, new Matrix4f()
    );

    public boolean orthographic() {
        return active && progress > 0.0f;
    }
}

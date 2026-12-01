/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.view;

/** A named orthographic camera configuration. Built-ins are immutable; custom ones can be edited. */
public record ViewPreset(
        String name,
        float yaw,
        float pitch,
        float span,
        float standoff,
        boolean builtin
) {
    /** Pitch range is nearly unrestricted; ground clipping is handled by a dynamic camera
     * standoff instead (see ViewStateManager.standoff), so the mouse is never locked. */
    public static final float MIN_PITCH = 5.0f;
    public static final float MAX_PITCH = 89.0f;
    /** View span (vertical size in blocks) limits, shared by presets and live zoom. */
    public static final float MIN_SPAN = 8.0f;
    public static final float MAX_SPAN = 128.0f;

    public static final ViewPreset ISOMETRIC = new ViewPreset(
            "isometric", 45.0f, 35.26439f, 48.0f, 32.0f, true);
    public static final ViewPreset TOP_DOWN = new ViewPreset(
            "top_down", 0.0f, MAX_PITCH, 48.0f, 32.0f, true);
    public static final ViewPreset LOW_ANGLE = new ViewPreset(
            "low_angle", 45.0f, 25.0f, 48.0f, 32.0f, true);
    public static final ViewPreset[] BUILTINS = {ISOMETRIC, TOP_DOWN, LOW_ANGLE};

    public ViewPreset {
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("preset name must not be blank");
        }
        pitch = Math.max(MIN_PITCH, Math.min(MAX_PITCH, pitch));
        span = Math.max(MIN_SPAN, Math.min(MAX_SPAN, span));
    }
}

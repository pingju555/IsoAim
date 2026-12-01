/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.ViewKeys;
import com.bettermap.view.ViewStateManager;
import java.nio.DoubleBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Cursor handling follows IsometricProjection: while the orthographic view is active the
 * pointer is free and visible, and normal mouse movement never rotates the view. Holding
 * the rotate key captures the pointer and feeds raw mouse deltas into yaw / pitch.
 */
@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
    @Shadow
    private double xpos;

    @Shadow
    private double ypos;

    @Shadow
    public abstract double getXVelocity();

    @Shadow
    public abstract double getYVelocity();

    /** Keep the cursor free when vanilla re-grabs it (focus change, GUI close, etc.). */
    @Inject(method = {"grabMouse", "releaseMouse"}, at = @At("RETURN"))
    private void bettermap$freeCursor(CallbackInfo ci) {
        if (!ViewStateManager.renderingOrthographic() || ViewKeys.rotating()) {
            return;
        }
        long window = Minecraft.getInstance().getWindow().getWindow();
        GLFW.glfwSetInputMode(window, GLFW.GLFW_CURSOR, GLFW.GLFW_CURSOR_NORMAL);
        try (MemoryStack stack = MemoryStack.stackPush()) {
            DoubleBuffer currentX = stack.mallocDouble(1);
            DoubleBuffer currentY = stack.mallocDouble(1);
            GLFW.glfwGetCursorPos(window, currentX, currentY);
            this.xpos = currentX.get(0);
            this.ypos = currentY.get(0);
        }
    }

    /** The rotate key turns yaw and pitch; otherwise mouse look is disabled in this view. */
    @Inject(method = "turnPlayer", at = @At("HEAD"), cancellable = true)
    private void bettermap$rotateView(double delta, CallbackInfo ci) {
        if (!ViewStateManager.renderingOrthographic()) {
            return;
        }
        if (ViewKeys.rotating()) {
            ViewStateManager.rotateFromMouse(this.getXVelocity(), this.getYVelocity());
        }
        ci.cancel();
    }
}

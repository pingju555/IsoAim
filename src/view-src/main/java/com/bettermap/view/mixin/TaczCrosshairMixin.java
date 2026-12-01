/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.CursorPicking;
import com.bettermap.view.CursorStyle;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * TACZ's gun crosshair and hit marker are drawn around the screen centre. In the
 * orthographic view the cursor is elsewhere, so shift both to the free cursor and apply
 * the same zoom-linked scale as BetterMap's own reticle. Raw string target keeps this
 * mixin optional when TACZ is not installed.
 */
@Mixin(targets = "com.tacz.guns.client.event.RenderCrosshairEvent")
abstract class TaczCrosshairMixin {
    private static boolean crosshairPushed;
    private static boolean markerPushed;

    /**
     * TACZ's reticle bails out unless the camera is first person; the orthographic view
     * uses THIRD_PERSON_BACK, so without this redirect the push/pop below wraps an empty
     * method and the gun crosshair never draws at all.
     */
    @Redirect(
            method = "renderCrosshair",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/client/CameraType;isFirstPerson()Z"))
    private static boolean bettermap$taczCrosshairFirstPerson(CameraType cameraType) {
        return CursorPicking.controlling() || cameraType.isFirstPerson();
    }

    @Inject(method = "renderCrosshair", at = @At("HEAD"))
    private static void bettermap$taczCrosshairPush(GuiGraphics graphics, Window window,
                                                    CallbackInfo ci) {
        if (!CursorPicking.controlling()) {
            return;
        }
        push(graphics, window);
        crosshairPushed = true;
    }

    @Inject(method = "renderCrosshair", at = @At("RETURN"))
    private static void bettermap$taczCrosshairPop(GuiGraphics graphics, Window window,
                                                   CallbackInfo ci) {
        if (!crosshairPushed) {
            return;
        }
        graphics.pose().popPose();
        crosshairPushed = false;
    }

    @Inject(method = "renderHitMarker", at = @At("HEAD"))
    private static void bettermap$taczMarkerPush(GuiGraphics graphics, Window window,
                                                 CallbackInfo ci) {
        if (!CursorPicking.controlling()) {
            return;
        }
        push(graphics, window);
        markerPushed = true;
    }

    @Inject(method = "renderHitMarker", at = @At("RETURN"))
    private static void bettermap$taczMarkerPop(GuiGraphics graphics, Window window,
                                                CallbackInfo ci) {
        if (!markerPushed) {
            return;
        }
        graphics.pose().popPose();
        markerPushed = false;
    }

    private static void push(GuiGraphics graphics, Window window) {
        float cursorX = CursorStyle.cursorGuiX();
        float cursorY = CursorStyle.cursorGuiY();
        float centreX = window.getGuiScaledWidth() * 0.5f;
        float centreY = window.getGuiScaledHeight() * 0.5f;
        float scale = CursorStyle.crosshairScale();
        graphics.pose().pushPose();
        graphics.pose().translate(cursorX, cursorY, 0.0f);
        graphics.pose().scale(scale, scale, 1.0f);
        graphics.pose().translate(-centreX, -centreY, 0.0f);
    }
}

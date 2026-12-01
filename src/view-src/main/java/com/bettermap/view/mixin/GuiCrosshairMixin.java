/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.CursorPicking;
import com.bettermap.view.ViewKeys;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Take full ownership of the crosshair while the orthographic view is active.
 *
 * <p>Vanilla's {@code renderCrosshair} starts with
 * {@code if (!options.getCameraType().isFirstPerson()) return;}. The orthographic view
 * runs as THIRD_PERSON_BACK, so that whole method — including Dynamic Crosshair's
 * {@code @WrapOperation} on its blitSprite — never executes. Redirecting blitSprite
 * coordinates or the camera type inside that dead method cannot work.
 *
 * <p>Instead we cancel it here and draw the crosshair ourselves from
 * {@link com.bettermap.view.CursorStyle} on RenderGuiEvent.Post: Dynamic Crosshair's
 * own renderer is invoked directly for its currently computed style (which already
 * reflects the cursor hit result and held item), and our reticle is the fallback when
 * DCH decides not to draw.
 */
@Mixin(value = Gui.class, priority = 800)
public abstract class GuiCrosshairMixin {
    @Inject(
            method = "renderCrosshair(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void bettermap$takeOverCrosshair(CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (CursorPicking.controlling() && !ViewKeys.rotating() && !mc.options.hideGui) {
            ci.cancel();
        }
    }
}

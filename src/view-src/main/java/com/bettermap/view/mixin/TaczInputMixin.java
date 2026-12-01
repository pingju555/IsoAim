/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view.mixin;

import com.bettermap.view.CursorPicking;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * TACZ gates every client input handler behind {@code MouseHandler.isMouseGrabbed()}.
 * The orthographic view deliberately keeps the pointer free, so that gate would make all
 * guns inert (no fire, no ADS, no reload). Treat this view as "in game" for TACZ only.
 */
@Mixin(targets = "com.tacz.guns.util.InputExtraCheck")
abstract class TaczInputMixin {
    @Inject(method = "isInGame", at = @At("HEAD"), cancellable = true)
    private static void bettermap$orthographicIsInGame(CallbackInfoReturnable<Boolean> cir) {
        if (CursorPicking.controlling()) {
            cir.setReturnValue(true);
        }
    }
}

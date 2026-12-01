/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.bettermap.api.view.ViewState;
import com.bettermap.api.view.ViewStateChangedEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;

/** Caches the latest published view state. Falls back to a fixed isometric view. */
@OnlyIn(Dist.CLIENT)
public final class MapState {
    private static final String VIEW_MOD = "bettermap_view";

    private static volatile ViewState current = ViewState.FALLBACK;
    private static volatile boolean viewLoaded = false;

    private MapState() {
    }

    public static void init() {
        viewLoaded = ModList.get().isLoaded(VIEW_MOD);
        NeoForge.EVENT_BUS.addListener(MapState::onViewState);
    }

    private static void onViewState(ViewStateChangedEvent event) {
        current = event.state();
    }

    /** Latest view state; FALLBACK when the view mod is absent. */
    public static ViewState get() {
        return viewLoaded ? current : ViewState.FALLBACK;
    }

    public static boolean viewPresent() {
        return viewLoaded;
    }
}

/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.view;

import net.neoforged.bus.api.Event;

/** Posted on the NeoForge event bus whenever the orthographic view state changes. */
public final class ViewStateChangedEvent extends Event {
    private final ViewState state;

    public ViewStateChangedEvent(ViewState state) {
        this.state = state;
    }

    public ViewState state() {
        return state;
    }
}

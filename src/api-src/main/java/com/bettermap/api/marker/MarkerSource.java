/*
 * BetterMap — api
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.api.marker;

/** A provider of semantic markers. The map mod calls collect() when rebuilding its layers. */
public interface MarkerSource {
    void collect(java.util.function.Consumer<SemanticMarker> sink);
}

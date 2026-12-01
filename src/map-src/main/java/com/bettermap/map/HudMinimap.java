/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Small fixed minimap in the top-right corner, top-down, following the player. */
@OnlyIn(Dist.CLIENT)
public final class HudMinimap {
    private static final int SIZE = 160;
    private static final int MARGIN = 8;

    private boolean enabled = true;
    private int frameCounter = 0;

    public void toggle() { enabled = !enabled; }
    public boolean enabled() { return enabled; }

    public void render(GuiGraphics g) {
        if (!enabled) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null) return;

        int x = mc.getWindow().getGuiScaledWidth() - SIZE - MARGIN;
        int y = MARGIN;

        // Throttle HUD rebakes: at most one per 4 frames; the texture itself also
        // skips work if nothing changed, so idle frames cost nothing.
        if (++frameCounter >= 4) {
            frameCounter = 0;
            MapScene.updateHud();
        }

        g.enableScissor(x, y, x + SIZE, y + SIZE);
        // 9-arg blit: UV 0..0+1 over a SIZE-square quad (texW/H=SIZE -> no repeat tile).
        g.blit(MapScene.HUD_TEX.location(), x, y, 0.0f, 0.0f, SIZE, SIZE, SIZE, SIZE);

        // Player marker at the centre.
        g.fill(x + SIZE / 2 - 2, y + SIZE / 2 - 2, x + SIZE / 2 + 2, y + SIZE / 2 + 2, 0xFFFFFF00);
        drawWaypoints(g, x, y);
        g.disableScissor();

        // Frame + label.
        g.fill(x - 1, y - 1, x, y + SIZE + 1, 0xFF888888);
        g.fill(x + SIZE, y - 1, x + SIZE + 1, y + SIZE + 1, 0xFF888888);
        g.fill(x - 1, y - 1, x + SIZE + 1, y, 0xFF888888);
        g.fill(x - 1, y + SIZE, x + SIZE + 1, y + SIZE + 1, 0xFF888888);
        g.drawString(mc.font, "Map", x + 4, y + 4, 0xFFFFFF);
    }

    private void drawWaypoints(GuiGraphics g, int ox, int oy) {
        Minecraft mc = Minecraft.getInstance();
        String dim = mc.level.dimension().location().toString();
        for (WaypointStore.Waypoint wp : WaypointStore.all()) {
            if (!wp.dimension().equals(dim)) continue;
            MapCamera.ScreenPoint p = MapScene.HUD_CAMERA.project(
                    (float) wp.x(), (float) wp.y() + 1.0f, (float) wp.z(), SIZE);
            int sx = ox + (int) p.x();
            int sy = oy + (int) p.y();
            if (sx < ox || sx > ox + SIZE || sy < oy || sy > oy + SIZE) continue;
            g.fill(sx - 2, sy - 2, sx + 2, sy + 2, 0xFFFF5533);
        }
    }
}

/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/**
 * Compact attitude indicator for orthographic elytra flight.
 *
 * <p>The camera always looks at the player, so the horizon gives no cue about which way
 * the character is actually steering. Two gauges (yaw / pitch) make the flight state
 * readable; without them the cursor-to-direction mapping is impossible to judge.
 */
public final class FlightHud {
    private static final int PANEL_WIDTH = 132;
    private static final int PANEL_HEIGHT = 82;
    /** Full-scale AGL for the altitude bar, in blocks. */
    private static final float ALT_FULL_SCALE = 64.0f;
    private static final int GAUGE_WIDTH = 116;
    private static final int TEXT = 0xFFFFFF;
    private static final int PANEL_BG = 0x90000000;
    private static final int TRACK = 0x60FFFFFF;
    private static final int NEEDLE = 0xFFFFCC44;
    private static final int CENTRE = 0x80FFFFFF;

    private FlightHud() {
    }

    public static void render(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!FlightControl.flying() || mc.options.hideGui || mc.player == null) {
            return;
        }
        GuiGraphics gui = event.getGuiGraphics();
        int x = gui.guiWidth() - PANEL_WIDTH - 8;
        int y = 8;

        gui.fill(x, y, x + PANEL_WIDTH, y + PANEL_HEIGHT, PANEL_BG);
        // Yaw gauge is the RELATIVE offset still to be turned; it decays to zero as the
        // cursor springs back to centre. Pitch is absolute and kept where the player set it.
        float yawErr = FlightControl.yawError();
        float pitch = mc.player.getXRot();
        // ASCII-only labels: no font fallback / glyph lookup on a per-frame HUD.
        gui.drawString(mc.font, FlightControl.modeLabel(), x + 6, y + 5, TEXT);
        gui.drawString(mc.font, "YAW OFF", x + 6, y + 18, TEXT);
        gui.drawString(mc.font, "PITCH", x + 6, y + 38, TEXT);
        gui.drawString(mc.font, yawText(yawErr), x + PANEL_WIDTH - 46, y + 18, TEXT);
        gui.drawString(mc.font, yawText(pitch), x + PANEL_WIDTH - 46, y + 38, TEXT);
        gauge(gui, x + 8, y + 28, yawErr / FlightControl.maxYawOffset());
        gauge(gui, x + 8, y + 48, pitch / 60.0f);

        // Altitude: absolute Y (F3 value) and AGL from the throttled block scan.
        float[] alt = FlightControl.altitude();
        gui.drawString(mc.font, "ALT", x + 6, y + 58, TEXT);
        gui.drawString(mc.font, "Y" + Math.round(alt[0]) + " AGL" + Math.round(alt[2]),
                x + PANEL_WIDTH - 66, y + 58, TEXT);
        altitudeBar(gui, x + 8, y + 72, alt[2] / ALT_FULL_SCALE);
    }

    private static String yawText(float value) {
        int rounded = Math.round(value);
        return (rounded >= 0 ? "+" : "") + rounded;
    }

    /** AGL bar: fills left→right, full at {@link #ALT_FULL_SCALE} blocks above ground. */
    private static void altitudeBar(GuiGraphics gui, int x, int y, float value) {
        int fill = (int) (Mth.clamp(value, 0.0f, 1.0f) * GAUGE_WIDTH);
        gui.fill(x, y, x + GAUGE_WIDTH, y + 4, TRACK);
        if (fill > 0) {
            gui.fill(x, y, x + fill, y + 4, NEEDLE);
        }
    }

    /** Horizontal gauge: -1 at the left edge, +1 at the right, centre mark at zero. */
    private static void gauge(GuiGraphics gui, int x, int y, float value) {
        int half = GAUGE_WIDTH / 2;
        int centreX = x + half;
        gui.fill(x, y + 2, x + GAUGE_WIDTH, y + 4, TRACK);
        gui.fill(centreX - 1, y, centreX + 1, y + 6, CENTRE);
        int px = centreX + (int) (Mth.clamp(value, -1.0f, 1.0f) * (half - 2));
        gui.fill(px - 1, y - 1, px + 1, y + 7, NEEDLE);
    }
}

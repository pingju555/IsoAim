/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Full-screen 3D world map. Drag to rotate, wheel to zoom, WASD to pan. */
@OnlyIn(Dist.CLIENT)
public final class WorldMapScreen extends Screen {
    private boolean dragging = false;

    public WorldMapScreen() {
        super(Component.translatable("screen.bettermap_map.world_map"));
    }

    @Override
    protected void init() {
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        this.renderBackground(g, mouseX, mouseY, partialTick);
        int size = Math.min(this.width, this.height);
        int ox = (this.width - size) / 2;
        int oy = (this.height - size) / 2;

        if (MapScene.CAMERA.followPlayer()) {
            MapScene.CAMERA.setFollowPlayer(false);
        }
        MapScene.updateWorld();

        // Draw the whole 256x256 bake once across the viewport. UV offset 0, texW/H=size
        // makes UV span exactly 0..1 (the 6-arg blit overload hardcodes texW/H=256 and
        // would repeat-tile whenever size > 256).
        g.blit(MapScene.WORLD_TEX.location(), ox, oy, 0.0f, 0.0f, size, size, size, size);

        drawWaypoints(g, ox, oy, size);

        g.fill(6, 6, 320, 76, 0x99000000);
        g.drawString(Minecraft.getInstance().font,
                Component.translatable("screen.bettermap_map.world_map").getString(), 12, 12, 0xFFFFFF);
        g.drawString(Minecraft.getInstance().font,
                String.format("yaw %.0f (%d/8)  pitch %.0f  lod %d  zoom %.0f  center %.0f,%.0f",
                        MapScene.CAMERA.yaw(), MapScene.CAMERA.yawIndex() + 1,
                        MapScene.CAMERA.pitch(), MapScene.CAMERA.zoomIndex(),
                        MapScene.CAMERA.zoom(),
                        MapScene.CAMERA.centerX(), MapScene.CAMERA.centerZ()),
                12, 30, 0xFFCCCCCC);
        g.drawString(Minecraft.getInstance().font,
                "drag/QE=rotate  wheel=lod  P/1-5=pitch  WASD=pan  B=waypoint  ESC=close", 12, 48, 0xFFAAAAAA);
    }

    private void drawWaypoints(GuiGraphics g, int ox, int oy, int size) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        String dim = mc.level.dimension().location().toString();
        for (WaypointStore.Waypoint wp : WaypointStore.all()) {
            if (!wp.dimension().equals(dim)) continue;
            MapCamera.ScreenPoint p = MapScene.CAMERA.project(
                    (float) wp.x(), (float) wp.y() + 1.0f, (float) wp.z(), size);
            int sx = ox + (int) p.x();
            int sy = oy + (int) p.y();
            if (sx < ox || sx > ox + size || sy < oy || sy > oy + size) continue;
            g.fill(sx - 3, sy - 3, sx + 3, sy + 3, 0xFFFF5533);
            g.drawString(mc.font, wp.name(), sx + 5, sy - 5, 0xFFFFFF55);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            dragging = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0) {
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (dragging && button == 0) {
            // Horizontal drag rotates the map; pitch is fixed to a selectable step.
            MapScene.CAMERA.rotateYaw((float) -dx * 0.5f);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        MapScene.CAMERA.zoomBy(scrollY > 0 ? 0.9f : 1.1f);
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        float pan = MapScene.CAMERA.zoom() * 0.1f;
        switch (keyCode) {
            case 87 -> { MapScene.CAMERA.pan(0, -pan); return true; } // W
            case 83 -> { MapScene.CAMERA.pan(0, pan); return true; }  // S
            case 65 -> { MapScene.CAMERA.pan(-pan, 0); return true; } // A
            case 68 -> { MapScene.CAMERA.pan(pan, 0); return true; }  // D
            case 80 -> { MapScene.CAMERA.cyclePitch(); return true; } // P: cycle pitch
            case 81 -> { MapScene.CAMERA.rotateYawSteps(-1); return true; } // Q: previous yaw step
            case 69 -> { MapScene.CAMERA.rotateYawSteps(1); return true; }  // E: next yaw step
            case 49, 50, 51, 52, 53 -> { // 1-5: pick a pitch step directly
                int idx = keyCode - 49;
                if (idx < MapCamera.PITCH_STEPS.length) {
                    MapScene.CAMERA.setPitch(MapCamera.PITCH_STEPS[idx]);
                    return true;
                }
                return false;
            }
            default -> { return super.keyPressed(keyCode, scanCode, modifiers); }
        }
    }
}

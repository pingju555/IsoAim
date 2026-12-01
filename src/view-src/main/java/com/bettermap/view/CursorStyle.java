/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.joml.Matrix4f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Crosshair drawn at the free cursor while the orthographic view is active.
 *
 * <p>Vanilla's {@code renderCrosshair} is cancelled by {@code GuiCrosshairMixin} in this
 * view (it otherwise returns immediately in third person, taking Dynamic Crosshair's
 * blitSprite wrapper down with it). This class is now the single drawing point:
 *
 * <ul>
 *   <li>When DCH says it would show a crosshair ({@code shouldShowCrosshair}, i.e. the
 *       cursor target is in reach and matches the held item), we call DCH's own public
 *       {@code CrosshairRenderer.render(gui, x, y)} directly. Its active style — tool
 *       square, block diamond, entity diagonal, interact brackets, etc. — is preserved.
 *   <li>Otherwise we draw a small inverted reticle so the cursor is always visible.
 * </ul>
 *
 * <p>All DCH access is reflective; the view jar keeps no hard dependency on the mod.
 */
public final class CursorStyle {
    private static final Logger LOGGER = LoggerFactory.getLogger("bettermap_view");
    private static boolean dchResolved;
    private static boolean scaleLogged;
    private static Method dchShouldShow;
    private static Field dchForceShow;
    private static Method dchPreRender;
    private static Method dchRender;
    private static Method dchPostRender;

    private CursorStyle() {
    }

    private static void resolveDch() {
        if (dchResolved) {
            return;
        }
        dchResolved = true;
        if (!ModList.get().isLoaded("dynamiccrosshair")) {
            return;
        }
        try {
            Class<?> handler = Class.forName("mod.crend.dynamiccrosshair.component.CrosshairHandler");
            dchShouldShow = handler.getMethod("shouldShowCrosshair");
            dchForceShow = handler.getField("forceShowCrosshair");
            Class<?> renderer = Class.forName("mod.crend.dynamiccrosshair.render.CrosshairRenderer");
            dchPreRender = renderer.getMethod("preRender");
            dchRender = renderer.getMethod("render", GuiGraphics.class, int.class, int.class);
            dchPostRender = renderer.getMethod("postRender");
            LOGGER.info("[bettermap-view] DCH crosshair bridge resolved");
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("[bettermap-view] DCH crosshair bridge unavailable", e);
        }
    }

    /** Mirrors DCH's own guard in wrapRender: forceShow || shouldShowCrosshair(). */
    private static boolean dchWillRender() {
        resolveDch();
        if (dchRender == null) {
            return false;
        }
        try {
            if (dchForceShow != null && dchForceShow.getBoolean(null)) {
                return true;
            }
            return dchShouldShow != null && (Boolean) dchShouldShow.invoke(null);
        } catch (ReflectiveOperationException e) {
            LOGGER.warn("[bettermap-view] failed to read Dynamic Crosshair state", e);
            return false;
        }
    }

    /**
     * Invoke DCH's real renderer at the cursor. preRender/postRender set and restore the
     * shader colour and blend state exactly as DCH's own wrapRender does; the FBO blit
     * reads the current GUI pose, which here is the clean GUI pose (no scaled wrapper).
     */
    private static boolean drawDchCrosshair(GuiGraphics gui, int x, int y) {
        if (dchRender == null) {
            return false;
        }
        try {
            dchPreRender.invoke(null);
            dchRender.invoke(null, gui, x, y);
            dchPostRender.invoke(null);
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[bettermap-view] DCH crosshair render failed", e);
            return false;
        }
    }

    /** Built-in preset span: the reticle is drawn at full size at this zoom level. */
    private static final float REFERENCE_SPAN = 48.0f;
    /** Never shrink the reticle below 65%, however far the orthographic view is zoomed out. */
    private static final float MIN_CROSSHAIR_SCALE = 0.65f;

    /**
     * Zoom-linked reticle size. Zooming out grows {@link ViewStateManager#span()}, so the
     * reticle shrinks with the world; zooming in never enlarges it past 100%. The 65%
     * floor keeps the cursor usable at the maximum span.
     */
    public static float crosshairScale() {
        float span = Math.max(1.0f, ViewStateManager.span());
        return Math.max(MIN_CROSSHAIR_SCALE, Math.min(1.0f, REFERENCE_SPAN / span));
    }

    /** Cursor X in GUI-scaled coordinates. */
    public static int cursorGuiX() {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        return (int) (mc.mouseHandler.xpos() * (double) window.getGuiScaledWidth()
                / (double) window.getScreenWidth());
    }

    /** Cursor Y in GUI-scaled coordinates. */
    public static int cursorGuiY() {
        Minecraft mc = Minecraft.getInstance();
        Window window = mc.getWindow();
        return (int) (mc.mouseHandler.ypos() * (double) window.getGuiScaledHeight()
                / (double) window.getScreenHeight());
    }

    public static void render(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || !CursorPicking.controlling() || ViewKeys.rotating()) {
            return;
        }
        // A held TACZ gun draws its own reticle (and hit marker) through
        // TaczCrosshairMixin, relocated to the cursor. Don't stack DCH or the fallback
        // dot on top of it.
        if (TaczCompat.holdsGun()) {
            return;
        }
        GuiGraphics gui = event.getGuiGraphics();
        // DCH receives blitSprite-style top-left coordinates for a 15x15 sprite.
        int x = cursorGuiX() - 7;
        int y = cursorGuiY() - 7;
        float scale = crosshairScale();
        float cx = x + 7.0f;
        float cy = y + 7.0f;
        if (!scaleLogged) {
            scaleLogged = true;
            LOGGER.info("[bettermap-view] crosshair scale: span={} scale={} pose={}",
                    ViewStateManager.span(), scale, (float) Math.sqrt(scale));
        }

        if (dchWillRender()) {
            // DCH renders into an offscreen FBO using the current GUI pose, then blits
            // that FBO back using the same pose. The pose is applied twice, so feed it
            // sqrt(scale) around the cursor to end up at exactly `scale` on screen.
            float poseScale = (float) Math.sqrt(scale);
            gui.pose().pushPose();
            gui.pose().translate(cx, cy, 0.0f);
            gui.pose().scale(poseScale, poseScale, 1.0f);
            gui.pose().translate(-cx, -cy, 0.0f);
            boolean drawn;
            try {
                drawn = drawDchCrosshair(gui, x, y);
            } finally {
                gui.pose().popPose();
            }
            if (drawn) {
                return;
            }
        }
        drawFallback(gui, cx, cy, scale);
    }

    /** Inverted reticle used when DCH has no crosshair for the current target/item. */
    private static void drawFallback(GuiGraphics gui, float cx, float cy, float scale) {
        gui.flush();
        RenderSystem.disableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.ONE_MINUS_DST_COLOR,
                GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
        try {
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            BufferBuilder buffer = Tesselator.getInstance().begin(
                    VertexFormat.Mode.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            Matrix4f matrix = gui.pose().last().pose();
            buffer.addVertex(matrix, cx, cy, 0.0f).setColor(-1);
            float radius = 2.5f * scale;
            for (int vertex = 0; vertex <= 12; vertex++) {
                double angle = (double) (-vertex) * Math.PI / 6.0;
                buffer.addVertex(matrix,
                        cx + radius * (float) Math.cos(angle),
                        cy + radius * (float) Math.sin(angle), 0.0f).setColor(-1);
            }
            MeshData mesh = buffer.buildOrThrow();
            BufferUploader.drawWithShader(mesh);
        } finally {
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
        }
    }
}

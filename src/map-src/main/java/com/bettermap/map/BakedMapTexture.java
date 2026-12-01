/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Owns one DynamicTexture and composes it from cached baked tiles.
 *
 * Tiles are keyed by (view, layer, tileU, tileV, lod), following Diorama's cache shape
 * with one HUD-oriented addition: view steps are part of the key instead of clearing
 * the cache. A direction change still rebuilds the visible tiles once, but switching
 * back to a previously used direction reuses its cached tiles instead of stuttering.
 */
@OnlyIn(Dist.CLIENT)
public final class BakedMapTexture implements AutoCloseable {
    private static final int TILE_PX = 64;
    private static final int MAX_TILES = 320;
    private static final long TILE_TTL_NS = 45L * 1_000_000_000L;

    private static int nextId = 0;

    private final ResourceLocation location;
    private final DynamicTexture texture;
    private final NativeImage pixels;
    private final int texSize;
    private final IsoBaker baker = new IsoBaker();
    private final BlockPalette palette = new BlockPalette();
    private final VoxelGrid grid = new VoxelGrid();

    private final Map<TileKey, CachedTile> tiles = new LinkedHashMap<TileKey, CachedTile>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<TileKey, CachedTile> eldest) {
            if (size() > MAX_TILES) {
                eldest.getValue().close();
                return true;
            }
            return false;
        }
    };

    private int lastDimHash = 0;
    private int lastViewKey = Integer.MIN_VALUE;
    private float lastYaw = Float.NaN, lastPitch = Float.NaN;
    private int lastLod = -1;
    private float lastCX = Float.NaN, lastCY = Float.NaN, lastCZ = Float.NaN;
    private long lastBakeNanos = 0;

    /** Minimum real time between texture uploads; avoids needless GPU work while dragging. */
    private long minBakeIntervalMs = 0;
    private boolean registered = false;

    public void setMinBakeIntervalMs(long ms) {
        this.minBakeIntervalMs = ms;
    }

    public BakedMapTexture(String name, int texSize) {
        this.texSize = texSize;
        location = ResourceLocation.fromNamespaceAndPath("bettermap_map", "baked_" + (nextId++) + "_" + name);
        pixels = new NativeImage(NativeImage.Format.RGBA, texSize, texSize, false);
        texture = new DynamicTexture(pixels);
        // Do NOT touch TextureManager here. Static fields of MapScene may be
        // constructed during mod construction, before Minecraft's TextureManager
        // exists. Registration is deferred to the first client tick / update.
    }

    /** Register the texture once the client is fully initialised. */
    public void ensureRegistered() {
        if (registered) return;
        Minecraft.getInstance().getTextureManager().register(location, texture);
        registered = true;
    }

    public ResourceLocation location() {
        return location;
    }

    /**
     * Recompose the texture when the camera/centre changed or cached tiles expired.
     * Missing tiles are raycast once and then reused by later pans/zooms at the same LOD.
     */
    public void update(float yaw, float pitch, float zoom, float cx, float cy, float cz, boolean force) {
        Level level = Minecraft.getInstance().level;
        if (level == null) return;
        ensureRegistered();

        long now = System.nanoTime();
        int dimHash = level.dimension().location().hashCode();
        if (dimHash != lastDimHash) {
            grid.clear();
            palette.reset();
            clearTiles();
            lastDimHash = dimHash;
            lastViewKey = Integer.MIN_VALUE;
            force = true;
        }

        int viewKey = Objects.hash((int) yaw, (int) pitch, texSize);
        if (viewKey != lastViewKey) {
            lastViewKey = viewKey;
            force = true;
        }

        int lod = MapCamera.lodFor(zoom);
        boolean camChanged = yaw != lastYaw || pitch != lastPitch || lod != lastLod;
        boolean centerChanged = Math.abs(cx - lastCX) > 0.25f
                || Math.abs(cy - lastCY) > 0.25f
                || Math.abs(cz - lastCZ) > 0.25f;
        boolean expired = tilesExpired(now, viewKey);
        if (!force && !camChanged && !centerChanged && !expired) return;
        if (!force && minBakeIntervalMs > 0) {
            if ((now - lastBakeNanos) / 1_000_000L < minBakeIntervalMs) return;
        }

        grid.setLevel(level);
        compose(level, yaw, pitch, zoom, lod, cx, cy, cz, now);
        texture.upload();

        lastBakeNanos = now;
        lastYaw = yaw;
        lastPitch = pitch;
        lastLod = lod;
        lastCX = cx;
        lastCY = cy;
        lastCZ = cz;
    }

    private void compose(Level level, float yaw, float pitch, float zoom, int lod,
                         float cx, float cy, float cz, long now) {
        for (int y = 0; y < texSize; y++) {
            for (int x = 0; x < texSize; x++) {
                pixels.setPixelRGBA(x, y, IsoBaker.SKY);
            }
        }

        float ay = (float) Math.toRadians(yaw);
        float ap = (float) Math.toRadians(pitch);
        float cyaw = (float) Math.cos(ay), syaw = (float) Math.sin(ay);
        float cpit = (float) Math.cos(ap), spit = (float) Math.sin(ap);

        float rx = -cyaw, ry = 0.0f, rz = -syaw;
        float ux = ry * (cyaw * cpit) - rz * (-spit);
        float uy = rz * (-syaw * cpit) - rx * (cyaw * cpit);
        float uz = rx * (-spit) - ry * (-syaw * cpit);

        float scale = (2.0f * zoom) / texSize;
        float tileWorld = TILE_PX * scale;
        float cU = cx * rx + cy * ry + cz * rz;
        float cV = cx * ux + cy * uy + cz * uz;

        int uMin = (int) Math.floor((cU - texSize * 0.5f * scale + 0.5f * scale) / tileWorld);
        int uMax = (int) Math.floor((cU + texSize * 0.5f * scale - 0.5f * scale) / tileWorld);
        int vMin = (int) Math.floor((cV - texSize * 0.5f * scale + 0.5f * scale) / tileWorld);
        int vMax = (int) Math.floor((cV + texSize * 0.5f * scale - 0.5f * scale) / tileWorld);

        int layer = Math.floorDiv((int) cy, MapCamera.LAYER_HEIGHT);
        float horizontalReach = 384.0f * cpit / Math.max(0.35f, spit);
        int half = Math.max(24, (int) Math.ceil(tileWorld + 96.0f + horizontalReach * 0.5f));

        for (int tileV = vMin; tileV <= vMax; tileV++) {
            for (int tileU = uMin; tileU <= uMax; tileU++) {
                float su = (tileU + 0.5f) * tileWorld - cU;
                float sv = (tileV + 0.5f) * tileWorld - cV;
                float wx = cx + rx * su + ux * sv;
                float wy = cy + ry * su + uy * sv;
                float wz = cz + rz * su + uz * sv;
                int voxelLod = voxelLodFor(Math.hypot(wx - cx, wz - cz));
                TileKey key = new TileKey(lastViewKey, layer, tileU, tileV, lod, voxelLod);
                CachedTile tile = tile(level, key, yaw, pitch, scale, cU, cV,
                        cx, cy, cz, wx, wy, wz, rx, ry, rz, ux, uy, uz, half, now);

                int dstX = Math.round(texSize * 0.5f + (tileU - cU / tileWorld) * TILE_PX);
                int dstY = Math.round(texSize * 0.5f - (tileV + 1.0f - cV / tileWorld) * TILE_PX);
                for (int ly = 0; ly < TILE_PX; ly++) {
                    int py = dstY + ly;
                    if (py < 0 || py >= texSize) continue;
                    for (int lx = 0; lx < TILE_PX; lx++) {
                        int px = dstX + lx;
                        if (px < 0 || px >= texSize) continue;
                        pixels.setPixelRGBA(px, py, tile.image.getPixelRGBA(lx, ly));
                    }
                }
            }
        }
    }

    private CachedTile tile(Level level, TileKey key, float yaw, float pitch, float scale,
                            float cU, float cV, float cx, float cy, float cz,
                            float wx, float wy, float wz,
                            float rx, float ry, float rz, float ux, float uy, float uz,
                            int half, long now) {
        CachedTile cached = tiles.get(key);
        if (cached != null && !cached.expired(now)) return cached;

        grid.setBounds((int) wx, (int) wz, half, -64, 384);
        palette.prepare(level, new BlockPos((int) wx, (int) wy, (int) wz));

        NativeImage image = cached != null ? cached.image : new NativeImage(TILE_PX, TILE_PX, false);
        baker.bakeTile(grid, palette, image, TILE_PX, yaw, pitch, scale,
                cU, cV, cx, cy, cz, key.tileU(), key.tileV(), key.voxelLod());

        if (cached == null) {
            cached = new CachedTile(image, now);
            tiles.put(key, cached);
        } else {
            cached.bakedAt = now;
        }
        return cached;
    }

    /** 1³ within 8 chunks, then 2³/4³/8³ outward. */
    private static int voxelLodFor(double distanceBlocks) {
        if (distanceBlocks <= 128.0) return 0;
        if (distanceBlocks <= 256.0) return 1;
        if (distanceBlocks <= 512.0) return 2;
        return 3;
    }

    private boolean tilesExpired(long now, int viewKey) {
        Iterator<Map.Entry<TileKey, CachedTile>> it = tiles.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<TileKey, CachedTile> entry = it.next();
            if (!entry.getValue().expired(now)) continue;
            if (entry.getKey().view() == viewKey) return true;
            entry.getValue().close();
            it.remove();
        }
        return false;
    }

    private void clearTiles() {
        for (CachedTile tile : tiles.values()) {
            tile.close();
        }
        tiles.clear();
    }

    @Override
    public void close() {
        clearTiles();
        texture.close();
        pixels.close();
    }

    private record TileKey(int view, int layer, int tileU, int tileV, int lod, int voxelLod) {}

    private static final class CachedTile {
        final NativeImage image;
        long bakedAt;

        CachedTile(NativeImage image, long bakedAt) {
            this.image = image;
            this.bakedAt = bakedAt;
        }

        boolean expired(long now) {
            return now - bakedAt > TILE_TTL_NS;
        }

        void close() {
            image.close();
        }
    }
}

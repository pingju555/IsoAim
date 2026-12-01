/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.mojang.blaze3d.platform.NativeImage;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/**
 * Raycasts a VoxelGrid into a NativeImage using an orthographic isometric camera.
 * A精简复刻 of Diorama's core: per-pixel 3D DDA finds the first solid voxel, the hit face
 * picks a real atlas colour from BlockPalette, and a cheap Lambert + AO shade gives depth.
 *
 * bakeTile() also supports a voxel LOD step (1/2/4/8): the DDA runs in coarse-cell space
 * and VoxelGrid.getLod() supplies a representative block id for each coarse cell.
 */
@OnlyIn(Dist.CLIENT)
public final class IsoBaker {
    private static final float SUN_X = -0.45f, SUN_Y = 0.86f, SUN_Z = 0.25f;
    private static final float AMBIENT = 0.58f;
    private static final float SUN_POWER = 0.55f;
    public static final int SKY = 0xFF101820;

    /** Legacy whole-image bake, kept for debugging/fallback. */
    public void bake(VoxelGrid grid, BlockPalette palette, NativeImage out,
                     int size, float yaw, float pitch, float zoom,
                     float cx, float cy, float cz) {
        float ay = (float) Math.toRadians(yaw);
        float ap = (float) Math.toRadians(pitch);
        float cyaw = (float) Math.cos(ay), syaw = (float) Math.sin(ay);
        float cpit = (float) Math.cos(ap), spit = (float) Math.sin(ap);

        float fx = -syaw * cpit, fy = -spit, fz = cyaw * cpit;
        float rx = -cyaw, ry = 0.0f, rz = -syaw;
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;

        float scale = (2.0f * zoom) / size;
        float half = size * 0.5f;
        float back = (grid.sizeX + grid.sizeY + grid.sizeZ) * 0.75f;
        float ex = cx - fx * back, ey = cy - fy * back, ez = cz - fz * back;

        for (int py = 0; py < size; py++) {
            float screenUp = (half - py - 0.5f) * scale;
            for (int px = 0; px < size; px++) {
                float screenRight = (px - half + 0.5f) * scale;
                float ox = ex + rx * screenRight + ux * screenUp;
                float oy = ey + ry * screenRight + uy * screenUp;
                float oz = ez + rz * screenRight + uz * screenUp;
                out.setPixelRGBA(px, py, trace(grid, palette, ox, oy, oz, fx, fy, fz, 1));
            }
        }
    }

    /**
     * Bake one cache tile. voxelLod is 0/1/2/3 for 1³/2³/4³/8³ coarse cells.
     */
    public void bakeTile(VoxelGrid grid, BlockPalette palette, NativeImage out,
                         int tilePx, float yaw, float pitch, float scale,
                         float cU, float cV, float cx, float cy, float cz,
                         int tileU, int tileV, int voxelLod) {
        float ay = (float) Math.toRadians(yaw);
        float ap = (float) Math.toRadians(pitch);
        float cyaw = (float) Math.cos(ay), syaw = (float) Math.sin(ay);
        float cpit = (float) Math.cos(ap), spit = (float) Math.sin(ap);

        float fx = -syaw * cpit, fy = -spit, fz = cyaw * cpit;
        float rx = -cyaw, ry = 0.0f, rz = -syaw;
        float ux = ry * fz - rz * fy;
        float uy = rz * fx - rx * fz;
        float uz = rx * fy - ry * fx;

        int step = 1 << Math.max(0, Math.min(3, voxelLod));
        float tileWorld = tilePx * scale;
        float back = (grid.sizeX + grid.sizeY + grid.sizeZ) * 0.75f;
        float exBase = cx - fx * back, eyBase = cy - fy * back, ezBase = cz - fz * back;

        for (int ly = 0; ly < tilePx; ly++) {
            float v = (tileV + 1.0f - (ly + 0.5f) / tilePx) * tileWorld;
            float screenUp = v - cV;
            for (int lx = 0; lx < tilePx; lx++) {
                float u = (tileU + (lx + 0.5f) / tilePx) * tileWorld;
                float screenRight = u - cU;
                float ox = exBase + rx * screenRight + ux * screenUp;
                float oy = eyBase + ry * screenRight + uy * screenUp;
                float oz = ezBase + rz * screenRight + uz * screenUp;
                out.setPixelRGBA(lx, ly, trace(grid, palette, ox, oy, oz, fx, fy, fz, step));
            }
        }
    }

    /**
     * 3D DDA in coarse-cell space. step=1 is normal voxel tracing; larger steps
     * reduce the number of DDA cells traversed at the cost of block detail.
     */
    private int trace(VoxelGrid g, BlockPalette palette,
                      double ox, double oy, double oz,
                      double dx, double dy, double dz, int step) {
        double sox = ox / step, soy = oy / step, soz = oz / step;
        int loX = Math.floorDiv(g.minX, step);
        int loY = Math.floorDiv(g.minY, step);
        int loZ = Math.floorDiv(g.minZ, step);
        int hiX = Math.floorDiv(g.minX + g.sizeX - 1, step) + 1;
        int hiY = Math.floorDiv(g.minY + g.sizeY - 1, step) + 1;
        int hiZ = Math.floorDiv(g.minZ + g.sizeZ - 1, step) + 1;

        double tMin = 0.0, tMax = Double.MAX_VALUE;
        double[] o = {sox, soy, soz}, d = {dx, dy, dz};
        double[] lo = {loX, loY, loZ};
        double[] hi = {hiX, hiY, hiZ};
        for (int a = 0; a < 3; a++) {
            if (Math.abs(d[a]) < 1e-12) {
                if (o[a] < lo[a] || o[a] > hi[a]) return SKY;
                continue;
            }
            double t1 = (lo[a] - o[a]) / d[a];
            double t2 = (hi[a] - o[a]) / d[a];
            if (t1 > t2) { double tmp = t1; t1 = t2; t2 = tmp; }
            if (t1 > tMin) tMin = t1;
            if (t2 < tMax) tMax = t2;
            if (tMin > tMax) return SKY;
        }

        int x = clampCell((int) Math.floor(o[0] + d[0] * (tMin + 1e-7)), loX, hiX - 1);
        int y = clampCell((int) Math.floor(o[1] + d[1] * (tMin + 1e-7)), loY, hiY - 1);
        int z = clampCell((int) Math.floor(o[2] + d[2] * (tMin + 1e-7)), loZ, hiZ - 1);

        int stepX = dx > 0 ? 1 : -1, stepY = dy > 0 ? 1 : -1, stepZ = dz > 0 ? 1 : -1;
        double tDeltaX = step / Math.abs(dx);
        double tDeltaY = step / Math.abs(dy);
        double tDeltaZ = step / Math.abs(dz);
        double tmx = axisNext(o[0], d[0], x, stepX, tDeltaX);
        double tmy = axisNext(o[1], d[1], y, stepY, tDeltaY);
        double tmz = axisNext(o[2], d[2], z, stepZ, tDeltaZ);

        int axis = 1;
        double t = tMin;
        int maxSteps = (hiX - loX) + (hiY - loY) + (hiZ - loZ) + 8;
        for (int i = 0; i < maxSteps; i++) {
            int wx = x * step, wy = y * step, wz = z * step;
            int id = g.getLod(wx, wy, wz, step);
            if (id != 0) {
                int base = (axis == 1) ? palette.top(id) : palette.side(id);
                return shade(base, axis, wx, wy, wz, g);
            }
            if (tmx < tmy && tmx < tmz) {
                x += stepX; t = tmx; tmx += tDeltaX; axis = 0;
                if (x < loX || x >= hiX) break;
            } else if (tmy < tmz) {
                y += stepY; t = tmy; tmy += tDeltaY; axis = 1;
                if (y < loY || y >= hiY) break;
            } else {
                z += stepZ; t = tmz; tmz += tDeltaZ; axis = 2;
                if (z < loZ || z >= hiZ) break;
            }
            if (t > tMax) break;
        }
        return SKY;
    }

    private static double axisNext(double o, double d, int cell, int step, double tDelta) {
        if (Math.abs(d) < 1e-12) return Double.MAX_VALUE;
        double boundary = step > 0 ? cell + 1.0 : (double) cell;
        double t = (boundary - o) / d;
        return t < 0 ? 0 : t;
    }

    private static int clampCell(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Cheap face shading: Lambert against the fixed sun, plus neighbour-based AO. */
    private int shade(int argb, int axis, int x, int y, int z, VoxelGrid g) {
        float nx = 0, ny = 0, nz = 0;
        if (axis == 1) ny = 1.0f;
        else if (axis == 0) nx = 1.0f;
        else nz = 1.0f;
        float lambert = nx * SUN_X + ny * SUN_Y + nz * SUN_Z;
        float direct = Math.max(0.0f, lambert) * SUN_POWER;
        float ao = 1.0f;
        if (axis == 1) {
            int occ = 0;
            for (int dz = -1; dz <= 1; dz++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dz == 0) continue;
                    if (g.solid(x + dx, y + 1, z + dz)) occ++;
                }
            }
            ao = 1.0f - occ * 0.045f;
        } else {
            if (g.solid(x, y + 1, z)) ao = 0.82f;
        }
        float light = Math.max(0.25f, AMBIENT + direct) * ao;
        int a = (argb >>> 24) & 0xFF;
        int r = clampF(((argb >> 16) & 0xFF) * light);
        int gr = clampF(((argb >> 8) & 0xFF) * light);
        int b = clampF((argb & 0xFF) * light);
        return (a << 24) | (r << 16) | (gr << 8) | b;
    }

    private static int clampF(float v) {
        int i = (int) v;
        return i < 0 ? 0 : (i > 255 ? 255 : i);
    }
}

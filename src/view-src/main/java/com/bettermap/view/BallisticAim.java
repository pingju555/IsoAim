/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.phys.Vec3;

/**
 * Ballistic lead for projectile fire in the orthographic view.
 *
 * <p>The cursor ray gives us an explicit target point — the entity centre or the block
 * face under the cursor, with no interaction-range limit. A projectile fired straight at
 * it falls short because of gravity, so we raise the player's pitch to the elevation whose
 * simulated trajectory passes through that point. The simulation uses the real projectile
 * constants (gravity, drag and whether drag is applied before or after movement), so
 * dropped shots are accounted for instead of using a vacuum parabola.
 *
 * <p>Reachability is <em>computed</em>, not assumed: for the target's horizontal distance
 * we scan every launch elevation and keep the peak reachable height, which accounts for
 * both distance and height difference (the target may be above or below the muzzle). The
 * furthest reachable horizontal distance at the target's height is found in the same scan
 * and gives the best-effort elevation when the target is out of range. A saturated
 * low-arc binary search is therefore never mistaken for a solvable shot.
 */
public final class BallisticAim {
    /** AbstractArrow.getDefaultGravity(). */
    private static final double ARROW_GRAVITY = 0.05;
    /** AbstractArrow.tick() multiplies horizontal motion by 0.99 each tick. */
    private static final double ARROW_DRAG = 0.99;
    private static final int MAX_TICKS = 512;
    /** heightAt() returns this when the projectile cannot cover the horizontal distance. */
    private static final double UNREACHABLE = -1.0e9;
    private static final int SCAN_MIN_DEG = -80;
    private static final int SCAN_MAX_DEG = 89;
    /** A target is reachable when the peak simulated height clears it by this margin. */
    private static final double REACH_MARGIN = 0.05;

    private BallisticAim() {
    }

    /**
     * @param directPitch vanilla pitch (degrees, positive = look down) at the target
     * @return the pitch to send to the server, compensated for projectile drop when a
     *         target and a ballistic weapon are both present
     */
    public static float compensate(LocalPlayer player, ItemStack stack, float directPitch) {
        double speed = projectileSpeed(player, stack);
        if (speed <= 0.0) {
            return directPitch;
        }
        return solve(player.getEyePosition(), CursorPicking.aimPoint(), directPitch,
                speed, ARROW_GRAVITY, ARROW_DRAG, true);
    }

    /**
     * TACZ bullets apply friction/gravity <em>after</em> moving each tick, while vanilla
     * arrows apply drag/gravity first. The distinction matters at high speed, so pass a
     * separate solver mode instead of pretending every projectile ticks alike.
     *
     * @param speed    blocks per tick, already converted from a gun's muzzle velocity
     * @param friction TACZ bullet friction; velocity is multiplied by {@code 1 - friction}
     */
    public static float compensateTacz(Vec3 origin, Vec3 target, float directPitch,
                                       double speed, double gravity, double friction) {
        return solve(origin, target, directPitch, speed, gravity, 1.0 - friction, false);
    }

    private static float solve(Vec3 origin, Vec3 point, float directPitch,
                               double speed, double gravity, double drag,
                               boolean updateBeforeMove) {
        if (point == null || speed <= 0.0) {
            return directPitch;
        }
        double horizontal = Math.hypot(point.x - origin.x, point.z - origin.z);
        if (horizontal < 1.0) {
            return directPitch;
        }
        double rise = point.y - origin.y;

        // Scan every launch elevation once, gathering both quantities that matter:
        //  - the highest simulated height at THIS horizontal distance (can we reach the
        //    target at all, given its height difference?), and the elevation achieving it;
        //  - the furthest horizontal distance reached at the target's height (real max
        //    range for this shot), and the elevation achieving it.
        // heightAt() is unimodal over elevation for a fixed distance, so its peak is the
        // correct upper bound for the low-arc binary search below.
        double peakHeight = UNREACHABLE;
        double peakElevation = 0.0;
        double maxRange = -1.0;
        double bestRangeElevation = 0.0;
        for (int deg = SCAN_MIN_DEG; deg <= SCAN_MAX_DEG; deg++) {
            double elevation = Math.toRadians(deg);
            double height = heightAt(horizontal, elevation, speed, gravity, drag, updateBeforeMove);
            if (height > peakHeight) {
                peakHeight = height;
                peakElevation = elevation;
            }
            double range = rangeAtHeight(elevation, rise, speed, gravity, drag, updateBeforeMove);
            if (range > maxRange) {
                maxRange = range;
                bestRangeElevation = elevation;
            }
        }

        // Target is beyond reach: fire at the elevation that genuinely travels furthest
        // at this height difference, instead of snapping to a made-up angle ceiling.
        if (peakHeight < rise - REACH_MARGIN) {
            return (float) -Math.toDegrees(bestRangeElevation);
        }

        // Low-arc solution: between a steep downward aim and the peak-height elevation the
        // simulated height rises monotonically, so bisect for the angle that hits the target.
        double lo = Math.toRadians(SCAN_MIN_DEG);
        double hi = peakElevation;
        // Very low targets can sit below even a -80 degree aim; push the lower bound down.
        while (lo > Math.toRadians(-88.0)
                && heightAt(horizontal, lo, speed, gravity, drag, updateBeforeMove) >= rise) {
            lo -= Math.toRadians(2.0);
        }
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) * 0.5;
            if (heightAt(horizontal, mid, speed, gravity, drag, updateBeforeMove) < rise) {
                lo = mid;
            } else {
                hi = mid;
            }
        }
        // Internal angles are elevations (positive = up); Minecraft pitch is inverted.
        return (float) -Math.toDegrees((lo + hi) * 0.5);
    }

    /**
     * Vertical displacement when the projectile first reaches {@code horizontal} blocks.
     * Returns {@link #UNREACHABLE} if it never gets there within the tick budget.
     */
    private static double heightAt(double horizontal, double elevation, double speed,
                                   double gravity, double drag, boolean updateBeforeMove) {
        double vx = speed * Math.cos(elevation);
        double vy = speed * Math.sin(elevation);
        double x = 0.0;
        double y = 0.0;
        for (int tick = 0; tick < MAX_TICKS; tick++) {
            if (updateBeforeMove) {
                vx *= drag;
                vy = vy * drag - gravity;
            }
            double prevX = x;
            double prevY = y;
            x += vx;
            y += vy;
            if (x >= horizontal) {
                // Interpolate within the tick so the search is not quantised to 0.05 blocks.
                double t = (horizontal - prevX) / Math.max(1.0e-9, x - prevX);
                return prevY + t * (y - prevY);
            }
            if (!updateBeforeMove) {
                vx *= drag;
                vy = vy * drag - gravity;
            }
        }
        return UNREACHABLE;
    }

    /**
     * Horizontal distance at which the descending arc crosses {@code rise}. This is the
     * true maximum range for a target at that height — a target above the muzzle shortens
     * it, a target below lengthens it. Returns -1 when the arc never descends to that level.
     */
    private static double rangeAtHeight(double elevation, double rise, double speed,
                                        double gravity, double drag, boolean updateBeforeMove) {
        double vx = speed * Math.cos(elevation);
        double vy = speed * Math.sin(elevation);
        double x = 0.0;
        double y = 0.0;
        for (int tick = 0; tick < MAX_TICKS; tick++) {
            if (updateBeforeMove) {
                vx *= drag;
                vy = vy * drag - gravity;
            }
            double prevX = x;
            double prevY = y;
            x += vx;
            y += vy;
            if (vy < 0.0 && prevY > rise && y <= rise) {
                // prevY - y is positive here; do not clamp it to a positive epsilon or the
                // interpolation blows up into a huge negative distance.
                double t = (rise - prevY) / (y - prevY);
                return prevX + t * (x - prevX);
            }
            if (!updateBeforeMove) {
                vx *= drag;
                vy = vy * drag - gravity;
            }
        }
        return -1.0;
    }

    /** Blocks per tick for the projectile the player is about to release. */
    private static double projectileSpeed(LocalPlayer player, ItemStack stack) {
        ItemStack shot = stack != null && !stack.isEmpty() ? stack : player.getUseItem();
        if (shot.isEmpty()) {
            return 0.0;
        }
        Item item = shot.getItem();
        if (item instanceof BowItem) {
            int charged = shot.getUseDuration(player) - player.getUseItemRemainingTicks();
            return BowItem.getPowerForTime(charged) * 3.0;
        }
        if (item instanceof TridentItem) {
            return 2.5;
        }
        if (item instanceof CrossbowItem) {
            var loaded = shot.get(DataComponents.CHARGED_PROJECTILES);
            boolean firework = loaded != null && loaded.contains(Items.FIREWORK_ROCKET);
            return firework ? 1.6 : 3.15;
        }
        return 0.0;
    }
}

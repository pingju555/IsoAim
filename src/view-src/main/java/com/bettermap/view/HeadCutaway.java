/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Head cutaway as a horizontal <b>half-space plane</b>.
 *
 * <p>While the orthographic view is active, every block at or above
 * {@code footY + 2 + layers} is hidden globally ({@code y >= cutY}). Raising the plane
 * ({@code .}) leaves more terrain; lowering it ({@code ,}) cuts more. {@code layers=0}
 * disables the cutaway entirely.
 *
 * <p>Blocks are removed at chunk-mesh compile time (SectionCompiler / RenderChunkRegion mixins),
 * so neighbouring faces open up correctly. Section meshes are rebuilt whenever the plane
 * height changes (player height change or a ,/. adjustment), not every tick.
 */
public final class HeadCutaway {
    /** Immutable snapshot consumed by the (possibly off-thread) mesh compiler. */
    public record Volume(boolean enabled, int cutY) {
        public static final Volume DISABLED =
                new Volume(false, Integer.MAX_VALUE);

        /** Whether block (x,y,z) is at or above the cut plane. */
        public boolean hides(int x, int y, int z) {
            return enabled && y >= cutY;
        }
    }

    /** Reference height: the feet block plus this many layers before {@link #layers}. */
    private static final int BASE_OFFSET = 2;
    private static final int MIN_LAYERS = 0;
    private static final int MAX_LAYERS = 24;

    private static boolean enabled = true;
    private static int layers = 6;
    private static volatile Volume current = Volume.DISABLED;
    private static final ThreadLocal<Volume> COMPILING = new ThreadLocal<>();
    /** Sections whose mesh was compiled with cutaway air. Written off-thread by the
     *  compiler, drained on every volume change. Cutting is global (compile time), so
     *  restoring must cover every touched section — a player-centred radius misses the
     *  far end of an orthographic view and leaves stale air meshes behind. */
    private static final Set<Long> POLLUTED = ConcurrentHashMap.newKeySet();
    private static ClientLevel lastLevel;

    private HeadCutaway() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static int layers() {
        return layers;
    }

    /** Step the plane offset; called from the ,/. keys. */
    public static void adjust(int delta) {
        int next = Mth.clamp(layers + delta, MIN_LAYERS, MAX_LAYERS);
        if (next != layers) {
            layers = next;
            // Do NOT overwrite `current` here. tick() needs the OLD volume as `previous`
            // so it can rebuild the sections whose meshes were cut as air.
        }
    }

    public static Volume snapshot() {
        return current;
    }

    public static void beginCompile(Volume volume, SectionPos pos) {
        COMPILING.set(volume);
        if (volume.enabled() && pos.y() >= (volume.cutY() >> 4)) {
            POLLUTED.add(pos.asLong());
        }
    }

    public static void endCompile() {
        COMPILING.remove();
    }

    public static boolean hidesDuringCompile(BlockPos pos) {
        Volume volume = COMPILING.get();
        if (volume == null) {
            // Sodium never calls SectionCompiler.compile(); its mesher reads LevelSlice
            // directly, so there is no compile-scoped ThreadLocal there. Both RenderChunkRegion
            // and LevelSlice are mesh-input views only, so falling back to the live snapshot
            // is safe and lets the Sodium mixin reuse this same predicate.
            volume = current;
        }
        // Defensive guard: an async mesh compile may have captured an *enabled* snapshot
        // just before the plane was switched off (layers=0). chunk build tasks queue up,
        // so such a task can run seconds later with the stale volume. Never emit AIR once
        // the authoritative live state says the cutaway is off — otherwise stale AIR
        // meshes survive and leave buildings sliced open even at X=0.
        if (!current.enabled()) {
            return false;
        }
        // sable sub-level vehicle blocks live at ~2e7 X/Z with ordinary Y. They are NOT
        // main-world terrain, so the player-height cut plane must never turn them to AIR.
        if (isSubLevel(pos.getX(), pos.getZ())) {
            return false;
        }
        return volume.hides(pos.getX(), pos.getY(), pos.getZ());
    }

    public static boolean hides(BlockPos pos) {
        return current.hides(pos.getX(), pos.getY(), pos.getZ());
    }

    /**
     * sable (Create Aeronautics) keeps vehicle blocks in a sub-level whose coordinates are
     * ~2.0e7 blocks away in X/Z, even though their Y looks ordinary. Those coordinates are
     * local to the sub-level and cannot be compared with main-world positions: a world-space
     * reach test rejects them, and the cut plane built from the player's Y wrongly hides them.
     *
     * <p>Detection uses an ABSOLUTE threshold, not distance from the player: this is also
     * called from the async mesh-compiler thread, where reading {@code mc.player} is unsafe.
     * Main-world coordinates are far below this; sable's sub-level anchor is at ~2.048e7.
     */
    private static final double SUBLEVEL_ABS = 1.0e7;

    public static boolean isSubLevel(double x, double z) {
        return Math.abs(x) > SUBLEVEL_ABS || Math.abs(z) > SUBLEVEL_ABS;
    }

    /** Whether a world-space Y sits at or above the cut plane (entities / particles). */
    public static boolean hides(double y) {
        Volume volume = current;
        return volume.enabled() && y >= volume.cutY();
    }

    /** Whether an entity stands at or above the plane. Uses its feet, matching block Y. */
    public static boolean hidesEntity(Entity entity) {
        return hides(entity.getY());
    }

    /** Recompute the plane; rebuild every rendered section it affects when it changes. */
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Volume next = Volume.DISABLED;
        if (enabled && layers > 0 && ViewStateManager.renderingOrthographic()
                && mc.player != null && mc.level != null && mc.player.isAlive()) {
            int cutY = mc.player.blockPosition().getY() + BASE_OFFSET + layers;
            next = new Volume(true, cutY);
        }

        Volume previous = current;
        boolean sameLevel = mc.level == lastLevel;
        if (sameLevel && next.equals(previous)) {
            return;
        }
        current = next;
        lastLevel = mc.level;
        if (mc.level == null) {
            POLLUTED.clear();
            return;
        }
        if (!sameLevel) {
            // Different world: drop stale section coordinates instead of rebuilding them.
            POLLUTED.clear();
            return;
        }
        markDirty(previous);
        markDirty(next);
        rebuildPollutedSections();
    }

    /** Clip context that treats cutaway blocks as empty so the cursor can pick through. */
    public static ClipContext selectionContext(Vec3 from, Vec3 to, Entity player,
                                               ClipContext.Fluid fluids) {
        Volume volume = current;
        return new ClipContext(from, to, ClipContext.Block.OUTLINE, fluids, player) {
            @Override
            public VoxelShape getBlockShape(BlockState state,
                                            net.minecraft.world.level.BlockGetter level,
                                            BlockPos pos) {
                return volume.hides(pos.getX(), pos.getY(), pos.getZ())
                        ? Shapes.empty() : super.getBlockShape(state, level, pos);
            }

            @Override
            public VoxelShape getFluidShape(FluidState state,
                                            net.minecraft.world.level.BlockGetter level,
                                            BlockPos pos) {
                return volume.hides(pos.getX(), pos.getY(), pos.getZ())
                        ? Shapes.empty() : super.getFluidShape(state, level, pos);
            }
        };
    }

    /** Mark rendered sections near the player at/above the plane dirty, so newly cut
     *  sections recompile as air promptly. The authoritative full rebuild is
     *  {@link #rebuildPollutedSections()}, which also covers the far orthographic view. */
    private static void markDirty(Volume volume) {
        if (!volume.enabled() || Minecraft.getInstance().level == null) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        // Sodium has no SectionCompilerMixin to record POLLUTED sections, so dirty a radius
        // that covers the whole orthographic view as well as the ordinary render distance.
        int radius = Math.max(mc.options.getEffectiveRenderDistance() + 2,
                (net.minecraft.util.Mth.ceil(ViewStateManager.span() * 0.5f) + 16) >> 4);
        int cx = mc.player == null ? 0 : mc.player.blockPosition().getX() >> 4;
        int cz = mc.player == null ? 0 : mc.player.blockPosition().getZ() >> 4;
        int minY = Math.max(mc.level.getMinBuildHeight(), volume.cutY()) >> 4;
        int maxY = (mc.level.getMaxBuildHeight() - 1) >> 4;
        for (int x = cx - radius; x <= cx + radius; x++) {
            for (int z = cz - radius; z <= cz + radius; z++) {
                for (int y = minY; y <= maxY; y++) {
                    mc.levelRenderer.setSectionDirty(x, y, z);
                }
            }
        }
    }

    /** Rebuild every section that was compiled while the cutaway was active. */
    private static void rebuildPollutedSections() {
        if (POLLUTED.isEmpty()) {
            return;
        }
        net.minecraft.client.renderer.LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
        if (renderer == null) {
            return;
        }
        for (long coord : POLLUTED) {
            renderer.setSectionDirty(SectionPos.x(coord), SectionPos.y(coord), SectionPos.z(coord));
        }
        // Keep the full set: layers can be walked 6 -> 0 in under a second; clearing on
        // every change would make the final OFF restore only the last step's sections.
        // Drop the set only when the level changes.
    }
}

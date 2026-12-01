/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps TACZ gunfire usable in the orthographic free-cursor view.
 *
 * <p>TACZ does not fire through {@code MultiPlayerGameMode.attack}: its {@code ShootKey}
 * polls the mouse button on {@code ClientTickEvent.Post} and sends a timestamp-only packet.
 * The server then reads the player's own yaw/pitch, so aim has to be installed before that
 * tick — hence this handler runs at HIGH priority. No compile-time dependency on TACZ is
 * kept; every bridge is reflective and silently disables itself when TACZ is absent.
 */
public final class TaczCompat {
    private static final Logger LOGGER = LoggerFactory.getLogger("bettermap_view");

    private static boolean resolved;
    private static boolean available;
    private static Class<?> igunClass;
    private static Method getGunId;
    private static Method getClientGunIndex;
    private static Field shootKeyField;
    private static Method keyIsDown;
    private static Method indexGetGunData;
    private static Method gunDataGetBulletData;
    private static Method bulletGetSpeed;
    private static Method bulletGetGravity;
    private static Method bulletGetFriction;
    private static String lastLoggedGun = "";

    private TaczCompat() {
    }

    /**
     * Run before TACZ's own NORMAL-priority {@code ShootKey.autoShoot}. The rotation packet
     * reaches the server before the timestamp-only shoot packet is processed, so the server
     * spawns the bullet along the cursor ray rather than the stale third-person camera yaw.
     */
    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || !CursorPicking.controlling()
                || ViewKeys.rotating() || FlightControl.flying()) {
            return;
        }
        ItemStack stack = player.getMainHandItem();
        if (!isGun(stack) || !shootDown()) {
            return;
        }

        Vec3 origin = player.getEyePosition();
        Vec3 target = CursorPicking.aimPoint();
        Vec3 delta = target == null ? CursorPicking.direction() : target.subtract(origin);
        if (delta.lengthSqr() < 1.0e-6) {
            return;
        }

        float yaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float pitch = (float) Math.toDegrees(Math.atan2(-delta.y, delta.horizontalDistance()));
        double[] ballistics = ballistics(stack);
        if (ballistics != null && target != null) {
            pitch = BallisticAim.compensateTacz(
                    origin, target, pitch, ballistics[0], ballistics[1], ballistics[2]);
        }

        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setYBodyRot(yaw);
        player.setXRot(pitch);
        if (player.connection != null) {
            player.connection.send((Packet) new ServerboundMovePlayerPacket.Rot(
                    yaw, pitch, player.onGround()));
        }
    }

    private static void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        if (!ModList.get().isLoaded("tacz")) {
            return;
        }
        try {
            igunClass = Class.forName("com.tacz.guns.api.item.IGun");
            getGunId = igunClass.getMethod("getGunId", ItemStack.class);
            Class<?> timeless = Class.forName("com.tacz.guns.api.TimelessAPI");
            getClientGunIndex = timeless.getMethod("getClientGunIndex", ResourceLocation.class);
            Class<?> shootKey = Class.forName("com.tacz.guns.client.input.ShootKey");
            shootKeyField = shootKey.getField("SHOOT_KEY");
            Object key = shootKeyField.get(null);
            keyIsDown = key.getClass().getMethod("isDown");
            available = true;
            LOGGER.info("[bettermap-view] TACZ gun bridge resolved");
        } catch (ReflectiveOperationException | LinkageError e) {
            LOGGER.warn("[bettermap-view] TACZ gun bridge unavailable", e);
        }
    }

    private static boolean isGun(ItemStack stack) {
        resolve();
        return available && !stack.isEmpty() && igunClass.isAssignableFrom(stack.getItem().getClass());
    }

    /** True when the player holds a TACZ gun; always false when TACZ is absent. */
    public static boolean holdsGun() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player != null && isGun(player.getMainHandItem());
    }

    private static boolean shootDown() {
        try {
            return (Boolean) keyIsDown.invoke(shootKeyField.get(null));
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[bettermap-view] failed to read TACZ shoot key", e);
            return false;
        }
    }

    /**
     * @return {@code {speed in blocks/tick, gravity per tick, friction}} from the gun's
     *         bullet data, or {@code null} when the gun index cannot be read
     */
    private static double[] ballistics(ItemStack stack) {
        try {
            Object gun = igunClass.cast(stack.getItem());
            ResourceLocation id = (ResourceLocation) getGunId.invoke(gun, stack);
            Object optional = getClientGunIndex.invoke(null, id);
            Object index = optional instanceof Optional<?> box ? box.orElse(null) : null;
            if (index == null) {
                return null;
            }
            if (indexGetGunData == null) {
                indexGetGunData = index.getClass().getMethod("getGunData");
            }
            Object gunData = indexGetGunData.invoke(index);
            if (gunDataGetBulletData == null) {
                gunDataGetBulletData = gunData.getClass().getMethod("getBulletData");
            }
            Object bullet = gunDataGetBulletData.invoke(gunData);
            if (bulletGetSpeed == null) {
                bulletGetSpeed = bullet.getClass().getMethod("getSpeed");
                bulletGetGravity = bullet.getClass().getMethod("getGravity");
                bulletGetFriction = bullet.getClass().getMethod("getFriction");
            }
            // TACZ stores muzzle velocity in blocks/second and divides by 20 when spawning.
            double speed = ((Number) bulletGetSpeed.invoke(bullet)).doubleValue() / 20.0;
            double gravity = ((Number) bulletGetGravity.invoke(bullet)).doubleValue();
            double friction = ((Number) bulletGetFriction.invoke(bullet)).doubleValue();
            if (!id.toString().equals(lastLoggedGun)) {
                lastLoggedGun = id.toString();
                LOGGER.info("[bettermap-view] TACZ ballistics {}: speed={} gravity={} friction={}",
                        id, speed, gravity, friction);
            }
            return new double[]{speed, gravity, friction};
        } catch (ReflectiveOperationException | RuntimeException e) {
            LOGGER.warn("[bettermap-view] failed to read TACZ bullet data", e);
            return null;
        }
    }
}

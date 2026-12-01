/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 *
 * Portions adapted from IsometricProjection (GPL-3.0-only), Copyright (c) flycats233.
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.EggItem;
import net.minecraft.world.item.EnderpearlItem;
import net.minecraft.world.item.ExperienceBottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SnowballItem;
import net.minecraft.world.item.ThrowablePotionItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.WindChargeItem;

/** Throwables and charged bows aim at the cursor, not at the player's facing. */
public final class ProjectileAim {
    private ProjectileAim() {
    }

    public static boolean active() {
        if (!CursorPicking.controlling() || ViewKeys.rotating()) {
            return false;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        return charging() || (!player.isUsingItem()
                && (firesImmediately(player.getMainHandItem())
                || firesImmediately(player.getOffhandItem())));
    }

    public static boolean charging() {
        LocalPlayer player = Minecraft.getInstance().player;
        Item item = player.getUseItem().getItem();
        return player.isUsingItem() && (item instanceof BowItem || item instanceof TridentItem);
    }

    public static boolean firesImmediately(ItemStack stack) {
        Item item = stack.getItem();
        return (item instanceof CrossbowItem && CrossbowItem.isCharged(stack))
                || item instanceof WindChargeItem
                || item instanceof EnderpearlItem
                || item instanceof SnowballItem
                || item instanceof EggItem
                || item instanceof ExperienceBottleItem
                || item instanceof ThrowablePotionItem;
    }
}

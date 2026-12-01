/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Persisted HUD map view settings. Defaults to north-up, 8-step yaw. */
@OnlyIn(Dist.CLIENT)
public final class HudMapSettings {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIR = "config/bettermap-map";
    private static final String FILE = DIR + "/hud.json";

    private static int yawStep = 0;
    private static int pitchStep = 3; // 75 degrees, one of the 5 fixed steps
    private static boolean loaded = false;

    private HudMapSettings() {
    }

    public static synchronized void load() {
        if (loaded) return;
        Path path = Path.of(FILE);
        if (Files.exists(path)) {
            try {
                JsonObject o = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                yawStep = Math.floorMod(o.has("yawStep") ? o.get("yawStep").getAsInt() : 0,
                        MapCamera.YAW_STEPS.length);
                pitchStep = Math.max(0, Math.min(MapCamera.PITCH_STEPS.length - 1,
                        o.has("pitchStep") ? o.get("pitchStep").getAsInt() : 3));
            } catch (Exception e) {
                System.err.println("[bettermap-map] failed to read hud.json: " + e.getMessage());
                yawStep = 0;
                pitchStep = 3;
            }
        }
        loaded = true;
    }

    public static synchronized int yawStep() {
        return yawStep;
    }

    public static synchronized int pitchStep() {
        return pitchStep;
    }

    public static synchronized void setYawStep(int step) {
        yawStep = Math.floorMod(step, MapCamera.YAW_STEPS.length);
        save();
    }

    public static synchronized void setPitchStep(int step) {
        pitchStep = Math.max(0, Math.min(MapCamera.PITCH_STEPS.length - 1, step));
        save();
    }

    private static void save() {
        try {
            Files.createDirectories(Path.of(DIR));
            JsonObject o = new JsonObject();
            o.addProperty("yawStep", yawStep);
            o.addProperty("pitchStep", pitchStep);
            Files.writeString(Path.of(FILE), GSON.toJson(o), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[bettermap-map] failed to write hud.json: " + e.getMessage());
        }
    }
}

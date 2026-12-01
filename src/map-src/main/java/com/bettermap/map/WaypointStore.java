/*
 * BetterMap — map
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.map;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Independent waypoint system persisted at config/bettermap-map/waypoints.json. */
public final class WaypointStore {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIR = "config/bettermap-map";
    private static final String FILE = DIR + "/waypoints.json";

    /** A player-defined point. Dimension is stored by id string. */
    public record Waypoint(String name, String dimension, double x, double y, double z) {}

    private static final List<Waypoint> points = new ArrayList<>();
    private static boolean loaded = false;

    private WaypointStore() {
    }

    public static synchronized void load() {
        if (loaded) return;
        points.clear();
        Path path = Path.of(FILE);
        if (Files.exists(path)) {
            try {
                JsonArray arr = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
                        .getAsJsonArray();
                for (var el : arr) {
                    JsonObject o = el.getAsJsonObject();
                    points.add(new Waypoint(
                            o.get("name").getAsString(),
                            o.get("dimension").getAsString(),
                            o.get("x").getAsDouble(),
                            o.get("y").getAsDouble(),
                            o.get("z").getAsDouble()));
                }
            } catch (Exception e) {
                System.err.println("[bettermap-map] failed to read waypoints.json: " + e.getMessage());
            }
        }
        loaded = true;
    }

    private static synchronized void save() {
        try {
            Files.createDirectories(Path.of(DIR));
            JsonArray arr = new JsonArray();
            for (Waypoint w : points) {
                JsonObject o = new JsonObject();
                o.addProperty("name", w.name());
                o.addProperty("dimension", w.dimension());
                o.addProperty("x", w.x());
                o.addProperty("y", w.y());
                o.addProperty("z", w.z());
                arr.add(o);
            }
            Files.writeString(Path.of(FILE), GSON.toJson(arr), StandardCharsets.UTF_8);
        } catch (Exception e) {
            System.err.println("[bettermap-map] failed to write waypoints.json: " + e.getMessage());
        }
    }

    public static synchronized void add(String name, ResourceKey<Level> dimension,
                                        double x, double y, double z) {
        load();
        points.add(new Waypoint(name, dimension.location().toString(), x, y, z));
        save();
    }

    public static synchronized boolean remove(String name) {
        load();
        boolean removed = points.removeIf(w -> w.name().equalsIgnoreCase(name));
        if (removed) save();
        return removed;
    }

    public static synchronized List<Waypoint> all() {
        load();
        return List.copyOf(points);
    }
}

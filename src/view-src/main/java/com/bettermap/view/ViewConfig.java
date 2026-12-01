/*
 * BetterMap — view
 * Copyright (C) 2026 BetterMap contributors
 * SPDX-License-Identifier: GPL-3.0-only
 */
package com.bettermap.view;

import com.bettermap.api.view.ViewPreset;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Loads and persists orthographic camera presets at config/bettermap-view/presets.json. */
@OnlyIn(Dist.CLIENT)
public final class ViewConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String DIR = "config/bettermap-view";
    private static final String FILE = DIR + "/presets.json";

    private static final List<ViewPreset> presets = new ArrayList<>();
    private static int selected = 0;
    private static boolean loaded = false;

    private ViewConfig() {
    }

    public static void load() {
        if (loaded) return;
        presets.clear();
        for (ViewPreset p : ViewPreset.BUILTINS) presets.add(p);
        Path path = Path.of(FILE);
        if (Files.exists(path)) {
            try {
                JsonObject root = JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8))
                        .getAsJsonObject();
                JsonArray arr = root.getAsJsonArray("presets");
                if (arr != null) {
                    for (var el : arr) {
                        JsonObject o = el.getAsJsonObject();
                        String name = o.get("name").getAsString();
                        // skip duplicates of built-ins by name
                        if (presets.stream().anyMatch(p -> p.name().equals(name))) continue;
                        presets.add(new ViewPreset(
                                name,
                                o.get("yaw").getAsFloat(),
                                o.get("pitch").getAsFloat(),
                                o.get("span").getAsFloat(),
                                o.get("standoff").getAsFloat(),
                                false));
                    }
                }
                if (root.has("selected")) {
                    int idx = root.get("selected").getAsInt();
                    if (idx >= 0 && idx < presets.size()) selected = idx;
                }
            } catch (Exception e) {
                System.err.println("[bettermap-view] failed to read presets.json: " + e.getMessage());
            }
        }
        loaded = true;
    }

    public static void save() {
        try {
            Path dir = Path.of(DIR);
            Files.createDirectories(dir);
            JsonObject root = new JsonObject();
            root.addProperty("selected", selected);
            JsonArray arr = new JsonArray();
            for (ViewPreset p : presets) {
                if (p.builtin()) continue; // built-ins are implicit
                JsonObject o = new JsonObject();
                o.addProperty("name", p.name());
                o.addProperty("yaw", p.yaw());
                o.addProperty("pitch", p.pitch());
                o.addProperty("span", p.span());
                o.addProperty("standoff", p.standoff());
                arr.add(o);
            }
            root.add("presets", arr);
            Files.writeString(Path.of(FILE), GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("[bettermap-view] failed to write presets.json: " + e.getMessage());
        }
    }

    public static List<ViewPreset> presets() {
        load();
        return presets;
    }

    public static int selectedIndex() {
        load();
        return selected;
    }

    public static void select(int index) {
        load();
        if (index >= 0 && index < presets.size()) {
            selected = index;
            save();
        }
    }

    public static void addCustom(ViewPreset preset) {
        load();
        presets.add(preset);
        selected = presets.size() - 1;
        save();
    }
}

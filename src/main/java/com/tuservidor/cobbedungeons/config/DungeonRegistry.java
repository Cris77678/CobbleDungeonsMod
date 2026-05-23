package com.tuservidor.cobbedungeons.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.tuservidor.cobbedungeons.CobbleDungeons;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Loads, saves, and caches all DungeonDefinitions from
 * config/cobbedungeons/dungeons/*.json
 */
public class DungeonRegistry {

    private static final Path DUNGEONS_DIR = Path.of("config/cobbedungeons/dungeons");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** id → definition */
    private static final ConcurrentHashMap<String, DungeonDefinition> REGISTRY = new ConcurrentHashMap<>();

    public static void loadAll() {
        REGISTRY.clear();
        try {
            Files.createDirectories(DUNGEONS_DIR);

            // Write default example dungeon if directory is empty
            if (Files.list(DUNGEONS_DIR).findAny().isEmpty()) {
                writeDefault();
            }

            Files.list(DUNGEONS_DIR)
                .filter(p -> p.toString().endsWith(".json"))
                .forEach(file -> {
                    try {
                        String json = Files.readString(file);
                        DungeonDefinition def = GSON.fromJson(json, DungeonDefinition.class);
                        if (def != null && def.getId() != null) {
                            REGISTRY.put(def.getId(), def);
                            CobbleDungeons.LOGGER.info("[CobbleDungeons] Loaded dungeon '{}'", def.getId());
                        }
                    } catch (Exception e) {
                        CobbleDungeons.LOGGER.error("[CobbleDungeons] Failed to load {}: {}", file, e.getMessage());
                    }
                });

            CobbleDungeons.LOGGER.info("[CobbleDungeons] Loaded {} dungeon(s)", REGISTRY.size());
        } catch (IOException e) {
            CobbleDungeons.LOGGER.error("[CobbleDungeons] Failed to load dungeons", e);
        }
    }

    public static void save(DungeonDefinition def) {
        try {
            Files.createDirectories(DUNGEONS_DIR);
            Path file = DUNGEONS_DIR.resolve(def.getId() + ".json");
            Files.writeString(file, GSON.toJson(def));
            REGISTRY.put(def.getId(), def);
            CobbleDungeons.LOGGER.info("[CobbleDungeons] Saved dungeon '{}'", def.getId());
        } catch (IOException e) {
            CobbleDungeons.LOGGER.error("[CobbleDungeons] Failed to save dungeon '{}'", def.getId(), e);
        }
    }

    public static void delete(String id) {
        REGISTRY.remove(id);
        try {
            Files.deleteIfExists(DUNGEONS_DIR.resolve(id + ".json"));
        } catch (IOException e) {
            CobbleDungeons.LOGGER.warn("[CobbleDungeons] Could not delete dungeon file for '{}'", id);
        }
    }

    public static DungeonDefinition get(String id) {
        return REGISTRY.get(id);
    }

    public static Collection<DungeonDefinition> all() {
        return Collections.unmodifiableCollection(REGISTRY.values());
    }

    public static boolean exists(String id) {
        return REGISTRY.containsKey(id);
    }

    private static void writeDefault() throws IOException {
        DungeonDefinition example = new DungeonDefinition();
        example.setId("example_dungeon");
        example.setDisplayName("§6§lExample Dungeon");
        save(example);
    }
}

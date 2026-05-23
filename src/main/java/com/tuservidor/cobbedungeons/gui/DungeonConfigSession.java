package com.tuservidor.cobbedungeons.gui;

import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Holds the dungeon draft being edited by a player in the config GUI. */
public class DungeonConfigSession {
    private static final ConcurrentHashMap<UUID, DungeonDefinition> SESSIONS = new ConcurrentHashMap<>();

    public static void set(UUID uuid, DungeonDefinition def) { SESSIONS.put(uuid, def); }
    public static DungeonDefinition get(UUID uuid) { return SESSIONS.get(uuid); }
    public static void remove(UUID uuid) { SESSIONS.remove(uuid); }
    public static boolean has(UUID uuid) { return SESSIONS.containsKey(uuid); }
}

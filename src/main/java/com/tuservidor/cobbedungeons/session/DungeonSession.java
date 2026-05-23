package com.tuservidor.cobbedungeons.session;

import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import lombok.Data;
import net.minecraft.server.level.ServerPlayer;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Tracks an active dungeon run (multi-player, wave-based).
 *
 * Waves: each "room" now spawns a WAVE of multiple mobs.
 * All mobs in the wave must die before advancing to the next wave.
 */
@Data
public class DungeonSession {

    public enum State {
        WAITING,
        WAVE_ACTIVE,    // Fighting a wave of minions
        WAVE_CLEARED,
        BOSS_ACTIVE,
        COMPLETED,
        FAILED
    }

    private static final ConcurrentHashMap<UUID, DungeonSession> SESSIONS = new ConcurrentHashMap<>();

    private final UUID sessionId = UUID.randomUUID();
    private final String dungeonId;
    private final DungeonDefinition definition;

    private final Set<UUID> participants = ConcurrentHashMap.newKeySet();

    private State state = State.WAITING;
    private int currentRoom = 0;

    /** All alive minion UUIDs in the current wave */
    private final Set<UUID> activeMinionUuids = ConcurrentHashMap.newKeySet();

    private UUID bossEntityUuid = null;

    /** Phase thresholds already triggered */
    private final Set<Integer> triggeredPhases = ConcurrentHashMap.newKeySet();

    private long startTick = 0;

    private DungeonSession(String dungeonId, DungeonDefinition def) {
        this.dungeonId = dungeonId;
        this.definition = def;
    }

    public static DungeonSession create(String dungeonId, DungeonDefinition def, ServerPlayer starter) {
        DungeonSession session = new DungeonSession(dungeonId, def);
        session.participants.add(starter.getUUID());
        SESSIONS.put(starter.getUUID(), session);
        return session;
    }

    public void addParticipant(UUID uuid) {
        participants.add(uuid);
        SESSIONS.put(uuid, this);
    }

    public static DungeonSession get(UUID playerUuid) { return SESSIONS.get(playerUuid); }
    public static boolean has(UUID playerUuid)        { return SESSIONS.containsKey(playerUuid); }

    public static void remove(UUID playerUuid) {
        DungeonSession session = SESSIONS.remove(playerUuid);
        if (session != null) {
            for (UUID p : session.participants) SESSIONS.remove(p);
        }
    }

    public static Collection<DungeonSession> all() {
        return new HashSet<>(SESSIONS.values());
    }

    // ── Wave helpers ───────────────────────────────────────────────────────

    public boolean isLastRoom() {
        return currentRoom >= definition.getRooms().size() - 1;
    }

    public DungeonDefinition.RoomDefinition getCurrentRoomDef() {
        List<DungeonDefinition.RoomDefinition> rooms = definition.getRooms();
        return currentRoom < rooms.size() ? rooms.get(currentRoom) : null;
    }

    /** Register a freshly-spawned minion UUID into the current wave */
    public void addActiveMinion(UUID uuid) { activeMinionUuids.add(uuid); }

    /** Called when a minion dies — returns true if the wave is now complete */
    public boolean minionDied(UUID uuid) {
        activeMinionUuids.remove(uuid);
        return activeMinionUuids.isEmpty();
    }

    public boolean isActiveMinionUuid(UUID uuid) { return activeMinionUuids.contains(uuid); }

    public void clearActiveMinions() { activeMinionUuids.clear(); }

    // ── Phase helpers ──────────────────────────────────────────────────────

    public Optional<DungeonDefinition.BossPhase> getTriggeredPhase(int hpPercent) {
        return definition.getBoss().getPhases().stream()
            .filter(p -> hpPercent <= p.getHpPercent() && triggeredPhases.add(p.getHpPercent()))
            .findFirst();
    }
}

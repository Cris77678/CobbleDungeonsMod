package com.tuservidor.cobbedungeons.dungeon;

import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.boss.BossController;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.minion.MinionSpawner;
import com.tuservidor.cobbedungeons.reward.RewardSystem;
import com.tuservidor.cobbedungeons.session.DungeonSession;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Core dungeon orchestrator — wave-based PvP RPG edition.
 *
 * Each room spawns a WAVE of multiple mobs simultaneously.
 * The wave is complete when ALL mobs in it die.
 * Boss fight uses BossController with fully-active AI.
 */
public class DungeonManager {

    private static final ConcurrentHashMap<UUID, BossController> BOSS_CONTROLLERS = new ConcurrentHashMap<>();

    public static void register() {

        // ── Minion death detection ─────────────────────────────────────────
        ServerLivingEntityEvents.AFTER_DEATH.register((entity, damageSource) -> {
            if (!MinionSpawner.isDungeonMinion(entity)) return;

            UUID deadUuid = entity.getUUID();

            // Find session that owns this minion
            DungeonSession session = DungeonSession.all().stream()
                .filter(s -> s.isActiveMinionUuid(deadUuid))
                .findFirst().orElse(null);

            if (session == null) return;
            if (session.getState() != DungeonSession.State.WAVE_ACTIVE) return;

            boolean waveCleared = session.minionDied(deadUuid);

            if (!waveCleared) return; // More mobs still alive in this wave

            // Wave complete — find a reference player
            ServerPlayer player = findAnyPlayer(session, entity.getServer());
            if (player == null) return;

            final ServerPlayer ref = player;
            final DungeonSession fin = session;

            CobbleDungeons.SERVER.execute(() -> {
                broadcastToSession(fin, ref.serverLevel(),
                    "§a§l✔ §aOla " + (fin.getCurrentRoom() + 1) + " completada!");

                if (fin.isLastRoom()) {
                    fin.setState(DungeonSession.State.WAVE_CLEARED);
                    fin.setCurrentRoom(fin.getCurrentRoom() + 1);
                    broadcastToSession(fin, ref.serverLevel(),
                        "§4§l☠ ¡TODAS LAS OLAS COMPLETADAS! ¡EL JEFE APARECE!");
                    startBossFight(fin, ref);
                } else {
                    fin.setCurrentRoom(fin.getCurrentRoom() + 1);
                    fin.setState(DungeonSession.State.WAVE_ACTIVE);
                    int next = fin.getCurrentRoom() + 1;
                    int total = fin.getDefinition().getRooms().size();
                    broadcastToSession(fin, ref.serverLevel(),
                        "§e§l⚔ §eOLA " + next + "/" + total + " — ¡PREPARAOS!");
                    // Small delay before next wave
                    scheduleWave(fin, ref, 60);
                }
            });
        });

        // ── Boss AI tick ───────────────────────────────────────────────────
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            for (var entry : new ArrayList<>(BOSS_CONTROLLERS.entrySet())) {
                UUID sessionId = entry.getKey();
                BossController boss = entry.getValue();

                DungeonSession session = findSessionById(sessionId);
                if (session == null || session.getState() != DungeonSession.State.BOSS_ACTIVE) continue;

                ServerLevel level = getSessionLevel(server, session);
                if (level == null) continue;

                if (!boss.isBossAlive()) {
                    boss.removeBossBar();
                    handleBossDefeated(session, level);
                    BOSS_CONTROLLERS.remove(sessionId);
                } else {
                    boss.tick(level);
                }
            }
        });
    }

    // ── Start dungeon ──────────────────────────────────────────────────────

    public static void startDungeon(DungeonSession session, ServerPlayer starter) {
        session.setState(DungeonSession.State.WAVE_ACTIVE);
        session.setStartTick(starter.serverLevel().getGameTime());

        int total = session.getDefinition().getRooms().size();
        broadcastToSession(session, starter.serverLevel(),
            "§6§l[Dungeon] §e" + session.getDefinition().getDisplayName() +
            " §7— " + total + " olas + jefe final. ¡Buena suerte!");

        spawnCurrentWave(session, starter);
    }

    // ── Wave spawning ──────────────────────────────────────────────────────

    private static void spawnCurrentWave(DungeonSession session, ServerPlayer nearestPlayer) {
        DungeonDefinition.RoomDefinition room = session.getCurrentRoomDef();
        if (room == null) {
            startBossFight(session, nearestPlayer);
            return;
        }

        session.clearActiveMinions();

        List<UUID> spawned = MinionSpawner.spawnWave(
            session, nearestPlayer, room, session.getCurrentRoom());

        if (spawned.isEmpty()) {
            broadcastToSession(session, nearestPlayer.serverLevel(),
                "§c[Dungeon] Error al crear la ola — saltando.");
            session.setCurrentRoom(session.getCurrentRoom() + 1);
            spawnCurrentWave(session, nearestPlayer);
            return;
        }

        for (UUID uuid : spawned) session.addActiveMinion(uuid);

        int playerCount = session.getParticipants().size();
        int actualCount = room.getBaseCount() + Math.max(0, playerCount - 1);
        broadcastToSession(session, nearestPlayer.serverLevel(),
            "§c§l⚔ OLA " + (session.getCurrentRoom() + 1) +
            "/" + session.getDefinition().getRooms().size() +
            " §7— §f" + capitalize(room.getSpecies().replace("cobblemon:", "")) +
            " ×" + actualCount + " §7— ¡MATALOS TODOS!");
    }

    /** Schedule next wave after a delay (ticks) */
    private static void scheduleWave(DungeonSession session, ServerPlayer ref, int delayTicks) {
        // Use a server-tick counter: register a one-shot tick listener
        long[] fireAt = { ref.serverLevel().getGameTime() + delayTicks };
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (session.getState() != DungeonSession.State.WAVE_ACTIVE) return;
            ServerLevel level = getSessionLevel(server, session);
            if (level == null) return;
            if (level.getGameTime() >= fireAt[0]) {
                fireAt[0] = Long.MAX_VALUE; // Don't fire again
                ServerPlayer player = findAnyPlayer(session, server);
                if (player != null) spawnCurrentWave(session, player);
            }
        });
    }

    // ── Boss fight ─────────────────────────────────────────────────────────

    private static void startBossFight(DungeonSession session, ServerPlayer nearestPlayer) {
        session.setState(DungeonSession.State.BOSS_ACTIVE);

        BossController boss = new BossController(session);
        Vec3 bossPos = nearestPlayer.position().add(0, 0, 8);
        UUID bossUuid = boss.spawnBoss(nearestPlayer.serverLevel(), bossPos);

        if (bossUuid == null) {
            broadcastToSession(session, nearestPlayer.serverLevel(),
                "§c[Dungeon] Error al crear el jefe. Dungeon abortada.");
            session.setState(DungeonSession.State.FAILED);
            DungeonSession.remove(nearestPlayer.getUUID());
            return;
        }

        session.setBossEntityUuid(bossUuid);
        BOSS_CONTROLLERS.put(session.getSessionId(), boss);

        broadcastToSession(session, nearestPlayer.serverLevel(),
            "§4§l☠ ¡¡EL JEFE FINAL HA APARECIDO!! ¡TODO EL EQUIPO A ATACAR!");
    }

    private static void handleBossDefeated(DungeonSession session, ServerLevel level) {
        session.setState(DungeonSession.State.COMPLETED);
        broadcastToSession(session, level,
            "§6§l★ ¡¡VICTORIA!! §e" + session.getDefinition().getDisplayName() +
            " §6§lcompletada por todo el equipo!");

        for (UUID id : session.getParticipants()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p != null)
                RewardSystem.giveRewards(p, session.getDefinition().getCompletionRewards(), level.getServer());
        }
        DungeonSession.remove(session.getParticipants().stream().findFirst().orElse(UUID.randomUUID()));
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    public static void broadcastToSession(DungeonSession session, ServerLevel level, String message) {
        for (UUID uuid : session.getParticipants()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(uuid);
            if (p != null) p.sendSystemMessage(Component.literal(message));
        }
    }

    private static DungeonSession findSessionById(UUID sessionId) {
        return DungeonSession.all().stream()
            .filter(s -> s.getSessionId().equals(sessionId))
            .findFirst().orElse(null);
    }

    private static ServerPlayer findAnyPlayer(DungeonSession session,
                                               net.minecraft.server.MinecraftServer server) {
        if (server == null) return null;
        for (UUID uid : session.getParticipants()) {
            ServerPlayer p = server.getPlayerList().getPlayer(uid);
            if (p != null) return p;
        }
        return null;
    }

    private static ServerLevel getSessionLevel(net.minecraft.server.MinecraftServer server,
                                                DungeonSession session) {
        ServerPlayer p = findAnyPlayer(session, server);
        return p != null ? p.serverLevel() : server.overworld();
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }
}

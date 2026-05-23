package com.tuservidor.cobbedungeons.minion;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.session.DungeonSession;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * Wave-based minion spawner — PvP RPG edition.
 *
 * Spawns a full WAVE of hostile PokemonEntity at once.
 * Count scales with the number of players in the session.
 * All mobs are uncatchable and attack players directly.
 */
public class MinionSpawner {

    public static final String MINION_TAG    = "cd_minion";
    public static final String SUMMONED_TAG  = "cd_summoned";
    public static final String DUNGEON_TAG_PREFIX = "cd_dungeon=";

    private static final Random RNG = new Random();

    /**
     * Spawns the full wave for the current room.
     * Returns the list of UUIDs of all spawned mobs.
     */
    public static List<UUID> spawnWave(DungeonSession session,
                                       ServerPlayer nearestPlayer,
                                       DungeonDefinition.RoomDefinition room,
                                       int roomIndex) {
        ServerLevel level = nearestPlayer.serverLevel();
        int playerCount = session.getParticipants().size();

        // Scale count: base + 1 extra per additional player
        int count = room.getBaseCount() + Math.max(0, playerCount - 1);

        List<UUID> spawned = new ArrayList<>();

        for (int i = 0; i < count; i++) {
            // Scatter positions around the nearest player
            Vec3 pos = getScatterPosition(nearestPlayer, 3.0 + i * 1.5, i, count);

            UUID uuid = spawnOne(level, session.getDungeonId(), room, roomIndex, pos, nearestPlayer);
            if (uuid != null) spawned.add(uuid);
        }

        return spawned;
    }

    private static UUID spawnOne(ServerLevel level, String dungeonId,
                                  DungeonDefinition.RoomDefinition room,
                                  int roomIndex, Vec3 pos, ServerPlayer target) {
        try {
            String normalized = room.getSpecies().trim().toLowerCase();
            if (!normalized.contains(":")) normalized = "cobblemon:" + normalized;

            Pokemon pokemon = PokemonProperties.Companion.parse(
                "species=\"" + normalized + "\" level=" + room.getLevel()).create();
            if (pokemon == null) return null;

            pokemon.setTradeable(false);

            PokemonEntity entity = pokemon.sendOut(level, pos, null, e -> kotlin.Unit.INSTANCE);
            if (entity == null) return null;

            // Uncatchable
            entity.addTag("cd_nocatch");

            // Boost stats
            var hpAttr = entity.getAttribute(Attributes.MAX_HEALTH);
            if (hpAttr != null) {
                double boosted = hpAttr.getBaseValue() * room.getHpMultiplier();
                hpAttr.setBaseValue(boosted);
                entity.setHealth((float) boosted);
            }
            var atkAttr = entity.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atkAttr != null) atkAttr.setBaseValue(room.getAttackDamage());

            var spdAttr = entity.getAttribute(Attributes.MOVEMENT_SPEED);
            if (spdAttr != null) spdAttr.setBaseValue(spdAttr.getBaseValue() * room.getSpeedMultiplier());

            // Follow-through range so they don't stop chasing
            var followAttr = entity.getAttribute(Attributes.FOLLOW_RANGE);
            if (followAttr != null) followAttr.setBaseValue(48.0);

            // Persistent, hostile
            entity.setPersistenceRequired();
            entity.setNoAi(false);
            entity.setTarget(target);

            entity.addTag(MINION_TAG);
            entity.addTag(DUNGEON_TAG_PREFIX + dungeonId);
            entity.setCustomName(Component.literal(
                "§c[Sala " + (roomIndex + 1) + "] §e" + capitalize(pokemon.getSpecies().getName())));
            entity.setCustomNameVisible(true);

            return entity.getUUID();

        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[Dungeons] Error spawning minion", e);
            return null;
        }
    }

    /**
     * Spawns a summoned minion (from boss ability) — hostile, uncatchable.
     */
    public static UUID spawnSummoned(ServerLevel level, Vec3 pos,
                                      String species, int lvl,
                                      ServerPlayer target) {
        try {
            String normalized = species.trim().toLowerCase();
            if (!normalized.contains(":")) normalized = "cobblemon:" + normalized;

            Pokemon pokemon = PokemonProperties.Companion.parse(
                "species=\"" + normalized + "\" level=" + lvl).create();
            if (pokemon == null) return null;
            pokemon.setTradeable(false);

            PokemonEntity entity = pokemon.sendOut(level, pos, null, e -> kotlin.Unit.INSTANCE);
            if (entity == null) return null;

            entity.addTag(SUMMONED_TAG);
            entity.addTag("cd_nocatch");
            entity.setPersistenceRequired();
            entity.setNoAi(false);
            entity.setTarget(target);

            var followAttr = entity.getAttribute(Attributes.FOLLOW_RANGE);
            if (followAttr != null) followAttr.setBaseValue(48.0);

            var atkAttr = entity.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atkAttr != null) atkAttr.setBaseValue(4.0);

            entity.setCustomName(Component.literal("§5§l⚡ " + capitalize(pokemon.getSpecies().getName())));
            entity.setCustomNameVisible(true);

            return entity.getUUID();

        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[Dungeons] Error spawning summoned minion", e);
            return null;
        }
    }

    public static boolean isDungeonMinion(Entity entity) {
        return entity.getTags().contains(MINION_TAG);
    }

    public static void despawnMinion(UUID uuid, ServerLevel level) {
        if (uuid == null) return;
        Entity e = level.getEntity(uuid);
        if (e != null) e.discard();
    }

    // ── Scatter positions ──────────────────────────────────────────────────

    private static Vec3 getScatterPosition(ServerPlayer player, double radius, int index, int total) {
        double yaw = Math.toRadians(player.getYRot());
        // Spread mobs in a fan in front of the player
        double spreadAngle = Math.toRadians(60.0 / Math.max(1, total - 1) * index - 30.0);
        double angle = yaw + Math.PI + spreadAngle;
        return new Vec3(
            player.getX() + Math.sin(angle) * radius,
            player.getY(),
            player.getZ() - Math.cos(angle) * radius
        );
    }

    private static String capitalize(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }
}

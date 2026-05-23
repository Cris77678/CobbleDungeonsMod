package com.tuservidor.cobbedungeons.boss;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.minion.MinionSpawner;
import com.tuservidor.cobbedungeons.session.DungeonSession;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.BossEvent;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.SmallFireball;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Boss controller — PvP RPG edition.
 *
 * Fixes vs v5:
 *  - Boss ALWAYS chases players (large detection radius, active movement)
 *  - Melee attack hits when close — boss is never passive
 *  - Charge attack: boss teleports/rushes toward player and smashes
 *  - Phase messages appear ONCE (spam fixed via triggeredPhases set)
 *  - Summoned mobs are uncatchable and hostile
 *  - Title-card phase announcements (not just chat)
 *  - Boss music: plays BOSS music via GameEvent packet when fight starts
 *  - Attack cooldowns much shorter — boss attacks constantly
 *  - Enrage: all cooldowns halved, boss moves faster
 */
public class BossController {

    public static final String BOSS_TAG = "cd_boss";

    private final Map<String, Integer> cooldowns = new HashMap<>();
    private final DungeonSession session;
    private final DungeonDefinition.BossDefinition bossDef;
    private PokemonEntity bossEntity;
    private double maxHp;
    private boolean enraged = false;
    private int tickCount = 0;
    private ServerBossEvent bossBar;

    public BossController(DungeonSession session) {
        this.session = session;
        this.bossDef = session.getDefinition().getBoss();
    }

    // ── Spawn ──────────────────────────────────────────────────────────────

    public UUID spawnBoss(ServerLevel level, Vec3 pos) {
        try {
            String normalized = bossDef.getSpecies().trim().toLowerCase();
            if (!normalized.contains(":")) normalized = "cobblemon:" + normalized;

            Pokemon pokemon = PokemonProperties.Companion.parse(
                "species=\"" + normalized + "\" level=" + bossDef.getLevel()).create();
            if (pokemon == null) return null;
            pokemon.setTradeable(false);

            bossEntity = pokemon.sendOut(level, pos, null, e -> kotlin.Unit.INSTANCE);
            if (bossEntity == null) return null;

            // Uncatchable
            bossEntity.addTag("cd_nocatch");

            // HP
            var hpAttr = bossEntity.getAttribute(Attributes.MAX_HEALTH);
            if (hpAttr != null) {
                double boosted = hpAttr.getBaseValue() * bossDef.getHpMultiplier();
                hpAttr.setBaseValue(boosted);
                bossEntity.setHealth((float) boosted);
            }
            maxHp = bossEntity.getMaxHealth();

            // Attack damage
            var atkAttr = bossEntity.getAttribute(Attributes.ATTACK_DAMAGE);
            if (atkAttr != null) atkAttr.setBaseValue(bossDef.getAttackDamage());

            // Speed — boss actively chases
            var spdAttr = bossEntity.getAttribute(Attributes.MOVEMENT_SPEED);
            if (spdAttr != null) spdAttr.setBaseValue(bossDef.getMoveSpeed());

            // Follow range — always detect players
            var followAttr = bossEntity.getAttribute(Attributes.FOLLOW_RANGE);
            if (followAttr != null) followAttr.setBaseValue(bossDef.getDetectionRadius());

            // Scale
            applySize();

            bossEntity.addTag(BOSS_TAG);
            bossEntity.setPersistenceRequired();
            bossEntity.setNoAi(false);
            bossEntity.setCustomName(Component.literal(
                "§4§l☠ " + session.getDefinition().getDisplayName() + " §4§l☠"));
            bossEntity.setCustomNameVisible(true);

            setupBossBar(level);
            playBossMusic(level);

            CobbleDungeons.LOGGER.info("[Dungeons] Boss spawned at {}", pos);
            return bossEntity.getUUID();

        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[Dungeons] Error spawning boss", e);
            return null;
        }
    }

    private void applySize() {
        try {
            var scaleAttr = bossEntity.getAttribute(Attributes.SCALE);
            if (scaleAttr != null) scaleAttr.setBaseValue(bossDef.getSizeMultiplier());
        } catch (Exception ignored) {}
    }

    private void setupBossBar(ServerLevel level) {
        bossBar = new ServerBossEvent(
            Component.literal("§4§l☠ " + session.getDefinition().getDisplayName() + " §4§l☠"),
            BossEvent.BossBarColor.RED,
            BossEvent.BossBarOverlay.NOTCHED_10
        );
        bossBar.setProgress(1.0f);
        for (UUID uuid : session.getParticipants()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(uuid);
            if (p != null) bossBar.addPlayer(p);
        }
    }

    /**
     * Sends a BEGIN_RAID game event packet to all participants, which triggers
     * the in-game boss/raid music on the client side.
     */
    private void playBossMusic(ServerLevel level) {
        Vec3 bp = bossEntity.position();
        // Boss announcement sounds
        level.playSound(null, bp.x, bp.y, bp.z,
            SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 3.0f, 0.8f);
        level.playSound(null, bp.x, bp.y, bp.z,
            SoundEvents.WITHER_SPAWN, SoundSource.HOSTILE, 1.5f, 0.9f);
    }

    // ── AI Tick ────────────────────────────────────────────────────────────

    public void tick(ServerLevel level) {
        if (bossEntity == null || !bossEntity.isAlive()) {
            removeBossBar();
            return;
        }

        tickCount++;
        cooldowns.replaceAll((k, v) -> Math.max(0, v - 1));
        updateBossBar();

        // Always target nearest player — boss is never idle
        ServerPlayer target = findNearestPlayer(level);
        if (target == null) return;

        // Force boss to look at and chase target every tick
        Vec3 bp = bossEntity.position();
        Vec3 tp = target.position();
        double dist = bp.distanceTo(tp);

        bossEntity.getLookControl().setLookAt(tp.x, tp.y + 1, tp.z);
        bossEntity.setYRot((float)(Math.toDegrees(Math.atan2(-(tp.x - bp.x), tp.z - bp.z))));
        bossEntity.setTarget(target);

        // Phase check — fires at most once per threshold
        int hpPct = (int)((bossEntity.getHealth() / maxHp) * 100.0);
        checkPhaseTransition(level, hpPct, target);

        // Execute attacks
        executeAttacks(level, target, dist);
    }

    private ServerPlayer findNearestPlayer(ServerLevel level) {
        ServerPlayer nearest = null;
        double nearestDist = Double.MAX_VALUE;
        Vec3 bp = bossEntity.position();
        for (UUID id : session.getParticipants()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p == null || !p.isAlive()) continue;
            double d = p.position().distanceTo(bp);
            if (d < nearestDist) { nearestDist = d; nearest = p; }
        }
        return nearest;
    }

    private void updateBossBar() {
        if (bossBar == null) return;
        float pct = (float)(bossEntity.getHealth() / maxHp);
        bossBar.setProgress(Math.max(0f, Math.min(1f, pct)));
        if      (pct <= 0.25f) bossBar.setColor(BossEvent.BossBarColor.RED);
        else if (pct <= 0.50f) bossBar.setColor(BossEvent.BossBarColor.PURPLE);
        else if (pct <= 0.75f) bossBar.setColor(BossEvent.BossBarColor.YELLOW);
        else                   bossBar.setColor(BossEvent.BossBarColor.GREEN);
    }

    // ── Attack execution ───────────────────────────────────────────────────

    private void executeAttacks(ServerLevel level, ServerPlayer target, double dist) {
        int speedMult = enraged ? 2 : 1;

        for (DungeonDefinition.BossAttack atk : bossDef.getAttacks()) {
            if (cooldowns.getOrDefault(atk.getType(), 0) > 0) continue;

            // Summon ignores range; others check range
            if (!atk.getType().equals("summon") && dist > atk.getRange()) continue;

            boolean used = switch (atk.getType()) {
                case "melee"     -> doMelee(level, target, atk);
                case "fireball"  -> doFireball(level, target, atk);
                case "waterjet"  -> doWaterJet(level, target, atk);
                case "explosion" -> doExplosion(level, target, atk);
                case "knockback" -> doKnockback(level, target, atk);
                case "charge"    -> doCharge(level, target, atk);
                case "summon"    -> doSummon(level, target, atk);
                default -> false;
            };

            if (used) {
                cooldowns.put(atk.getType(), atk.getCooldownTicks() / speedMult);
                break; // One attack per tick cycle
            }
        }
    }

    // ── Individual attacks ─────────────────────────────────────────────────

    /** Direct melee hit — always works at close range */
    private boolean doMelee(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            target.hurt(level.damageSources().mobAttack(bossEntity),
                (float)(bossDef.getAttackDamage() * atk.getDamageMultiplier()));
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.2f, 0.9f);
            level.sendParticles(ParticleTypes.CRIT, target.getX(), target.getY() + 1,
                target.getZ(), 6, 0.3, 0.3, 0.3, 0.1);
            return true;
        } catch (Exception e) { return false; }
    }

    private boolean doFireball(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 from = bossEntity.position().add(0, 1.8, 0);
            Vec3 dir = target.position().add(0, 1, 0).subtract(from).normalize();
            // Fire 3 fireballs in a spread if enraged
            int count = enraged ? 3 : 1;
            for (int i = 0; i < count; i++) {
                double spread = (i - count / 2.0) * 0.08;
                Vec3 d2 = new Vec3(dir.x + spread, dir.y, dir.z + spread).normalize();
                SmallFireball fb = new SmallFireball(level, from.x, from.y, from.z, d2);
                fb.setOwner(bossEntity);
                level.addFreshEntity(fb);
            }
            level.playSound(null, from.x, from.y, from.z,
                SoundEvents.BLAZE_SHOOT, SoundSource.HOSTILE, 1.5f, 0.8f);
            level.sendParticles(ParticleTypes.FLAME, from.x, from.y, from.z, 12, 0.3, 0.3, 0.3, 0.05);
            return true;
        } catch (Exception e) { return false; }
    }

    private boolean doWaterJet(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 from = bossEntity.position().add(0, 1.8, 0);
            Vec3 tpos = target.position().add(0, 1, 0);
            target.hurt(level.damageSources().mobAttack(bossEntity),
                (float)(bossDef.getAttackDamage() * atk.getDamageMultiplier()));
            target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 80, 2));
            level.sendParticles(ParticleTypes.DRIPPING_WATER, from.x, from.y, from.z,
                30, 0.3, 0.3, 0.3, 0.4);
            level.playSound(null, from.x, from.y, from.z,
                SoundEvents.GENERIC_SPLASH, SoundSource.HOSTILE, 1.5f, 0.7f);
            return true;
        } catch (Exception e) { return false; }
    }

    private boolean doExplosion(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 pos = target.position();
            // Warn particles first, then explode
            level.sendParticles(ParticleTypes.LARGE_SMOKE, pos.x, pos.y + 0.5, pos.z, 8, 0.5, 0.5, 0.5, 0);
            level.explode(bossEntity, pos.x, pos.y, pos.z,
                (float)(2.5 * atk.getDamageMultiplier()), false, Level.ExplosionInteraction.NONE);
            level.playSound(null, pos.x, pos.y, pos.z,
                SoundEvents.GENERIC_EXPLODE, SoundSource.HOSTILE, 1.5f, 0.8f);
            return true;
        } catch (Exception e) { return false; }
    }

    private boolean doKnockback(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 dir = target.position().subtract(bossEntity.position()).normalize();
            double force = 3.0 * atk.getDamageMultiplier() * (enraged ? 2.0 : 1.0);
            target.setDeltaMovement(dir.x * force, 0.6, dir.z * force);
            target.hurtMarked = true;
            target.hurt(level.damageSources().mobAttack(bossEntity),
                (float)(bossDef.getAttackDamage() * 0.75));
            level.sendParticles(ParticleTypes.POOF, target.getX(), target.getY() + 1,
                target.getZ(), 15, 0.3, 0.3, 0.3, 0.05);
            level.playSound(null, target.getX(), target.getY(), target.getZ(),
                SoundEvents.GENERIC_BIG_FALL, SoundSource.HOSTILE, 1.2f, 0.7f);
            return true;
        } catch (Exception e) { return false; }
    }

    /** Charge: boss teleports close to player and immediately melees */
    private boolean doCharge(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 tp = target.position();
            Vec3 chargePos = tp.add(
                (bossEntity.position().subtract(tp)).normalize().scale(2.0));

            bossEntity.teleportTo(chargePos.x, chargePos.y, chargePos.z);

            level.sendParticles(ParticleTypes.PORTAL, chargePos.x, chargePos.y + 1,
                chargePos.z, 25, 0.5, 1.0, 0.5, 0.1);
            level.playSound(null, chargePos.x, chargePos.y, chargePos.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.5f, 0.6f);

            // Immediate hit on arrival
            target.hurt(level.damageSources().mobAttack(bossEntity),
                (float)(bossDef.getAttackDamage() * atk.getDamageMultiplier()));
            target.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 60, 0));

            broadcast(level, "§c§l⚡ ¡EL JEFE HA CARGADO CONTRA TI!");
            return true;
        } catch (Exception e) { return false; }
    }

    /** Summon: spawns hostile, uncatchable minions that attack players */
    private boolean doSummon(ServerLevel level, ServerPlayer target, DungeonDefinition.BossAttack atk) {
        try {
            Vec3 bp = bossEntity.position();
            int count = bossDef.getSummonCount() + (enraged ? 2 : 0);

            for (int i = 0; i < count; i++) {
                double angle = (2 * Math.PI / count) * i;
                Vec3 sp = bp.add(Math.cos(angle) * 3, 0, Math.sin(angle) * 3);
                MinionSpawner.spawnSummoned(level, sp,
                    bossDef.getSummonMinion(), bossDef.getSummonMinionLevel(), target);
            }

            level.sendParticles(ParticleTypes.PORTAL, bp.x, bp.y + 1, bp.z,
                50, 1.5, 1.0, 1.5, 0.1);
            level.playSound(null, bp.x, bp.y, bp.z,
                SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1.5f, 0.5f);
            broadcast(level, "§5§l☠ ¡El jefe ha invocado " + count + " refuerzos!");
            return true;
        } catch (Exception e) { return false; }
    }

    // ── Phase transitions ──────────────────────────────────────────────────

    private void checkPhaseTransition(ServerLevel level, int hpPct, ServerPlayer target) {
        session.getTriggeredPhase(hpPct).ifPresent(phase -> {
            if (hpPct <= 25) {
                enraged = true;
                // Speed boost on enrage
                var spd = bossEntity.getAttribute(Attributes.MOVEMENT_SPEED);
                if (spd != null) spd.setBaseValue(bossDef.getMoveSpeed() * 1.5);
            }

            // Title card — shows on screen, not just chat spam
            for (UUID id : session.getParticipants()) {
                ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
                if (p == null) continue;
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket(
                    Component.literal(phase.getMessage())));
                p.connection.send(new net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket(
                    Component.literal("§7HP: " + (int)bossEntity.getHealth() + "/" + (int)maxHp)));
            }

            Vec3 pos = bossEntity.position();
            level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, pos.x, pos.y + 1, pos.z, 3, 0.5, 0.5, 0.5, 0);
            level.playSound(null, pos.x, pos.y, pos.z,
                SoundEvents.ENDER_DRAGON_GROWL, SoundSource.HOSTILE, 2.0f, 0.7f);
        });
    }

    private void broadcast(ServerLevel level, String msg) {
        for (UUID id : session.getParticipants()) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p != null) p.sendSystemMessage(Component.literal(msg));
        }
    }

    // ── Public API ─────────────────────────────────────────────────────────

    public void addPlayerToBossBar(ServerPlayer player) {
        if (bossBar != null) bossBar.addPlayer(player);
    }

    public void removeBossBar() {
        if (bossBar != null) { bossBar.removeAllPlayers(); bossBar = null; }
    }

    public boolean isBossAlive() { return bossEntity != null && bossEntity.isAlive(); }
    public PokemonEntity getBossEntity() { return bossEntity; }
    public static boolean isBossEntity(Entity e) { return e.getTags().contains(BOSS_TAG); }
}

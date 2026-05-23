package com.tuservidor.cobbedungeons.config;

import lombok.Data;
import java.util.List;

/**
 * Full dungeon definition — wave-based PvP RPG edition.
 *
 * Each room is now a WAVE: spawns `count` Pokémon mobs at once.
 * All must die before advancing. Scale count with player count.
 */
@Data
public class DungeonDefinition {

    private String id = "new_dungeon";
    private String displayName = "§6§lNew Dungeon";
    private int minPlayers = 1;
    private int maxPlayers = 4;
    private int cooldownMinutes = 60;
    private DungeonZone zone = null;

    private List<RoomDefinition> rooms = List.of(
        new RoomDefinition("cobblemon:arcanine",  100, 2.0, 1.5, 6.0, 3),
        new RoomDefinition("cobblemon:garchomp",  100, 2.5, 1.5, 7.0, 4),
        new RoomDefinition("cobblemon:machamp",   100, 2.0, 1.3, 8.0, 3),
        new RoomDefinition("cobblemon:gengar",    100, 2.0, 1.6, 6.5, 4),
        new RoomDefinition("cobblemon:dragonite", 100, 3.0, 1.4, 9.0, 5)
    );

    private BossDefinition boss = new BossDefinition();

    private List<RewardEntry> completionRewards = List.of(
        new RewardEntry(null, "give {player} minecraft:diamond 5", 1.0, 1),
        new RewardEntry("cobblemon:rare_candy", null, 0.8, 3)
    );

    // ── Inner types ────────────────────────────────────────────────────────

    @Data
    public static class RoomDefinition {
        private String species = "cobblemon:arcanine";
        private int level = 100;
        private double hpMultiplier = 2.0;
        private double speedMultiplier = 1.5;
        /** Direct Minecraft attack damage in half-hearts */
        private double attackDamage = 6.0;
        /**
         * Base mob count per wave. Actual count = baseCount + (players - 1).
         * So solo = baseCount, 4-player = baseCount+3.
         */
        private int baseCount = 3;

        public RoomDefinition() {}
        public RoomDefinition(String s, int l, double hp, double spd, double atk, int cnt) {
            species = s; level = l; hpMultiplier = hp; speedMultiplier = spd;
            attackDamage = atk; baseCount = cnt;
        }
    }

    @Data
    public static class BossDefinition {
        private String species = "cobblemon:mewtwo";
        private int level = 100;
        private double hpMultiplier = 5.0;
        private double attackDamage = 6.0;
        private double detectionRadius = 64.0;   // Aggro from far away always
        private double moveSpeed = 0.35;          // Boss actively chases players

        private List<BossAttack> attacks = List.of(
            new BossAttack("melee",     20,   3.0, 1.0),
            new BossAttack("fireball",  40,  20.0, 1.5),
            new BossAttack("waterjet",  35,  14.0, 1.2),
            new BossAttack("explosion", 80,  10.0, 2.0),
            new BossAttack("knockback", 30,   5.0, 1.2),
            new BossAttack("charge",    60,  20.0, 1.8),
            new BossAttack("summon",   180,   0.0, 0.0)
        );

        private List<BossPhase> phases = List.of(
            new BossPhase(75, "§e§l⚡ FASE 2 — ¡El jefe se despierta!"),
            new BossPhase(50, "§c§l☠ FASE 3 — ¡PODER MÁXIMO!"),
            new BossPhase(25, "§4§l§o💀 FURIA — ¡MODO BERSERK!")
        );

        private String summonMinion = "cobblemon:haunter";
        private int summonMinionLevel = 80;
        private int summonCount = 3;
        private double sizeMultiplier = 2.5;
    }

    @Data
    public static class BossAttack {
        private String type = "fireball";
        private int cooldownTicks = 60;
        private double range = 10.0;
        private double damageMultiplier = 1.5;

        public BossAttack() {}
        public BossAttack(String t, int cd, double r, double dm) {
            type = t; cooldownTicks = cd; range = r; damageMultiplier = dm;
        }
    }

    @Data
    public static class BossPhase {
        private int hpPercent = 50;
        private String message = "§cEl jefe se potencia!";

        public BossPhase() {}
        public BossPhase(int hp, String msg) { hpPercent = hp; message = msg; }
    }

    @Data
    public static class RewardEntry {
        private String itemId = null;
        private String command = null;
        private double chance = 1.0;
        private int count = 1;

        public RewardEntry() {}
        public RewardEntry(String item, String cmd, double ch, int cnt) {
            itemId = item; command = cmd; chance = ch; count = cnt;
        }
    }

    @Data
    public static class DungeonZone {
        private String world;
        private double x1, y1, z1, x2, y2, z2;

        public DungeonZone() {}

        public boolean contains(String w, double x, double y, double z) {
            if (!world.equals(w)) return false;
            return x >= Math.min(x1,x2) && x <= Math.max(x1,x2)
                && y >= Math.min(y1,y2) && y <= Math.max(y1,y2)
                && z >= Math.min(z1,z2) && z <= Math.max(z1,z2);
        }
    }
}

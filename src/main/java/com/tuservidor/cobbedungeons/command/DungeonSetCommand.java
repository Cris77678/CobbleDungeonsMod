package com.tuservidor.cobbedungeons.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.gui.DungeonConfigGui;
import com.tuservidor.cobbedungeons.gui.DungeonConfigSession;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * /dset <field> <value>  — edit dungeon definition fields
 * /dadd <type> ...       — add rooms or rewards
 * /dremove <type> <idx>  — remove rooms or rewards by index
 *
 * All commands reopen the DungeonConfigGui after applying the change.
 */
public class DungeonSetCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

        // ── /dset ──────────────────────────────────────────────────────────
        var dset = Commands.literal("dset")
            .requires(src -> src.hasPermission(2) && src.isPlayer());

        dset.then(Commands.literal("id")
            .then(Commands.argument("value", StringArgumentType.word())
                .executes(ctx -> set(ctx.getSource(), draft -> {
                    draft.setId(StringArgumentType.getString(ctx, "value").toLowerCase());
                }, "ID"))));

        dset.then(Commands.literal("name")
            .then(Commands.argument("value", StringArgumentType.greedyString())
                .executes(ctx -> set(ctx.getSource(), draft -> {
                    draft.setDisplayName(StringArgumentType.getString(ctx, "value"));
                }, "nombre"))));

        dset.then(Commands.literal("minplayers")
            .then(Commands.argument("value", IntegerArgumentType.integer(1, 20))
                .executes(ctx -> set(ctx.getSource(), draft -> {
                    draft.setMinPlayers(IntegerArgumentType.getInteger(ctx, "value"));
                }, "minPlayers"))));

        dset.then(Commands.literal("maxplayers")
            .then(Commands.argument("value", IntegerArgumentType.integer(1, 20))
                .executes(ctx -> set(ctx.getSource(), draft -> {
                    draft.setMaxPlayers(IntegerArgumentType.getInteger(ctx, "value"));
                }, "maxPlayers"))));

        dset.then(Commands.literal("cooldown")
            .then(Commands.argument("minutes", IntegerArgumentType.integer(0, 10080))
                .executes(ctx -> set(ctx.getSource(), draft -> {
                    draft.setCooldownMinutes(IntegerArgumentType.getInteger(ctx, "minutes"));
                }, "cooldown"))));

        // Boss fields
        dset.then(Commands.literal("boss")
            .then(Commands.literal("species")
                .then(Commands.argument("species", StringArgumentType.word())
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setSpecies(StringArgumentType.getString(ctx, "species"));
                    }, "boss.species"))))
            .then(Commands.literal("hp")
                .then(Commands.argument("mult", DoubleArgumentType.doubleArg(0.5, 50.0))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setHpMultiplier(DoubleArgumentType.getDouble(ctx, "mult"));
                    }, "boss.hp"))))
            .then(Commands.literal("damage")
                .then(Commands.argument("hearts", DoubleArgumentType.doubleArg(0.5, 40.0))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setAttackDamage(DoubleArgumentType.getDouble(ctx, "hearts"));
                    }, "boss.damage"))))
            .then(Commands.literal("detection")
                .then(Commands.argument("radius", DoubleArgumentType.doubleArg(5, 100))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setDetectionRadius(DoubleArgumentType.getDouble(ctx, "radius"));
                    }, "boss.detection"))))
            .then(Commands.literal("size")
                .then(Commands.argument("mult", DoubleArgumentType.doubleArg(0.5, 5.0))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setSizeMultiplier(DoubleArgumentType.getDouble(ctx, "mult"));
                    }, "boss.size"))))
            .then(Commands.literal("summoncount")
                .then(Commands.argument("n", IntegerArgumentType.integer(1, 10))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setSummonCount(IntegerArgumentType.getInteger(ctx, "n"));
                    }, "boss.summoncount"))))
            .then(Commands.literal("summonlevel")
                .then(Commands.argument("level", IntegerArgumentType.integer(1, 1000))
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setSummonMinionLevel(IntegerArgumentType.getInteger(ctx, "level"));
                    }, "boss.summonlevel"))))
            .then(Commands.literal("summon")
                .then(Commands.argument("species", StringArgumentType.word())
                    .executes(ctx -> set(ctx.getSource(), draft -> {
                        draft.getBoss().setSummonMinion(StringArgumentType.getString(ctx, "species"));
                    }, "boss.summon"))))
            .then(Commands.literal("attack")
                .then(Commands.argument("type", StringArgumentType.word())
                    .then(Commands.literal("cooldown")
                        .then(Commands.argument("ticks", IntegerArgumentType.integer(10, 1200))
                            .executes(ctx -> set(ctx.getSource(), draft -> {
                                String type = StringArgumentType.getString(ctx, "type");
                                int ticks = IntegerArgumentType.getInteger(ctx, "ticks");
                                draft.getBoss().getAttacks().stream()
                                    .filter(a -> a.getType().equals(type))
                                    .findFirst()
                                    .ifPresent(a -> a.setCooldownTicks(ticks));
                            }, "boss.attack.cooldown"))))
                    .then(Commands.literal("range")
                        .then(Commands.argument("blocks", DoubleArgumentType.doubleArg(1, 50))
                            .executes(ctx -> set(ctx.getSource(), draft -> {
                                String type = StringArgumentType.getString(ctx, "type");
                                double range = DoubleArgumentType.getDouble(ctx, "blocks");
                                draft.getBoss().getAttacks().stream()
                                    .filter(a -> a.getType().equals(type))
                                    .findFirst()
                                    .ifPresent(a -> a.setRange(range));
                            }, "boss.attack.range"))))
                    .then(Commands.literal("damage")
                        .then(Commands.argument("mult", DoubleArgumentType.doubleArg(0.1, 10))
                            .executes(ctx -> set(ctx.getSource(), draft -> {
                                String type = StringArgumentType.getString(ctx, "type");
                                double dm = DoubleArgumentType.getDouble(ctx, "mult");
                                draft.getBoss().getAttacks().stream()
                                    .filter(a -> a.getType().equals(type))
                                    .findFirst()
                                    .ifPresent(a -> a.setDamageMultiplier(dm));
                            }, "boss.attack.damage"))))))
            );

        // Room fields: /dset room.<idx>.<field> <value>
        dset.then(Commands.literal("room")
            .then(Commands.argument("index_field", StringArgumentType.greedyString())
                .executes(ctx -> setRoomField(ctx.getSource(),
                    StringArgumentType.getString(ctx, "index_field")))));

        dispatcher.register(dset);

        // ── /dadd ──────────────────────────────────────────────────────────
        var dadd = Commands.literal("dadd")
            .requires(src -> src.hasPermission(2) && src.isPlayer());

        // /dadd room <species> [level] [hpMult] [speedMult]
        dadd.then(Commands.literal("room")
            .then(Commands.argument("species", StringArgumentType.word())
                .executes(ctx -> addRoom(ctx.getSource(),
                    StringArgumentType.getString(ctx, "species"), 100, 2.0, 3.0))
                .then(Commands.argument("level", IntegerArgumentType.integer(1, 1000))
                    .executes(ctx -> addRoom(ctx.getSource(),
                        StringArgumentType.getString(ctx, "species"),
                        IntegerArgumentType.getInteger(ctx, "level"), 2.0, 3.0))
                    .then(Commands.argument("hpMult", DoubleArgumentType.doubleArg(0.5, 20))
                        .executes(ctx -> addRoom(ctx.getSource(),
                            StringArgumentType.getString(ctx, "species"),
                            IntegerArgumentType.getInteger(ctx, "level"),
                            DoubleArgumentType.getDouble(ctx, "hpMult"), 3.0))
                        .then(Commands.argument("speedMult", DoubleArgumentType.doubleArg(0.5, 10))
                            .executes(ctx -> addRoom(ctx.getSource(),
                                StringArgumentType.getString(ctx, "species"),
                                IntegerArgumentType.getInteger(ctx, "level"),
                                DoubleArgumentType.getDouble(ctx, "hpMult"),
                                DoubleArgumentType.getDouble(ctx, "speedMult"))))))));

        // /dadd reward item <itemId> [count] [chance]
        // /dadd reward command <command...> [chance]
        dadd.then(Commands.literal("reward")
            .then(Commands.literal("item")
                .then(Commands.argument("itemId", StringArgumentType.word())
                    .executes(ctx -> addReward(ctx.getSource(),
                        StringArgumentType.getString(ctx, "itemId"), null, 1, 1.0))
                    .then(Commands.argument("count", IntegerArgumentType.integer(1, 64))
                        .executes(ctx -> addReward(ctx.getSource(),
                            StringArgumentType.getString(ctx, "itemId"), null,
                            IntegerArgumentType.getInteger(ctx, "count"), 1.0))
                        .then(Commands.argument("chance", DoubleArgumentType.doubleArg(0.01, 1.0))
                            .executes(ctx -> addReward(ctx.getSource(),
                                StringArgumentType.getString(ctx, "itemId"), null,
                                IntegerArgumentType.getInteger(ctx, "count"),
                                DoubleArgumentType.getDouble(ctx, "chance")))))))
            .then(Commands.literal("command")
                .then(Commands.argument("command", StringArgumentType.greedyString())
                    .executes(ctx -> addReward(ctx.getSource(), null,
                        StringArgumentType.getString(ctx, "command"), 1, 1.0)))));

        dispatcher.register(dadd);

        // ── /dremove ───────────────────────────────────────────────────────
        var dremove = Commands.literal("dremove")
            .requires(src -> src.hasPermission(2) && src.isPlayer());

        dremove.then(Commands.literal("room")
            .then(Commands.argument("index", IntegerArgumentType.integer(0))
                .executes(ctx -> removeRoom(ctx.getSource(),
                    IntegerArgumentType.getInteger(ctx, "index")))));

        dremove.then(Commands.literal("reward")
            .then(Commands.argument("index", IntegerArgumentType.integer(0))
                .executes(ctx -> removeReward(ctx.getSource(),
                    IntegerArgumentType.getInteger(ctx, "index")))));

        dispatcher.register(dremove);
    }

    // ── Handlers ──────────────────────────────────────────────────────────

    private static int set(CommandSourceStack src,
                            java.util.function.Consumer<DungeonDefinition> setter,
                            String fieldName) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            DungeonDefinition draft = DungeonConfigSession.get(player.getUUID());
            if (draft == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] Abre primero el editor con §e/dungeon config"));
                return 0;
            }
            setter.accept(draft);
            player.sendSystemMessage(Component.literal(
                "§a[CobbleDungeons] §7Campo '§e" + fieldName + "§7' actualizado."));
            CobbleDungeons.SERVER.execute(() ->
                new DungeonConfigGui(player, draft).open());
            return 1;
        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[CobbleDungeons] /dset error", e);
            return 0;
        }
    }

    private static int setRoomField(CommandSourceStack src, String indexField) {
        // Format: "<index>.<field> <value>" e.g. "0.level 120"
        try {
            ServerPlayer player = src.getPlayerOrException();
            DungeonDefinition draft = DungeonConfigSession.get(player.getUUID());
            if (draft == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] No tienes una dungeon abierta en el editor."));
                return 0;
            }

            String[] parts = indexField.split("\\s+", 2);
            if (parts.length < 2) return 0;

            String[] dotParts = parts[0].split("\\.");
            if (dotParts.length < 2) return 0;

            int idx = Integer.parseInt(dotParts[0]);
            String field = dotParts[1];
            String value = parts[1];

            if (idx < 0 || idx >= draft.getRooms().size()) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] Índice de sala inválido: " + idx));
                return 0;
            }

            DungeonDefinition.RoomDefinition room = draft.getRooms().get(idx);
            switch (field) {
                case "species" -> room.setSpecies(value);
                case "level"   -> room.setLevel(Integer.parseInt(value));
                case "hp"      -> room.setHpMultiplier(Double.parseDouble(value));
                case "speed"   -> room.setSpeedMultiplier(Double.parseDouble(value));
                default -> {
                    player.sendSystemMessage(Component.literal(
                        "§c[CobbleDungeons] Campo desconocido: " + field));
                    return 0;
                }
            }

            player.sendSystemMessage(Component.literal(
                "§a[CobbleDungeons] §7Sala " + idx + "." + field + " actualizado."));
            CobbleDungeons.SERVER.execute(() ->
                new DungeonConfigGui(player, draft).open());
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int addRoom(CommandSourceStack src, String species, int level,
                                double hpMult, double speedMult) {
        return set(src, draft -> {
            List<DungeonDefinition.RoomDefinition> rooms = new ArrayList<>(draft.getRooms());
            rooms.add(new DungeonDefinition.RoomDefinition(species, level, hpMult, speedMult, 6.0, 3));
            draft.setRooms(rooms);
        }, "room añadida");
    }

    private static int addReward(CommandSourceStack src, String itemId, String command,
                                  int count, double chance) {
        return set(src, draft -> {
            List<DungeonDefinition.RewardEntry> rewards = new ArrayList<>(draft.getCompletionRewards());
            rewards.add(new DungeonDefinition.RewardEntry(itemId, command, chance, count));
            draft.setCompletionRewards(rewards);
        }, "recompensa añadida");
    }

    private static int removeRoom(CommandSourceStack src, int index) {
        return set(src, draft -> {
            if (index >= 0 && index < draft.getRooms().size()) {
                List<DungeonDefinition.RoomDefinition> rooms = new ArrayList<>(draft.getRooms());
                rooms.remove(index);
                draft.setRooms(rooms);
            }
        }, "sala " + index + " eliminada");
    }

    private static int removeReward(CommandSourceStack src, int index) {
        return set(src, draft -> {
            if (index >= 0 && index < draft.getCompletionRewards().size()) {
                List<DungeonDefinition.RewardEntry> rewards = new ArrayList<>(draft.getCompletionRewards());
                rewards.remove(index);
                draft.setCompletionRewards(rewards);
            }
        }, "recompensa " + index + " eliminada");
    }
}

package com.tuservidor.cobbedungeons.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.config.DungeonRegistry;
import com.tuservidor.cobbedungeons.dungeon.DungeonManager;
import com.tuservidor.cobbedungeons.gui.DungeonConfigGui;
import com.tuservidor.cobbedungeons.session.DungeonSession;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

/**
 * /dungeon — main command set
 *
 *   /dungeon start <id>       — Start a dungeon (player must be in zone if configured)
 *   /dungeon status           — Show current dungeon progress
 *   /dungeon abort            — Abort your current dungeon run
 *   /dungeon list             — List all available dungeons
 *   /dungeon config           — Open the GUI to create/edit dungeons (OP)
 *   /dungeon config <id>      — Edit a specific dungeon in GUI (OP)
 *   /dungeon reload           — Reload dungeon configs from disk (OP)
 *   /dungeon setzone <id> pos1|pos2|clear — Set dungeon zone corners (OP)
 */
public class DungeonCommand {

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {

        var base = Commands.literal("dungeon");

        // ── /dungeon start <id> ───────────────────────────────────────────
        base.then(Commands.literal("start")
            .requires(src -> src.isPlayer())
            .then(Commands.argument("id", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    DungeonRegistry.all().forEach(d -> builder.suggest(d.getId()));
                    return builder.buildFuture();
                })
                .executes(ctx -> startDungeon(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id")))));

        // ── /dungeon status ───────────────────────────────────────────────
        base.then(Commands.literal("status")
            .requires(src -> src.isPlayer())
            .executes(ctx -> showStatus(ctx.getSource())));

        // ── /dungeon abort ────────────────────────────────────────────────
        base.then(Commands.literal("abort")
            .requires(src -> src.isPlayer())
            .executes(ctx -> abortDungeon(ctx.getSource())));

        // ── /dungeon list ─────────────────────────────────────────────────
        base.then(Commands.literal("list")
            .executes(ctx -> listDungeons(ctx.getSource())));

        // ── /dungeon config [id] ──────────────────────────────────────────
        base.then(Commands.literal("config")
            .requires(src -> src.hasPermission(2))
            .executes(ctx -> openConfigGui(ctx.getSource(), null))
            .then(Commands.argument("id", StringArgumentType.word())
                .suggests((ctx, builder) -> {
                    DungeonRegistry.all().forEach(d -> builder.suggest(d.getId()));
                    builder.suggest("new");
                    return builder.buildFuture();
                })
                .executes(ctx -> openConfigGui(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id")))));

        // ── /dungeon reload ───────────────────────────────────────────────
        base.then(Commands.literal("reload")
            .requires(src -> src.hasPermission(2))
            .executes(ctx -> {
                DungeonRegistry.loadAll();
                ctx.getSource().sendSystemMessage(Component.literal(
                    "§a[CobbleDungeons] Configuraciones recargadas. " +
                    DungeonRegistry.all().size() + " dungeon(s) cargadas."));
                return 1;
            }));

        // ── /dungeon setzone <id> pos1|pos2|clear|info ────────────────────
        base.then(Commands.literal("setzone")
            .requires(src -> src.hasPermission(2))
            .then(Commands.argument("id", StringArgumentType.word())
                .then(Commands.literal("pos1").executes(ctx -> setZone(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id"), "pos1")))
                .then(Commands.literal("pos2").executes(ctx -> setZone(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id"), "pos2")))
                .then(Commands.literal("clear").executes(ctx -> setZone(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id"), "clear")))
                .then(Commands.literal("info").executes(ctx -> setZone(ctx.getSource(),
                    StringArgumentType.getString(ctx, "id"), "info")))));

        // Default help
        base.executes(ctx -> {
            ctx.getSource().sendSystemMessage(Component.literal(
                "§6=== CobbleDungeons ===\n" +
                "§e/dungeon start <id> §7— Iniciar una dungeon\n" +
                "§e/dungeon list §7— Ver dungeons disponibles\n" +
                "§e/dungeon status §7— Ver tu progreso\n" +
                "§e/dungeon abort §7— Abandonar\n" +
                "§8(OP) §e/dungeon config [id] §7— GUI de configuración\n" +
                "§8(OP) §e/dungeon reload §7— Recargar configs\n" +
                "§8(OP) §e/dungeon setzone <id> pos1|pos2|clear §7— Zona de inicio"));
            return 1;
        });

        dispatcher.register(base);
    }

    // ── Handlers ──────────────────────────────────────────────────────────

    private static int startDungeon(CommandSourceStack src, String dungeonId) {
        try {
            ServerPlayer player = src.getPlayerOrException();

            // Check already in a session
            if (DungeonSession.has(player.getUUID())) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] Ya estás en una dungeon activa."));
                return 0;
            }

            DungeonDefinition def = DungeonRegistry.get(dungeonId);
            if (def == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] Dungeon '§e" + dungeonId + "§c' no encontrada."));
                return 0;
            }

            // Check zone
            if (def.getZone() != null) {
                String world = player.level().dimension().location().toString();
                if (!def.getZone().contains(world, player.getX(), player.getY(), player.getZ())) {
                    player.sendSystemMessage(Component.literal(
                        "§c[CobbleDungeons] Debes estar en la zona de esta dungeon para iniciarla."));
                    return 0;
                }
            }

            // Start the dungeon
            DungeonSession session = DungeonSession.create(dungeonId, def, player);
            CobbleDungeons.SERVER.execute(() -> DungeonManager.startDungeon(session, player));
            return 1;

        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[CobbleDungeons] Start error", e);
            return 0;
        }
    }

    private static int showStatus(CommandSourceStack src) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            DungeonSession session = DungeonSession.get(player.getUUID());

            if (session == null) {
                player.sendSystemMessage(Component.literal(
                    "§7[CobbleDungeons] No estás en ninguna dungeon activa."));
                return 1;
            }

            player.sendSystemMessage(Component.literal(
                "§6=== Dungeon en progreso ===\n" +
                "§7Dungeon: §e" + session.getDefinition().getDisplayName() + "\n" +
                "§7Estado: §e" + session.getState().name() + "\n" +
                "§7Sala: §e" + (session.getCurrentRoom() + 1) +
                    "§7/§e" + session.getDefinition().getRooms().size() + "\n" +
                "§7Participantes: §e" + session.getParticipants().size()));
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int abortDungeon(CommandSourceStack src) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            DungeonSession session = DungeonSession.get(player.getUUID());

            if (session == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] No estás en ninguna dungeon activa."));
                return 0;
            }

            // Despawn all active wave minions
            for (java.util.UUID minionId : session.getActiveMinionUuids()) {
                com.tuservidor.cobbedungeons.minion.MinionSpawner.despawnMinion(
                    minionId, player.serverLevel());
            }
            session.clearActiveMinions();

            session.setState(DungeonSession.State.FAILED);
            DungeonSession.remove(player.getUUID());
            DungeonManager.broadcastToSession(session, player.serverLevel(),
                "§c[CobbleDungeons] §7Dungeon abortada.");
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    private static int listDungeons(CommandSourceStack src) {
        var dungeons = DungeonRegistry.all();
        if (dungeons.isEmpty()) {
            src.sendSystemMessage(Component.literal(
                "§7[CobbleDungeons] No hay dungeons configuradas."));
            return 1;
        }
        src.sendSystemMessage(Component.literal("§6=== Dungeons disponibles ==="));
        for (DungeonDefinition def : dungeons) {
            src.sendSystemMessage(Component.literal(
                "§e" + def.getId() + " §7— " + def.getDisplayName() +
                " §8(" + def.getRooms().size() + " salas)"));
        }
        return 1;
    }

    private static int openConfigGui(CommandSourceStack src, String id) {
        try {
            ServerPlayer player = src.getPlayerOrException();

            DungeonDefinition def;
            if (id == null || id.equals("new")) {
                def = new DungeonDefinition();
            } else {
                def = DungeonRegistry.get(id);
                if (def == null) {
                    // Create new with that id
                    def = new DungeonDefinition();
                    def.setId(id);
                }
            }

            final DungeonDefinition finalDef = def;
            CobbleDungeons.SERVER.execute(() ->
                new DungeonConfigGui(player, finalDef).open());
            return 1;
        } catch (Exception e) {
            CobbleDungeons.LOGGER.error("[CobbleDungeons] Config GUI error", e);
            return 0;
        }
    }

    private static int setZone(CommandSourceStack src, String dungeonId, String action) {
        try {
            ServerPlayer player = src.getPlayerOrException();
            DungeonDefinition def = DungeonRegistry.get(dungeonId);

            if (def == null) {
                player.sendSystemMessage(Component.literal(
                    "§c[CobbleDungeons] Dungeon '§e" + dungeonId + "§c' no encontrada."));
                return 0;
            }

            String world = player.level().dimension().location().toString();

            switch (action) {
                case "pos1" -> {
                    DungeonDefinition.DungeonZone z = def.getZone() != null
                        ? def.getZone() : new DungeonDefinition.DungeonZone();
                    z.setWorld(world);
                    z.setX1(player.getX()); z.setY1(player.getY()); z.setZ1(player.getZ());
                    def.setZone(z);
                    DungeonRegistry.save(def);
                    player.sendSystemMessage(Component.literal(
                        "§a[CobbleDungeons] Esquina 1 guardada en " +
                        String.format("%.0f, %.0f, %.0f", player.getX(), player.getY(), player.getZ())));
                }
                case "pos2" -> {
                    DungeonDefinition.DungeonZone z = def.getZone() != null
                        ? def.getZone() : new DungeonDefinition.DungeonZone();
                    z.setX2(player.getX()); z.setY2(player.getY()); z.setZ2(player.getZ());
                    def.setZone(z);
                    DungeonRegistry.save(def);
                    player.sendSystemMessage(Component.literal(
                        "§a[CobbleDungeons] Esquina 2 guardada."));
                }
                case "clear" -> {
                    def.setZone(null);
                    DungeonRegistry.save(def);
                    player.sendSystemMessage(Component.literal(
                        "§a[CobbleDungeons] Zona eliminada — acceso libre."));
                }
                case "info" -> {
                    DungeonDefinition.DungeonZone z = def.getZone();
                    if (z == null) {
                        player.sendSystemMessage(Component.literal(
                            "§7[CobbleDungeons] Sin zona definida — acceso libre."));
                    } else {
                        player.sendSystemMessage(Component.literal(
                            "§6Zona: §e" + z.getWorld() + " §7(" +
                            String.format("%.0f,%.0f,%.0f", z.getX1(), z.getY1(), z.getZ1()) +
                            ") → (" +
                            String.format("%.0f,%.0f,%.0f", z.getX2(), z.getY2(), z.getZ2()) + ")"));
                    }
                }
            }
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }
}

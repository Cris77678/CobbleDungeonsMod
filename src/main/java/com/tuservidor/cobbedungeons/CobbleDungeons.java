package com.tuservidor.cobbedungeons;

import com.tuservidor.cobbedungeons.command.DungeonCommand;
import com.tuservidor.cobbedungeons.command.DungeonSetCommand;
import com.tuservidor.cobbedungeons.config.DungeonRegistry;
import com.tuservidor.cobbedungeons.dungeon.DungeonManager;
import com.tuservidor.cobbedungeons.event.MinionInteractionHandler;
import com.tuservidor.cobbedungeons.session.DungeonSession;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.server.MinecraftServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class CobbleDungeons implements DedicatedServerModInitializer {

    public static final String MOD_ID = "cobbedungeons";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    public static MinecraftServer SERVER;

    @Override
    public void onInitializeServer() {
        LOGGER.info("[CobbleDungeons] Loading...");

        // Load dungeon definitions from disk
        DungeonRegistry.loadAll();

        // Register dungeon AI and event listeners
        DungeonManager.register();

        // Register NPC interaction handler (captures right-click on minions)
        MinionInteractionHandler.register();

        // Register commands
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, env) -> {
            DungeonCommand.register(dispatcher);
            DungeonSetCommand.register(dispatcher);
        });

        // Server lifecycle
        ServerLifecycleEvents.SERVER_STARTED.register(srv -> {
            SERVER = srv;
            LOGGER.info("[CobbleDungeons] Ready. {} dungeon(s) loaded.",
                DungeonRegistry.all().size());
        });

        ServerLifecycleEvents.SERVER_STOPPED.register(srv -> SERVER = null);

        // On disconnect: clean up dungeon session
        ServerPlayConnectionEvents.DISCONNECT.register((handler, srv) -> {
            var uuid = handler.player.getUUID();
            DungeonSession session = DungeonSession.get(uuid);
            if (session != null) {
                LOGGER.info("[CobbleDungeons] Player {} disconnected mid-dungeon — cleaning up", uuid);

                // Despawn current minion if any
                if (!session.getActiveMinionUuids().isEmpty()) {
                    for (java.util.UUID mid : session.getActiveMinionUuids()) {
                        com.tuservidor.cobbedungeons.minion.MinionSpawner.despawnMinion(
                            mid, handler.player.serverLevel());
                    }
                    session.clearActiveMinions();
                }

                // Despawn boss if active
                if (session.getBossEntityUuid() != null) {
                    var entity = handler.player.serverLevel().getEntity(session.getBossEntityUuid());
                    if (entity != null) entity.discard();
                }

                // Only fully remove session if this was the last participant
                if (session.getParticipants().size() <= 1) {
                    DungeonSession.remove(uuid);
                    LOGGER.info("[CobbleDungeons] Session cleaned up — last participant left.");
                } else {
                    session.getParticipants().remove(uuid);
                    LOGGER.info("[CobbleDungeons] Player left dungeon session ({} remaining)",
                        session.getParticipants().size());
                }
            }
        });

        LOGGER.info("[CobbleDungeons] Initialized.");
    }
}

package com.tuservidor.cobbedungeons.reward;

import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Random;

/**
 * Gives dungeon completion rewards to a player.
 * Each reward entry has a chance, and can be an item, a command, or both.
 */
public class RewardSystem {

    private static final Random RANDOM = new Random();

    public static void giveRewards(ServerPlayer player, List<DungeonDefinition.RewardEntry> rewards,
                                   MinecraftServer server) {
        int itemsGiven = 0;
        int commandsRun = 0;

        for (DungeonDefinition.RewardEntry reward : rewards) {
            if (RANDOM.nextDouble() > reward.getChance()) continue;

            // Give item
            if (reward.getItemId() != null && !reward.getItemId().isBlank()) {
                try {
                    ResourceLocation key = ResourceLocation.tryParse(reward.getItemId().trim());
                    if (key != null) {
                        var item = BuiltInRegistries.ITEM.get(key);
                        if (item != null && !item.equals(net.minecraft.world.item.Items.AIR)) {
                            ItemStack stack = new ItemStack(item, reward.getCount());
                            boolean added = player.getInventory().add(stack);
                            if (!added) {
                                // Drop on ground if inventory full
                                ItemEntity drop = new ItemEntity(
                                    player.serverLevel(),
                                    player.getX(), player.getY(), player.getZ(), stack);
                                player.serverLevel().addFreshEntity(drop);
                                player.sendSystemMessage(Component.literal(
                                    "§e[Dungeon] §7Inventario lleno — recompensa caída al suelo."));
                            }
                            itemsGiven++;
                        }
                    }
                } catch (Exception e) {
                    CobbleDungeons.LOGGER.warn("[Dungeons] Could not give item '{}': {}",
                        reward.getItemId(), e.getMessage());
                }
            }

            // Run command
            if (reward.getCommand() != null && !reward.getCommand().isBlank()) {
                try {
                    String cmd = reward.getCommand()
                        .replace("{player}", player.getName().getString());
                    server.getCommands().performPrefixedCommand(
                        server.createCommandSourceStack(), cmd);
                    commandsRun++;
                } catch (Exception e) {
                    CobbleDungeons.LOGGER.warn("[Dungeons] Could not run reward command '{}': {}",
                        reward.getCommand(), e.getMessage());
                }
            }
        }

        if (itemsGiven > 0 || commandsRun > 0) {
            player.sendSystemMessage(Component.literal(
                "§6[Dungeon] §7¡Recompensas recibidas! §e(" +
                itemsGiven + " item(s), " + commandsRun + " bonus)"));
        }

        CobbleDungeons.LOGGER.info("[Dungeons] Rewards given to {}: {} items, {} commands",
            player.getName().getString(), itemsGiven, commandsRun);
    }
}

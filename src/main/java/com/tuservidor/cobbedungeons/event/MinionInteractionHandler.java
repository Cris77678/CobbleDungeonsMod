package com.tuservidor.cobbedungeons.event;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;

/**
 * Prevents catching dungeon Pokémon by intercepting right-click.
 *
 * Cobblemon 1.7.3 does not expose a THROW_POKE_BALL event.
 * Instead we cancel the UseEntity interaction when the player holds any
 * item whose registry name contains "poke_ball" targeting a cd_nocatch entity.
 */
public class MinionInteractionHandler {

    public static void register() {
        UseEntityCallback.EVENT.register((player, world, hand, entity, hitResult) -> {
            if (world.isClientSide()) return InteractionResult.PASS;
            if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            if (!(entity instanceof PokemonEntity pokemon)) return InteractionResult.PASS;
            if (!pokemon.getTags().contains("cd_nocatch")) return InteractionResult.PASS;

            // Check if the held item is any kind of Poké Ball
            ItemStack held = player.getItemInHand(hand);
            String itemId = held.getItem().toString().toLowerCase();
            if (!itemId.contains("poke_ball") && !itemId.contains("pokeball")) {
                return InteractionResult.PASS;
            }

            // Cancel the throw
            if (player instanceof ServerPlayer sp) {
                sp.sendSystemMessage(Component.literal(
                    "§c✘ ¡Este Pokémon es del dungeon y no puede ser capturado!"));
            }
            CobbleDungeons.LOGGER.info("[Dungeons] Blocked pokeball throw at dungeon mob {}",
                entity.getUUID());

            return InteractionResult.FAIL;
        });

        CobbleDungeons.LOGGER.info("[Dungeons] Anti-capture handler registered.");
    }
}

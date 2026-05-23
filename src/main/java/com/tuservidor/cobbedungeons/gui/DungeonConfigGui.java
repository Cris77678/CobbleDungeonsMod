package com.tuservidor.cobbedungeons.gui;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.item.PokemonItem;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.tuservidor.cobbedungeons.CobbleDungeons;
import com.tuservidor.cobbedungeons.config.DungeonDefinition;
import com.tuservidor.cobbedungeons.config.DungeonRegistry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Dungeon config GUI using vanilla ChestMenu — no GooeyLibs, works server-side.
 */
public class DungeonConfigGui {

    public static final ConcurrentHashMap<UUID, Map<Integer, Runnable>> CLICK_MAPS =
        new ConcurrentHashMap<>();

    private final ServerPlayer player;
    private final DungeonDefinition draft;

    public DungeonConfigGui(ServerPlayer player, DungeonDefinition draft) {
        this.player = player;
        this.draft  = draft;
        DungeonConfigSession.set(player.getUUID(), draft);
    }

    public void open() {
        SimpleContainer container = buildContainer();
        Map<Integer, Runnable> clicks = buildClicks();
        CLICK_MAPS.put(player.getUUID(), clicks);

        player.openMenu(new SimpleMenuProvider(
            (syncId, inv, p) -> new DungeonConfigMenu(syncId, inv, container, clicks),
            Component.literal("§6§lCobbleDungeons — " + draft.getId())
        ));
    }

    public void refresh() {
        CobbleDungeons.SERVER.execute(this::open);
    }

    private SimpleContainer buildContainer() {
        SimpleContainer c = new SimpleContainer(54);
        for (int i = 0; i < 54; i++) c.setItem(i, filler());

        c.setItem(0, item(Items.NAME_TAG,       "§b§lID: " + draft.getId(),
            "§aClick para editar", "§8/dset id <nuevo_id>"));
        c.setItem(1, item(Items.WRITABLE_BOOK,  "§a§lNombre: " + draft.getDisplayName(),
            "§aClick para editar", "§8/dset name <nombre>"));
        c.setItem(2, item(Items.PLAYER_HEAD,    "§e§lJugadores " + draft.getMinPlayers() + "-" + draft.getMaxPlayers(),
            "§aClick para editar", "§8/dset minplayers <n>  /dset maxplayers <n>"));
        c.setItem(3, item(Items.CLOCK,          "§d§lCooldown: " + draft.getCooldownMinutes() + " min",
            "§aClick para editar", "§8/dset cooldown <minutos>"));
        c.setItem(4, item(Items.CHEST,          "§c§lSalas: " + draft.getRooms().size(),
            "§7Usa botones en fila 2 para añadir/quitar"));
        c.setItem(5, bossBadge());
        c.setItem(6, item(draft.getZone() != null ? Items.GREEN_CONCRETE : Items.GRAY_CONCRETE,
            draft.getZone() != null ? "§aZona activa" : "§7Sin zona (acceso libre)",
            "§8/dungeon setzone " + draft.getId() + " pos1/pos2/clear"));

        // Room sprites row 1
        List<DungeonDefinition.RoomDefinition> rooms = draft.getRooms();
        for (int i = 0; i < Math.min(rooms.size(), 7); i++) {
            c.setItem(9 + i, roomSprite(rooms.get(i), i));
        }

        // Room management row 2
        c.setItem(18, item(Items.LIME_DYE,   "§a§l+ Añadir sala",
            "§8/dadd room <species> [level] [hpMult] [speedMult]"));
        c.setItem(19, item(Items.RED_DYE,    "§c§l- Quitar última sala",
            "§7Elimina la última sala configurada"));
        c.setItem(22, item(Items.NETHER_STAR,"§4§lEspecie del Jefe: " + draft.getBoss().getSpecies(),
            "§aClick para editar", "§8/dset boss.species <species>"));
        c.setItem(24, item(Items.REDSTONE,   "§c§lHP Jefe ×" + draft.getBoss().getHpMultiplier(),
            "§aClick para editar", "§8/dset boss.hp <mult>"));
        c.setItem(26, item(Items.DIAMOND_SWORD,"§eDaño Jefe: " + draft.getBoss().getAttackDamage() + " corazones",
            "§aClick para editar", "§8/dset boss.damage <valor>"));

        // Boss advanced row 3
        c.setItem(27, item(Items.SPYGLASS,       "§bDetección: " + draft.getBoss().getDetectionRadius() + "b",
            "§aClick para editar", "§8/dset boss.detection <bloques>"));
        c.setItem(29, item(Items.ENDER_EYE,      "§5Invocar: " + draft.getBoss().getSummonMinion() +
            " ×" + draft.getBoss().getSummonCount(),
            "§aClick para editar", "§8/dset boss.summon <species>"));
        c.setItem(31, item(Items.TOTEM_OF_UNDYING,"§6Tamaño ×" + draft.getBoss().getSizeMultiplier(),
            "§71.0=normal  2.0=doble  3.0=triple",
            "§aClick para editar", "§8/dset boss.size <mult>"));
        c.setItem(33, item(Items.GOLD_INGOT,     "§6Recompensas: " + draft.getCompletionRewards().size(),
            "§8/dadd reward item <id> [count] [chance]",
            "§8/dadd reward command <cmd> [chance]",
            "§8/dremove reward <index>"));

        // Attacks row 4
        c.setItem(36, attackSlot("fireball",  Items.FIRE_CHARGE,  "§6§lBola de fuego"));
        c.setItem(38, attackSlot("waterjet",  Items.WATER_BUCKET, "§9§lChorro de agua"));
        c.setItem(40, attackSlot("explosion", Items.TNT,          "§c§lExplosión"));
        c.setItem(42, attackSlot("knockback", Items.PISTON,       "§e§lKnockback"));
        c.setItem(44, attackSlot("summon",    Items.ENDER_PEARL,  "§5§lInvocar"));

        // Actions row 5
        c.setItem(45, item(Items.LIME_CONCRETE, "§a§l✔ GUARDAR",
            "§7Guarda en config/cobbedungeons/dungeons/" + draft.getId() + ".json",
            "§aClick para guardar"));
        c.setItem(49, item(Items.COMPASS, "§e§lResumen",
            "§7ID: §e" + draft.getId() + "  §7Salas: §e" + draft.getRooms().size(),
            "§7Jefe: §c" + draft.getBoss().getSpecies() + "  §7Rewards: §e" + draft.getCompletionRewards().size()));
        c.setItem(53, item(Items.RED_CONCRETE, "§c§l✖ Cancelar",
            "§7Descarta los cambios no guardados"));

        return c;
    }

    private Map<Integer, Runnable> buildClicks() {
        Map<Integer, Runnable> m = new HashMap<>();

        m.put(0,  () -> prompt("ID",        "/dset id <nuevo_id>",                  "Ej: /dset id boss_dungeon"));
        m.put(1,  () -> prompt("nombre",    "/dset name <nombre>",                  "Ej: /dset name §6El Castillo"));
        m.put(2,  () -> prompt("jugadores", "/dset minplayers <n>",                 "Ej: /dset minplayers 2"));
        m.put(3,  () -> prompt("cooldown",  "/dset cooldown <minutos>",             "Ej: /dset cooldown 120"));

        List<DungeonDefinition.RoomDefinition> rooms = draft.getRooms();
        for (int i = 0; i < Math.min(rooms.size(), 7); i++) {
            final int idx = i;
            m.put(9 + i, () -> prompt("sala " + idx,
                "/dset room." + idx + ".level <nivel>",
                "Otros campos: species | hp | speed"));
        }

        m.put(18, () -> prompt("nueva sala", "/dadd room <species> [level] [hp] [speed]",
            "Ej: /dadd room cobblemon:dragonite 100 2.5 3.0"));
        m.put(19, () -> CobbleDungeons.SERVER.execute(() -> {
            if (!draft.getRooms().isEmpty()) {
                List<DungeonDefinition.RoomDefinition> r = new ArrayList<>(draft.getRooms());
                r.remove(r.size() - 1);
                draft.setRooms(r);
                refresh();
            }
        }));

        m.put(22, () -> prompt("especie jefe",  "/dset boss.species <species>",       "Ej: /dset boss.species cobblemon:rayquaza"));
        m.put(24, () -> prompt("HP jefe",       "/dset boss.hp <mult>",               "Ej: /dset boss.hp 8.0"));
        m.put(26, () -> prompt("daño jefe",     "/dset boss.damage <corazones>",      "Ej: /dset boss.damage 6.0"));
        m.put(27, () -> prompt("detección",     "/dset boss.detection <bloques>",     "Ej: /dset boss.detection 40"));
        m.put(29, () -> prompt("invocar",       "/dset boss.summon <species>",        "Ej: /dset boss.summon cobblemon:gengar"));
        m.put(31, () -> prompt("tamaño jefe",   "/dset boss.size <mult>",             "Ej: /dset boss.size 2.5"));
        m.put(33, () -> prompt("recompensa",    "/dadd reward item <id> [count] [chance]", "O: /dadd reward command <cmd>"));

        m.put(36, () -> prompt("fireball",  "/dset boss.attack fireball cooldown <ticks>",  "Ej: 60"));
        m.put(38, () -> prompt("waterjet",  "/dset boss.attack waterjet cooldown <ticks>",  "Ej: 50"));
        m.put(40, () -> prompt("explosion", "/dset boss.attack explosion cooldown <ticks>", "Ej: 100"));
        m.put(42, () -> prompt("knockback", "/dset boss.attack knockback cooldown <ticks>", "Ej: 40"));
        m.put(44, () -> prompt("summon",    "/dset boss.attack summon cooldown <ticks>",    "Ej: 200"));

        m.put(45, () -> CobbleDungeons.SERVER.execute(() -> {
            DungeonRegistry.save(draft);
            player.closeContainer();
            DungeonConfigSession.remove(player.getUUID());
            CLICK_MAPS.remove(player.getUUID());
            player.sendSystemMessage(Component.literal(
                "§a[CobbleDungeons] §7Dungeon '§e" + draft.getId() + "§7' guardada."));
        }));
        m.put(53, () -> CobbleDungeons.SERVER.execute(() -> {
            player.closeContainer();
            DungeonConfigSession.remove(player.getUUID());
            CLICK_MAPS.remove(player.getUUID());
            player.sendSystemMessage(Component.literal("§7[CobbleDungeons] Edición cancelada."));
        }));

        return m;
    }

    private void prompt(String field, String command, String hint) {
        CobbleDungeons.SERVER.execute(() -> {
            player.closeContainer();
            player.sendSystemMessage(Component.literal(""));
            player.sendSystemMessage(Component.literal("§6[Config] §7Editando: §e" + field));
            player.sendSystemMessage(Component.literal("§e" + command));
            player.sendSystemMessage(Component.literal("§8" + hint));
            player.sendSystemMessage(Component.literal("§7(La GUI reabre al ejecutar el comando)"));
        });
    }

    private ItemStack roomSprite(DungeonDefinition.RoomDefinition room, int idx) {
        try {
            String s = room.getSpecies().toLowerCase();
            if (!s.contains(":")) s = "cobblemon:" + s;
            Pokemon pk = PokemonProperties.Companion.parse("species=\"" + s + "\"").create();
            ItemStack sprite = pk != null ? PokemonItem.from(pk) : new ItemStack(Items.EGG);
            sprite.set(DataComponents.CUSTOM_NAME,
                Component.literal("§c§lSala " + (idx+1) + ": " + cap(room.getSpecies().replace("cobblemon:","")))
                    .withStyle(st -> st.withItalic(false)));
            sprite.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("§7Lv§f" + room.getLevel() + " HP×§f" + room.getHpMultiplier() + " Vel×§f" + room.getSpeedMultiplier())
                    .withStyle(st -> st.withItalic(false)),
                Component.literal("§8/dset room." + idx + ".<field> <val>")
                    .withStyle(st -> st.withItalic(false))
            )));
            return sprite;
        } catch (Exception e) { return filler(); }
    }

    private ItemStack bossBadge() {
        try {
            DungeonDefinition.BossDefinition boss = draft.getBoss();
            String s = boss.getSpecies().toLowerCase();
            if (!s.contains(":")) s = "cobblemon:" + s;
            Pokemon pk = PokemonProperties.Companion.parse("species=\"" + s + "\"").create();
            ItemStack sprite = pk != null ? PokemonItem.from(pk) : new ItemStack(Items.NETHER_STAR);
            sprite.set(DataComponents.CUSTOM_NAME,
                Component.literal("§4§l☠ JEFE: " + cap(boss.getSpecies().replace("cobblemon:","")))
                    .withStyle(st -> st.withItalic(false)));
            sprite.set(DataComponents.LORE, new ItemLore(List.of(
                Component.literal("§7HP×§f" + boss.getHpMultiplier() + " §7Daño:§f" + boss.getAttackDamage() + " §7Tamaño:§f×" + boss.getSizeMultiplier())
                    .withStyle(st -> st.withItalic(false))
            )));
            return sprite;
        } catch (Exception e) { return new ItemStack(Items.NETHER_STAR); }
    }

    private ItemStack attackSlot(String type, net.minecraft.world.item.Item icon, String label) {
        DungeonDefinition.BossAttack atk = draft.getBoss().getAttacks().stream()
            .filter(a -> a.getType().equals(type)).findFirst().orElse(null);
        String status = atk != null
            ? "§aActivo  cd:" + atk.getCooldownTicks() + "t  rng:" + atk.getRange() + "b"
            : "§cNo activo";
        return item(icon, label, status, "§8/dset boss.attack " + type + " cooldown <ticks>");
    }

    private ItemStack item(net.minecraft.world.item.Item mat, String name, String... lines) {
        ItemStack s = new ItemStack(mat);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(st -> st.withItalic(false)));
        if (lines.length > 0)
            s.set(DataComponents.LORE, new ItemLore(Arrays.stream(lines)
                .map(l -> (Component) Component.literal(l).withStyle(st -> st.withItalic(false))).toList()));
        return s;
    }

    private ItemStack filler() {
        ItemStack s = new ItemStack(Items.GRAY_STAINED_GLASS_PANE);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(" ").withStyle(st -> st.withItalic(false)));
        return s;
    }

    private static String cap(String s) {
        if (s == null || s.isEmpty()) return s;
        return Character.toUpperCase(s.charAt(0)) + s.substring(1).toLowerCase();
    }

    public static class DungeonConfigMenu extends ChestMenu {
        private final Map<Integer, Runnable> handlers;

        public DungeonConfigMenu(int syncId, Inventory inv, SimpleContainer container, Map<Integer, Runnable> handlers) {
            super(MenuType.GENERIC_9x6, syncId, inv, container, 6);
            this.handlers = handlers;
        }

        @Override
        public void clicked(int slotId, int button, ClickType type, Player player) {
            if (slotId >= 0 && slotId < 54) {
                Runnable h = handlers.get(slotId);
                if (h != null) h.run();
            }
        }

        @Override public boolean stillValid(Player p) { return true; }
        @Override public ItemStack quickMoveStack(Player p, int i) { return ItemStack.EMPTY; }
    }
}

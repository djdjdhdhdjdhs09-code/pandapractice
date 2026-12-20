package rw.practice;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** The menus: game mode lists (queue / ffa / duel / kit), player list and the Kit Editor. */
final class Gui {
    static final class Menu implements InventoryHolder {
        final String type;                                   // queue, ffa, duel, kit, players, editor
        String mode = "";
        final Map<Integer, String> modes = new HashMap<>();   // slot -> mode id
        final Map<Integer, UUID> targets = new HashMap<>();   // slot -> player
        Inventory inv;

        Menu(String type) {
            this.type = type;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    static final int EDIT_SAVE = 11, EDIT_RESET = 13, EDIT_LEAVE = 15;

    private final PandaPractice pl;
    /** Players who have the Kit Editor open (their real inventory holds the kit). */
    final Set<UUID> editing = new HashSet<>();

    Gui(PandaPractice pl) {
        this.pl = pl;
    }

    private Component text(String s) {
        return PandaPractice.MM.deserialize(s);
    }

    private ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(text(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(text(s));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private String cfg(String path, String def) {
        return pl.getConfig().getString(path, def);
    }

    private Material mat(String path, Material def) {
        Material m = Material.matchMaterial(cfg(path, def.name()));
        return m == null ? def : m;
    }

    // ───────────── game mode list: Queue | Kit Selector, Free For All, Duel, GameModes | Kit Editor ─────────────
    /** type = queue (diamond sword), ffa (nether star), duel (firework) or kit (book). */
    void openModes(Player p, String type) {
        List<String> modes = pl.kit.modes();
        Menu m = new Menu(type);
        Inventory inv = Bukkit.createInventory(m, 45, text(cfg("gui." + type + "-title", "Practice")));
        m.inv = inv;
        for (int i = 0; i < modes.size() && i < 20; i++) {
            String id = modes.get(i);
            List<String> lore = new ArrayList<>();
            for (String s : pl.getConfig().getStringList("gui." + type + "-lore")) {
                lore.add(s.replace("<queue>", String.valueOf(pl.game.inQueue(id)))
                        .replace("<fight>", String.valueOf(pl.game.inFight(id)))
                        .replace("<players>", String.valueOf(pl.game.ffa.size())));
            }
            String name = type.equals("ffa")
                    ? cfg("modes." + id + ".ffa-name", cfg("modes." + id + ".name", id))
                    : cfg("modes." + id + ".name", id);
            int slot = pl.getConfig().getInt("modes." + id + ".slot", 31 + i);
            if (slot < 0 || slot > 44) slot = 31;
            inv.setItem(slot, icon(mat("modes." + id + ".icon", Material.MACE), name, lore));
            m.modes.put(slot, id);
        }
        p.openInventory(inv);
    }

    void openPlayers(Player p, String mode) {
        Menu m = new Menu("players");
        m.mode = mode;
        Inventory inv = Bukkit.createInventory(m, 54, text(cfg("gui.players-title", "Players")));
        m.inv = inv;
        int slot = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            if (t.equals(p) || !pl.game.inWorld(t) || pl.game.busy(t.getUniqueId())) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(t);
            sm.displayName(text("<!italic><white>" + t.getName()));
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            m.targets.put(slot, t.getUniqueId());
            slot++;
        }
        inv.setItem(49, icon(Material.ARROW, cfg("gui.back-name", "Back"), new ArrayList<>()));
        p.openInventory(inv);
    }

    // ───────────── Kit Editor ─────────────
    // The player's REAL inventory (bottom part of the window) holds the kit. They move the items
    // around freely and click SAVE LOADOUT. The top part only has the buttons and the armor preview.
    void openEditor(Player p, String mode) {
        UUID id = p.getUniqueId();
        if (pl.game.busy(id)) {
            pl.say(p, "already-busy");
            return;
        }
        if (!pl.game.inWorld(p)) {
            pl.say(p, "not-in-world");
            return;
        }
        Menu m = new Menu("editor");
        m.mode = mode;
        Inventory inv = Bukkit.createInventory(m, 36, text(cfg("gui.editor-title", "Kit Editor")));
        m.inv = inv;
        inv.setItem(EDIT_SAVE, icon(mat("gui.save-material", Material.LIME_DYE), cfg("gui.save-name", "Save"), pl.getConfig().getStringList("gui.save-lore")));
        inv.setItem(EDIT_RESET, icon(mat("gui.reset-material", Material.PURPLE_DYE), cfg("gui.reset-name", "Reset"), pl.getConfig().getStringList("gui.reset-lore")));
        inv.setItem(EDIT_LEAVE, icon(mat("gui.leave-material", Material.RED_DYE), cfg("gui.leave-name", "Leave"), pl.getConfig().getStringList("gui.leave-lore")));
        ConfigurationSection k = pl.getConfig().getConfigurationSection("modes." + mode + ".kit");
        if (k != null) {
            String[] parts = {"helmet", "chestplate", "leggings", "boots", "offhand"};
            for (int i = 0; i < parts.length; i++) {
                ItemStack it = pl.kit.item(k.getString(parts[i]), mode);
                if (it != null) inv.setItem(29 + i, it);
            }
        }
        pl.kit.reset(p);
        pl.kit.give(p, mode, false);
        editing.add(id);
        p.openInventory(inv);
    }

    /** Called when the editor window is closed (saved, left or closed by the player). */
    void editorClosed(Player p) {
        if (!editing.remove(p.getUniqueId())) return;
        Bukkit.getScheduler().runTask(pl, () -> {
            if (p.isOnline() && pl.game.inWorld(p) && !pl.game.inSession(p.getUniqueId())) {
                pl.kit.reset(p);
                pl.kit.giveHub(p);
            }
        });
    }

    /** Server stop / reload: give everybody their normal inventory back. */
    void stopEditors() {
        for (UUID id : new ArrayList<>(editing)) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            editing.remove(id);
            p.closeInventory();
            pl.kit.reset(p);
            pl.kit.giveHub(p);
        }
    }

    private void clickEditor(Player p, Menu m, int slot) {
        if (slot == EDIT_SAVE) {
            pl.kit.saveLayout(p.getUniqueId(), m.mode, pl.kit.readLayout(p, m.mode));
            pl.say(p, "kit-saved");
            p.sendActionBar(pl.comp("kit-saved-bar"));
            p.closeInventory();
        } else if (slot == EDIT_RESET) {
            pl.kit.reset(p);
            pl.kit.give(p, m.mode, true);
            pl.say(p, "kit-reset");
        } else if (slot == EDIT_LEAVE) {
            p.closeInventory();
        }
    }

    // ───────────── clicks (everything in these menus is cancelled by Guard) ─────────────
    void click(Player p, Menu m, int slot) {
        switch (m.type) {
            case "queue" -> {
                String id = m.modes.get(slot);
                if (id != null) {
                    p.closeInventory();
                    pl.game.toggleQueue(p, id);
                }
            }
            case "ffa" -> {
                String id = m.modes.get(slot);
                if (id != null) {
                    p.closeInventory();
                    pl.game.joinFfa(p, id);
                }
            }
            case "duel" -> {
                String id = m.modes.get(slot);
                if (id != null) openPlayers(p, id);
            }
            case "kit" -> {
                String id = m.modes.get(slot);
                if (id != null) openEditor(p, id);
            }
            case "players" -> {
                if (slot == 49) {
                    openModes(p, "duel");
                    return;
                }
                UUID id = m.targets.get(slot);
                if (id == null) return;
                Player t = Bukkit.getPlayer(id);
                p.closeInventory();
                if (t != null) pl.game.request(p, t, m.mode);
            }
            case "editor" -> clickEditor(p, m, slot);
            default -> {
                // nothing
            }
        }
    }
}

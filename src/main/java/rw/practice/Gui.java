package rw.practice;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.SkullMeta;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** The menus: game mode lists (queue / ffa / duel / kit), player list and the kit editor. */
final class Gui {
    static final class Menu implements InventoryHolder {
        final String type;                                   // queue, ffa, duel, kit, players, editor
        String mode = "";
        final Map<Integer, String> modes = new HashMap<>();   // slot -> mode id
        final Map<Integer, UUID> targets = new HashMap<>();   // slot -> player
        int[] cell = new int[36];                             // editor: inventory slot -> kit item index (-1 = empty)
        int selected = -1;                                    // editor: selected inventory slot
        Inventory inv;

        Menu(String type) {
            this.type = type;
        }

        @Override
        public Inventory getInventory() {
            return inv;
        }
    }

    private final PandaPractice pl;

    Gui(PandaPractice pl) {
        this.pl = pl;
    }

    private ItemStack icon(Material m, String name, List<String> lore) {
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(PandaPractice.MM.deserialize(name));
        List<Component> l = new ArrayList<>();
        for (String s : lore) l.add(PandaPractice.MM.deserialize(s));
        meta.lore(l);
        it.setItemMeta(meta);
        return it;
    }

    private void fill(Inventory inv, int from, int to) {
        ItemStack bg = icon(Material.GRAY_STAINED_GLASS_PANE, " ", new ArrayList<>());
        for (int i = from; i < to; i++) inv.setItem(i, bg);
    }

    private String cfg(String path, String def) {
        return pl.getConfig().getString(path, def);
    }

    // ───────────── game mode list ─────────────
    /** type = queue (diamond sword), duel (iron sword), ffa (nether star) or kit (book). */
    void openModes(Player p, String type) {
        List<String> modes = pl.kit.modes();
        if (type.equals("kit") && modes.size() == 1) {
            openEditor(p, modes.get(0));
            return;
        }
        Menu m = new Menu(type);
        boolean queueGui = type.equals("queue");
        Inventory inv = Bukkit.createInventory(m, queueGui ? 54 : 27, PandaPractice.MM.deserialize(cfg("gui." + type + "-title", "Practice")));
        m.inv = inv;
        if (queueGui) {
            for (int i = 0; i < modes.size() && i < 28; i++) {
                String id = modes.get(i);
                List<String> lore = new ArrayList<>();
                for (String s : pl.getConfig().getStringList("gui.queue-lore")) {
                    lore.add(s.replace("<queue>", String.valueOf(pl.game.inQueue(id))).replace("<fight>", String.valueOf(pl.game.inFight(id))));
                }
                Material mat = Material.matchMaterial(cfg("modes." + id + ".icon", "MACE"));
                int slot = 10 + i + (i / 7) * 2;
                inv.setItem(slot, icon(mat == null ? Material.MACE : mat, cfg("modes." + id + ".name", id), lore));
                m.modes.put(slot, id);
            }
            p.openInventory(inv);
            return;
        }
        fill(inv, 0, 27);
        for (int i = 0; i < modes.size() && i < 4; i++) {
            String id = modes.get(i);
            int n = type.equals("ffa") ? pl.game.ffa.size() : pl.game.queue.size();
            List<String> lore = new ArrayList<>();
            for (String s : pl.getConfig().getStringList("modes." + id + ".lore")) lore.add(s.replace("<n>", String.valueOf(n)));
            Material mat = Material.matchMaterial(cfg("modes." + id + ".icon", "MACE"));
            inv.setItem(11 + i, icon(mat == null ? Material.MACE : mat, cfg("modes." + id + ".name", id), lore));
            m.modes.put(11 + i, id);
        }
        if (type.equals("duel")) {
            inv.setItem(16, icon(Material.PLAYER_HEAD, cfg("gui.challenge-name", "Challenge"), pl.getConfig().getStringList("gui.challenge-lore")));
        }
        p.openInventory(inv);
    }

    void openPlayers(Player p, String mode) {
        Menu m = new Menu("players");
        m.mode = mode;
        Inventory inv = Bukkit.createInventory(m, 54, PandaPractice.MM.deserialize(cfg("gui.players-title", "Players")));
        m.inv = inv;
        int slot = 0;
        for (Player t : Bukkit.getOnlinePlayers()) {
            if (slot >= 45) break;
            if (t.equals(p) || !pl.game.inWorld(t) || pl.game.busy(t.getUniqueId())) continue;
            ItemStack head = new ItemStack(Material.PLAYER_HEAD);
            SkullMeta sm = (SkullMeta) head.getItemMeta();
            sm.setOwningPlayer(t);
            sm.displayName(PandaPractice.MM.deserialize("<!italic><white>" + t.getName()));
            head.setItemMeta(sm);
            inv.setItem(slot, head);
            m.targets.put(slot, t.getUniqueId());
            slot++;
        }
        inv.setItem(49, icon(Material.ARROW, cfg("gui.back-name", "Back"), new ArrayList<>()));
        p.openInventory(inv);
    }

    // ───────────── kit editor: the player only MOVES the kit items to other slots ─────────────
    private static int guiToInv(int g) {
        return g < 27 ? g + 9 : g - 27;
    }

    void openEditor(Player p, String mode) {
        Menu m = new Menu("editor");
        m.mode = mode;
        List<String> specs = pl.kit.itemSpecs(mode);
        int[] slots = pl.kit.layout(p.getUniqueId(), mode, specs.size());
        for (int i = 0; i < 36; i++) m.cell[i] = -1;
        for (int i = 0; i < slots.length; i++) m.cell[slots[i]] = i;
        Inventory inv = Bukkit.createInventory(m, 54, PandaPractice.MM.deserialize(cfg("gui.editor-title", "Kit")));
        m.inv = inv;
        fill(inv, 36, 54);
        inv.setItem(45, icon(Material.REDSTONE, cfg("gui.reset-name", "Reset"), new ArrayList<>()));
        inv.setItem(53, icon(Material.EMERALD, cfg("gui.save-name", "Save"), new ArrayList<>()));
        render(m);
        p.openInventory(inv);
    }

    private void render(Menu m) {
        List<String> specs = pl.kit.itemSpecs(m.mode);
        for (int g = 0; g < 36; g++) {
            int invSlot = guiToInv(g);
            int idx = m.cell[invSlot];
            ItemStack it = null;
            if (idx >= 0 && idx < specs.size()) {
                it = pl.kit.item(specs.get(idx), m.mode);
                if (it != null && invSlot == m.selected) {
                    ItemMeta meta = it.getItemMeta();
                    meta.setEnchantmentGlintOverride(true);
                    it.setItemMeta(meta);
                }
            }
            m.inv.setItem(g, it);
        }
    }

    private void clickEditor(Player p, Menu m, int slot) {
        if (slot == 45) {
            int[] d = pl.kit.defaultLayout(pl.kit.itemSpecs(m.mode).size());
            for (int i = 0; i < 36; i++) m.cell[i] = -1;
            for (int i = 0; i < d.length; i++) m.cell[d[i]] = i;
            m.selected = -1;
            render(m);
            pl.say(p, "kit-reset");
            return;
        }
        if (slot == 53) {
            int n = pl.kit.itemSpecs(m.mode).size();
            int[] slots = new int[n];
            for (int s = 0; s < 36; s++) {
                int idx = m.cell[s];
                if (idx >= 0 && idx < n) slots[idx] = s;
            }
            pl.kit.saveLayout(p.getUniqueId(), m.mode, slots);
            p.closeInventory();
            pl.say(p, "kit-saved");
            return;
        }
        if (slot < 0 || slot >= 36) return;
        int s = guiToInv(slot);
        if (m.selected < 0) {
            if (m.cell[s] >= 0) {
                m.selected = s;
                render(m);
                pl.say(p, "kit-selected");
            }
            return;
        }
        if (s != m.selected) {
            int tmp = m.cell[s];
            m.cell[s] = m.cell[m.selected];
            m.cell[m.selected] = tmp;
        }
        m.selected = -1;
        render(m);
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
                if (id != null) {
                    p.closeInventory();
                    pl.game.toggleQueue(p, id);
                } else if (slot == 16) {
                    openPlayers(p, pl.kit.firstMode());
                }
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

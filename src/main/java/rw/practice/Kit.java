package rw.practice;

import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Kits of the game modes, the layout every player chose, the hub items and cleaning a player. */
final class Kit {
    private final PandaPractice pl;
    private final NamespacedKey hubKey;
    private final NamespacedKey itemKey;
    private final File layoutFile;
    private final YamlConfiguration layouts;
    private final File kitFile;
    private YamlConfiguration kits;

    Kit(PandaPractice pl) {
        this.pl = pl;
        this.hubKey = new NamespacedKey(pl, "hub");
        this.itemKey = new NamespacedKey(pl, "kititem");
        pl.getDataFolder().mkdirs();
        this.layoutFile = new File(pl.getDataFolder(), "layouts.yml");
        this.layouts = YamlConfiguration.loadConfiguration(layoutFile);
        this.kitFile = new File(pl.getDataFolder(), "kits.yml");
        this.kits = YamlConfiguration.loadConfiguration(kitFile);
    }

    // ───────────── modes ─────────────
    List<String> modes() {
        ConfigurationSection s = pl.getConfig().getConfigurationSection("modes");
        return s == null ? new ArrayList<>() : new ArrayList<>(s.getKeys(false));
    }

    String firstMode() {
        List<String> m = modes();
        return m.isEmpty() ? "" : m.get(0);
    }

    private ConfigurationSection kitSection(String mode) {
        return pl.getConfig().getConfigurationSection("modes." + mode + ".kit");
    }

    // ───────────── kits saved by an admin (kits.yml) ─────────────
    // A kit name is a game mode id (replaces the kit of that mode) or "ffa" / "duel"
    // (a kit used only in FFA / only in 1v1 duels, whatever the game mode is).
    void reloadKits() {
        kits = YamlConfiguration.loadConfiguration(kitFile);
    }

    boolean validKit(String name) {
        return modes().contains(name) || name.equals("ffa") || name.equals("duel");
    }

    String kitNames() {
        List<String> l = modes();
        l.add("ffa");
        l.add("duel");
        return String.join(", ", l);
    }

    private boolean hasCustom(String key) {
        return kits.isConfigurationSection(key);
    }

    private ItemStack stored(String key, String field) {
        Object o = kits.get(key + "." + field);
        return o instanceof ItemStack it ? it.clone() : null;
    }

    private List<ItemStack> storedItems(String key) {
        List<ItemStack> out = new ArrayList<>();
        List<?> l = kits.getList(key + ".items");
        if (l == null) return out;
        for (Object o : l) if (o instanceof ItemStack it) out.add(it.clone());
        return out;
    }

    /** Slots (0-35) the saved items of a custom kit were in. */
    private int[] storedSlots(String key, int n) {
        List<Integer> saved = kits.getIntegerList(key + ".slots");
        int[] s = new int[n];
        Set<Integer> used = new HashSet<>();
        boolean ok = saved.size() == n;
        for (int i = 0; ok && i < n; i++) {
            int v = saved.get(i);
            if (v < 0 || v > 35 || !used.add(v)) ok = false;
            else s[i] = v;
        }
        if (ok) return s;
        for (int i = 0; i < n; i++) s[i] = Math.min(i, 35);
        return s;
    }

    private void saveKits() {
        try {
            kits.save(kitFile);
        } catch (IOException e) {
            pl.getLogger().warning("Could not save kits.yml: " + e.getMessage());
        }
    }

    private void putPart(String path, ItemStack it) {
        if (it != null && it.getType() != Material.AIR && !isHub(it)) kits.set(path, it.clone());
    }

    /** Save what the admin wears and carries as the kit called key. Hub items are skipped. */
    boolean save(Player p, String key) {
        PlayerInventory inv = p.getInventory();
        List<ItemStack> items = new ArrayList<>();
        List<Integer> slots = new ArrayList<>();
        ItemStack[] st = inv.getStorageContents();
        for (int s = 0; s < st.length && s < 36; s++) {
            ItemStack it = st[s];
            if (it == null || it.getType() == Material.AIR || isHub(it)) continue;
            items.add(it.clone());
            slots.add(s);
        }
        if (items.isEmpty()) return false;
        kits.set(key, null);
        putPart(key + ".helmet", inv.getHelmet());
        putPart(key + ".chestplate", inv.getChestplate());
        putPart(key + ".leggings", inv.getLeggings());
        putPart(key + ".boots", inv.getBoots());
        putPart(key + ".offhand", inv.getItemInOffHand());
        kits.set(key + ".items", items);
        kits.set(key + ".slots", slots);
        saveKits();
        return true;
    }

    /** Back to the kit written in config.yml. */
    void resetCustom(String key) {
        kits.set(key, null);
        saveKits();
    }

    /** Give the admin the kit so they can change it and save it again. */
    void loadForEdit(Player p, String name) {
        reset(p);
        if ((name.equals("ffa") || name.equals("duel")) && hasCustom(name)) {
            giveExact(p, name);
            return;
        }
        String mode = modes().contains(name) ? name : firstMode();
        give(p, mode, true);
    }

    private void giveExact(Player p, String key) {
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(stored(key, "helmet"));
        inv.setChestplate(stored(key, "chestplate"));
        inv.setLeggings(stored(key, "leggings"));
        inv.setBoots(stored(key, "boots"));
        ItemStack off = stored(key, "offhand");
        if (off != null) inv.setItemInOffHand(off);
        List<ItemStack> items = storedItems(key);
        int[] slots = storedSlots(key, items.size());
        for (int i = 0; i < items.size(); i++) inv.setItem(slots[i], items.get(i));
    }

    // ───────────── kit parts (config or saved by an admin) ─────────────
    /** Items of the kit of this mode: "@0", "@1" ... when an admin saved it, else the lines of config.yml. */
    List<String> itemSpecs(String mode) {
        if (hasCustom(mode)) {
            List<String> l = new ArrayList<>();
            int n = storedItems(mode).size();
            for (int i = 0; i < n; i++) l.add("@" + i);
            return l;
        }
        ConfigurationSection k = kitSection(mode);
        return k == null ? new ArrayList<>() : k.getStringList("items");
    }

    /** part = helmet, chestplate, leggings, boots, offhand. */
    String partSpec(String mode, String part) {
        if (hasCustom(mode)) return "@" + part;
        ConfigurationSection k = kitSection(mode);
        return k == null ? null : k.getString(part);
    }

    // ───────────── items ─────────────
    /** "MATERIAL:amount:enchant=level,enchant=level"  or  "@part" / "@number" for a kit saved by an admin. */
    ItemStack item(String spec, String mode) {
        if (spec == null || spec.isBlank()) return null;
        if (spec.startsWith("@")) {
            String f = spec.substring(1);
            if (f.matches("\\d+")) {
                List<ItemStack> l = storedItems(mode);
                int i = Integer.parseInt(f);
                return i < l.size() ? l.get(i) : null;
            }
            return stored(mode, f);
        }
        String[] parts = spec.split(":");
        Material m = Material.matchMaterial(parts[0].trim());
        if (m == null) {
            pl.getLogger().warning("Unknown item in the kit (skipped): " + parts[0]);
            return null;
        }
        int amount = 1;
        if (parts.length > 1) {
            try {
                amount = Math.max(1, Integer.parseInt(parts[1].trim()));
            } catch (NumberFormatException ignored) {
                // keep 1
            }
        }
        ItemStack it = new ItemStack(m, amount);
        if (parts.length > 2) {
            for (String e : parts[2].split(",")) {
                String[] kv = e.split("=");
                if (kv.length != 2) continue;
                Enchantment en = Registry.ENCHANTMENT.get(NamespacedKey.minecraft(kv[0].trim().toLowerCase()));
                if (en == null) {
                    pl.getLogger().warning("Unknown enchantment in the kit (skipped): " + kv[0]);
                    continue;
                }
                try {
                    it.addUnsafeEnchantment(en, Integer.parseInt(kv[1].trim()));
                } catch (NumberFormatException ignored) {
                    // skip this enchantment
                }
            }
        }
        ConfigurationSection k = kitSection(mode);
        if (k != null && k.getBoolean("unbreakable", true)) {
            ItemMeta im = it.getItemMeta();
            if (im != null) {
                im.setUnbreakable(true);
                it.setItemMeta(im);
            }
        }
        return it;
    }

    // ───────────── layout (which inventory slot every kit item uses) ─────────────
    /** The slots the kit starts with: where the admin had the items, or 0,1,2... for config kits. */
    int[] defaultLayout(String mode, int n) {
        if (hasCustom(mode)) return storedSlots(mode, n);
        int[] s = new int[n];
        for (int i = 0; i < n; i++) s[i] = Math.min(i, 35);
        return s;
    }

    /** slots[i] = inventory slot (0-35) of kit item i. Falls back to the default when the saved one is not valid. */
    int[] layout(UUID id, String mode, int n) {
        List<Integer> saved = layouts.getIntegerList(id + "." + mode);
        if (saved.size() != n) return defaultLayout(mode, n);
        Set<Integer> used = new HashSet<>();
        int[] s = new int[n];
        for (int i = 0; i < n; i++) {
            int v = saved.get(i);
            if (v < 0 || v > 35 || !used.add(v)) return defaultLayout(mode, n);
            s[i] = v;
        }
        return s;
    }

    void saveLayout(UUID id, String mode, int[] slots) {
        List<Integer> l = new ArrayList<>();
        for (int v : slots) l.add(v);
        layouts.set(id + "." + mode, l);
        try {
            layouts.save(layoutFile);
        } catch (IOException e) {
            pl.getLogger().warning("Could not save layouts.yml: " + e.getMessage());
        }
    }

    /** Used when a match starts: a kit saved for FFA / duel wins, else the kit of the game mode. */
    void give(Player p, String mode) {
        UUID id = p.getUniqueId();
        String ctx = pl.game.ffa.containsKey(id) ? "ffa" : (pl.game.inSession(id) ? "duel" : "");
        if (!ctx.isEmpty() && hasCustom(ctx)) {
            giveExact(p, ctx);
            return;
        }
        give(p, mode, false);
    }

    /** defaults = true ignores the layout the player saved. Every kit item is tagged with its index. */
    void give(Player p, String mode, boolean defaults) {
        if (kitSection(mode) == null && !hasCustom(mode)) return;
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(item(partSpec(mode, "helmet"), mode));
        inv.setChestplate(item(partSpec(mode, "chestplate"), mode));
        inv.setLeggings(item(partSpec(mode, "leggings"), mode));
        inv.setBoots(item(partSpec(mode, "boots"), mode));
        ItemStack off = item(partSpec(mode, "offhand"), mode);
        if (off != null) inv.setItemInOffHand(off);
        List<String> specs = itemSpecs(mode);
        int[] slots = defaults ? defaultLayout(mode, specs.size()) : layout(p.getUniqueId(), mode, specs.size());
        for (int i = 0; i < specs.size(); i++) {
            ItemStack it = item(specs.get(i), mode);
            if (it == null) continue;
            ItemMeta meta = it.getItemMeta();
            meta.getPersistentDataContainer().set(itemKey, PersistentDataType.INTEGER, i);
            it.setItemMeta(meta);
            inv.setItem(slots[i], it);
        }
    }

    /** Where the player put every kit item right now (used by SAVE LOADOUT in the Kit Editor). */
    int[] readLayout(Player p, String mode) {
        int n = itemSpecs(mode).size();
        int[] slots = new int[n];
        for (int i = 0; i < n; i++) slots[i] = -1;
        Set<Integer> used = new HashSet<>();
        PlayerInventory inv = p.getInventory();
        for (int s = 0; s < 36; s++) {
            ItemStack it = inv.getItem(s);
            if (it == null || !it.hasItemMeta()) continue;
            Integer idx = it.getItemMeta().getPersistentDataContainer().get(itemKey, PersistentDataType.INTEGER);
            if (idx != null && idx >= 0 && idx < n && slots[idx] < 0) {
                slots[idx] = s;
                used.add(s);
            }
        }
        for (int i = 0; i < n; i++) {
            if (slots[i] >= 0) continue;
            for (int s = 0; s < 36; s++) {
                if (used.add(s)) {
                    slots[i] = s;
                    break;
                }
            }
        }
        return slots;
    }

    // ───────────── cleaning ─────────────
    /** Empty inventory, full health, no effects, survival. */
    void reset(Player p) {
        PlayerInventory inv = p.getInventory();
        inv.clear();
        inv.setArmorContents(new ItemStack[4]);
        inv.setItemInOffHand(new ItemStack(Material.AIR));
        for (PotionEffect e : new ArrayList<>(p.getActivePotionEffects())) p.removePotionEffect(e.getType());
        heal(p);
        p.setFoodLevel(20);
        p.setSaturation(20f);
        p.setFireTicks(0);
        p.setFallDistance(0f);
        p.setGameMode(GameMode.SURVIVAL);
    }

    void heal(Player p) {
        try {
            p.setHealth(20.0);
        } catch (IllegalArgumentException ignored) {
            // max health below 20: keep it
        }
    }

    // ───────────── hub items: queue (diamond sword), ffa (nether star), duel (firework), kit (book), leave ─────────────
    private static final String[] TYPES = {"queue", "ffa", "duel", "kit"};

    private static Material defMaterial(String type) {
        return switch (type) {
            case "queue" -> Material.DIAMOND_SWORD;
            case "ffa" -> Material.NETHER_STAR;
            case "duel" -> Material.FIREWORK_ROCKET;
            case "leave" -> Material.REDSTONE;
            default -> Material.BOOK;
        };
    }

    private static int defSlot(String type) {
        return switch (type) {
            case "queue" -> 0;
            case "ffa" -> 3;
            case "duel" -> 4;
            case "kit" -> 5;
            default -> 8;
        };
    }

    ItemStack hubItem(String type) {
        Material m = Material.matchMaterial(pl.getConfig().getString("hub-items." + type, defMaterial(type).name()));
        if (m == null) m = defMaterial(type);
        ItemStack it = new ItemStack(m);
        ItemMeta meta = it.getItemMeta();
        meta.displayName(pl.comp("hub-" + type));
        meta.getPersistentDataContainer().set(hubKey, PersistentDataType.STRING, type);
        it.setItemMeta(meta);
        return it;
    }

    /** "queue", "duel", "kit", "ffa", "leave" or null when it is not a hub item. */
    String hubType(ItemStack it) {
        if (it == null || !it.hasItemMeta()) return null;
        return it.getItemMeta().getPersistentDataContainer().get(hubKey, PersistentDataType.STRING);
    }

    boolean isHub(ItemStack it) {
        return hubType(it) != null;
    }

    void giveHub(Player p) {
        PlayerInventory inv = p.getInventory();
        Set<String> have = new HashSet<>();
        for (int i = 0; i < inv.getSize(); i++) {
            String t = hubType(inv.getItem(i));
            if (t != null) have.add(t);
        }
        for (String t : TYPES) {
            if (!have.contains(t)) inv.setItem(pl.getConfig().getInt("hub-slots." + t, defSlot(t)), hubItem(t));
        }
    }

    /** While waiting in the queue the player only has the "Leave Queue" item. */
    void giveLeave(Player p) {
        reset(p);
        p.getInventory().setItem(pl.getConfig().getInt("hub-slots.leave", defSlot("leave")), hubItem("leave"));
    }

    void removeHub(Player p) {
        PlayerInventory inv = p.getInventory();
        for (int i = 0; i < inv.getSize(); i++) if (isHub(inv.getItem(i))) inv.setItem(i, null);
    }
}

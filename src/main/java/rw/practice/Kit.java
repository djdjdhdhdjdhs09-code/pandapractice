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

    Kit(PandaPractice pl) {
        this.pl = pl;
        this.hubKey = new NamespacedKey(pl, "hub");
        this.itemKey = new NamespacedKey(pl, "kititem");
        pl.getDataFolder().mkdirs();
        this.layoutFile = new File(pl.getDataFolder(), "layouts.yml");
        this.layouts = YamlConfiguration.loadConfiguration(layoutFile);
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

    List<String> itemSpecs(String mode) {
        ConfigurationSection k = kitSection(mode);
        return k == null ? new ArrayList<>() : k.getStringList("items");
    }

    // ───────────── items ─────────────
    /** "MATERIAL:amount:enchant=level,enchant=level" */
    ItemStack item(String spec, String mode) {
        if (spec == null || spec.isBlank()) return null;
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
    int[] defaultLayout(int n) {
        int[] s = new int[n];
        for (int i = 0; i < n; i++) s[i] = Math.min(i, 35);
        return s;
    }

    /** slots[i] = inventory slot (0-35) of kit item i. Falls back to the default when the saved one is not valid. */
    int[] layout(UUID id, String mode, int n) {
        List<Integer> saved = layouts.getIntegerList(id + "." + mode);
        if (saved.size() != n) return defaultLayout(n);
        Set<Integer> used = new HashSet<>();
        int[] s = new int[n];
        for (int i = 0; i < n; i++) {
            int v = saved.get(i);
            if (v < 0 || v > 35 || !used.add(v)) return defaultLayout(n);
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

    void give(Player p, String mode) {
        give(p, mode, false);
    }

    /** defaults = true ignores the layout the player saved. Every kit item is tagged with its index. */
    void give(Player p, String mode, boolean defaults) {
        ConfigurationSection k = kitSection(mode);
        if (k == null) return;
        PlayerInventory inv = p.getInventory();
        inv.setHelmet(item(k.getString("helmet"), mode));
        inv.setChestplate(item(k.getString("chestplate"), mode));
        inv.setLeggings(item(k.getString("leggings"), mode));
        inv.setBoots(item(k.getString("boots"), mode));
        ItemStack off = item(k.getString("offhand"), mode);
        if (off != null) inv.setItemInOffHand(off);
        List<String> specs = k.getStringList("items");
        int[] slots = defaults ? defaultLayout(specs.size()) : layout(p.getUniqueId(), mode, specs.size());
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

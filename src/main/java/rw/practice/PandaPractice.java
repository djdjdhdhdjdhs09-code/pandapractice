package rw.practice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class PandaPractice extends JavaPlugin implements CommandExecutor {
    static final MiniMessage MM = MiniMessage.miniMessage();
    Game game;
    Kit kit;
    Stats stats;
    Gui gui;
    private File dataFile;
    private YamlConfiguration data;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        dataFile = new File(getDataFolder(), "data.yml");
        data = YamlConfiguration.loadConfiguration(dataFile);
        stats = new Stats(this);
        kit = new Kit(this);
        game = new Game(this);
        gui = new Gui(this);
        getServer().getPluginManager().registerEvents(game, this);
        getServer().getPluginManager().registerEvents(new Guard(this), this);
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") != null) new Papi(this).register();
        getCommand("practice").setExecutor(this);
        getCommand("duel").setExecutor(this);
        getCommand("ffa").setExecutor(this);
        getLogger().info("PANDA.practice enabled. Practice world in config = '" + getConfig().getString("world", "pvp")
                + "'  (config file: " + new File(getDataFolder(), "config.yml").getAbsolutePath() + ")");
    }

    @Override
    public void onDisable() {
        if (gui != null) gui.stopEditors();
        if (stats != null) stats.save();
    }

    // ───────────── texts ─────────────
    String str(String key, String... kv) {
        String s = getConfig().getString("messages." + key, "<red>Missing message: " + key);
        for (int i = 0; i + 1 < kv.length; i += 2) s = s.replace(kv[i], kv[i + 1]);
        return s;
    }

    Component comp(String key, String... kv) {
        return MM.deserialize(str(key, kv));
    }

    void say(CommandSender s, String key, String... kv) {
        s.sendMessage(MM.deserialize(getConfig().getString("messages.prefix", "") + str(key, kv)));
    }

    /** Shows which world the config wants and which world the player is in (to find a wrong world name). */
    private void debugWorld(Player p) {
        p.sendMessage(Component.text("[debug] config world = '" + getConfig().getString("world", "pvp")
                + "' | your world = '" + p.getWorld().getName() + "'"));
    }

    void showStats(Player p) {
        UUID id = p.getUniqueId();
        say(p, "stats", "<kills>", String.valueOf(stats.get(id, "kills")),
                "<deaths>", String.valueOf(stats.get(id, "deaths")), "<wins>", String.valueOf(stats.get(id, "wins")));
    }

    // ───────────── arena points ─────────────
    private Location parse(String s) {
        World w = Bukkit.getWorld(getConfig().getString("world", "pvp"));
        if (w == null || s == null) return null;
        String[] p = s.split(" ");
        try {
            return new Location(w, Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2]),
                    Float.parseFloat(p[3]), Float.parseFloat(p[4]));
        } catch (RuntimeException e) {
            return null;
        }
    }

    private String fmt(Location l) {
        return l.getX() + " " + l.getY() + " " + l.getZ() + " " + l.getYaw() + " " + l.getPitch();
    }

    Location spawn(String key) {
        return parse(data.getString(key));
    }

    List<Location> ffaSpawns() {
        List<Location> out = new ArrayList<>();
        for (String s : data.getStringList("ffa")) {
            Location l = parse(s);
            if (l != null) out.add(l);
        }
        return out;
    }

    private void saveData() {
        try {
            data.save(dataFile);
        } catch (IOException e) {
            getLogger().warning("Could not save data.yml: " + e.getMessage());
        }
    }

    // ───────────── command ─────────────
    @Override
    public boolean onCommand(CommandSender s, Command c, String label, String[] a) {
        if (!(s instanceof Player p)) {
            s.sendMessage("Players only.");
            return true;
        }
        if (c.getName().equals("ffa")) {
            gui.openModes(p, "ffa");
            return true;
        }
        if (c.getName().equals("duel")) {
            if (a.length == 0) {
                gui.openModes(p, "duel");
            } else if (a[0].equalsIgnoreCase("accept")) {
                game.accept(p);
            } else {
                Player t = Bukkit.getPlayerExact(a[0]);
                if (t == null) say(p, "target-busy");
                else game.request(p, t, kit.firstMode());
            }
            return true;
        }
        String sub = a.length == 0 ? "" : a[0].toLowerCase();
        switch (sub) {
            case "", "menu" -> gui.openModes(p, "duel");
            case "queue" -> game.toggleQueue(p, kit.firstMode());
            case "ffa" -> gui.openModes(p, "ffa");
            case "kit" -> gui.openModes(p, "kit");
            case "leave" -> game.leaveCommand(p);
            case "hub" -> {
                if (game.inWorld(p)) {
                    game.sendHub(p);
                } else {
                    say(p, "not-in-world");
                    debugWorld(p);
                }
            }
            case "stats" -> showStats(p);
            case "accept" -> game.accept(p);
            case "duel" -> {
                Player t = a.length > 1 ? Bukkit.getPlayerExact(a[1]) : null;
                if (a.length < 2) gui.openModes(p, "duel");
                else if (t == null) say(p, "target-busy");
                else game.request(p, t, kit.firstMode());
            }
            case "set", "clearffa", "reload" -> admin(p, sub, a);
            default -> say(p, "usage");
        }
        return true;
    }

    private void admin(Player p, String sub, String[] a) {
        if (!p.hasPermission("practice.admin")) {
            say(p, "no-permission");
            return;
        }
        if (sub.equals("reload")) {
            reloadConfig();
            data = YamlConfiguration.loadConfiguration(dataFile);
            say(p, "reloaded");
            debugWorld(p);
            return;
        }
        if (sub.equals("clearffa")) {
            data.set("ffa", new ArrayList<String>());
            saveData();
            say(p, "set-done");
            return;
        }
        String key = a.length > 1 ? a[1].toLowerCase() : "";
        if (!key.equals("hub") && !key.equals("a") && !key.equals("b") && !key.equals("ffa")) {
            say(p, "usage");
            return;
        }
        if (!game.inWorld(p)) {
            say(p, "need-world");
            debugWorld(p);
            return;
        }
        if (key.equals("ffa")) {
            List<String> l = new ArrayList<>(data.getStringList("ffa"));
            l.add(fmt(p.getLocation()));
            data.set("ffa", l);
        } else {
            data.set(key, fmt(p.getLocation()));
        }
        saveData();
        say(p, "set-done");
    }
}

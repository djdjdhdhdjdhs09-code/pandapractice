package rw.practice;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.UUID;

/** kills, deaths and wins of every player (plugins/PANDA.practice/stats.yml). */
final class Stats {
    private final PandaPractice pl;
    private final File file;
    private final YamlConfiguration y;
    private boolean dirty;

    Stats(PandaPractice pl) {
        this.pl = pl;
        pl.getDataFolder().mkdirs();
        this.file = new File(pl.getDataFolder(), "stats.yml");
        this.y = YamlConfiguration.loadConfiguration(file);
        Bukkit.getScheduler().runTaskTimer(pl, this::save, 6000L, 6000L);
    }

    void add(UUID id, String key) {
        y.set(id + "." + key, get(id, key) + 1);
        dirty = true;
    }

    int get(UUID id, String key) {
        return y.getInt(id + "." + key, 0);
    }

    void save() {
        if (!dirty) return;
        try {
            y.save(file);
            dirty = false;
        } catch (IOException e) {
            pl.getLogger().warning("Could not save stats.yml: " + e.getMessage());
        }
    }
}

package rw.practice;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** %pandapractice_kills%  %pandapractice_deaths%  %pandapractice_wins%  %pandapractice_queue%  %pandapractice_ffa% */
final class Papi extends PlaceholderExpansion {
    private final PandaPractice pl;

    Papi(PandaPractice pl) {
        this.pl = pl;
    }

    @Override
    public String getIdentifier() {
        return "pandapractice";
    }

    @Override
    public String getAuthor() {
        return "PANDA";
    }

    @Override
    public String getVersion() {
        return pl.getDescription().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer p, String params) {
        String k = params.toLowerCase();
        if (k.equals("queue")) return String.valueOf(pl.game.queue.size());
        if (k.equals("ffa")) return String.valueOf(pl.game.ffa.size());
        if (p == null) return "";
        if (k.equals("kills") || k.equals("deaths") || k.equals("wins")) return String.valueOf(pl.stats.get(p.getUniqueId(), k));
        return null;
    }
}

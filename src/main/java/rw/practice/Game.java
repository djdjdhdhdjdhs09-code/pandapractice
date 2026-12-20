package rw.practice;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/** Queue, 1v1 duels and the FFA arena. Nobody really dies: a deadly hit ends the fight instead. */
final class Game implements Listener {
    private static final class Duel {
        final UUID a, b;
        final String mode;
        boolean started;
        BukkitTask task;

        Duel(UUID a, UUID b, String mode) {
            this.a = a;
            this.b = b;
            this.mode = mode;
        }

        UUID other(UUID id) {
            return id.equals(a) ? b : a;
        }
    }

    private final PandaPractice pl;
    final Map<UUID, String> queue = new LinkedHashMap<>();   // player -> game mode
    final Map<UUID, String> ffa = new HashMap<>();           // player -> game mode
    private final Map<UUID, Duel> duels = new HashMap<>();
    private final Map<UUID, UUID> requests = new HashMap<>();
    private final Map<UUID, Long> requestTime = new HashMap<>();
    private final Map<UUID, String> requestMode = new HashMap<>();
    private final Random rnd = new Random();

    Game(PandaPractice pl) {
        this.pl = pl;
    }

    // ───────────── helpers ─────────────
    boolean inWorld(Player p) {
        return p.getWorld().getName().equals(pl.getConfig().getString("world", "pvp"));
    }

    boolean inSession(UUID id) {
        return duels.containsKey(id) || ffa.containsKey(id);
    }

    boolean busy(UUID id) {
        return inSession(id) || queue.containsKey(id);
    }

    int inQueue(String mode) {
        int n = 0;
        for (String m : queue.values()) if (m.equals(mode)) n++;
        return n;
    }

    /** Players who are fighting a duel in this game mode. */
    int inFight(String mode) {
        int n = 0;
        for (Duel d : duels.values()) if (d.mode.equals(mode)) n++;
        return n;
    }

    private String modeName(String mode) {
        return pl.getConfig().getString("modes." + mode + ".name", mode);
    }

    private void leftQueue(Player p) {
        pl.say(p, "queue-left");
        if (inWorld(p)) {
            pl.kit.reset(p);
            pl.kit.giveHub(p);
        }
    }

    private void title(Player p, String main, String sub) {
        p.showTitle(Title.title(PandaPractice.MM.deserialize(main), PandaPractice.MM.deserialize(sub)));
    }

    void sendHub(Player p) {
        pl.kit.reset(p);
        Location h = pl.spawn("hub");
        if (h == null) {
            World w = Bukkit.getWorld(pl.getConfig().getString("world", "pvp"));
            if (w != null) h = w.getSpawnLocation();
        }
        if (h != null) p.teleport(h);
        pl.kit.giveHub(p);
    }

    private void prepare(Player p, Location to, String mode) {
        pl.kit.reset(p);
        pl.kit.give(p, mode);
        p.teleport(to);
    }

    /** Take the player out of the queue / duel / FFA (no teleport). */
    void leave(Player p) {
        UUID id = p.getUniqueId();
        queue.remove(id);
        Duel d = duels.get(id);
        if (d != null) endDuel(d, d.other(id));
        ffa.remove(id);
    }

    void leaveCommand(Player p) {
        UUID id = p.getUniqueId();
        if (queue.remove(id) != null) {
            leftQueue(p);
            return;
        }
        if (inSession(id)) {
            leave(p);
            sendHub(p);
            pl.say(p, "left");
            return;
        }
        String cmd = pl.getConfig().getString("leave-command", "");
        if (!cmd.isBlank()) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), cmd.replace("<player>", p.getName()));
    }

    // ───────────── queue + duel ─────────────
    void toggleQueue(Player p, String mode) {
        UUID id = p.getUniqueId();
        if (queue.remove(id) != null) {
            leftQueue(p);
            return;
        }
        if (busy(id)) {
            pl.say(p, "already-busy");
            return;
        }
        if (!inWorld(p)) {
            pl.say(p, "not-in-world");
            return;
        }
        if (pl.spawn("a") == null || pl.spawn("b") == null) {
            pl.say(p, "not-ready");
            return;
        }
        queue.put(id, mode);
        pl.kit.giveLeave(p);
        pl.say(p, "queue-joined", "<mode>", modeName(mode));
        UUID partner = null;
        for (Map.Entry<UUID, String> en : queue.entrySet()) {
            if (!en.getKey().equals(id) && en.getValue().equals(mode)) {
                partner = en.getKey();
                break;
            }
        }
        if (partner == null) return;
        Player a = Bukkit.getPlayer(partner);
        queue.remove(partner);
        queue.remove(id);
        if (a != null) startDuel(a, p, mode);
    }

    void request(Player from, Player to, String mode) {
        if (from.equals(to)) return;
        if (busy(from.getUniqueId())) {
            pl.say(from, "already-busy");
            return;
        }
        if (busy(to.getUniqueId()) || !inWorld(to) || !inWorld(from)) {
            pl.say(from, "target-busy");
            return;
        }
        if (pl.spawn("a") == null || pl.spawn("b") == null) {
            pl.say(from, "not-ready");
            return;
        }
        requests.put(to.getUniqueId(), from.getUniqueId());
        requestTime.put(to.getUniqueId(), System.currentTimeMillis());
        requestMode.put(to.getUniqueId(), mode);
        pl.say(from, "request-sent", "<player>", to.getName());
        Component c = PandaPractice.MM.deserialize(pl.getConfig().getString("messages.prefix", "") + pl.str("request-received", "<player>", from.getName()))
                .clickEvent(ClickEvent.runCommand("/practice accept " + from.getName()));
        to.sendMessage(c);
    }

    void accept(Player p) {
        UUID id = p.getUniqueId();
        UUID fromId = requests.remove(id);
        Long t = requestTime.remove(id);
        String mode = requestMode.remove(id);
        if (fromId == null || t == null || mode == null || System.currentTimeMillis() - t > 30000L) {
            pl.say(p, "no-request");
            return;
        }
        Player from = Bukkit.getPlayer(fromId);
        if (from == null || busy(fromId) || busy(id) || !inWorld(from) || !inWorld(p)) {
            pl.say(p, "target-busy");
            return;
        }
        startDuel(from, p, mode);
    }

    private void startDuel(Player a, Player b, String mode) {
        Location la = pl.spawn("a");
        Location lb = pl.spawn("b");
        if (la == null || lb == null) {
            pl.say(a, "not-ready");
            pl.say(b, "not-ready");
            return;
        }
        Duel d = new Duel(a.getUniqueId(), b.getUniqueId(), mode);
        duels.put(d.a, d);
        duels.put(d.b, d);
        queue.remove(d.a);
        queue.remove(d.b);
        prepare(a, la, mode);
        prepare(b, lb, mode);
        pl.say(a, "duel-start", "<opponent>", b.getName());
        pl.say(b, "duel-start", "<opponent>", a.getName());
        int[] left = {Math.max(1, pl.getConfig().getInt("countdown", 5))};
        d.task = Bukkit.getScheduler().runTaskTimer(pl, () -> {
            Player pa = Bukkit.getPlayer(d.a);
            Player pb = Bukkit.getPlayer(d.b);
            if (left[0] <= 0) {
                d.started = true;
                for (Player x : new Player[]{pa, pb}) {
                    if (x != null) title(x, pl.str("fight-title"), pl.str("fight-sub"));
                }
                if (d.task != null) d.task.cancel();
                return;
            }
            for (Player x : new Player[]{pa, pb}) {
                if (x != null) title(x, pl.str("countdown-title", "<n>", String.valueOf(left[0])), pl.str("countdown-sub"));
            }
            left[0]--;
        }, 0L, 20L);
    }

    private void endDuel(Duel d, UUID winner) {
        if (duels.get(d.a) != d) return;
        if (d.task != null) d.task.cancel();
        duels.remove(d.a);
        duels.remove(d.b);
        UUID loser = d.other(winner);
        pl.stats.add(winner, "wins");
        pl.stats.add(winner, "kills");
        pl.stats.add(loser, "deaths");
        Player w = Bukkit.getPlayer(winner);
        Player l = Bukkit.getPlayer(loser);
        if (w != null) pl.say(w, "duel-won", "<opponent>", l == null ? "?" : l.getName());
        if (l != null) pl.say(l, "duel-lost", "<opponent>", w == null ? "?" : w.getName());
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            for (UUID u : new UUID[]{winner, loser}) {
                Player x = Bukkit.getPlayer(u);
                if (x != null && inWorld(x) && !busy(u)) sendHub(x);
            }
        }, 60L);
    }

    // ───────────── FFA ─────────────
    void joinFfa(Player p, String mode) {
        UUID id = p.getUniqueId();
        if (busy(id)) {
            pl.say(p, "already-busy");
            return;
        }
        if (!inWorld(p)) {
            pl.say(p, "not-in-world");
            return;
        }
        Location s = randomFfa();
        if (s == null) {
            pl.say(p, "not-ready");
            return;
        }
        ffa.put(id, mode);
        prepare(p, s, mode);
        pl.say(p, "ffa-joined");
        title(p, pl.str("fight-title"), pl.str("fight-sub"));
    }

    private Location randomFfa() {
        List<Location> l = pl.ffaSpawns();
        return l.isEmpty() ? null : l.get(rnd.nextInt(l.size()));
    }

    private void ffaKill(Player v, Player killer) {
        pl.stats.add(v.getUniqueId(), "deaths");
        if (killer != null && ffa.containsKey(killer.getUniqueId())) {
            pl.stats.add(killer.getUniqueId(), "kills");
            if (pl.getConfig().getBoolean("ffa-heal-on-kill", true)) pl.kit.heal(killer);
            Component msg = PandaPractice.MM.deserialize(pl.str("ffa-broadcast", "<victim>", v.getName(), "<killer>", killer.getName()));
            for (UUID u : ffa.keySet()) {
                Player x = Bukkit.getPlayer(u);
                if (x != null) x.sendMessage(msg);
            }
        } else {
            pl.say(v, "ffa-died-alone");
        }
        Location s = randomFfa();
        if (s == null) {
            ffa.remove(v.getUniqueId());
            sendHub(v);
            return;
        }
        String mode = ffa.get(v.getUniqueId());
        prepare(v, s, mode == null ? pl.kit.firstMode() : mode);
    }

    // ───────────── events ─────────────
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent e) {
        if (!(e.getEntity() instanceof Player v) || !inWorld(v)) return;
        UUID id = v.getUniqueId();
        Duel d = duels.get(id);
        boolean f = ffa.containsKey(id);
        if ((d == null && !f) || (d != null && !d.started)) {
            e.setCancelled(true);
            return;
        }
        Player attacker = null;
        if (e instanceof EntityDamageByEntityEvent ee) {
            Entity src = ee.getDamager();
            if (src instanceof Projectile pr && pr.getShooter() instanceof Entity s) src = s;
            if (src instanceof Player ap && !ap.equals(v)) {
                boolean ok = d != null ? d.other(id).equals(ap.getUniqueId()) : ffa.containsKey(ap.getUniqueId());
                if (!ok) {
                    e.setCancelled(true);
                    return;
                }
                attacker = ap;
            }
        }
        if (v.getHealth() - e.getFinalDamage() > 0) return;
        e.setCancelled(true);
        if (d != null) endDuel(d, d.other(id));
        else ffaKill(v, attacker);
    }

    @EventHandler(ignoreCancelled = true)
    public void onMove(PlayerMoveEvent e) {
        Duel d = duels.get(e.getPlayer().getUniqueId());
        if (d == null || d.started) return;
        Location f = e.getFrom();
        Location t = e.getTo();
        if (t != null && (f.getX() != t.getX() || f.getZ() != t.getZ())) e.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        Player p = e.getPlayer();
        boolean s = inSession(p.getUniqueId()) | pl.gui.editing.remove(p.getUniqueId());
        leave(p);
        requests.remove(p.getUniqueId());
        if (s) pl.kit.reset(p);
        else if (inWorld(p)) pl.kit.removeHub(p);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        Bukkit.getScheduler().runTaskLater(pl, () -> {
            if (p.isOnline() && inWorld(p) && !inSession(p.getUniqueId())) pl.kit.giveHub(p);
        }, 30L);
    }

    /** LOWEST: runs before PANDA.lobby saves the inventory, so the kit never ends up in a saved profile. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onWorld(PlayerChangedWorldEvent e) {
        Player p = e.getPlayer();
        String wn = pl.getConfig().getString("world", "pvp");
        if (e.getFrom().getName().equals(wn)) {
            boolean s = inSession(p.getUniqueId()) | pl.gui.editing.remove(p.getUniqueId());
            leave(p);
            if (s) pl.kit.reset(p);
            else pl.kit.removeHub(p);
        }
        if (p.getWorld().getName().equals(wn)) {
            Bukkit.getScheduler().runTaskLater(pl, () -> {
                if (p.isOnline() && inWorld(p) && !inSession(p.getUniqueId())) pl.kit.giveHub(p);
            }, 10L);
        }
    }
}

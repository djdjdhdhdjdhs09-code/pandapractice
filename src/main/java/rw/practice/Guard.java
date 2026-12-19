package rw.practice;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;

/** The hub items, the menus and the protection of the practice world. */
final class Guard implements Listener {
    private final PandaPractice pl;

    Guard(PandaPractice pl) {
        this.pl = pl;
    }

    private boolean protect(Player p) {
        return pl.getConfig().getBoolean("protect-blocks", true) && pl.game.inWorld(p) && !p.hasPermission("practice.admin");
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent e) {
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() != Action.RIGHT_CLICK_AIR && e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String t = pl.kit.hubType(e.getItem());
        if (t == null) return;
        e.setCancelled(true);
        if (t.equals("leave")) pl.game.leaveCommand(e.getPlayer());
        else pl.gui.openModes(e.getPlayer(), t);
    }

    @EventHandler
    public void onDrop(PlayerDropItemEvent e) {
        Player p = e.getPlayer();
        if (pl.kit.isHub(e.getItemDrop().getItemStack()) || (pl.game.inWorld(p) && pl.game.inSession(p.getUniqueId()))) e.setCancelled(true);
    }

    @EventHandler
    public void onSwap(PlayerSwapHandItemsEvent e) {
        if (pl.kit.isHub(e.getMainHandItem()) || pl.kit.isHub(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler
    public void onPickup(EntityPickupItemEvent e) {
        if (e.getEntity() instanceof Player p && pl.game.inWorld(p) && !p.hasPermission("practice.admin")) e.setCancelled(true);
    }

    @EventHandler
    public void onClick(InventoryClickEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui.Menu m) {
            e.setCancelled(true);
            if (e.getClickedInventory() == e.getView().getTopInventory() && e.getWhoClicked() instanceof Player p) {
                pl.gui.click(p, m, e.getSlot());
            }
            return;
        }
        if (pl.kit.isHub(e.getCurrentItem()) || pl.kit.isHub(e.getCursor())) {
            e.setCancelled(true);
            return;
        }
        if (e.getClick() == ClickType.NUMBER_KEY) {
            ItemStack hb = e.getWhoClicked().getInventory().getItem(e.getHotbarButton());
            if (pl.kit.isHub(hb)) e.setCancelled(true);
        }
    }

    @EventHandler
    public void onDrag(InventoryDragEvent e) {
        if (e.getView().getTopInventory().getHolder() instanceof Gui.Menu || pl.kit.isHub(e.getOldCursor())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onCommand(PlayerCommandPreprocessEvent e) {
        Player p = e.getPlayer();
        if (!pl.getConfig().getBoolean("block-commands", true) || !pl.game.inSession(p.getUniqueId()) || p.hasPermission("practice.admin")) return;
        String c = e.getMessage().substring(1).split(" ")[0].toLowerCase();
        if (c.equals("practice") || c.equals("pr") || c.equals("duel") || c.endsWith(":practice") || c.endsWith(":duel")) return;
        e.setCancelled(true);
        pl.say(p, "command-blocked");
    }

    @EventHandler(ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (protect(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent e) {
        if (protect(e.getPlayer())) e.setCancelled(true);
    }
}

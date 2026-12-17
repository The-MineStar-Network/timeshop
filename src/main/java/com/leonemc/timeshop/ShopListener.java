package com.leonemc.timeshop;

import java.util.List;
import java.util.UUID;

import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;

/** Handles clicks inside the read-only Time Shop GUI. */
public final class ShopListener implements Listener {

    private final TimeShopPlugin plugin;

    public ShopListener(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!(event.getView().getTopInventory().getHolder() instanceof ShopInventoryHolder holder)) {
            return;
        }
        event.setCancelled(true);

        if (event.getClickedInventory() != event.getView().getTopInventory()) {
            return;
        }
        ClickType click = event.getClick();
        if (click != ClickType.LEFT && click != ClickType.RIGHT
                && click != ClickType.SHIFT_LEFT && click != ClickType.SHIFT_RIGHT) {
            return;
        }
        UUID entryId = holder.getEntryId(event.getRawSlot());
        if (entryId == null || !(event.getWhoClicked() instanceof Player player)) {
            return;
        }

        List<ShopEntry> entries = plugin.getShopManager().entries();
        int index = plugin.getShopManager().indexOf(entryId);
        if (index < 0 || index >= entries.size()) {
            return;
        }
        ShopEntry entry = entries.get(index);
        int number = index + 1;
        ShopManager.PurchaseResult result = plugin.getShopManager().purchase(player, index);
        switch (result.status) {
            case SUCCESS -> {
                if (result.dropped > 0) {
                    player.sendMessage(plugin.message("shop-purchased-dropped",
                            "amount", entry.amount,
                            "item", entry.itemName(plugin, number),
                            "price", plugin.formatBalance(result.pricePaid),
                            "base_price", plugin.formatBalance(entry.price),
                            "balance", plugin.formatBalance(result.balance),
                            "dropped", result.dropped));
                } else {
                    player.sendMessage(plugin.message("shop-purchased",
                            "amount", entry.amount,
                            "item", entry.itemName(plugin, number),
                            "price", plugin.formatBalance(result.pricePaid),
                            "base_price", plugin.formatBalance(entry.price),
                            "balance", plugin.formatBalance(result.balance)));
                }
            }
            case INSUFFICIENT -> player.sendMessage(plugin.message("shop-insufficient",
                    "needed", plugin.formatBalance(result.needed),
                    "price", plugin.formatBalance(result.pricePaid),
                    "base_price", plugin.formatBalance(entry.price),
                    "balance", plugin.formatBalance(result.balance),
                    "item", entry.itemName(plugin, number)));
            case BLOCKED -> player.sendMessage(plugin.message("shop-balances-invalid"));
            case OUT_OF_STOCK -> player.sendMessage(plugin.message("shop-out-of-stock"));
            case UNAVAILABLE -> player.sendMessage(plugin.message("shop-unavailable"));
            case INVALID -> {
            }
        }
    }

    @EventHandler
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getView().getTopInventory().getHolder() instanceof ShopInventoryHolder) {
            event.setCancelled(true);
        }
    }
}

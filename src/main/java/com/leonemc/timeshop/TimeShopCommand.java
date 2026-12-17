package com.leonemc.timeshop;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** Opens the Time Shop GUI for /time, /timeshop and /tshop. */
public final class TimeShopCommand implements CommandExecutor {

    private final TimeShopPlugin plugin;

    public TimeShopCommand(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (label.equalsIgnoreCase("time") && args.length > 0) {
            return Bukkit.dispatchCommand(sender, "minecraft:time " + String.join(" ", args));
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(plugin.message("shop-player-only"));
            return true;
        }
        if (plugin.getShopManager().entries().isEmpty()) {
            player.sendMessage(plugin.message("shop-empty"));
        }
        plugin.getShopManager().openShop(player);
        return true;
    }
}

package com.leonemc.timeshop;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/** Handles /timeadmin shop add/remove/list, give/take, reload and selftest. */
public final class TimeAdminCommand implements CommandExecutor, TabCompleter {

    private final TimeShopPlugin plugin;

    public TimeAdminCommand(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(TimeShopPlugin.PERM_ADMIN)) {
            sender.sendMessage(plugin.message("admin-no-permission"));
            return true;
        }
        if (args.length == 0) {
            sender.sendMessage(plugin.message("admin-usage"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "reload" -> {
                plugin.reloadAll();
                sender.sendMessage(plugin.message("admin-reloaded"));
                return true;
            }
            case "selftest" -> {
                SelfTest.run(plugin, sender);
                return true;
            }
            case "update" -> {
                plugin.getUpdateManager().update(sender);
                return true;
            }
            case "shop" -> {
                return handleShop(sender, args);
            }
            case "give" -> {
                return handleBalance(sender, args, true);
            }
            case "take" -> {
                return handleBalance(sender, args, false);
            }
            default -> {
                sender.sendMessage(plugin.message("admin-usage"));
                return true;
            }
        }
    }

    private boolean handleShop(CommandSender sender, String[] args) {
        if (args.length < 2) {
            sender.sendMessage(plugin.message("admin-usage"));
            return true;
        }
        String sub = args[1].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "add" -> {
                if (args.length != 4) {
                    sender.sendMessage(plugin.message("admin-usage"));
                    return true;
                }
                ShopManager shop = plugin.getShopManager();
                if (shop.isWriteBlocked()) {
                    sender.sendMessage(plugin.message("admin-shop-invalid"));
                    return true;
                }
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(plugin.message("admin-player-only"));
                    return true;
                }
                ItemStack held = player.getInventory().getItemInMainHand();
                if (held == null || held.getType().isAir()) {
                    sender.sendMessage(plugin.message("admin-hold-item"));
                    return true;
                }
                double price = parseDouble(args[2]);
                if (!Double.isFinite(price) || price < 0.0) {
                    sender.sendMessage(plugin.message("admin-invalid-price"));
                    return true;
                }
                int amount = parseInt(args[3]);
                if (amount < 1 || amount > 64) {
                    sender.sendMessage(plugin.message("admin-invalid-amount"));
                    return true;
                }
                if (shop.entries().size() >= shop.capacity()) {
                    sender.sendMessage(plugin.message("admin-shop-full", "max", shop.capacity()));
                    return true;
                }
                int number = shop.addEntry(held, price, amount);
                if (number < 1) {
                    sender.sendMessage(plugin.message("admin-shop-full", "max", shop.capacity()));
                    return true;
                }
                ShopEntry entry = shop.entries().get(number - 1);
                sender.sendMessage(plugin.message("admin-added",
                        "number", number,
                        "item", entry.itemName(plugin, number),
                        "amount", entry.amount,
                        "price", plugin.formatBalance(entry.price)));
                return true;
            }
            case "remove" -> {
                if (args.length != 3) {
                    sender.sendMessage(plugin.message("admin-usage"));
                    return true;
                }
                if (plugin.getShopManager().isWriteBlocked()) {
                    sender.sendMessage(plugin.message("admin-shop-invalid"));
                    return true;
                }
                int number = parseInt(args[2]);
                if (number < 1 || !plugin.getShopManager().removeEntry(number)) {
                    sender.sendMessage(plugin.message("admin-not-found", "number", args[2]));
                    return true;
                }
                sender.sendMessage(plugin.message("admin-removed", "number", number));
                return true;
            }
            case "stock" -> {
                if (args.length != 4) {
                    sender.sendMessage(plugin.message("admin-usage"));
                    return true;
                }
                if (plugin.getShopManager().isWriteBlocked()) {
                    sender.sendMessage(plugin.message("admin-shop-invalid"));
                    return true;
                }
                int number;
                int stock;
                try {
                    number = Integer.parseInt(args[2]);
                    stock = Integer.parseInt(args[3]);
                } catch (NumberFormatException exception) {
                    sender.sendMessage(plugin.message("admin-invalid-stock"));
                    return true;
                }
                if (stock < -1) {
                    sender.sendMessage(plugin.message("admin-invalid-stock"));
                    return true;
                }
                if (!plugin.getShopManager().setStock(number, stock)) {
                    sender.sendMessage(plugin.message("admin-not-found", "number", args[2]));
                    return true;
                }
                sender.sendMessage(plugin.message("admin-stock-set",
                        "number", number,
                        "stock", stock < 0
                                ? plugin.getConfig().getString("shop.unlimited-stock-text", "Unlimited")
                                : Integer.toString(stock)));
                return true;
            }
            case "list" -> {
                if (args.length != 2) {
                    sender.sendMessage(plugin.message("admin-usage"));
                    return true;
                }
                List<ShopEntry> entries = plugin.getShopManager().entries();
                if (entries.isEmpty()) {
                    sender.sendMessage(plugin.message("admin-list-empty"));
                    return true;
                }
                sender.sendMessage(plugin.message("admin-list-header"));
                for (int i = 0; i < entries.size(); i++) {
                    ShopEntry entry = entries.get(i);
                    sender.sendMessage(plugin.message("admin-list-line",
                            "number", i + 1,
                            "item", entry.itemName(plugin, i + 1),
                            "amount", entry.amount,
                            "price", plugin.formatBalance(entry.price)));
                }
                return true;
            }
            default -> {
                sender.sendMessage(plugin.message("admin-usage"));
                return true;
            }
        }
    }

    private boolean handleBalance(CommandSender sender, String[] args, boolean give) {
        if (args.length != 3) {
            sender.sendMessage(plugin.message("admin-usage"));
            return true;
        }
        if (plugin.getTimeManager().isWriteBlocked()) {
            sender.sendMessage(plugin.message("admin-balances-invalid"));
            return true;
        }
        double amount = parseDouble(args[2]);
        if (!Double.isFinite(amount) || amount <= 0.0) {
            sender.sendMessage(plugin.message("admin-invalid-currency"));
            return true;
        }
        amount = plugin.roundCurrency(amount);
        if (amount <= 0.0) {
            sender.sendMessage(plugin.message("admin-invalid-currency"));
            return true;
        }

        String targetName = args[1];
        Player online = Bukkit.getPlayerExact(targetName);
        UUID targetId;
        String displayName;
        if (online != null) {
            targetId = online.getUniqueId();
            displayName = online.getName();
        } else {
            OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(targetName);
            if (cached == null || cached.getUniqueId() == null) {
                sender.sendMessage(plugin.message("admin-player-not-found", "player", targetName));
                return true;
            }
            targetId = cached.getUniqueId();
            displayName = cached.getName() == null ? targetName : cached.getName();
        }

        double before = plugin.getTimeManager().getBalance(targetId);
        double newBalance = give
                ? plugin.getTimeManager().addBalance(targetId, amount)
                : plugin.getTimeManager().removeBalance(targetId, amount);
        double moved = Math.max(0.0, plugin.roundCurrency(give ? newBalance - before : before - newBalance));
        String movedText = plugin.formatBalance(moved);
        sender.sendMessage(plugin.message(give ? "admin-give" : "admin-take",
                "player", displayName,
                "amount", movedText,
                "balance", plugin.formatBalance(newBalance)));
        if (online != null) {
            online.sendMessage(plugin.message(give ? "admin-give-notify" : "admin-take-notify",
                    "amount", movedText,
                    "balance", plugin.formatBalance(newBalance)));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (!sender.hasPermission(TimeShopPlugin.PERM_ADMIN)) {
            return List.of();
        }
        String prefix = args.length == 0 ? "" : args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> options = new ArrayList<>();

        if (args.length == 1) {
            for (String option : List.of("shop", "give", "take", "reload", "update", "selftest")) {
                addIfMatches(options, option, prefix);
            }
        } else if (args.length == 2) {
            if (args[0].equalsIgnoreCase("shop")) {
                for (String option : List.of("add", "remove", "list")) {
                    addIfMatches(options, option, prefix);
                }
            } else if (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take")) {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    addIfMatches(options, player.getName(), prefix);
                }
            }
        } else if (args.length == 3) {
            if (args[0].equalsIgnoreCase("shop") && args[1].equalsIgnoreCase("add")) {
                for (String option : List.of("10", "100", "1000")) {
                    addIfMatches(options, option, prefix);
                }
            } else if (args[0].equalsIgnoreCase("shop")
                    && (args[1].equalsIgnoreCase("remove") || args[1].equalsIgnoreCase("stock"))) {
                int count = plugin.getShopManager().entries().size();
                for (int i = 1; i <= count; i++) {
                    addIfMatches(options, Integer.toString(i), prefix);
                }
            } else if (args[0].equalsIgnoreCase("give") || args[0].equalsIgnoreCase("take")) {
                for (String option : List.of("1", "10", "100")) {
                    addIfMatches(options, option, prefix);
                }
            }
        } else if (args.length == 4 && args[0].equalsIgnoreCase("shop")) {
            if (args[1].equalsIgnoreCase("add")) {
                for (String option : List.of("1", "16", "64")) {
                    addIfMatches(options, option, prefix);
                }
            } else if (args[1].equalsIgnoreCase("stock")) {
                for (String option : List.of("-1", "0", "1", "10", "64")) {
                    addIfMatches(options, option, prefix);
                }
            }
        }
        return options;
    }

    private static void addIfMatches(List<String> options, String value, String prefix) {
        if (value.toLowerCase(Locale.ROOT).startsWith(prefix)) {
            options.add(value);
        }
    }

    private static double parseDouble(String text) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException exception) {
            return Double.NaN;
        }
    }

    private static int parseInt(String text) {
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            return -1;
        }
    }
}

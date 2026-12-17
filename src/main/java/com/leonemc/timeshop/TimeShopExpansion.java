package com.leonemc.timeshop;

import java.util.Locale;

import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;

/** PlaceholderAPI expansion for TimeShop: %timeshop_time%, raw balance, currency name. */
public final class TimeShopExpansion extends PlaceholderExpansion {

    private final TimeShopPlugin plugin;

    public TimeShopExpansion(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public String getIdentifier() {
        return "timeshop";
    }

    @Override
    public String getAuthor() {
        return "LeoneMC";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        if (params == null) {
            return null;
        }
        String key = params.toLowerCase(Locale.ROOT);
        if (key.equals("currency") || key.equals("currency_name")) {
            return plugin.currencyName();
        }
        if (player == null) {
            return null;
        }
        double balance = plugin.getTimeManager().getBalance(player.getUniqueId());
        return switch (key) {
            case "time", "balance" -> plugin.formatBalance(balance);
            case "time_raw", "balance_raw" -> plugin.formatRaw(balance);
            default -> null;
        };
    }
}

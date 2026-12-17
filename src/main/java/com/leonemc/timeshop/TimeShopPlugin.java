package com.leonemc.timeshop;

import java.io.File;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;

import net.kyori.adventure.text.Component;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.scheduler.BukkitTask;

public final class TimeShopPlugin extends JavaPlugin {

    public static final String PERM_ADMIN = "timeshop.admin";
    public static final String PERM_AFK_BYPASS = "timeshop.afk.bypass";

    private AfkManager afkManager;
    private TimeManager timeManager;
    private ShopManager shopManager;
    private UpdateManager updateManager;
    private BukkitTask earningTask;
    private BukkitTask saveTask;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        File shopFile = new File(getDataFolder(), "shop.yml");
        if (!shopFile.isFile()) {
            saveResource("shop.yml", false);
        }

        afkManager = new AfkManager(this);
        timeManager = new TimeManager(this);
        timeManager.load();
        shopManager = new ShopManager(this);
        shopManager.load();
        updateManager = new UpdateManager(this);
        for (Player player : getServer().getOnlinePlayers()) {
            afkManager.markActive(player.getUniqueId());
        }

        PluginCommand shopCommand = getCommand("timeshop");
        PluginCommand adminCommand = getCommand("timeadmin");
        if (shopCommand == null || adminCommand == null) {
            getLogger().severe("Commands are missing from plugin.yml; disabling TimeShop.");
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        shopCommand.setExecutor(new TimeShopCommand(this));
        TimeAdminCommand adminHandler = new TimeAdminCommand(this);
        adminCommand.setExecutor(adminHandler);
        adminCommand.setTabCompleter(adminHandler);

        getServer().getPluginManager().registerEvents(new ActivityListener(this), this);
        getServer().getPluginManager().registerEvents(new ShopListener(this), this);

        startTasks();
        registerPlaceholderApi();
        getLogger().info("TimeShop enabled.");
    }

    @Override
    public void onDisable() {
        cancelTasks();
        if (timeManager != null) {
            timeManager.shutdown();
        }
        if (shopManager != null) {
            shopManager.shutdown();
        }
        if (afkManager != null) {
            afkManager.clear();
        }
    }

    public void reloadAll() {
        reloadConfig();
        if (shopManager != null) {
            shopManager.reload();
        }
        startTasks();
    }

    private void startTasks() {
        cancelTasks();
        long periodTicks = earningIntervalSeconds() * 20L;
        earningTask = getServer().getScheduler().runTaskTimer(this,
                () -> timeManager.earningTick(System.currentTimeMillis()), periodTicks, periodTicks);
        long intervalSeconds = Math.max(1L, getConfig().getLong("earning.save-interval-seconds", 60L));
        long intervalTicks = intervalSeconds * 20L;
        saveTask = getServer().getScheduler().runTaskTimer(this,
                () -> timeManager.saveIfDirty(), intervalTicks, intervalTicks);
    }

    private void cancelTasks() {
        if (earningTask != null) {
            earningTask.cancel();
            earningTask = null;
        }
        if (saveTask != null) {
            saveTask.cancel();
            saveTask = null;
        }
    }

    private void registerPlaceholderApi() {
        if (getServer().getPluginManager().getPlugin("PlaceholderAPI") == null) {
            getLogger().info("PlaceholderAPI not installed; skipping placeholder hook.");
            return;
        }
        try {
            boolean registered = new TimeShopExpansion(this).register();
            if (registered) {
                getLogger().info("Registered PlaceholderAPI expansion %timeshop_time%.");
            } else {
                getLogger().warning("PlaceholderAPI expansion was not registered.");
            }
        } catch (Throwable throwable) {
            getLogger().warning("Could not register PlaceholderAPI expansion: " + throwable);
        }
    }

    public AfkManager getAfkManager() {
        return afkManager;
    }

    public TimeManager getTimeManager() {
        return timeManager;
    }

    public ShopManager getShopManager() {
        return shopManager;
    }

    public UpdateManager getUpdateManager() {
        return updateManager;
    }

    public int decimals() {
        return Math.max(0, Math.min(6, getConfig().getInt("currency.decimals", 2)));
    }

    public String earningInterval() {
        String interval = getConfig().getString("earning.interval", "SECOND");
        return interval == null ? "SECOND" : interval.toUpperCase(Locale.ROOT);
    }

    public long earningIntervalSeconds() {
        return switch (earningInterval()) {
            case "MINUTE" -> 60L;
            case "HOUR" -> 3600L;
            default -> 1L;
        };
    }

    public double roundCurrency(double value) {
        double scale = Math.pow(10.0, decimals());
        return Math.round(value * scale) / scale;
    }

    public double startingBalance() {
        return roundCurrency(Math.max(0.0, getConfig().getDouble("currency.starting-balance", 0.0)));
    }

    public String currencyName() {
        String name = getConfig().getString("currency.name", "Time");
        return name == null ? "Time" : name;
    }

    public String formatBalance(double value) {
        double rounded = roundCurrency(value);
        String format = getConfig().getString("currency.format", "%.2f");
        if (format == null) {
            format = "%.2f";
        }
        try {
            return String.format(Locale.ROOT, format, rounded);
        } catch (IllegalArgumentException exception) {
            return String.format(Locale.ROOT, "%.2f", rounded);
        }
    }

    public String formatRaw(double value) {
        return BigDecimal.valueOf(roundCurrency(value)).stripTrailingZeros().toPlainString();
    }

    public ZoneId shopTimeZone() {
        String zone = getConfig().getString("shop.time-zone", "UTC");
        if (zone == null || zone.isBlank()) {
            return ZoneOffset.UTC;
        }
        try {
            return ZoneId.of(zone);
        } catch (RuntimeException exception) {
            return ZoneOffset.UTC;
        }
    }

    public DateTimeFormatter shopTimeFormatter() {
        String pattern = getConfig().getString("shop.time-format", "yyyy-MM-dd HH:mm");
        if (pattern == null || pattern.isBlank()) {
            return DateTimeFormatter.ISO_LOCAL_DATE_TIME;
        }
        try {
            return DateTimeFormatter.ofPattern(pattern, Locale.ROOT);
        } catch (IllegalArgumentException exception) {
            return DateTimeFormatter.ISO_LOCAL_DATE_TIME;
        }
    }

    public String formatShopTime(Instant instant) {
        return shopTimeFormatter().withZone(shopTimeZone()).format(instant);
    }

    public String applyPlaceholders(String template, Map<String, String> placeholders) {
        String output = template == null ? "" : template;
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String value = entry.getValue() == null ? "" : entry.getValue();
            output = output.replace("%" + entry.getKey() + "%", value);
        }
        return output;
    }

    /** Resolves a configured message with %name% style placeholders. */
    public Component message(String key, Object... placeholders) {
        String fallback = switch (key) {
            case "shop-purchased" -> "&aPurchased &f%amount%x %item% &afor &e%price% %time_name%&a. Balance: &e%balance%";
            case "shop-purchased-dropped" -> "&aPurchased &f%amount%x %item% &afor &e%price% %time_name%&a. &e%dropped% &adropped at your feet. Balance: &e%balance%";
            case "shop-insufficient" -> "&cYou need &e%needed% %time_name% &cmore for that.";
            case "shop-balances-invalid" -> "&cPurchases are temporarily disabled because balances.yml is invalid.";
            case "shop-out-of-stock" -> "&cThat item is sold out.";
            case "shop-unavailable" -> "&cThat item is not available right now.";
            case "shop-empty" -> "&7The Time Shop is empty.";
            case "shop-player-only" -> "&cOnly players can open the Time Shop.";
            case "admin-no-permission" -> "&cYou do not have permission to use TimeShop admin commands.";
            case "admin-usage" -> "&eUsage: /timeadmin <shop add <price> <amount>|shop remove <number>|shop stock <number> <amount>|shop list|give <player> <amount>|take <player> <amount>|reload|update|selftest>";
            case "admin-player-only" -> "&cOnly players can add held items to the shop.";
            case "admin-player-not-found" -> "&cPlayer not found: &f%player%";
            case "admin-hold-item" -> "&cYou must hold an item to add it to the shop.";
            case "admin-invalid-price" -> "&cPrice must be a number of 0 or more.";
            case "admin-invalid-amount" -> "&cAmount must be a whole number from 1 to 64.";
            case "admin-invalid-currency" -> "&cCurrency amount must be a positive number.";
            case "admin-shop-invalid" -> "&cshop.yml is invalid. Fix it and run /timeadmin reload.";
            case "admin-balances-invalid" -> "&cbalances.yml is invalid. Fix it and restart the server.";
            case "admin-shop-full" -> "&cThe shop is full (%max% items max).";
            case "admin-added" -> "&aAdded shop item &f#%number%&a: &f%item% &7x%amount% &afor &e%price% %time_name%&a.";
            case "admin-removed" -> "&aRemoved shop item &f#%number%&a.";
            case "admin-stock-set" -> "&aSet stock for item &f#%number% &ato &f%stock%&a.";
            case "admin-invalid-stock" -> "&cStock must be -1 (unlimited) or 0 or more.";
            case "admin-not-found" -> "&cNo shop item with number &f%number%&c.";
            case "admin-list-header" -> "&eTime Shop items:";
            case "admin-list-line" -> "&f#%number% &7- &f%item% &7x%amount% &7- &e%price% %time_name%";
            case "admin-list-empty" -> "&7The shop has no items.";
            case "admin-give" -> "&aGave &e%amount% %time_name% &ato &f%player%&a. New balance: &e%balance%";
            case "admin-take" -> "&aTook &e%amount% %time_name% &afrom &f%player%&a. New balance: &e%balance%";
            case "admin-give-notify" -> "&aYou received &e%amount% %time_name% &afrom an admin. Balance: &e%balance%";
            case "admin-take-notify" -> "&eAn admin took &e%amount% %time_name% &efrom your balance. Balance: &e%balance%";
            case "admin-reloaded" -> "&aTimeShop configuration and shop reloaded.";
            case "update-disabled" -> "&eUpdates are disabled in config.yml.";
            case "update-no-url" -> "&cNo update URL configured. Set updates.url in config.yml.";
            case "update-insecure-url" -> "&cThe update URL must use HTTPS unless updates.allow-http is true.";
            case "update-checksum-required" -> "&cSet updates.sha256 or updates.allow-unverified: true before using /timeadmin update.";
            case "update-checksum-invalid" -> "&cThe SHA-256 must be exactly 64 hex characters.";
            case "update-in-progress" -> "&eAn update check is already running.";
            case "update-downloading" -> "&eChecking for a TimeShop update...";
            case "update-failed" -> "&cUpdate failed: &f%error%";
            case "update-invalid-jar" -> "&cThe downloaded jar is not a valid TimeShop plugin.";
            case "update-not-jar" -> "&cThis server is not running TimeShop from a jar file.";
            case "update-up-to-date" -> "&aTimeShop is already up to date (&f%version%&a).";
            case "update-installed" -> "&aUpdated TimeShop from &f%old% &ato &f%new%&a. Restart the server to load it. Backup: &f%backup%&a.";
            default -> "&cUnknown message: " + key;
        };
        String raw = getConfig().getString("messages." + key, fallback);
        if (raw == null) {
            raw = fallback;
        }
        for (int i = 0; i + 1 < placeholders.length; i += 2) {
            raw = raw.replace("%" + placeholders[i] + "%", String.valueOf(placeholders[i + 1]));
        }
        raw = raw.replace("%time_name%", currencyName());
        return Text.parse(raw);
    }
}

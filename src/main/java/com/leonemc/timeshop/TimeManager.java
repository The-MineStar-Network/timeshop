package com.leonemc.timeshop;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/** Stores Time balances, accrues earnings, and writes balances.yml asynchronously. */
public final class TimeManager {

    private final TimeShopPlugin plugin;
    private final File balancesFile;
    private final Map<UUID, Double> balances = new ConcurrentHashMap<>();
    private final ExecutorService saveExecutor;
    private volatile boolean dirty;
    private volatile boolean readOnlyDueToInvalidFile;

    public TimeManager(TimeShopPlugin plugin) {
        this(plugin, new File(plugin.getDataFolder(), "balances.yml"));
    }

    TimeManager(TimeShopPlugin plugin, File balancesFile) {
        this.plugin = plugin;
        this.balancesFile = balancesFile;
        this.saveExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "TimeShop-Save");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void load() {
        balances.clear();
        dirty = false;
        readOnlyDueToInvalidFile = false;
        if (!balancesFile.isFile()) {
            return;
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(balancesFile);
        } catch (IOException | InvalidConfigurationException exception) {
            backupInvalidFile("could not be parsed");
            readOnlyDueToInvalidFile = true;
            plugin.getLogger().warning("Could not parse balances.yml; keeping the file untouched and starting with empty balances.");
            return;
        }
        int[] skipped = {0};
        balances.putAll(parseBalances(yaml, skipped));
        if (skipped[0] > 0) {
            backupInvalidFile("contains " + skipped[0] + " invalid balance entr"
                    + (skipped[0] == 1 ? "y" : "ies"));
            readOnlyDueToInvalidFile = true;
            plugin.getLogger().warning("balances.yml contains invalid entries; keeping the file untouched and blocking balance changes.");
        }
    }

    public boolean isWriteBlocked() {
        return readOnlyDueToInvalidFile;
    }

    public double getBalance(UUID playerId) {
        Double value = balances.get(playerId);
        return value == null ? plugin.startingBalance() : value;
    }

    public double addBalance(UUID playerId, double amount) {
        if (readOnlyDueToInvalidFile) {
            return getBalance(playerId);
        }
        double updated = plugin.roundCurrency(getBalance(playerId) + amount);
        balances.put(playerId, updated);
        dirty = true;
        return updated;
    }

    public double removeBalance(UUID playerId, double amount) {
        if (readOnlyDueToInvalidFile) {
            return getBalance(playerId);
        }
        double updated = Math.max(0.0, plugin.roundCurrency(getBalance(playerId) - amount));
        balances.put(playerId, updated);
        dirty = true;
        return updated;
    }

    /** Grants one second of earnings to each online player. */
    public void earningTick(long nowMillis) {
        applyEarning(Bukkit.getOnlinePlayers(), nowMillis);
    }

    void applyEarning(Collection<? extends Player> players, long nowMillis) {
        if (readOnlyDueToInvalidFile) {
            return;
        }
        String interval = plugin.earningInterval();
        String baseKey;
        String afkKey;
        double defaultBase;
        double defaultAfk;
        switch (interval) {
            case "MINUTE" -> {
                baseKey = "per-minute";
                afkKey = "afk-per-minute";
                defaultBase = 60.0;
                defaultAfk = 30.0;
            }
            case "HOUR" -> {
                baseKey = "per-hour";
                afkKey = "afk-per-hour";
                defaultBase = 3600.0;
                defaultAfk = 1800.0;
            }
            default -> {
                baseKey = "per-second";
                afkKey = "afk-per-second";
                defaultBase = 1.0;
                defaultAfk = 0.5;
            }
        }
        double baseRate = Math.max(0.0, plugin.getConfig().getDouble("earning." + baseKey, defaultBase));
        double afkRate = Math.max(0.0, plugin.getConfig().getDouble("earning." + afkKey, defaultAfk));
        for (Player player : players) {
            if (player == null) {
                continue;
            }
            boolean afk = plugin.getAfkManager().isAfk(player.getUniqueId(), nowMillis);
            if (afk && player.hasPermission(TimeShopPlugin.PERM_AFK_BYPASS)) {
                afk = false;
            }
            double rate = afk ? afkRate : baseRate;
            if (rate > 0.0) {
                addBalance(player.getUniqueId(), rate);
            }
        }
    }

    void saveIfDirty() {
        if (readOnlyDueToInvalidFile || !dirty) {
            return;
        }
        saveAsync();
    }

    void saveAsync() {
        if (readOnlyDueToInvalidFile || saveExecutor.isShutdown()) {
            return;
        }
        dirty = false;
        Map<UUID, Double> snapshot = new HashMap<>(balances);
        saveExecutor.execute(() -> {
            if (!writeSnapshot(snapshot)) {
                dirty = true;
            }
        });
    }

    void flushSync() {
        if (readOnlyDueToInvalidFile || saveExecutor.isShutdown()) {
            return;
        }
        dirty = false;
        Map<UUID, Double> snapshot = new HashMap<>(balances);
        try {
            Boolean saved = saveExecutor.submit(() -> writeSnapshot(snapshot)).get(30, TimeUnit.SECONDS);
            if (!Boolean.TRUE.equals(saved)) {
                dirty = true;
            }
        } catch (Exception exception) {
            dirty = true;
            plugin.getLogger().warning("Could not save balances.yml: " + exception);
        }
    }

    public void shutdown() {
        flushSync();
        saveExecutor.shutdown();
        try {
            if (!saveExecutor.awaitTermination(2, TimeUnit.SECONDS)) {
                saveExecutor.shutdownNow();
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            saveExecutor.shutdownNow();
        }
    }

    void setBalanceForTest(UUID playerId, double value) {
        balances.put(playerId, plugin.roundCurrency(Math.max(0.0, value)));
        dirty = true;
    }

    void removeBalanceEntryForTest(UUID playerId) {
        balances.remove(playerId);
        dirty = true;
    }

    Map<UUID, Double> readDiskForTest() {
        if (!balancesFile.isFile()) {
            return new HashMap<>();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(balancesFile);
        } catch (IOException | InvalidConfigurationException exception) {
            return new HashMap<>();
        }
        return parseBalances(yaml, null);
    }

    private Map<UUID, Double> parseBalances(YamlConfiguration yaml, int[] skipped) {
        Map<UUID, Double> loaded = new LinkedHashMap<>();
        for (String key : yaml.getKeys(false)) {
            UUID id;
            try {
                id = UUID.fromString(key);
            } catch (IllegalArgumentException exception) {
                plugin.getLogger().warning("Skipping invalid balance entry '" + key + "'");
                if (skipped != null) {
                    skipped[0]++;
                }
                continue;
            }
            Object raw = yaml.get(key);
            double value;
            if (raw instanceof Number number) {
                value = number.doubleValue();
            } else if (raw instanceof String text) {
                try {
                    value = Double.parseDouble(text.trim());
                } catch (NumberFormatException exception) {
                    plugin.getLogger().warning("Skipping non-numeric balance for " + id);
                    if (skipped != null) {
                        skipped[0]++;
                    }
                    continue;
                }
            } else {
                plugin.getLogger().warning("Skipping non-numeric balance for " + id);
                if (skipped != null) {
                    skipped[0]++;
                }
                continue;
            }
            if (!Double.isFinite(value)) {
                plugin.getLogger().warning("Skipping non-finite balance for " + id);
                if (skipped != null) {
                    skipped[0]++;
                }
                continue;
            }
            loaded.put(id, plugin.roundCurrency(Math.max(0.0, value)));
        }
        return loaded;
    }

    private void backupInvalidFile(String reason) {
        plugin.getLogger().warning("balances.yml " + reason + "; backing it up to balances.yml.invalid.bak.");
        try {
            File backup = new File(balancesFile.getParentFile(), balancesFile.getName() + ".invalid.bak");
            Files.copy(balancesFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not back up balances.yml: " + exception);
        }
    }

    private boolean writeSnapshot(Map<UUID, Double> snapshot) {
        try {
            File parent = balancesFile.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder for balances.yml");
                return false;
            }
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().setHeader(List.of("TimeShop balances. Edit only while the server is stopped."));
            for (Map.Entry<UUID, Double> entry : snapshot.entrySet()) {
                yaml.set(entry.getKey().toString(), entry.getValue());
            }
            File temp = new File(parent, balancesFile.getName() + ".tmp");
            yaml.save(temp);
            Path tempPath = temp.toPath();
            Path targetPath = balancesFile.toPath();
            try {
                Files.move(tempPath, targetPath,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Failed to write balances.yml", exception);
            return false;
        }
    }
}

package com.leonemc.timeshop;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;

import org.bukkit.Bukkit;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

/** Owns the shop entries, the shop GUI, purchases, and shop.yml persistence. */
public final class ShopManager {

    public enum PurchaseStatus {
        SUCCESS,
        INSUFFICIENT,
        BLOCKED,
        OUT_OF_STOCK,
        UNAVAILABLE,
        INVALID
    }

    public static final class PurchaseResult {
        public final PurchaseStatus status;
        public final double balance;
        public final int dropped;
        public final double needed;
        public final double pricePaid;
        public final int stockAfter;

        PurchaseResult(PurchaseStatus status, double balance, int dropped, double needed,
                       double pricePaid, int stockAfter) {
            this.status = status;
            this.balance = balance;
            this.dropped = dropped;
            this.needed = needed;
            this.pricePaid = pricePaid;
            this.stockAfter = stockAfter;
        }
    }

    private final TimeShopPlugin plugin;
    private final File shopFile;
    private final List<ShopEntry> entries = new ArrayList<>();
    private final ExecutorService saveExecutor;
    private volatile boolean dirty;
    private volatile boolean readOnlyDueToInvalidFile;

    public ShopManager(TimeShopPlugin plugin) {
        this(plugin, new File(plugin.getDataFolder(), "shop.yml"));
    }

    ShopManager(TimeShopPlugin plugin, File shopFile) {
        this.plugin = plugin;
        this.shopFile = shopFile;
        this.saveExecutor = Executors.newSingleThreadExecutor(task -> {
            Thread thread = new Thread(task, "TimeShop-ShopSave");
            thread.setDaemon(true);
            return thread;
        });
    }

    public void load() {
        entries.clear();
        readOnlyDueToInvalidFile = false;
        dirty = false;
        if (!shopFile.isFile()) {
            return;
        }

        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(shopFile);
        } catch (IOException | InvalidConfigurationException exception) {
            backupInvalidFile("could not be parsed");
            readOnlyDueToInvalidFile = true;
            plugin.getLogger().warning("Could not parse shop.yml; keeping the file untouched and loading an empty shop.");
            return;
        }

        if (yaml.contains("items")) {
            Object rawItems = yaml.get("items");
            if (rawItems != null && !(rawItems instanceof List<?>)) {
                backupInvalidFile("has an 'items' value that is not a list");
                readOnlyDueToInvalidFile = true;
                return;
            }
        }

        int[] skipped = {0};
        entries.addAll(parseEntries(yaml, skipped));
        if (skipped[0] > 0) {
            backupInvalidFile("contains " + skipped[0] + " invalid item entr"
                    + (skipped[0] == 1 ? "y" : "ies"));
            readOnlyDueToInvalidFile = true;
        }
    }

    public void reload() {
        awaitPendingWrites();
        if (dirty) {
            plugin.getLogger().warning("Skipping shop.yml reload because the last save failed; keeping the in-memory shop.");
            return;
        }
        load();
    }

    /** Waits for queued saves so a reload reads the newest file state. */
    private void awaitPendingWrites() {
        if (saveExecutor.isShutdown()) {
            return;
        }
        try {
            saveExecutor.submit(() -> {
            }).get(30, TimeUnit.SECONDS);
        } catch (Exception exception) {
            plugin.getLogger().warning("Could not wait for pending shop saves: " + exception);
        }
    }

    public int capacity() {
        int rows = Math.max(1, Math.min(6, plugin.getConfig().getInt("shop.rows", 6)));
        return rows * 9;
    }

    public boolean isWriteBlocked() {
        return readOnlyDueToInvalidFile;
    }

    public List<ShopEntry> entries() {
        return Collections.unmodifiableList(new ArrayList<>(entries));
    }

    public int addEntry(ItemStack held, double price, int amount) {
        if (readOnlyDueToInvalidFile || held == null || held.getType().isAir()
                || entries.size() >= capacity()) {
            return -1;
        }
        entries.add(ShopEntry.fromItem(plugin, held, plugin.roundCurrency(price), amount));
        saveAsync();
        return entries.size();
    }

    public boolean removeEntry(int number) {
        if (readOnlyDueToInvalidFile || number < 1 || number > entries.size()) {
            return false;
        }
        entries.remove(number - 1);
        saveAsync();
        return true;
    }

    public boolean setStock(int number, int stock) {
        if (readOnlyDueToInvalidFile || stock < -1 || number < 1 || number > entries.size()) {
            return false;
        }
        entries.set(number - 1, entries.get(number - 1).withStock(stock));
        saveAsync();
        return true;
    }

    int addEntry(ShopEntry entry) {
        if (readOnlyDueToInvalidFile || entry == null || entries.size() >= capacity()) {
            return -1;
        }
        entries.add(entry);
        saveAsync();
        return entries.size();
    }

    public int indexOf(UUID entryId) {
        if (entryId == null) {
            return -1;
        }
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).id.equals(entryId)) {
                return i;
            }
        }
        return -1;
    }

    public ShopInventoryHolder openShop(Player player) {
        int size = capacity();
        ShopInventoryHolder holder = new ShopInventoryHolder();
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("balance", plugin.formatBalance(plugin.getTimeManager().getBalance(player.getUniqueId())));
        placeholders.put("time", placeholders.get("balance"));
        placeholders.put("time_name", plugin.currencyName());

        String rawTitle = plugin.getConfig().getString("shop.title", "&8Time Shop &7(%balance%)");
        Inventory inventory = Bukkit.createInventory(holder, size,
                Text.parse(plugin.applyPlaceholders(rawTitle, placeholders)));
        holder.setInventory(inventory);

        Instant now = Instant.now();
        Map<Integer, UUID> slotToEntryId = new HashMap<>();
        int slot = 0;
        for (int i = 0; i < entries.size() && slot < size; i++) {
            ShopEntry entry = entries.get(i);
            if (!entry.isAvailable(now)) {
                continue;
            }
            inventory.setItem(slot, entry.displayItem(plugin, i + 1, now));
            slotToEntryId.put(slot, entry.id);
            slot++;
        }
        holder.setSlotToEntryIds(slotToEntryId);
        player.openInventory(inventory);
        return holder;
    }

    public PurchaseResult purchase(Player player, int index) {
        return purchase(player, index, plugin.getTimeManager());
    }

    PurchaseResult purchase(Player player, int index, TimeManager timeManager) {
        Instant now = Instant.now();
        if (index < 0 || index >= entries.size()) {
            return new PurchaseResult(PurchaseStatus.INVALID, 0.0, 0, 0.0, 0.0, 0);
        }
        ShopEntry entry = entries.get(index);
        double balance = timeManager.getBalance(player.getUniqueId());
        if (!entry.isAvailable(now)) {
            return new PurchaseResult(PurchaseStatus.UNAVAILABLE, balance, 0, 0.0, 0.0, entry.stock);
        }
        if (entry.soldOut()) {
            return new PurchaseResult(PurchaseStatus.OUT_OF_STOCK, balance, 0, 0.0, 0.0, entry.stock);
        }
        if (timeManager.isWriteBlocked()) {
            return new PurchaseResult(PurchaseStatus.BLOCKED,
                    balance, 0, 0.0, 0.0, entry.stock);
        }
        double price = entry.effectivePrice(now);
        if (balance + 1e-9 < price) {
            double needed = Math.max(0.0, plugin.roundCurrency(price - balance));
            return new PurchaseResult(PurchaseStatus.INSUFFICIENT, balance, 0, needed, price, entry.stock);
        }

        double after = timeManager.removeBalance(player.getUniqueId(), price);
        int stockAfter = entry.stock;
        if (entry.stock >= 0) {
            stockAfter = entry.stock - entry.amount;
            entries.set(index, entry.withStock(stockAfter));
            saveAsync();
        }
        List<ItemStack> deliveries = entry.deliveries();
        Map<Integer, ItemStack> leftover = player.getInventory()
                .addItem(deliveries.toArray(new ItemStack[0]));
        int dropped = 0;
        for (ItemStack stack : leftover.values()) {
            if (stack == null || stack.getType().isAir()) {
                continue;
            }
            dropped += stack.getAmount();
            player.getWorld().dropItemNaturally(player.getLocation(), stack);
        }
        for (String rawCommand : entry.renderedBuyCommands(plugin, player, index + 1,
                price, after, stockAfter)) {
            String command = rawCommand.startsWith("/") ? rawCommand.substring(1) : rawCommand;
            if (command.isBlank()) {
                continue;
            }
            try {
                Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            } catch (Throwable throwable) {
                plugin.getLogger().warning("Buy command failed for item #" + (index + 1)
                        + ": " + throwable.getMessage());
            }
        }
        return new PurchaseResult(PurchaseStatus.SUCCESS, after, dropped, 0.0, price, stockAfter);
    }

    void saveAsync() {
        if (readOnlyDueToInvalidFile || saveExecutor.isShutdown()) {
            return;
        }
        dirty = false;
        List<ShopEntry> snapshot = new ArrayList<>(entries);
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
        List<ShopEntry> snapshot = new ArrayList<>(entries);
        try {
            Boolean saved = saveExecutor.submit(() -> writeSnapshot(snapshot)).get(30, TimeUnit.SECONDS);
            if (!Boolean.TRUE.equals(saved)) {
                dirty = true;
            }
        } catch (Exception exception) {
            dirty = true;
            plugin.getLogger().warning("Could not save shop.yml: " + exception);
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

    List<ShopEntry> readDiskForTest() {
        if (!shopFile.isFile()) {
            return new ArrayList<>();
        }
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(shopFile);
        } catch (IOException | InvalidConfigurationException exception) {
            return new ArrayList<>();
        }
        return parseEntries(yaml, null);
    }

    private List<ShopEntry> parseEntries(YamlConfiguration yaml, int[] skipped) {
        List<ShopEntry> loaded = new ArrayList<>();
        List<?> rawList = yaml.getList("items");
        if (rawList == null) {
            return loaded;
        }
        int number = 0;
        Set<UUID> seenIds = new HashSet<>();
        for (Object element : rawList) {
            number++;
            if (!(element instanceof Map<?, ?> map)) {
                plugin.getLogger().warning("Skipping invalid shop entry #" + number + " in shop.yml");
                if (skipped != null) {
                    skipped[0]++;
                }
                continue;
            }
            ShopEntry entry = ShopEntry.fromMap(plugin, map);
            if (entry == null) {
                plugin.getLogger().warning("Skipping invalid shop entry #" + number + " in shop.yml");
                if (skipped != null) {
                    skipped[0]++;
                }
                continue;
            }
            if (!seenIds.add(entry.id)) {
                UUID replacement = UUID.randomUUID();
                plugin.getLogger().warning("Shop entry #" + number + " duplicates id " + entry.id
                        + "; assigning " + replacement);
                entry = new ShopEntry(replacement, entry.baseItem, entry.price, entry.amount,
                        entry.nameOverride, entry.loreOverride, entry.priceLoreOverride,
                        entry.stock, entry.salePrice, entry.saleStart, entry.saleEnd,
                        entry.availableStart, entry.availableEnd, entry.buyCommands);
                seenIds.add(replacement);
            }
            loaded.add(entry);
        }
        return loaded;
    }

    private void backupInvalidFile(String reason) {
        plugin.getLogger().warning("shop.yml " + reason + "; loading an empty shop and backing up the file.");
        try {
            File backup = new File(shopFile.getParentFile(), shopFile.getName() + ".invalid.bak");
            Files.copy(shopFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException exception) {
            plugin.getLogger().warning("Could not back up shop.yml: " + exception);
        }
    }

    private boolean writeSnapshot(List<ShopEntry> snapshot) {
        try {
            File parent = shopFile.getParentFile();
            if (parent != null && !parent.isDirectory() && !parent.mkdirs()) {
                plugin.getLogger().warning("Could not create plugin data folder for shop.yml");
                return false;
            }
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().setHeader(List.of(
                    "Time Shop items. Managed by /timeadmin shop add and /timeadmin shop remove.",
                    "Edit price, amount, name, lore and price-lore freely; use /timeadmin reload."));
            List<Map<String, Object>> list = new ArrayList<>();
            for (ShopEntry entry : snapshot) {
                list.add(entry.toMap());
            }
            yaml.set("items", list);
            File temp = new File(parent, shopFile.getName() + ".tmp");
            yaml.save(temp);
            Path tempPath = temp.toPath();
            Path targetPath = shopFile.toPath();
            try {
                Files.move(tempPath, targetPath,
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException exception) {
                Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException | RuntimeException exception) {
            plugin.getLogger().log(Level.WARNING, "Failed to write shop.yml", exception);
            return false;
        }
    }
}

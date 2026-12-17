package com.leonemc.timeshop;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.jar.JarOutputStream;
import java.util.zip.ZipEntry;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.OfflinePlayer;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.command.PluginCommand;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

/** Headless checks that run from the console with /timeadmin selftest. */
final class SelfTest {

    private SelfTest() {
    }

    static boolean run(TimeShopPlugin plugin, CommandSender sender) {
        List<String> failures = new ArrayList<>();
        Set<UUID> cleanupBalances = new HashSet<>();
        List<UUID> cleanupShopIds = new ArrayList<>();
        ShopManager shop = plugin.getShopManager();
        int baseShopCount = shop.entries().size();
        say(sender, "[SELFTEST] Starting TimeShop self-test");

        try {
            PluginCommand shopCommand = plugin.getCommand("timeshop");
            PluginCommand adminCommand = plugin.getCommand("timeadmin");
            check(failures, sender, shopCommand != null && shopCommand.getExecutor() != null,
                    "command 'timeshop' is registered with an executor");
            check(failures, sender, adminCommand != null && adminCommand.getExecutor() != null,
                    "command 'timeadmin' is registered with an executor");
            check(failures, sender, shopCommand != null
                            && shopCommand.getAliases().contains("time")
                            && shopCommand.getAliases().contains("tshop"),
                    "timeshop has time and tshop aliases");

            check(failures, sender, plugin.getConfig().isString("currency.name"), "config has 'currency.name'");
            check(failures, sender, plugin.getConfig().isDouble("currency.starting-balance"),
                    "config has 'currency.starting-balance'");
            check(failures, sender, plugin.getConfig().isInt("currency.decimals"),
                    "config has 'currency.decimals'");
            check(failures, sender, plugin.getConfig().isString("currency.format"),
                    "config has 'currency.format'");
            check(failures, sender, plugin.getConfig().isString("earning.interval"),
                    "config has 'earning.interval'");
            check(failures, sender, plugin.getConfig().isDouble("earning.per-second"),
                    "config has 'earning.per-second'");
            check(failures, sender, plugin.getConfig().isDouble("earning.per-minute"),
                    "config has 'earning.per-minute'");
            check(failures, sender, plugin.getConfig().isDouble("earning.per-hour"),
                    "config has 'earning.per-hour'");
            check(failures, sender, plugin.getConfig().isDouble("earning.afk-per-second"),
                    "config has 'earning.afk-per-second'");
            check(failures, sender, plugin.getConfig().isDouble("earning.afk-per-minute"),
                    "config has 'earning.afk-per-minute'");
            check(failures, sender, plugin.getConfig().isDouble("earning.afk-per-hour"),
                    "config has 'earning.afk-per-hour'");
            check(failures, sender, plugin.getConfig().get("earning.afk-after-seconds") instanceof Number,
                    "config has 'earning.afk-after-seconds'");
            check(failures, sender, plugin.getConfig().isInt("shop.rows"), "config has 'shop.rows'");
            check(failures, sender, plugin.getConfig().isString("shop.title"), "config has 'shop.title'");
            check(failures, sender, plugin.getConfig().isList("shop.price-lore"),
                    "config has 'shop.price-lore'");
            check(failures, sender, plugin.getConfig().isList("shop.sale-lore"),
                    "config has 'shop.sale-lore'");
            check(failures, sender, plugin.getConfig().isList("shop.available-until-lore"),
                    "config has 'shop.available-until-lore'");
            check(failures, sender, plugin.getConfig().isString("shop.sold-out-lore"),
                    "config has 'shop.sold-out-lore'");
            check(failures, sender, plugin.getConfig().isString("shop.unlimited-stock-text"),
                    "config has 'shop.unlimited-stock-text'");
            check(failures, sender, plugin.getConfig().isString("shop.sold-out-text"),
                    "config has 'shop.sold-out-text'");
            check(failures, sender, plugin.getConfig().isString("shop.time-format"),
                    "config has 'shop.time-format'");
            check(failures, sender, plugin.getConfig().isString("shop.time-zone"),
                    "config has 'shop.time-zone'");

            for (String key : List.of("shop-purchased", "shop-purchased-dropped", "shop-insufficient",
                    "shop-balances-invalid", "shop-out-of-stock", "shop-unavailable",
                    "shop-empty", "shop-player-only",
                    "admin-no-permission", "admin-usage",
                    "admin-player-only", "admin-player-not-found", "admin-hold-item",
                    "admin-invalid-price", "admin-invalid-amount", "admin-invalid-currency",
                    "admin-shop-invalid", "admin-balances-invalid",
                    "admin-shop-full", "admin-added", "admin-removed", "admin-stock-set",
                    "admin-invalid-stock", "admin-not-found",
                    "admin-list-header", "admin-list-line", "admin-list-empty", "admin-give",
                    "admin-take", "admin-give-notify", "admin-take-notify", "admin-reloaded",
                    "update-disabled", "update-no-url", "update-insecure-url",
                    "update-checksum-required", "update-checksum-invalid",
                    "update-in-progress", "update-downloading",
                    "update-failed", "update-invalid-jar", "update-not-jar",
                    "update-up-to-date", "update-installed")) {
                check(failures, sender, plugin.getConfig().isString("messages." + key),
                        "message '" + key + "' is configured");
            }

            String configuredFormat = plugin.getConfig().getString("currency.format", "%.2f");
            String expectedFormatted = String.format(Locale.ROOT, configuredFormat, plugin.roundCurrency(12.5));
            check(failures, sender, plugin.formatBalance(12.5).equals(expectedFormatted),
                    "formatBalance uses the configured currency format");
            check(failures, sender, plugin.formatRaw(12.5).equals("12.5"),
                    "formatRaw trims trailing zeros");

            testEarning(plugin, sender, failures, cleanupBalances);
            testPlaceholderApi(plugin, sender, failures, cleanupBalances);
            testInvalidFileRecovery(plugin, sender, failures);
            testUpdate(plugin, adminCommand, sender, failures);
            testShop(plugin, shopCommand, adminCommand, sender, failures, cleanupBalances,
                    baseShopCount, cleanupShopIds);
            testAdvancedShop(plugin, sender, failures, cleanupBalances, cleanupShopIds);
        } catch (Throwable throwable) {
            failures.add("unexpected exception: " + throwable);
            plugin.getLogger().warning("[SELFTEST] Exception: " + throwable);
        }

        try {
            for (UUID id : cleanupShopIds) {
                int index = shop.indexOf(id);
                if (index >= 0) {
                    shop.removeEntry(index + 1);
                }
            }
            shop.flushSync();
        } catch (Throwable throwable) {
            plugin.getLogger().warning("[SELFTEST] Shop cleanup failed: " + throwable);
        }
        for (String name : List.of(
                "balances-selftest-invalid.yml", "balances-selftest-invalid.yml.invalid.bak",
                "balances-selftest-strings.yml",
                "balances-selftest-partial.yml", "balances-selftest-partial.yml.invalid.bak",
                "shop-selftest-invalid.yml", "shop-selftest-invalid.yml.invalid.bak",
                "update-selftest-good.jar", "update-selftest-bad.jar",
                "update-selftest-same.jar", "update-selftest-target.jar")) {
            try {
                Files.deleteIfExists(new File(plugin.getDataFolder(), name).toPath());
            } catch (IOException ignored) {
            }
        }
        for (UUID id : cleanupBalances) {
            plugin.getTimeManager().removeBalanceEntryForTest(id);
            plugin.getAfkManager().remove(id);
        }
        plugin.getTimeManager().flushSync();

        return finish(sender, failures);
    }

    private static void testEarning(TimeShopPlugin plugin, CommandSender sender,
                                    List<String> failures, Set<UUID> cleanupBalances) {
        TimeManager time = plugin.getTimeManager();
        AfkManager afk = plugin.getAfkManager();
        long now = System.currentTimeMillis();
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
        double baseRate = plugin.getConfig().getDouble("earning." + baseKey, defaultBase);
        double afkRate = plugin.getConfig().getDouble("earning." + afkKey, defaultAfk);
        long afkAfter = plugin.getConfig().getLong("earning.afk-after-seconds", 300);

        UUID activeId = UUID.randomUUID();
        cleanupBalances.add(activeId);
        time.setBalanceForTest(activeId, 0.0);
        afk.recordActivity(activeId, now);
        FakePlayer active = new FakePlayer("Active", activeId, Set.of(), null);
        time.applyEarning(List.of(active.proxy), now);
        check(failures, sender, near(time.getBalance(activeId), baseRate),
                "active player earns the configured interval rate");

        if (afkAfter > 0) {
            UUID idleId = UUID.randomUUID();
            cleanupBalances.add(idleId);
            time.setBalanceForTest(idleId, 0.0);
            afk.recordActivity(idleId, now - (afkAfter * 1000L) - 5000L);
            FakePlayer idle = new FakePlayer("Idle", idleId, Set.of(), null);
            time.applyEarning(List.of(idle.proxy), now);
            check(failures, sender, near(time.getBalance(idleId), afkRate),
                    "AFK player earns the configured AFK interval rate");

            UUID bypassId = UUID.randomUUID();
            cleanupBalances.add(bypassId);
            time.setBalanceForTest(bypassId, 0.0);
            afk.recordActivity(bypassId, now - (afkAfter * 1000L) - 5000L);
            FakePlayer bypass = new FakePlayer("Bypass", bypassId,
                    Set.of(TimeShopPlugin.PERM_AFK_BYPASS), null);
            time.applyEarning(List.of(bypass.proxy), now);
            check(failures, sender, near(time.getBalance(bypassId), baseRate),
                    "AFK bypass permission keeps the normal rate");
        } else {
            note(sender, "[SELFTEST] SKIP: AFK detection disabled in config");
        }

        double added = time.addBalance(activeId, 2.5);
        check(failures, sender, near(added, baseRate + 2.5), "addBalance adds currency");
        double taken = time.removeBalance(activeId, added + 100.0);
        check(failures, sender, near(taken, 0.0), "removeBalance clamps the balance at zero");
    }

    private static void testPlaceholderApi(TimeShopPlugin plugin, CommandSender sender,
                                           List<String> failures, Set<UUID> cleanupBalances) {
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            note(sender, "[SELFTEST] SKIP: PlaceholderAPI not installed");
            return;
        }
        UUID papiId = UUID.randomUUID();
        cleanupBalances.add(papiId);
        plugin.getTimeManager().setBalanceForTest(papiId, 7.5);
        try {
            Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method isRegistered = papi.getMethod("isRegistered", String.class);
            boolean registered = Boolean.TRUE.equals(isRegistered.invoke(null, "timeshop"));
            check(failures, sender, registered, "PlaceholderAPI expansion 'timeshop' is registered");

            Method setPlaceholders = papi.getMethod("setPlaceholders", OfflinePlayer.class, String.class);
            OfflinePlayer offline = Bukkit.getOfflinePlayer(papiId);
            String formatted = String.valueOf(setPlaceholders.invoke(null, offline, "%timeshop_time%"));
            check(failures, sender, formatted.equals(plugin.formatBalance(7.5)),
                    "PAPI %timeshop_time% returns the formatted balance");
            String raw = String.valueOf(setPlaceholders.invoke(null, offline, "%timeshop_time_raw%"));
            check(failures, sender, raw.equals(plugin.formatRaw(7.5)),
                    "PAPI %timeshop_time_raw% returns the raw balance");
            String currency = String.valueOf(setPlaceholders.invoke(null, offline, "%timeshop_currency%"));
            check(failures, sender, currency.equals(plugin.currencyName()),
                    "PAPI %timeshop_currency% returns the currency name");
            String nullPlayerCurrency = new TimeShopExpansion(plugin).onRequest(null, "currency");
            check(failures, sender, plugin.currencyName().equals(nullPlayerCurrency),
                    "currency placeholder works without a player");
        } catch (Throwable throwable) {
            failures.add("PlaceholderAPI check failed: " + throwable);
        }
    }

    private static void testUpdate(TimeShopPlugin plugin, PluginCommand adminCommand,
                                   CommandSender sender, List<String> failures) {
        check(failures, sender, plugin.getConfig().isBoolean("updates.enabled"),
                "config has 'updates.enabled'");
        check(failures, sender, plugin.getConfig().isString("updates.url"),
                "config has 'updates.url'");
        check(failures, sender, plugin.getConfig().isString("updates.checksum-url"),
                "config has 'updates.checksum-url'");
        check(failures, sender, plugin.getConfig().isString("updates.sha256"),
                "config has 'updates.sha256'");
        check(failures, sender, plugin.getConfig().isBoolean("updates.allow-http"),
                "config has 'updates.allow-http'");
        check(failures, sender, plugin.getConfig().isBoolean("updates.allow-unverified"),
                "config has 'updates.allow-unverified'");

        check(failures, sender, UpdateManager.compareVersions("1.0.0", "1.0.1") < 0,
                "version comparison detects a newer release");
        check(failures, sender, UpdateManager.compareVersions("2.0", "2.0.0") == 0,
                "version comparison treats missing segments as zero");
        check(failures, sender, UpdateManager.compareVersions("1.1.0", "1.1.0-rc1") > 0,
                "final releases compare newer than prereleases");
        check(failures, sender, UpdateManager.compareVersions("1.1.0-rc1", "1.1.0-rc2") < 0,
                "prerelease identifiers compare correctly");
        check(failures, sender, UpdateManager.compareVersions("1.1.0+26.3", "1.1.0") == 0,
                "build metadata does not affect version order");
        check(failures, sender,
                UpdateManager.sha256Hex("abc".getBytes(StandardCharsets.UTF_8))
                        .equals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"),
                "SHA-256 helper returns the expected checksum");
        String validSha = "BA7816BF8F01CFEA414140DE5DAE2223B00361A396177A9CB410FF61F20015AD";
        check(failures, sender,
                UpdateManager.normalizeSha256(validSha).equals(validSha.toLowerCase(Locale.ROOT))
                        && UpdateManager.normalizeSha256("PUT_THE_RELEASE_SHA256_HERE").isEmpty(),
                "checksum validation accepts 64 hex characters and rejects placeholders");
        check(failures, sender,
                UpdateManager.parseChecksumText(validSha + "  TimeShop.jar\n")
                        .equals(validSha.toLowerCase(Locale.ROOT)),
                "checksum files with a filename parse correctly");

        File dataFolder = plugin.getDataFolder();
        Path goodJar = new File(dataFolder, "update-selftest-good.jar").toPath();
        Path badJar = new File(dataFolder, "update-selftest-bad.jar").toPath();
        Path sameJar = new File(dataFolder, "update-selftest-same.jar").toPath();
        Path targetJar = new File(dataFolder, "update-selftest-target.jar").toPath();
        Path backupCreated = null;
        try {
            if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
                failures.add("could not create plugin data folder for update tests");
                return;
            }
            writePluginJar(goodJar, "9.9.9");
            UpdateManager.JarInfo info = UpdateManager.inspectJar(goodJar);
            check(failures, sender, info != null && info.name.equals("TimeShop")
                            && info.version.equals("9.9.9"),
                    "update jar metadata is read from plugin.yml");
            // A valid plugin.yml with a truncated class file must be rejected.
            writePluginJar(badJar, "9.9.9", new byte[]{
                    (byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE,
                    0x00, 0x00, 0x00, 0x41});
            check(failures, sender, UpdateManager.inspectJar(badJar) == null,
                    "jars with truncated class headers are rejected");

            Files.write(targetJar, new byte[]{1, 2, 3});
            UpdateManager.UpdateResult invalidInstall = plugin.getUpdateManager()
                    .installDownloaded(badJar, targetJar, "1.0.0");
            check(failures, sender, invalidInstall.messageKey.equals("update-invalid-jar"),
                    "invalid jars are not installed");
            UpdateManager.UpdateResult installed = plugin.getUpdateManager()
                    .installDownloaded(goodJar, targetJar, "1.0.0");
            backupCreated = installed.backupPath;
            check(failures, sender, installed.messageKey.equals("update-installed")
                            && Files.size(targetJar) > 3,
                    "a newer valid jar is installed");
            check(failures, sender, backupCreated != null && Files.isRegularFile(backupCreated)
                            && Files.size(backupCreated) == 3,
                    "the previous plugin jar is backed up");

            writePluginJar(sameJar, "1.0.0");
            UpdateManager.UpdateResult same = plugin.getUpdateManager()
                    .installDownloaded(sameJar, targetJar, "1.0.0");
            check(failures, sender, same.messageKey.equals("update-up-to-date"),
                    "an equal or older jar is rejected as up to date");
            Files.deleteIfExists(sameJar);
            Files.deleteIfExists(badJar);

            if (!plugin.getConfig().getBoolean("updates.enabled", false) && adminCommand != null) {
                FakePlayer updateAdmin = new FakePlayer("UpdateAdmin", UUID.randomUUID(),
                        Set.of(TimeShopPlugin.PERM_ADMIN), null);
                adminCommand.execute(updateAdmin.proxy, "timeadmin", new String[]{"update"});
                check(failures, sender, !updateAdmin.messages.isEmpty()
                                && updateAdmin.messages.get(updateAdmin.messages.size() - 1)
                                .equals(plugin.message("update-disabled")),
                        "/timeadmin update respects updates.enabled");
            } else {
                note(sender, "[SELFTEST] SKIP: updates enabled, not calling the live URL");
            }
        } catch (Exception exception) {
            failures.add("update test failed: " + exception);
        } finally {
            try {
                if (backupCreated != null) {
                    Files.deleteIfExists(backupCreated);
                }
                Files.deleteIfExists(goodJar);
                Files.deleteIfExists(badJar);
                Files.deleteIfExists(sameJar);
                Files.deleteIfExists(targetJar);
            } catch (IOException ignored) {
            }
        }
    }

    private static void writePluginJar(Path path, String version) throws IOException {
        writePluginJar(path, version, currentPluginClassBytes());
    }

    private static void writePluginJar(Path path, String version, byte[] classBytes) throws IOException {
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(path))) {
            out.putNextEntry(new ZipEntry("plugin.yml"));
            String yaml = "name: TimeShop\nmain: com.leonemc.timeshop.TimeShopPlugin\nversion: '"
                    + version + "'\napi-version: '26.3'\n";
            out.write(yaml.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
            out.putNextEntry(new ZipEntry("com/leonemc/timeshop/TimeShopPlugin.class"));
            out.write(classBytes);
            out.closeEntry();
        }
    }

    private static byte[] currentPluginClassBytes() throws IOException {
        try (var input = TimeShopPlugin.class.getResourceAsStream(
                "/com/leonemc/timeshop/TimeShopPlugin.class")) {
            if (input == null) {
                throw new IOException("TimeShopPlugin.class resource is unavailable");
            }
            return input.readAllBytes();
        }
    }

    private static void testInvalidFileRecovery(TimeShopPlugin plugin, CommandSender sender,
                                                List<String> failures) {
        File dataFolder = plugin.getDataFolder();
        if (!dataFolder.isDirectory() && !dataFolder.mkdirs()) {
            failures.add("could not create plugin data folder for invalid file tests");
            return;
        }
        File invalidBalances = new File(dataFolder, "balances-selftest-invalid.yml");
        File balancesBackup = new File(dataFolder, "balances-selftest-invalid.yml.invalid.bak");
        File stringBalances = new File(dataFolder, "balances-selftest-strings.yml");
        File partialBalances = new File(dataFolder, "balances-selftest-partial.yml");
        File partialBackup = new File(dataFolder, "balances-selftest-partial.yml.invalid.bak");
        File invalidShop = new File(dataFolder, "shop-selftest-invalid.yml");
        File shopBackup = new File(dataFolder, "shop-selftest-invalid.yml.invalid.bak");
        try {
            String badBalances = "not: [valid";
            Files.writeString(invalidBalances.toPath(), badBalances);
            TimeManager invalidTime = new TimeManager(plugin, invalidBalances);
            invalidTime.load();
            check(failures, sender, invalidTime.isWriteBlocked(),
                    "malformed balances.yml is marked write-blocked");
            check(failures, sender, balancesBackup.isFile()
                            && Files.readString(balancesBackup.toPath()).equals(badBalances),
                    "malformed balances.yml is backed up");
            UUID blockedId = UUID.randomUUID();
            double blockedBefore = invalidTime.getBalance(blockedId);
            check(failures, sender, near(invalidTime.addBalance(blockedId, 5.0), blockedBefore)
                            && near(invalidTime.removeBalance(blockedId, 1.0), blockedBefore),
                    "blocked balances reject additions and removals");
            FakePlayer blockedEarner = new FakePlayer("Blocked", blockedId, Set.of(), null);
            invalidTime.applyEarning(List.of(blockedEarner.proxy), System.currentTimeMillis());
            check(failures, sender, near(invalidTime.getBalance(blockedId), blockedBefore),
                    "blocked balances do not accrue earning");
            invalidTime.shutdown();
            check(failures, sender, Files.readString(invalidBalances.toPath()).equals(badBalances),
                    "malformed balances.yml is not overwritten");

            UUID stringId = UUID.randomUUID();
            Files.writeString(stringBalances.toPath(), stringId + ": \"12.5\"\n");
            TimeManager stringTime = new TimeManager(plugin, stringBalances);
            stringTime.load();
            check(failures, sender, near(stringTime.getBalance(stringId), 12.5),
                    "quoted numeric balances parse correctly");
            stringTime.removeBalanceEntryForTest(stringId);
            stringTime.shutdown();

            UUID partialId = UUID.randomUUID();
            String partial = partialId + ": 5.0\nnot-a-uuid: 3.0\n";
            Files.writeString(partialBalances.toPath(), partial);
            TimeManager partialTime = new TimeManager(plugin, partialBalances);
            partialTime.load();
            check(failures, sender, partialTime.isWriteBlocked(),
                    "partially invalid balances.yml is marked write-blocked");
            check(failures, sender, near(partialTime.getBalance(partialId), 5.0),
                    "valid balances load alongside invalid entries");
            check(failures, sender, partialBackup.isFile()
                            && Files.readString(partialBackup.toPath()).equals(partial),
                    "partially invalid balances.yml is backed up");
            partialTime.addBalance(partialId, 10.0);
            check(failures, sender, near(partialTime.getBalance(partialId), 5.0),
                    "partially loaded balances reject changes");
            partialTime.shutdown();
            check(failures, sender, Files.readString(partialBalances.toPath()).equals(partial),
                    "partially invalid balances.yml is not overwritten");

            String badShop = "items: [";
            Files.writeString(invalidShop.toPath(), badShop);
            ShopManager invalidShopManager = new ShopManager(plugin, invalidShop);
            invalidShopManager.load();
            check(failures, sender, invalidShopManager.isWriteBlocked()
                            && invalidShopManager.entries().isEmpty(),
                    "malformed shop.yml is write-blocked with an empty shop");
            check(failures, sender, shopBackup.isFile()
                            && Files.readString(shopBackup.toPath()).equals(badShop),
                    "malformed shop.yml is backed up");
            invalidShopManager.shutdown();
            check(failures, sender, Files.readString(invalidShop.toPath()).equals(badShop),
                    "malformed shop.yml is not overwritten");
        } catch (Exception exception) {
            failures.add("invalid file recovery test failed: " + exception);
        }
    }

    private static void testShop(TimeShopPlugin plugin, PluginCommand shopCommand, PluginCommand adminCommand,
                                 CommandSender sender, List<String> failures, Set<UUID> cleanupBalances,
                                 int baseShopCount, List<UUID> cleanupShopIds) {
        if (shopCommand == null || adminCommand == null) {
            return;
        }
        ShopManager shop = plugin.getShopManager();
        TimeManager time = plugin.getTimeManager();
        if (baseShopCount + 2 > shop.capacity()) {
            note(sender, "[SELFTEST] SKIP: shop has fewer than two free slots, cannot run add/remove checks");
            return;
        }

        ItemStack heldA = new ItemStack(Material.DIAMOND, 3);
        ItemMeta heldMeta = heldA.getItemMeta();
        Component heldName = Text.parse("&bTest Diamond");
        heldMeta.displayName(heldName);
        List<Component> heldLore = List.of(Text.parse("&7A test item."));
        heldMeta.lore(heldLore);
        heldA.setItemMeta(heldMeta);

        FakePlayer admin = new FakePlayer("Admin", UUID.randomUUID(),
                Set.of(TimeShopPlugin.PERM_ADMIN), heldA);
        boolean handled = adminCommand.execute(admin.proxy, "timeadmin",
                new String[]{"shop", "add", "100", "5"});
        check(failures, sender, handled, "/timeadmin shop add executes");
        int numberA = baseShopCount + 1;
        check(failures, sender, shop.entries().size() == numberA,
                "/timeadmin shop add appends a shop entry");
        if (shop.entries().size() != numberA) {
            return;
        }
        ShopEntry addedA = shop.entries().get(numberA - 1);
        cleanupShopIds.add(addedA.id);
        check(failures, sender, addedA.price == 100.0 && addedA.amount == 5
                        && addedA.baseItem.getType() == Material.DIAMOND,
                "shop entry stores price, amount and material");
        check(failures, sender, addedA.nameOverride != null
                        && Text.parse(addedA.nameOverride).equals(heldName),
                "shop entry captures the item display name for editing");
        check(failures, sender, addedA.loreOverride != null && addedA.loreOverride.size() == 1
                        && Text.parse(addedA.loreOverride.get(0)).equals(heldLore.get(0)),
                "shop entry captures item lore for editing");
        check(failures, sender, !admin.messages.isEmpty()
                        && admin.messages.get(admin.messages.size() - 1).equals(plugin.message("admin-added",
                        "number", numberA, "item", addedA.itemName(plugin, numberA),
                        "amount", addedA.amount, "price", plugin.formatBalance(addedA.price))),
                "/timeadmin shop add reports the new shop number");
        admin.messages.clear();
        adminCommand.execute(admin.proxy, "timeadmin",
                new String[]{"shop", "stock", Integer.toString(numberA), "10"});
        check(failures, sender, shop.entries().get(numberA - 1).stock == 10
                        && !admin.messages.isEmpty()
                        && admin.messages.get(admin.messages.size() - 1).equals(
                        plugin.message("admin-stock-set", "number", numberA, "stock", "10")),
                "/timeadmin shop stock updates limited stock");

        admin.heldItem = new ItemStack(Material.EMERALD, 1);
        boolean handledB = adminCommand.execute(admin.proxy, "timeadmin",
                new String[]{"shop", "add", "7", "2"});
        check(failures, sender, handledB, "/timeadmin shop add adds a second item");
        int numberB = baseShopCount + 2;
        check(failures, sender, shop.entries().size() == numberB,
                "second shop entry is appended");
        if (shop.entries().size() != numberB) {
            return;
        }
        ShopEntry addedB = shop.entries().get(numberB - 1);
        cleanupShopIds.add(addedB.id);
        check(failures, sender, addedB.price == 7.0 && addedB.amount == 2
                        && addedB.baseItem.getType() == Material.EMERALD,
                "second shop entry stores its own price, amount and material");

        shop.reload();
        check(failures, sender, shop.entries().size() == numberB
                        && shop.entries().get(numberA - 1).id.equals(addedA.id)
                        && shop.entries().get(numberB - 1).id.equals(addedB.id),
                "shop reload waits for pending saves and keeps entry ids");

        ItemStack display = addedA.displayItem(plugin, numberA);
        List<Component> displayLore = display.getItemMeta().lore();
        List<String> configuredPriceLore = plugin.getConfig().getStringList("shop.price-lore");
        check(failures, sender, displayLore != null
                        && displayLore.size() == 1 + configuredPriceLore.size(),
                "shop item display includes base lore and configured price lore");
        if (displayLore != null && !configuredPriceLore.isEmpty()
                && displayLore.size() == 1 + configuredPriceLore.size()) {
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("price", plugin.formatBalance(addedA.price));
            placeholders.put("amount", Integer.toString(addedA.amount));
            placeholders.put("number", Integer.toString(numberA));
            placeholders.put("item", addedA.itemName(plugin, numberA));
            placeholders.put("time_name", plugin.currencyName());
            Component expectedPriceLine = Text.parse(plugin.applyPlaceholders(configuredPriceLore.get(0), placeholders));
            check(failures, sender, displayLore.get(1).equals(expectedPriceLine),
                    "price lore uses the editable shop.price-lore template");
        }

        Map<String, Object> customMap = new LinkedHashMap<>();
        customMap.put("material", "STONE");
        customMap.put("price", 5.0);
        customMap.put("amount", 2);
        customMap.put("name", "&aStone");
        customMap.put("lore", List.of("&7Base line"));
        customMap.put("price-lore", List.of("&6Cost %price%"));
        ShopEntry custom = ShopEntry.fromMap(plugin, customMap);
        check(failures, sender, custom != null, "shop.yml map format parses without a base64 item");
        if (custom != null) {
            List<Component> customLore = custom.displayItem(plugin, 9).getItemMeta().lore();
            check(failures, sender, customLore != null && customLore.size() == 2
                            && customLore.get(1).equals(Text.parse("&6Cost " + plugin.formatBalance(5.0))),
                    "per-item price-lore override is applied");
        }

        shop.flushSync();
        List<ShopEntry> disk = shop.readDiskForTest();
        check(failures, sender, disk.size() == shop.entries().size(),
                "shop.yml persists the added items");
        ShopEntry savedA = disk.size() >= numberA ? disk.get(numberA - 1) : null;
        check(failures, sender, savedA != null && savedA.id.equals(addedA.id)
                        && savedA.price == 100.0 && savedA.amount == 5
                        && savedA.baseItem.getType() == Material.DIAMOND,
                "persisted shop entry keeps its id, price, amount and item");
        check(failures, sender, savedA != null && savedA.nameOverride != null
                        && Text.parse(savedA.nameOverride).equals(heldName),
                "persisted name remains editable text");
        ShopEntry savedB = disk.size() >= numberB ? disk.get(numberB - 1) : null;
        check(failures, sender, savedB != null && savedB.id.equals(addedB.id)
                        && savedB.price == 7.0 && savedB.amount == 2,
                "persisted second entry keeps its id and values");

        admin.messages.clear();
        adminCommand.execute(admin.proxy, "timeadmin", new String[]{"shop", "list"});
        check(failures, sender, !admin.messages.isEmpty()
                        && admin.messages.get(admin.messages.size() - 1).equals(plugin.message("admin-list-line",
                        "number", numberB, "item", addedB.itemName(plugin, numberB),
                        "amount", addedB.amount, "price", plugin.formatBalance(addedB.price))),
                "/timeadmin shop list reports item numbers");

        File invalidBalancesForShop = new File(plugin.getDataFolder(), "balances-selftest-invalid.yml");
        try {
            Files.writeString(invalidBalancesForShop.toPath(), "not: [valid");
        } catch (IOException exception) {
            failures.add("could not prepare blocked balance file: " + exception);
        }
        TimeManager blockedTime = new TimeManager(plugin, invalidBalancesForShop);
        blockedTime.load();
        FakePlayer blockedBuyer = new FakePlayer("BlockedBuyer", UUID.randomUUID(), Set.of(), null);
        ShopManager.PurchaseResult blockedPurchase = shop.purchase(
                blockedBuyer.proxy, numberA - 1, blockedTime);
        check(failures, sender, blockedPurchase.status == ShopManager.PurchaseStatus.BLOCKED
                        && blockedBuyer.inventoryItems.isEmpty(),
                "shop purchase fails closed when balances are blocked");
        blockedTime.shutdown();

        UUID buyerId = UUID.randomUUID();
        cleanupBalances.add(buyerId);
        time.setBalanceForTest(buyerId, 500.0);
        FakePlayer buyer = new FakePlayer("Buyer", buyerId, Set.of(), null);
        shopCommand.execute(buyer.proxy, "timeshop", new String[0]);
        check(failures, sender, buyer.openedInventory != null, "/timeshop opens the shop GUI");
        int slotA = numberA - 1;
        int slotB = numberB - 1;
        if (buyer.openedInventory != null) {
            check(failures, sender, buyer.openedInventory.getSize() == shop.capacity(),
                    "shop GUI size matches configured rows");
            check(failures, sender, buyer.openedInventory.getHolder() instanceof ShopInventoryHolder,
                    "shop GUI uses the shop inventory holder");
            if (buyer.openedInventory.getHolder() instanceof ShopInventoryHolder holder) {
                check(failures, sender, addedA.id.equals(holder.getEntryId(slotA))
                                && addedB.id.equals(holder.getEntryId(slotB)),
                        "shop slots map to entry ids");
            }
            ItemStack shown = buyer.openedInventory.getItem(slotA);
            check(failures, sender, shown != null && shown.getType() == Material.DIAMOND
                            && shown.getAmount() == 5,
                    "shop GUI shows the configured offer");

            if (buyer.currentView != null) {
                InventoryClickEvent click = new InventoryClickEvent(buyer.currentView,
                        InventoryType.SlotType.CONTAINER, slotA, ClickType.LEFT, InventoryAction.PICKUP_ALL);
                new ShopListener(plugin).onInventoryClick(click);
                check(failures, sender, click.isCancelled(), "shop GUI click is cancelled");
                check(failures, sender, near(time.getBalance(buyerId), 400.0),
                        "shop purchase deducts the price");
                int diamonds = 0;
                for (ItemStack item : buyer.inventoryItems) {
                    if (item.getType() == Material.DIAMOND) {
                        diamonds += item.getAmount();
                    }
                }
                check(failures, sender, diamonds == 5, "shop purchase delivers the configured amount");
                check(failures, sender, !buyer.messages.isEmpty()
                                && buyer.messages.get(buyer.messages.size() - 1).equals(plugin.message("shop-purchased",
                                "amount", addedA.amount, "item", addedA.itemName(plugin, numberA),
                                "price", plugin.formatBalance(addedA.price),
                                "balance", plugin.formatBalance(400.0))),
                        "shop purchase sends the purchase message");
            }
        }

        UUID poorId = UUID.randomUUID();
        cleanupBalances.add(poorId);
        time.setBalanceForTest(poorId, 50.0);
        FakePlayer poor = new FakePlayer("Poor", poorId, Set.of(), null);
        shopCommand.execute(poor.proxy, "timeshop", new String[0]);
        if (poor.currentView != null) {
            InventoryClickEvent poorClick = new InventoryClickEvent(poor.currentView,
                    InventoryType.SlotType.CONTAINER, slotA,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            new ShopListener(plugin).onInventoryClick(poorClick);
            check(failures, sender, poorClick.isCancelled(), "insufficient shop click is cancelled");
            check(failures, sender, near(time.getBalance(poorId), 50.0)
                            && poor.inventoryItems.isEmpty(),
                    "insufficient balance blocks the purchase");
            check(failures, sender, !poor.messages.isEmpty()
                            && poor.messages.get(poor.messages.size() - 1).equals(plugin.message("shop-insufficient",
                            "needed", plugin.formatBalance(50.0),
                            "price", plugin.formatBalance(addedA.price),
                            "balance", plugin.formatBalance(50.0),
                            "item", addedA.itemName(plugin, numberA))),
                    "insufficient balance reports the missing amount");
        }

        FakePlayer nonAdmin = new FakePlayer("NonAdmin", UUID.randomUUID(), Set.of(), null);
        adminCommand.execute(nonAdmin.proxy, "timeadmin", new String[]{"give", "Target", "5"});
        check(failures, sender, !nonAdmin.messages.isEmpty()
                        && nonAdmin.messages.get(0).equals(plugin.message("admin-no-permission")),
                "/timeadmin is permission gated");

        FakePlayer admin2 = new FakePlayer("Admin2", UUID.randomUUID(),
                Set.of(TimeShopPlugin.PERM_ADMIN), null);
        adminCommand.execute(admin2.proxy, "timeadmin",
                new String[]{"give", "DefinitelyNoSuchPlayer12345", "5"});
        check(failures, sender, !admin2.messages.isEmpty()
                        && admin2.messages.get(admin2.messages.size() - 1).equals(
                        plugin.message("admin-player-not-found", "player", "DefinitelyNoSuchPlayer12345")),
                "/timeadmin give reports an unknown player");

        adminCommand.execute(admin.proxy, "timeadmin",
                new String[]{"shop", "remove", Integer.toString(numberA)});
        check(failures, sender, shop.entries().size() == baseShopCount + 1,
                "/timeadmin shop remove removes the selected item");
        check(failures, sender, !admin.messages.isEmpty()
                        && admin.messages.get(admin.messages.size() - 1).equals(
                        plugin.message("admin-removed", "number", numberA)),
                "/timeadmin shop remove reports the removed number");
        int shiftedIndex = shop.indexOf(addedB.id);
        check(failures, sender, shiftedIndex == slotA,
                "removing the first entry shifts the second entry and keeps its id");

        if (buyer.currentView != null) {
            InventoryClickEvent staleClick = new InventoryClickEvent(buyer.currentView,
                    InventoryType.SlotType.CONTAINER, slotA,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            new ShopListener(plugin).onInventoryClick(staleClick);
            check(failures, sender, staleClick.isCancelled()
                            && near(time.getBalance(buyerId), 400.0),
                    "an open shop GUI cannot buy the removed entry");
            InventoryClickEvent shiftedClick = new InventoryClickEvent(buyer.currentView,
                    InventoryType.SlotType.CONTAINER, slotB,
                    ClickType.LEFT, InventoryAction.PICKUP_ALL);
            new ShopListener(plugin).onInventoryClick(shiftedClick);
            int emeralds = 0;
            for (ItemStack item : buyer.inventoryItems) {
                if (item.getType() == Material.EMERALD) {
                    emeralds += item.getAmount();
                }
            }
            check(failures, sender, shiftedClick.isCancelled()
                            && near(time.getBalance(buyerId), 393.0)
                            && emeralds == 2,
                    "a shifted entry is bought by id at its displayed slot");
        }

        int shiftedNumber = shop.indexOf(addedB.id) + 1;
        adminCommand.execute(admin.proxy, "timeadmin",
                new String[]{"shop", "remove", Integer.toString(shiftedNumber)});
        check(failures, sender, shop.entries().size() == baseShopCount,
                "/timeadmin shop remove removes the remaining added item");
        check(failures, sender, !admin.messages.isEmpty()
                        && admin.messages.get(admin.messages.size() - 1).equals(
                        plugin.message("admin-removed", "number", shiftedNumber)),
                "/timeadmin shop remove reports the shifted number");
    }

    private static void testAdvancedShop(TimeShopPlugin plugin, CommandSender sender,
                                         List<String> failures, Set<UUID> cleanupBalances,
                                         List<UUID> cleanupShopIds) {
        ShopManager shop = plugin.getShopManager();
        TimeManager time = plugin.getTimeManager();
        Instant now = Instant.now();

        ItemStack nbtItem = new ItemStack(Material.PAPER);
        ItemMeta nbtMeta = nbtItem.getItemMeta();
        NamespacedKey nbtKey = new NamespacedKey(plugin, "selftest_token");
        nbtMeta.getPersistentDataContainer().set(nbtKey, PersistentDataType.STRING, "keep-me");
        nbtMeta.displayName(Text.parse("&eNBT Ticket"));
        nbtItem.setItemMeta(nbtMeta);

        Map<String, Object> advancedMap = new LinkedHashMap<>();
        advancedMap.put("item", Base64.getEncoder().encodeToString(nbtItem.serializeAsBytes()));
        advancedMap.put("price", 20.0);
        advancedMap.put("amount", 3);
        advancedMap.put("stock", 3);
        advancedMap.put("sale-price", 5.0);
        advancedMap.put("sale-start", now.minusSeconds(60).toString());
        advancedMap.put("sale-end", now.plusSeconds(3600).toString());
        advancedMap.put("available-start", now.minusSeconds(60).toString());
        advancedMap.put("available-end", now.plusSeconds(3600).toString());
        advancedMap.put("buy-commands", List.of(
                "say timeshop-selftest %player% %amount% %price% %stock%"));

        ShopEntry advanced = ShopEntry.fromMap(plugin, advancedMap);
        check(failures, sender, advanced != null, "advanced shop entry parses");
        if (advanced == null) {
            return;
        }
        check(failures, sender, advanced.stock == 3
                        && advanced.saleActive(now)
                        && advanced.effectivePrice(now) == 5.0
                        && advanced.isAvailable(now),
                "stock, sale price and availability parse from shop.yml");
        check(failures, sender, advanced.buyCommands.size() == 1,
                "buy commands parse from shop.yml");

        int number = shop.addEntry(advanced);
        cleanupShopIds.add(advanced.id);
        check(failures, sender, number > 0, "advanced shop entry can be added");
        if (number < 1) {
            return;
        }

        ItemStack display = advanced.displayItem(plugin, number, now);
        StringBuilder displayTextBuilder = new StringBuilder();
        if (display.getItemMeta().lore() != null) {
            for (Component line : display.getItemMeta().lore()) {
                displayTextBuilder.append(PlainTextComponentSerializer.plainText().serialize(line));
            }
        }
        String displayText = displayTextBuilder.toString();
        check(failures, sender, displayText.contains("SALE"),
                "sale lore is shown for an active sale");

        shop.flushSync();
        ShopEntry saved = null;
        for (ShopEntry candidate : shop.readDiskForTest()) {
            if (candidate.id.equals(advanced.id)) {
                saved = candidate;
                break;
            }
        }
        check(failures, sender, saved != null
                        && "keep-me".equals(saved.baseItem.getItemMeta()
                        .getPersistentDataContainer().get(nbtKey, PersistentDataType.STRING)),
                "custom NBT data is saved in shop.yml");

        UUID buyerId = UUID.randomUUID();
        cleanupBalances.add(buyerId);
        time.setBalanceForTest(buyerId, 100.0);
        FakePlayer buyer = new FakePlayer("NbtBuyer", buyerId, Set.of(), null);
        int index = shop.indexOf(advanced.id);
        ShopManager.PurchaseResult result = shop.purchase(buyer.proxy, index, time);
        check(failures, sender, result.status == ShopManager.PurchaseStatus.SUCCESS
                        && result.pricePaid == 5.0
                        && result.stockAfter == 0
                        && near(result.balance, 95.0),
                "sale price is charged and limited stock is decremented");
        boolean nbtDelivered = false;
        for (ItemStack item : buyer.inventoryItems) {
            if (item.getType() == Material.PAPER
                    && "keep-me".equals(item.getItemMeta().getPersistentDataContainer()
                    .get(nbtKey, PersistentDataType.STRING))) {
                nbtDelivered = true;
                break;
            }
        }
        check(failures, sender, nbtDelivered,
                "purchased items keep their custom NBT data");
        List<String> rendered = advanced.renderedBuyCommands(plugin, buyer.proxy, number,
                result.pricePaid, result.balance, result.stockAfter);
        check(failures, sender, rendered.size() == 1 && rendered.get(0).contains("NbtBuyer")
                        && rendered.get(0).contains("3")
                        && rendered.get(0).contains("5.00"),
                "buy commands expand player, amount and price placeholders");

        ShopManager.PurchaseResult soldOut = shop.purchase(buyer.proxy,
                shop.indexOf(advanced.id), time);
        check(failures, sender, soldOut.status == ShopManager.PurchaseStatus.OUT_OF_STOCK,
                "limited stock blocks purchases after it reaches zero");

        Map<String, Object> expiredMap = new LinkedHashMap<>();
        expiredMap.put("material", "STONE");
        expiredMap.put("price", 1.0);
        expiredMap.put("amount", 1);
        expiredMap.put("available-end", Instant.now().minusSeconds(1).toString());
        ShopEntry expired = ShopEntry.fromMap(plugin, expiredMap);
        check(failures, sender, expired != null
                        && !expired.isAvailable(Instant.now()),
                "limited-time availability expires entries");

        Map<String, Object> futureSaleMap = new LinkedHashMap<>();
        futureSaleMap.put("material", "STONE");
        futureSaleMap.put("price", 10.0);
        futureSaleMap.put("amount", 1);
        futureSaleMap.put("sale-price", 2.0);
        futureSaleMap.put("sale-start", Instant.now().plusSeconds(3600).toString());
        ShopEntry futureSale = ShopEntry.fromMap(plugin, futureSaleMap);
        check(failures, sender, futureSale != null
                        && !futureSale.saleActive(Instant.now())
                        && futureSale.effectivePrice(Instant.now()) == 10.0,
                "future sales do not affect the current price");
    }

    private static boolean finish(CommandSender sender, List<String> failures) {
        if (failures.isEmpty()) {
            say(sender, "[SELFTEST] PASS");
            return true;
        }
        for (String failure : failures) {
            say(sender, "[SELFTEST] FAIL: " + failure);
        }
        say(sender, "[SELFTEST] FAILED (" + failures.size() + " checks)");
        return false;
    }

    private static void check(List<String> failures, CommandSender sender, boolean condition, String label) {
        if (condition) {
            say(sender, "[SELFTEST] OK: " + label);
        } else {
            failures.add(label);
        }
    }

    private static void note(CommandSender sender, String line) {
        sender.sendMessage(Component.text(line));
    }

    private static void say(CommandSender sender, String line) {
        sender.sendMessage(Component.text(line));
    }

    private static boolean near(double a, double b) {
        return Math.abs(a - b) < 1e-6;
    }

    /** Minimal Player, PlayerInventory, World and InventoryView proxies for headless tests. */
    private static final class FakePlayer {
        final String name;
        final UUID uuid;
        final Set<String> permissions;
        ItemStack heldItem;
        final List<ItemStack> inventoryItems = new ArrayList<>();
        final List<ItemStack> dropped = new ArrayList<>();
        final List<Component> messages = new ArrayList<>();
        final PlayerInventory inventory;
        final World world;
        final Location location;
        final Player proxy;
        Inventory openedInventory;
        InventoryView currentView;

        FakePlayer(String name, UUID uuid, Set<String> permissions, ItemStack heldItem) {
            this.name = name;
            this.uuid = uuid;
            this.permissions = permissions;
            this.heldItem = heldItem;

            this.world = (World) Proxy.newProxyInstance(
                    World.class.getClassLoader(),
                    new Class<?>[]{World.class},
                    this::handleWorld);
            this.location = new Location(world, 0, 0, 0);
            this.inventory = (PlayerInventory) Proxy.newProxyInstance(
                    PlayerInventory.class.getClassLoader(),
                    new Class<?>[]{PlayerInventory.class},
                    this::handleInventory);
            this.proxy = (Player) Proxy.newProxyInstance(
                    Player.class.getClassLoader(),
                    new Class<?>[]{Player.class},
                    this::handlePlayer);
        }

        private Object handlePlayer(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "getName":
                    return name;
                case "getUniqueId":
                    return uuid;
                case "displayName":
                    return Component.text(name);
                case "hasPermission":
                    return args != null && args.length > 0
                            && permissions.contains(String.valueOf(args[0]));
                case "getInventory":
                    return inventory;
                case "getWorld":
                    return world;
                case "getLocation":
                    return location;
                case "openInventory":
                    if (args != null && args.length > 0 && args[0] instanceof Inventory inv) {
                        openedInventory = inv;
                        currentView = createView(inv);
                        return currentView;
                    }
                    return null;
                case "getOpenInventory":
                    return currentView;
                case "sendMessage":
                    if (args != null && args.length > 0 && args[0] instanceof Component component) {
                        messages.add(component);
                    }
                    return null;
                case "isOp":
                    return false;
                case "toString":
                    return "SelfTestPlayer(" + name + ")";
                case "hashCode":
                    return System.identityHashCode(proxy);
                case "equals":
                    return proxy == args[0];
                default:
                    return defaultValue(method.getReturnType());
            }
        }

        private Object handleInventory(Object proxy, Method method, Object[] args) {
            switch (method.getName()) {
                case "getItemInMainHand":
                    return heldItem;
                case "addItem":
                    return addItem(args);
                default:
                    return defaultValue(method.getReturnType());
            }
        }

        private Object handleWorld(Object proxy, Method method, Object[] args) {
            if (method.getName().equals("dropItemNaturally")) {
                if (args != null && args.length > 1 && args[1] instanceof ItemStack item) {
                    dropped.add(item.clone());
                }
                return null;
            }
            return defaultValue(method.getReturnType());
        }

        private HashMap<Integer, ItemStack> addItem(Object[] args) {
            HashMap<Integer, ItemStack> leftover = new HashMap<>();
            if (args == null || args.length == 0 || !(args[0] instanceof ItemStack[] incoming)) {
                return leftover;
            }
            for (int i = 0; i < incoming.length; i++) {
                ItemStack item = incoming[i];
                if (item == null || item.getType().isAir()) {
                    continue;
                }
                if (inventoryItems.size() < 36) {
                    inventoryItems.add(item.clone());
                } else {
                    leftover.put(i, item);
                }
            }
            return leftover;
        }

        private InventoryView createView(Inventory top) {
            return (InventoryView) Proxy.newProxyInstance(
                    InventoryView.class.getClassLoader(),
                    new Class<?>[]{InventoryView.class},
                    (viewProxy, method, args) -> switch (method.getName()) {
                        case "getTopInventory" -> top;
                        case "getBottomInventory" -> inventory;
                        case "getPlayer" -> proxy;
                        case "getInventory" -> {
                            int rawSlot = args != null && args.length > 0 && args[0] instanceof Integer slot
                                    ? slot : -1;
                            yield rawSlot >= 0 && rawSlot < top.getSize() ? top : inventory;
                        }
                        case "convertSlot" -> args != null && args.length > 0 ? args[0] : 0;
                        case "countSlots" -> top.getSize() + 36;
                        case "getType" -> InventoryType.CHEST;
                        case "getTitle", "getOriginalTitle" -> "Time Shop";
                        default -> defaultValue(method.getReturnType());
                    });
        }
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == char.class) {
            return '\0';
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == double.class) {
            return 0d;
        }
        return null;
    }
}

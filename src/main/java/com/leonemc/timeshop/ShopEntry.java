package com.leonemc.timeshop;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

/** One item offer in the Time Shop. All display fields are editable via shop.yml. */
public final class ShopEntry {

    final UUID id;
    final ItemStack baseItem;
    final double price;
    final int amount;
    final String nameOverride;
    final List<String> loreOverride;
    final List<String> priceLoreOverride;
    final int stock;
    final double salePrice;
    final Instant saleStart;
    final Instant saleEnd;
    final Instant availableStart;
    final Instant availableEnd;
    final List<String> buyCommands;

    ShopEntry(UUID id, ItemStack baseItem, double price, int amount, String nameOverride,
              List<String> loreOverride, List<String> priceLoreOverride, int stock,
              double salePrice, Instant saleStart, Instant saleEnd,
              Instant availableStart, Instant availableEnd, List<String> buyCommands) {
        this.id = id;
        this.baseItem = baseItem;
        this.price = price;
        this.amount = amount;
        this.nameOverride = nameOverride;
        this.loreOverride = loreOverride == null ? null : List.copyOf(loreOverride);
        this.priceLoreOverride = priceLoreOverride == null ? null : List.copyOf(priceLoreOverride);
        this.stock = stock;
        this.salePrice = salePrice;
        this.saleStart = saleStart;
        this.saleEnd = saleEnd;
        this.availableStart = availableStart;
        this.availableEnd = availableEnd;
        this.buyCommands = buyCommands == null ? List.of() : List.copyOf(buyCommands);
    }

    static ShopEntry fromItem(TimeShopPlugin plugin, ItemStack held, double price, int amount) {
        ItemStack base = held.clone();
        base.setAmount(1);
        String name = null;
        List<String> lore = new ArrayList<>();
        ItemMeta meta = base.getItemMeta();
        if (meta != null) {
            if (meta.hasDisplayName() && meta.displayName() != null) {
                name = Text.serialize(meta.displayName());
            }
            if (meta.hasLore() && meta.lore() != null) {
                for (Component line : meta.lore()) {
                    lore.add(Text.serialize(line));
                }
            }
        }
        return new ShopEntry(UUID.randomUUID(), base, price, amount, name, lore, null,
                -1, -1.0, null, null, null, null, List.of());
    }

    static ShopEntry fromMap(TimeShopPlugin plugin, Map<?, ?> map) {
        if (map == null) {
            return null;
        }
        double price = parseDouble(map.get("price"));
        int amount = parseInt(map.get("amount"));
        if (!Double.isFinite(price) || price < 0.0 || amount < 1 || amount > 64) {
            return null;
        }

        ItemStack base = null;
        Object encoded = map.get("item");
        if (encoded instanceof String base64 && !base64.isBlank()) {
            try {
                base = ItemStack.deserializeBytes(Base64.getDecoder().decode(base64));
            } catch (Exception exception) {
                base = null;
            }
        }
        if (base == null || base.getType().isAir()) {
            Object materialObject = map.get("material");
            if (materialObject instanceof String materialName) {
                Material material = Material.matchMaterial(materialName);
                if (material != null && material.isItem() && !material.isAir()) {
                    base = new ItemStack(material);
                }
            }
        }
        if (base == null || base.getType().isAir()) {
            return null;
        }
        base.setAmount(1);

        String name = null;
        if (map.containsKey("name") && map.get("name") != null) {
            name = String.valueOf(map.get("name"));
        }
        List<String> lore = map.containsKey("lore") ? stringList(map.get("lore")) : null;
        List<String> priceLore = map.containsKey("price-lore") ? stringList(map.get("price-lore")) : null;
        UUID id = UUID.randomUUID();
        Object idObject = map.get("id");
        if (idObject instanceof String idText && !idText.isBlank()) {
            try {
                id = UUID.fromString(idText);
            } catch (IllegalArgumentException ignored) {
                id = UUID.randomUUID();
            }
        }

        int stock = map.containsKey("stock") ? parseInt(map.get("stock")) : -1;
        if (stock < -1) {
            return null;
        }
        double salePrice = map.containsKey("sale-price") ? parseDouble(map.get("sale-price")) : -1.0;
        if (!Double.isFinite(salePrice) || salePrice < -1.0) {
            return null;
        }
        Instant saleStart;
        Instant saleEnd;
        Instant availableStart;
        Instant availableEnd;
        try {
            saleStart = parseTime(plugin, map.get("sale-start"));
            saleEnd = parseTime(plugin, map.get("sale-end"));
            availableStart = parseTime(plugin, map.get("available-start"));
            availableEnd = parseTime(plugin, map.get("available-end"));
        } catch (IllegalArgumentException exception) {
            plugin.getLogger().warning("Invalid shop time: " + exception.getMessage());
            return null;
        }
        if (!validWindow(saleStart, saleEnd) || !validWindow(availableStart, availableEnd)) {
            return null;
        }
        List<String> buyCommands = map.containsKey("buy-commands")
                ? stringList(map.get("buy-commands")) : List.of();

        return new ShopEntry(id, base, plugin.roundCurrency(price), amount, name, lore, priceLore,
                stock, salePrice < 0.0 ? -1.0 : plugin.roundCurrency(salePrice),
                saleStart, saleEnd, availableStart, availableEnd, buyCommands);
    }

    ShopEntry withStock(int newStock) {
        return new ShopEntry(id, baseItem, price, amount, nameOverride, loreOverride, priceLoreOverride,
                newStock, salePrice, saleStart, saleEnd, availableStart, availableEnd, buyCommands);
    }

    Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id.toString());
        map.put("material", baseItem.getType().name());
        map.put("item", Base64.getEncoder().encodeToString(baseItem.serializeAsBytes()));
        map.put("price", price);
        map.put("amount", amount);
        map.put("stock", stock);
        if (nameOverride != null) {
            map.put("name", nameOverride);
        }
        if (loreOverride != null) {
            map.put("lore", loreOverride);
        }
        if (priceLoreOverride != null) {
            map.put("price-lore", priceLoreOverride);
        }
        if (salePrice >= 0.0) {
            map.put("sale-price", salePrice);
        }
        putTime(map, "sale-start", saleStart);
        putTime(map, "sale-end", saleEnd);
        putTime(map, "available-start", availableStart);
        putTime(map, "available-end", availableEnd);
        if (!buyCommands.isEmpty()) {
            map.put("buy-commands", buyCommands);
        }
        return map;
    }

    ItemStack displayItem(TimeShopPlugin plugin, int number) {
        return displayItem(plugin, number, Instant.now());
    }

    ItemStack displayItem(TimeShopPlugin plugin, int number, Instant now) {
        ItemStack display = baseItem.clone();
        display.setAmount(1);
        ItemMeta meta = display.getItemMeta();
        if (meta == null) {
            return display;
        }

        Map<String, String> placeholders = placeholders(plugin, number, now, effectivePrice(now));
        if (nameOverride != null && !nameOverride.isBlank()) {
            meta.displayName(Text.parse(plugin.applyPlaceholders(nameOverride, placeholders)));
        }

        List<Component> lore = new ArrayList<>();
        if (loreOverride != null) {
            for (String line : loreOverride) {
                if (line != null) {
                    lore.add(Text.parse(plugin.applyPlaceholders(line, placeholders)));
                }
            }
        } else if (meta.hasLore() && meta.lore() != null) {
            lore.addAll(meta.lore());
        }

        List<String> priceLore = priceLoreOverride != null
                ? priceLoreOverride
                : plugin.getConfig().getStringList("shop.price-lore");
        if (priceLore != null) {
            for (String line : priceLore) {
                if (line != null) {
                    lore.add(Text.parse(plugin.applyPlaceholders(line, placeholders)));
                }
            }
        }
        if (saleActive(now)) {
            for (String line : plugin.getConfig().getStringList("shop.sale-lore")) {
                if (line != null && !line.isBlank()) {
                    lore.add(Text.parse(plugin.applyPlaceholders(line, placeholders)));
                }
            }
        }
        if (availableEnd != null) {
            for (String line : plugin.getConfig().getStringList("shop.available-until-lore")) {
                if (line != null && !line.isBlank()) {
                    lore.add(Text.parse(plugin.applyPlaceholders(line, placeholders)));
                }
            }
        }
        if (soldOut()) {
            String soldOutLine = plugin.getConfig().getString("shop.sold-out-lore", "&cSOLD OUT");
            if (soldOutLine != null && !soldOutLine.isBlank()) {
                lore.add(Text.parse(plugin.applyPlaceholders(soldOutLine, placeholders)));
            }
        }
        meta.lore(lore.isEmpty() ? null : lore);

        int displayAmount = Math.min(amount, Math.max(1, display.getMaxStackSize()));
        display.setAmount(Math.max(1, displayAmount));
        display.setItemMeta(meta);
        return display;
    }

    List<ItemStack> deliveries() {
        List<ItemStack> stacks = new ArrayList<>();
        int remaining = Math.max(1, amount);
        int maxStack = Math.max(1, baseItem.getMaxStackSize());
        while (remaining > 0) {
            int count = Math.min(remaining, maxStack);
            ItemStack stack = baseItem.clone();
            stack.setAmount(count);
            stacks.add(stack);
            remaining -= count;
        }
        return stacks;
    }

    boolean isAvailable(Instant now) {
        return (availableStart == null || !now.isBefore(availableStart))
                && (availableEnd == null || now.isBefore(availableEnd));
    }

    boolean saleActive(Instant now) {
        return salePrice >= 0.0
                && (saleStart == null || !now.isBefore(saleStart))
                && (saleEnd == null || now.isBefore(saleEnd));
    }

    double effectivePrice(Instant now) {
        return saleActive(now) ? salePrice : price;
    }

    boolean soldOut() {
        return stock >= 0 && stock < amount;
    }

    String itemName(TimeShopPlugin plugin) {
        return itemName(plugin, 0);
    }

    String itemName(TimeShopPlugin plugin, int number) {
        if (nameOverride != null && !nameOverride.isBlank()) {
            Map<String, String> placeholders = placeholders(plugin, number, Instant.now(),
                    effectivePrice(Instant.now()));
            placeholders.put("item", baseItemName());
            String plain = PlainTextComponentSerializer.plainText()
                    .serialize(Text.parse(plugin.applyPlaceholders(nameOverride, placeholders)));
            if (!plain.isBlank()) {
                return plain;
            }
        }
        return baseItemName();
    }

    List<String> renderedBuyCommands(TimeShopPlugin plugin, Player player, int number,
                                     double pricePaid, double balance, int stockAfter) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("player", player.getName());
        placeholders.put("uuid", player.getUniqueId().toString());
        placeholders.put("world", player.getWorld().getName());
        placeholders.put("item", itemName(plugin, number));
        placeholders.put("amount", Integer.toString(amount));
        placeholders.put("price", plugin.formatBalance(pricePaid));
        placeholders.put("base_price", plugin.formatBalance(price));
        placeholders.put("balance", plugin.formatBalance(balance));
        placeholders.put("number", Integer.toString(number));
        placeholders.put("stock", stockAfter < 0 ? stockText(plugin) : Integer.toString(stockAfter));
        placeholders.put("time_name", plugin.currencyName());

        List<String> rendered = new ArrayList<>();
        for (String command : buyCommands) {
            if (command != null && !command.isBlank()) {
                rendered.add(plugin.applyPlaceholders(command, placeholders));
            }
        }
        return rendered;
    }

    private Map<String, String> placeholders(TimeShopPlugin plugin, int number,
                                             Instant now, double shownPrice) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("price", plugin.formatBalance(shownPrice));
        placeholders.put("base_price", plugin.formatBalance(price));
        placeholders.put("sale_price", salePrice >= 0.0 ? plugin.formatBalance(salePrice) : "");
        placeholders.put("sale", saleActive(now) ? "SALE" : "");
        placeholders.put("sale_ends", saleEnd != null ? plugin.formatShopTime(saleEnd) : "");
        placeholders.put("available_until",
                availableEnd != null ? plugin.formatShopTime(availableEnd) : "");
        placeholders.put("stock", stockText(plugin));
        placeholders.put("sold_out", soldOut()
                ? plugin.getConfig().getString("shop.sold-out-text", "SOLD OUT") : "");
        placeholders.put("amount", Integer.toString(amount));
        placeholders.put("number", Integer.toString(number));
        placeholders.put("item", baseItemName());
        placeholders.put("time_name", plugin.currencyName());
        return placeholders;
    }

    private String stockText(TimeShopPlugin plugin) {
        if (stock < 0) {
            return plugin.getConfig().getString("shop.unlimited-stock-text", "Unlimited");
        }
        return Integer.toString(stock);
    }

    private String baseItemName() {
        ItemMeta meta = baseItem.getItemMeta();
        if (meta != null && meta.hasDisplayName() && meta.displayName() != null) {
            String plain = PlainTextComponentSerializer.plainText().serialize(meta.displayName());
            if (!plain.isBlank()) {
                return plain;
            }
        }
        return prettify(baseItem.getType());
    }

    private static void putTime(Map<String, Object> map, String key, Instant instant) {
        if (instant != null) {
            map.put(key, instant.toString());
        }
    }

    private static Instant parseTime(TimeShopPlugin plugin, Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Number number) {
            return Instant.ofEpochSecond(number.longValue());
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        try {
            return Instant.parse(text);
        } catch (DateTimeParseException ignored) {
        }
        try {
            return OffsetDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return ZonedDateTime.parse(text).toInstant();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDateTime.parse(text, plugin.shopTimeFormatter())
                    .atZone(plugin.shopTimeZone()).toInstant();
        } catch (DateTimeParseException ignored) {
        }
        try {
            return LocalDate.parse(text).atStartOfDay(plugin.shopTimeZone()).toInstant();
        } catch (DateTimeParseException ignored) {
        }
        throw new IllegalArgumentException("invalid time '" + text + "'");
    }

    private static boolean validWindow(Instant start, Instant end) {
        return start == null || end == null || start.isBefore(end);
    }

    private static String prettify(Material material) {
        String[] words = material.name().toLowerCase(Locale.ROOT).split("_");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (word.isEmpty()) {
                continue;
            }
            if (!out.isEmpty()) {
                out.append(' ');
            }
            out.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
        }
        return out.toString();
    }

    private static double parseDouble(Object value) {
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof String text) {
            try {
                return Double.parseDouble(text);
            } catch (NumberFormatException exception) {
                return Double.NaN;
            }
        }
        return Double.NaN;
    }

    private static int parseInt(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value instanceof String text) {
            try {
                return Integer.parseInt(text);
            } catch (NumberFormatException exception) {
                return -1;
            }
        }
        return -1;
    }

    private static List<String> stringList(Object value) {
        List<String> lines = new ArrayList<>();
        if (value instanceof List<?> list) {
            for (Object element : list) {
                if (element != null) {
                    lines.add(String.valueOf(element));
                }
            }
        }
        return lines;
    }
}

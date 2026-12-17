package com.leonemc.timeshop;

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

    ShopEntry(UUID id, ItemStack baseItem, double price, int amount, String nameOverride,
              List<String> loreOverride, List<String> priceLoreOverride) {
        this.id = id;
        this.baseItem = baseItem;
        this.price = price;
        this.amount = amount;
        this.nameOverride = nameOverride;
        this.loreOverride = loreOverride == null ? null : List.copyOf(loreOverride);
        this.priceLoreOverride = priceLoreOverride == null ? null : List.copyOf(priceLoreOverride);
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
        return new ShopEntry(UUID.randomUUID(), base, price, amount, name, lore, null);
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
        return new ShopEntry(id, base, plugin.roundCurrency(price), amount, name, lore, priceLore);
    }

    Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", id.toString());
        map.put("material", baseItem.getType().name());
        map.put("item", Base64.getEncoder().encodeToString(baseItem.serializeAsBytes()));
        map.put("price", price);
        map.put("amount", amount);
        if (nameOverride != null) {
            map.put("name", nameOverride);
        }
        if (loreOverride != null) {
            map.put("lore", loreOverride);
        }
        if (priceLoreOverride != null) {
            map.put("price-lore", priceLoreOverride);
        }
        return map;
    }

    ItemStack displayItem(TimeShopPlugin plugin, int number) {
        ItemStack display = baseItem.clone();
        display.setAmount(1);
        ItemMeta meta = display.getItemMeta();
        if (meta == null) {
            return display;
        }

        Map<String, String> placeholders = placeholders(plugin, number);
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

    String itemName(TimeShopPlugin plugin) {
        return itemName(plugin, 0);
    }

    String itemName(TimeShopPlugin plugin, int number) {
        if (nameOverride != null && !nameOverride.isBlank()) {
            Map<String, String> placeholders = new LinkedHashMap<>();
            placeholders.put("price", plugin.formatBalance(price));
            placeholders.put("amount", Integer.toString(amount));
            placeholders.put("number", number > 0 ? Integer.toString(number) : "");
            placeholders.put("item", baseItemName());
            placeholders.put("time_name", plugin.currencyName());
            String plain = PlainTextComponentSerializer.plainText()
                    .serialize(Text.parse(plugin.applyPlaceholders(nameOverride, placeholders)));
            if (!plain.isBlank()) {
                return plain;
            }
        }
        return baseItemName();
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

    private Map<String, String> placeholders(TimeShopPlugin plugin, int number) {
        Map<String, String> placeholders = new LinkedHashMap<>();
        placeholders.put("price", plugin.formatBalance(price));
        placeholders.put("amount", Integer.toString(amount));
        placeholders.put("number", Integer.toString(number));
        placeholders.put("item", itemName(plugin, number));
        placeholders.put("time_name", plugin.currencyName());
        return placeholders;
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

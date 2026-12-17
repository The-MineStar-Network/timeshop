package com.leonemc.timeshop;

import java.util.Map;
import java.util.UUID;

import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;

/** Identifies the read-only Time Shop GUI and maps slots to shop entry indexes. */
public final class ShopInventoryHolder implements InventoryHolder {

    private Inventory inventory;
    private Map<Integer, UUID> slotToEntryId = Map.of();

    void setInventory(Inventory inventory) {
        this.inventory = inventory;
    }

    void setSlotToEntryIds(Map<Integer, UUID> slotToEntryId) {
        this.slotToEntryId = Map.copyOf(slotToEntryId);
    }

    public UUID getEntryId(int slot) {
        return slotToEntryId.get(slot);
    }

    @Override
    public Inventory getInventory() {
        return inventory;
    }
}

package com.leonemc.timeshop;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Tracks player activity to decide when a player counts as AFK. */
public final class AfkManager {

    private final TimeShopPlugin plugin;
    private final Map<UUID, Long> lastActivity = new ConcurrentHashMap<>();

    public AfkManager(TimeShopPlugin plugin) {
        this.plugin = plugin;
    }

    public void markActive(UUID playerId) {
        lastActivity.put(playerId, System.currentTimeMillis());
    }

    /** Records an explicit timestamp; used by tests. */
    void recordActivity(UUID playerId, long timestampMillis) {
        lastActivity.put(playerId, timestampMillis);
    }

    public void remove(UUID playerId) {
        lastActivity.remove(playerId);
    }

    public void clear() {
        lastActivity.clear();
    }

    public boolean isAfk(UUID playerId, long nowMillis) {
        long thresholdSeconds = plugin.getConfig().getLong("earning.afk-after-seconds", 300);
        if (thresholdSeconds <= 0) {
            return false;
        }
        Long last = lastActivity.get(playerId);
        if (last == null) {
            return false;
        }
        return nowMillis - last >= thresholdSeconds * 1000L;
    }

    public boolean isAfk(UUID playerId) {
        return isAfk(playerId, System.currentTimeMillis());
    }
}

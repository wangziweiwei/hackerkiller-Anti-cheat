package ac.grim.grimac.manager;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.api.event.events.GrimJoinEvent;
import ac.grim.grimac.api.event.events.GrimQuitEvent;
import ac.grim.grimac.manager.init.start.StartableInitable;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;

import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Online player numbering for the {@code /rp <number>} player report system.
 *
 * <p>Every online player is assigned a compact natural number: with N players online the
 * numbers are exactly {@code 1..N}. Numbers are assigned on join (smallest free number) and
 * released on quit, so existing players keep their number for the whole session while new
 * players fill gaps left by leavers. Joining players are told their own number in chat.
 *
 * <p>The join/quit hooks come from Grim's own join/quit event channels. Players that are not
 * tracked by Grim (exempt, disabled checks, Bedrock, etc.) are still numbered: the lookup
 * {@link #syncWithOnline()} reconciles the numbering with the platform's online player list
 * whenever the report command runs.
 */
public class PlayerNumberManager implements StartableInitable {

    private final Map<UUID, Integer> numberByPlayer = new ConcurrentHashMap<>();
    private final Map<Integer, UUID> playerByNumber = new ConcurrentHashMap<>();
    private final Map<UUID, String> nameByPlayer = new ConcurrentHashMap<>();

    @Override
    public void start() {
        GrimAPI.INSTANCE.getEventBus().get(GrimJoinEvent.class)
                .onJoin(GrimAPI.INSTANCE.getGrimPlugin(), user -> onJoin(user.getUniqueId(), user.getName()));
        GrimAPI.INSTANCE.getEventBus().get(GrimQuitEvent.class)
                .onQuit(GrimAPI.INSTANCE.getGrimPlugin(), user -> release(user.getUniqueId()));

        // Players already online (reload / late start) get a number without a join message.
        for (PlatformPlayer player : GrimAPI.INSTANCE.getPlatformPlayerFactory().getOnlinePlayers()) {
            assign(player.getUniqueId(), player.getName());
        }
    }

    private void onJoin(UUID uuid, String name) {
        final int number = assign(uuid, name);

        if (!GrimAPI.INSTANCE.getConfigManager().getConfig().getBooleanElse("report.announce-number", true)) {
            return;
        }

        // The login packet is sent before the platform marks the player as joined; wait one
        // second so the chat message is delivered after the player is fully in the game.
        GrimAPI.INSTANCE.getScheduler().getGlobalRegionScheduler().runDelayed(
                GrimAPI.INSTANCE.getGrimPlugin(), () -> {
                    PlatformPlayer platformPlayer = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(uuid);
                    if (platformPlayer == null || !platformPlayer.isOnline()) return;

                    String raw = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse(
                            "report-number",
                            "%prefix% &fYour report number is &b#%number%&f. Use &b/rp %number% &fto report.");
                    raw = raw.replace("%number%", String.valueOf(number));
                    raw = Objects.requireNonNullElse(MessageUtil.replacePlaceholders(platformPlayer, raw), raw);
                    platformPlayer.sendMessage(MessageUtil.miniMessage(raw));
                }, 20L);
    }

    /**
     * Returns the player's number, assigning the smallest free natural number if needed.
     */
    public synchronized int assign(UUID uuid, String name) {
        Integer existing = numberByPlayer.get(uuid);
        if (existing != null) {
            if (name != null) nameByPlayer.put(uuid, name);
            return existing;
        }

        int number = 1;
        while (playerByNumber.containsKey(number)) number++;
        numberByPlayer.put(uuid, number);
        playerByNumber.put(number, uuid);
        if (name != null) nameByPlayer.put(uuid, name);
        return number;
    }

    /**
     * Releases the player's number so a later joiner can take it.
     */
    public synchronized void release(UUID uuid) {
        Integer number = numberByPlayer.remove(uuid);
        nameByPlayer.remove(uuid);
        if (number != null) playerByNumber.remove(number, uuid);
    }

    public Integer getNumber(UUID uuid) {
        return numberByPlayer.get(uuid);
    }

    public UUID getPlayer(int number) {
        return playerByNumber.get(number);
    }

    /**
     * Reconciles the numbering with the platform's online player list: releases numbers of
     * players that are gone and assigns numbers to online players Grim does not track.
     */
    public synchronized void syncWithOnline() {
        Map<UUID, String> online = new ConcurrentHashMap<>();
        for (PlatformPlayer player : GrimAPI.INSTANCE.getPlatformPlayerFactory().getOnlinePlayers()) {
            if (player == null || player.getUniqueId() == null) continue;
            online.put(player.getUniqueId(), player.getName());
        }

        for (UUID uuid : numberByPlayer.keySet().toArray(new UUID[0])) {
            if (!online.containsKey(uuid)) release(uuid);
        }
        for (Map.Entry<UUID, String> entry : online.entrySet()) {
            assign(entry.getKey(), entry.getValue());
        }
    }

    /**
     * Sorted snapshot of {@code number -> player name} for all numbered online players.
     */
    public synchronized Map<Integer, String> snapshot() {
        Map<Integer, String> out = new TreeMap<>();
        for (Map.Entry<Integer, UUID> entry : playerByNumber.entrySet()) {
            UUID uuid = entry.getValue();
            PlatformPlayer platformPlayer = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(uuid);
            String name = platformPlayer != null && platformPlayer.getName() != null
                    ? platformPlayer.getName()
                    : nameByPlayer.getOrDefault(uuid, uuid.toString());
            out.put(entry.getKey(), name);
        }
        return out;
    }
}

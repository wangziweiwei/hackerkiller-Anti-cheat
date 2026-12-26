package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

/**
 * Detects LiquidBounce 0.43.1's SilentHotbar item-slot round trip.
 *
 * <p>LiquidBounce selects the hotbar slot holding the item a module needs (a block,
 * a wind charge, a pearl, a tool), performs one action with it and silently restores
 * the player's real slot on the next tick. The server sees:
 * {@code HELD_ITEM_CHANGE(A -> B)} -> {@code USE_ITEM / USE_ITEM_ON / dig} ->
 * {@code HELD_ITEM_CHANGE(B -> A)} roughly 50-120 ms later, while the player's
 * client-side hand never visibly changed.
 *
 * <p>{@link HeldSlotRoundTripCycle} only catches pairs inside 15 ms (same-tick
 * swap-away-and-back), and {@link HeldSlotBurstCycle} requires three switches in
 * 200 ms. The one-tick silent restore sits exactly in the gap between them.
 *
 * <p>A human switching to a block slot, placing once and scrolling back needs two
 * wheel notches and a click, practically never inside 120 ms, and not three times
 * in a row with the same origin slot. The check requires the action to happen while
 * the temporary slot is selected and the return to the exact origin slot inside
 * {@code max-gap-ms}; cycles in the {@code min-gap-ms..max-gap-ms} window are counted
 * separately from the same-tick case handled by the two existing checks.
 */
@CheckData(name = "SilentHotbarCycle", stableKey = "grim.hardened.silent_hotbar_cycle", description = "Hotbar switched to an item slot for one action and silently restored within a tick (LiquidBounce SilentHotbar)", setback = 6, decay = 0.15)
public class SilentHotbarCycle extends Check implements PacketReceiveListener {

    private long minGapMs = 15;
    private long maxGapMs = 120;
    private int minCycles = 3;
    private long evalWindowMs = 6000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private int currentSlot = -1;
    private int pendingOrigin = -1;
    private int pendingTemp = -1;
    private long pendingAt;
    private boolean pendingAction;

    private int cycles;
    private long evalStart;
    private long lastFlag;

    public SilentHotbarCycle(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            clearPending();
            return;
        }

        if (pendingOrigin != -1 && now - pendingAt > maxGapMs) {
            clearPending();
        }

        PacketTypeCommon type = event.getPacketType();

        if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            int slot = new WrapperPlayClientHeldItemChange(event).getSlot();
            if (slot < 0 || slot > 8) {
                clearPending();
                currentSlot = -1;
                return;
            }

            if (pendingOrigin != -1 && slot == pendingOrigin && pendingAction) {
                long span = now - pendingAt;
                if (span >= minGapMs && span <= maxGapMs) {
                    int origin = pendingOrigin;
                    int temp = pendingTemp;
                    clearPending();
                    currentSlot = slot;

                    if (evalStart == 0L || now - evalStart > evalWindowMs) {
                        evalStart = now;
                        cycles = 0;
                    }
                    cycles++;
                    if (cycles >= minCycles && now - lastFlag >= flagCooldownMs) {
                        lastFlag = now;
                        cycles = 0;
                        evalStart = 0L;
                        flagWithSetback("slot " + origin + " -> " + temp + " -> " + slot + " " + span + "ms");
                    }
                    return;
                }
            }

            clearPending();
            if (currentSlot != -1 && slot != currentSlot) {
                pendingOrigin = currentSlot;
                pendingTemp = slot;
                pendingAt = now;
                pendingAction = false;
            }
            currentSlot = slot;
            return;
        }

        if (pendingOrigin != -1 && isActionPacket(type, event)) {
            pendingAction = true;
        }
    }

    private static boolean isActionPacket(PacketTypeCommon type, PacketReceiveEvent event) {
        if (type == PacketType.Play.Client.USE_ITEM
                || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            return true;
        }
        if (type == PacketType.Play.Client.PLAYER_DIGGING) {
            DiggingAction action = new WrapperPlayClientPlayerDigging(event).getAction();
            return action == DiggingAction.START_DIGGING
                    || action == DiggingAction.FINISHED_DIGGING
                    || action == DiggingAction.CANCELLED_DIGGING;
        }
        return false;
    }

    private void clearPending() {
        pendingOrigin = -1;
        pendingTemp = -1;
        pendingAction = false;
    }

    @Override
    public void onReload(ConfigManager config) {
        minGapMs = config.getIntElse(getConfigName() + ".min-gap-ms", 15);
        maxGapMs = config.getIntElse(getConfigName() + ".max-gap-ms", 120);
        minCycles = config.getIntElse(getConfigName() + ".min-cycles", 3);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 6000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

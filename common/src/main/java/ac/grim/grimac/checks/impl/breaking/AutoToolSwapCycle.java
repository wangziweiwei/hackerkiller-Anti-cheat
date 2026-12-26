package ac.grim.grimac.checks.impl.breaking;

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
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientHeldItemChange;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

/**
 * Detects automatic tool selection at block-break time: the client switches to
 * a hotbar tool in the very same millisecond it starts digging and switches back
 * to the previous slot immediately after the block finishes.
 *
 * <p>Two independent clients use this exact loop:
 * <ul>
 *   <li>Sigma-Modern {@code AutoTool} (also driven from the patched
 *       {@code MultiPlayerGameMode.startDestroyBlock/continueDestroyBlock}):
 *       selects the fastest hotbar tool via {@code syncCarriedItem()} before the
 *       START packet and restores the saved slot two ticks after mining stops;</li>
 *   <li>NeoRaven {@code BedAura2}'s {@code Auto tool} option: sends
 *       {@code C09(tool)} immediately before {@code START_DESTROY_BLOCK} and
 *       {@code C09(origin)} once the block update arrives after its packet
 *       {@code STOP}.</li>
 * </ul>
 *
 * <p>On the wire the signature is a {@code HELD_ITEM_CHANGE} followed by
 * {@code START_DIGGING} within {@code swap-window-ms} (well inside one tick),
 * then a later {@code HELD_ITEM_CHANGE} returning to the original slot within
 * {@code revert-window-ms} of the matching {@code FINISHED_DIGGING}. A human
 * switching tools before mining has tens to hundreds of milliseconds between
 * the slot key and the click, and does not restore the origin slot inside the
 * same tick as every block break; requiring several complete cycles removes the
 * remaining coincidences. Creative, spectator, teleport, 1.17 duplicate and
 * vehicle states reset the pending cycle.
 */
@CheckData(name = "AutoToolSwapCycle", stableKey = "grim.hardened.auto_tool_swap_cycle", description = "Tool slot switched in the same tick as dig start and restored right after the break (AutoTool)", setback = 6, decay = 0.15)
public class AutoToolSwapCycle extends Check implements PacketReceiveListener {

    private long swapWindowMs = 20;
    private long revertWindowMs = 250;
    private int minCycles = 3;
    private long evalWindowMs = 6000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;
    private long pendingTimeoutMs = 3000;

    private int currentSlot;
    private int previousSlotForChange;
    private long lastChangeAt;

    private boolean pending;
    private int pendingOrigin;
    private Vector3i pendingPos;
    private long pendingAt;
    private long pendingFinishAt;

    private long evalStart;
    private int cycles;
    private long lastFlag;

    public AutoToolSwapCycle(GrimPlayer player) {
        super(player);
    }

    private void resetPending() {
        pending = false;
        pendingFinishAt = 0L;
        pendingPos = null;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (type != PacketType.Play.Client.HELD_ITEM_CHANGE
                && type != PacketType.Play.Client.PLAYER_DIGGING) {
            return;
        }

        long now = System.currentTimeMillis();

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()
                || now - player.joinTime < joinGraceMs) {
            resetPending();
            return;
        }

        if (pending && now - pendingAt > pendingTimeoutMs) {
            resetPending();
        }

        if (type == PacketType.Play.Client.HELD_ITEM_CHANGE) {
            int slot = new WrapperPlayClientHeldItemChange(event).getSlot();
            if (slot < 0 || slot > 8) {
                return;
            }

            if (pending && slot == pendingOrigin && pendingFinishAt > 0L
                    && now - pendingFinishAt <= revertWindowMs) {
                resetPending();

                if (evalStart == 0L || now - evalStart > evalWindowMs) {
                    evalStart = now;
                    cycles = 0;
                }

                cycles++;

                if (cycles >= minCycles && now - lastFlag >= flagCooldownMs) {
                    if (flagWithSetback("cycles=" + cycles + "/" + evalWindowMs + "ms")) {
                        lastFlag = now;
                        cycles = 0;
                        evalStart = 0L;
                    }
                }
            }

            previousSlotForChange = currentSlot;
            currentSlot = slot;
            lastChangeAt = now;
            return;
        }

        WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
        DiggingAction action = dig.getAction();
        Vector3i pos = dig.getBlockPosition();

        if (action == DiggingAction.START_DIGGING) {
            if (previousSlotForChange >= 0 && currentSlot != previousSlotForChange
                    && now - lastChangeAt <= swapWindowMs) {
                pending = true;
                pendingOrigin = previousSlotForChange;
                pendingPos = pos;
                pendingAt = now;
                pendingFinishAt = 0L;
            }
            return;
        }

        if (!pending || pendingPos == null || !pendingPos.equals(pos)) {
            return;
        }

        if (action == DiggingAction.FINISHED_DIGGING) {
            pendingFinishAt = now;
        } else if (action == DiggingAction.CANCELLED_DIGGING) {
            resetPending();
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        String path = getConfigName() + ".";
        swapWindowMs = config.getIntElse(path + "swap-window-ms", 20);
        revertWindowMs = config.getIntElse(path + "revert-window-ms", 250);
        minCycles = config.getIntElse(path + "min-cycles", 3);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 6000);
        flagCooldownMs = config.getIntElse(path + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
        pendingTimeoutMs = config.getIntElse(path + "pending-timeout-ms", 3000);
    }
}

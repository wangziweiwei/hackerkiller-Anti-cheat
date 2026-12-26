package ac.grim.grimac.checks.impl.breaking;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockBreakListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockBreak;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;

/**
 * Detects the "packet mine" break sequence where a client sends
 * {@code START_DESTROY_BLOCK} and {@code STOP_DESTROY_BLOCK} for the same block
 * back to back inside a single tick, instead of holding the dig open until the
 * block's hardness is consumed.
 *
 * <p>NeoRaven b2.6 {@code BedAura2} (ported from Moon 4.1.1 {@code BedBreaker})
 * drives block breaking itself instead of vanilla's controller: it picks a bed,
 * optionally digs out the block covering it, then sends {@code START} + swing +
 * {@code STOP} in the same tick, accumulating hardness locally and re-sending
 * the identical {@code START + STOP} pair every ten ticks until the server's
 * block update arrives. The same pair is also the primitive used by other
 * packet-mine modules (Velocity/AutoMine style) that finish a block in one
 * burst.
 *
 * <p>A vanilla client can send {@code START + STOP} in one tick only for a block
 * that breaks instantly with the held item (grass, torches, shears on leaves...).
 * For any non-instant block the client must keep the dig open for at least a
 * tick; the server never observes a same-tick finish. This check counts
 * same-tick {@code START -> FINISHED} pairs for non-instant blocks and flags
 * once {@code min-pairs} pairs land inside the evaluation window (a re-sent pair
 * for one block, or several beds broken in quick succession). Creative,
 * spectator, teleport, 1.17 duplicate and vehicle states reset the state.
 */
@CheckData(name = "DigPairEcho", stableKey = "grim.hardened.dig_pair_echo", description = "START+FINISHED dig pair inside one tick for a non-instant block (packet mine)", setback = 8, decay = 0.15)
public class DigPairEcho extends Check implements BlockBreakListener {

    private long pairGapMs = 40;
    private int minPairs = 2;
    private long evalWindowMs = 5000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 4000;

    private Vector3i startPos;
    private long startAt;
    private boolean startInstant;

    private long evalStart;
    private int pairs;
    private long lastFlag;

    public DigPairEcho(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onBlockBreak(BlockBreak blockBreak) {
        long now = System.currentTimeMillis();

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()
                || now - player.joinTime < joinGraceMs) {
            startPos = null;
            return;
        }

        DiggingAction action = blockBreak.action;

        if (action == DiggingAction.START_DIGGING) {
            startPos = blockBreak.position;
            startAt = now;
            startInstant = blockBreak.getMiningStart().isInstant();
            return;
        }

        if (action == DiggingAction.CANCELLED_DIGGING) {
            if (startPos != null && startPos.equals(blockBreak.position)) {
                startPos = null;
            }
            return;
        }

        if (action != DiggingAction.FINISHED_DIGGING) {
            return;
        }

        if (startPos == null || !startPos.equals(blockBreak.position)) {
            return;
        }

        long gap = now - startAt;
        boolean instant = startInstant || blockBreak.getMiningStart().isInstant();
        startPos = null;

        if (instant || gap > pairGapMs) {
            return;
        }

        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            pairs = 0;
        }

        pairs++;

        if (pairs >= minPairs && now - lastFlag >= flagCooldownMs) {
            if (flagWithSetback("start-finish=" + gap + "ms, pairs=" + pairs + "/" + evalWindowMs + "ms")) {
                lastFlag = now;
                pairs = 0;
                evalStart = 0L;
            }
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        String path = getConfigName() + ".";
        pairGapMs = config.getIntElse(path + "pair-gap-ms", 40);
        minPairs = config.getIntElse(path + "min-pairs", 2);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 5000);
        flagCooldownMs = config.getIntElse(path + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 4000);
    }
}

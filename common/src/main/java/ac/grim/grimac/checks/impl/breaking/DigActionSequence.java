package ac.grim.grimac.checks.impl.breaking;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.DiggingAction;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;

/**
 * Detects illegal block-digging action sequences that never exist in a vanilla
 * client. This covers the "fake dig" family used by several public clients to
 * disturb Grim's dig acknowledgement state:
 *
 * <ul>
 *   <li>MoonLight {@code NoWeb}/{@code NoFluid} (GrimAC mode): sends
 *       {@code ABORT_DESTROY_BLOCK} + {@code STOP_DESTROY_BLOCK} for every web /
 *       liquid block around the player without ever sending
 *       {@code START_DESTROY_BLOCK};</li>
 *   <li>Alien {@code FastWeb} (Grim), {@code Velocity} (Grim/Wall) and
 *       {@code AutoMine} (Grim): sends {@code STOP_DESTROY_BLOCK} (or an abort
 *       on a block 500 blocks above) for blocks that were never started;</li>
 *   <li>MoonLight {@code Disabler: Speed Mine}: sends {@code STOP_DESTROY_BLOCK}
 *       followed immediately by {@code ABORT_DESTROY_BLOCK} for the same block;</li>
 *   <li>Alien {@code PacketMine} (Grim): sends {@code START -> STOP -> START ->
 *       ABORT} (or {@code START -> ABORT -> STOP -> START -> STOP}) all inside
 *       one tick, restarting a block that was just finished.</li>
 * </ul>
 *
 * <p>Vanilla guarantees: a block must receive START before CANCELLED/FINISHED,
 * a finished block cannot be restarted within the same tick, and a cancelled
 * dig cannot be finished without a fresh START. {@link NoWebSequenceAbuse} only
 * recognizes START-ABORT-FINISH with an initial START and
 * {@link ac.grim.grimac.checks.impl.badpackets.VelocityDigExempt} requires a
 * zero-displacement position packet beforehand, so these sequences slip past
 * both. Creative/spectator are exempt (instant breaks are client-predicted),
 * teleports / 1.17 duplicates / vehicles reset state, and a join grace applies.
 */
@CheckData(name = "DigActionSequence", stableKey = "grim.hardened.dig_action_sequence", description = "Dig actions without matching start or impossible same-tick dig sequences", setback = 8, decay = 0.15)
public class DigActionSequence extends Check implements PacketReceiveListener {

    private long maxStartAgeMs = 30000;
    private long sequenceWindowMs = 100;
    private int minBuffer = 2;
    private long bufferWindowMs = 8000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private boolean active;
    private Vector3i activePos;
    private long activeStartAt;
    private boolean cancelled;
    private long cancelledAt;

    private Vector3i lastEndPos;
    private long lastEndAt;
    private boolean lastEndWasFinish;

    private int buffer;
    private long bufferStart;
    private long lastFlagAt;

    public DigActionSequence(GrimPlayer player) {
        super(player);
    }

    private void clearState() {
        active = false;
        activePos = null;
        cancelled = false;
        lastEndPos = null;
        buffer = 0;
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()) {
            clearState();
            return;
        }

        if (event.getPacketType() != PacketType.Play.Client.PLAYER_DIGGING) {
            return;
        }
        if (now - player.joinTime < joinGraceMs) {
            return;
        }

        WrapperPlayClientPlayerDigging dig = new WrapperPlayClientPlayerDigging(event);
        DiggingAction action = dig.getAction();
        Vector3i pos = dig.getBlockPosition();

        if (action == DiggingAction.START_DIGGING) {
            if (lastEndPos != null && lastEndPos.equals(pos) && lastEndWasFinish
                    && now - lastEndAt <= sequenceWindowMs) {
                violation("restart-after-finish " + (now - lastEndAt) + "ms", now);
            }
            if (!active || activePos == null || !activePos.equals(pos)) {
                active = true;
                activePos = pos;
                activeStartAt = now;
                cancelled = false;
            }
            lastEndPos = null;
            return;
        }

        if (action == DiggingAction.CANCELLED_DIGGING) {
            boolean hasStart = active && activePos != null && activePos.equals(pos)
                    && now - activeStartAt <= maxStartAgeMs;
            if (!hasStart) {
                violation("abort-without-start", now);
            } else {
                active = false;
                cancelled = true;
                cancelledAt = now;
            }
            lastEndPos = pos;
            lastEndAt = now;
            lastEndWasFinish = false;
            return;
        }

        if (action == DiggingAction.FINISHED_DIGGING) {
            boolean hasStart = active && activePos != null && activePos.equals(pos)
                    && now - activeStartAt <= maxStartAgeMs;
            if (!hasStart) {
                violation("finish-without-start", now);
            } else {
                if (cancelled && now - cancelledAt <= sequenceWindowMs) {
                    violation("finish-after-abort " + (now - cancelledAt) + "ms", now);
                }
                active = false;
                cancelled = false;
            }
            lastEndPos = pos;
            lastEndAt = now;
            lastEndWasFinish = true;
        }
    }

    private void violation(String reason, long now) {
        if (bufferStart == 0L || now - bufferStart > bufferWindowMs) {
            bufferStart = now;
            buffer = 0;
        }
        buffer++;
        if (buffer < minBuffer) {
            return;
        }
        if (now - lastFlagAt < flagCooldownMs) {
            return;
        }
        buffer = 0;
        bufferStart = now;
        lastFlagAt = now;
        flagWithSetback(reason);
    }

    @Override
    public void onReload(ConfigManager config) {
        String prefix = getConfigName() + ".";
        maxStartAgeMs = config.getIntElse(prefix + "max-start-age-ms", 30000);
        sequenceWindowMs = config.getIntElse(prefix + "sequence-window-ms", 100);
        minBuffer = config.getIntElse(prefix + "min-buffer", 2);
        bufferWindowMs = config.getIntElse(prefix + "buffer-window-ms", 8000);
        flagCooldownMs = config.getIntElse(prefix + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(prefix + "join-grace-ms", 5000);
    }
}

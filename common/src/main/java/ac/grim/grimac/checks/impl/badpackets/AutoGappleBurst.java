package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects a long movement silence followed by a single TCP burst of bare
 * (position-less) flying packets - the signature of BetterMyau's {@code AutoGapple}.
 *
 * <p>AutoGapple freezes the player locally for {@code c03-packets} (32-40) ticks,
 * cancelling every outbound C03, then flushes them all in one shot via
 * {@code sendPacketNoEvent}: {@code C09(gapple) -> C08(use) -> C05(look) ->
 * C03(onGround) x31 -> C09(serverSlot) -> C08(sword)}. The server therefore sees
 * roughly 1.5 seconds with no movement packet at all, followed by 30+ flying
 * packets inside a few milliseconds, almost none of which carry a position.
 *
 * <p>A vanilla 1.8 client emits exactly one flying packet per tick, even while
 * standing still, so a >=600 ms gap cannot occur without a blink/lag module; and
 * a genuine catch-up after a network stall carries a position packet in almost
 * every flying packet. Requiring BOTH the long silence and a large burst of
 * position-less packets keeps latency spikes and packet-loss recovery well clear
 * of the threshold. Existing checks do not cover this: {@link FlyingPacketBurst}
 * ignores bare C03, {@link BadPacketsE} needs twenty consecutive bare packets with
 * no position-bearing one anywhere near, and {@link PacketBufferFlush} looks for a
 * repeated pause/burst cycle rather than a single freeze-and-flush.
 */
@CheckData(name = "AutoGappleBurst", stableKey = "grim.hardened.auto_gapple_burst", description = "Long movement silence then a burst of bare flying packets (AutoGapple)", setback = 6, decay = 0.15)
public class AutoGappleBurst extends Check implements PacketReceiveListener {

    private long minSilenceMs = 600;
    private long burstWindowMs = 100;
    private int minBurst = 12;
    private int maxPositionPackets = 2;

    private long lastMovementAt;
    private long burstStart;
    private int burstCount;
    private int positionCount;
    private boolean burstActive;

    public AutoGappleBurst(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        PacketTypeCommon type = event.getPacketType();
        if (!WrapperPlayClientPlayerFlying.isFlying(type)) return;

        if (player.packetStateData.lastPacketWasTeleport) {
            resetBurst();
            lastMovementAt = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        boolean hasPosition = type == PacketType.Play.Client.PLAYER_POSITION
                || type == PacketType.Play.Client.PLAYER_POSITION_AND_ROTATION;

        if (lastMovementAt > 0L && now - lastMovementAt >= minSilenceMs) {
            // Silence ended: open a burst window starting with this packet.
            burstActive = true;
            burstStart = now;
            burstCount = 0;
            positionCount = 0;
        }
        lastMovementAt = now;

        if (!burstActive) {
            reward();
            return;
        }

        // The flush must be a single tight cluster; slow packets are ordinary ticks.
        if (now - burstStart > burstWindowMs) {
            resetBurst();
            reward();
            return;
        }

        burstCount++;
        if (hasPosition) {
            positionCount++;
        }

        if (burstCount >= minBurst) {
            if (positionCount <= maxPositionPackets) {
                if (flagWithSetback("silence>=" + minSilenceMs + "ms burst=" + burstCount
                        + " positional=" + positionCount + "/" + burstWindowMs + "ms")) {
                    resetBurst();
                    lastMovementAt = 0L;
                }
            } else {
                // A catch-up burst full of real positions is legitimate latency recovery.
                resetBurst();
            }
        }
    }

    private void resetBurst() {
        burstActive = false;
        burstStart = 0L;
        burstCount = 0;
        positionCount = 0;
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        minSilenceMs = config.getIntElse(path + "min-silence-ms", 600);
        burstWindowMs = config.getIntElse(path + "burst-window-ms", 100);
        minBurst = config.getIntElse(path + "min-burst", 12);
        maxPositionPackets = config.getIntElse(path + "max-position-packets", 2);
    }
}

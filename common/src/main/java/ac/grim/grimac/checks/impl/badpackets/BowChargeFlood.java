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
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerDigging;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects the "scientifically sent bow packet" charge forgery demonstrated in the
 * NekoBanka / Spitter bow-packet tutorials and used by 1.8.9 PVP clients such as
 * SilenceFix: flooding bare {@code C03PacketPlayer} movement packets (no position,
 * no rotation) right before {@code C07PacketPlayerDigging(RELEASE_USE_ITEM)} so
 * that the server's {@code itemInUseDuration} reaches the value of a full 20-tick
 * charge in a fraction of a second.
 *
 * <p>{@link FastBowPackets} only counts rotation-bearing flying packets (the old
 * 20x {@code C05PacketPlayerLook} trick). Clients that instead pad with bare
 * {@code C03} packets - or mix bare and look packets - never reach that check's
 * rotation count. On a real Java client, whether 1.8 or 1.20+, at most one
 * movement packet is written per tick, so a full charge takes at least one second;
 * a dozen movement packets inside 100 ms cannot be produced by a mouse or keyboard.
 *
 * <p>Requiring both a total packet threshold and a minimum number of bare (no
 * position and no rotation) packets keeps this complementary to
 * {@link FastBowPackets} instead of duplicating pure look floods. Teleport
 * responses, the join grace period and vehicles are excluded.
 */
@CheckData(name = "BowChargeFlood", stableKey = "grim.hardened.bow_charge_flood", description = "Bare C03 movement flood to fake bow charge time before RELEASE_USE_ITEM", setback = 6, decay = 0.15)
public class BowChargeFlood extends Check implements PacketReceiveListener {

    private int maxPackets = 12;
    private int minBare = 6;
    private long windowMs = 100;
    private long joinGraceMs = 5000;

    private long windowStart;
    private int packets;
    private int bare;

    public BowChargeFlood(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();
        PacketTypeCommon type = event.getPacketType();

        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null
                || now - player.joinTime < joinGraceMs) {
            windowStart = 0L;
            packets = 0;
            bare = 0;
            return;
        }

        if (windowStart != 0L && now - windowStart >= windowMs) {
            windowStart = 0L;
            packets = 0;
            bare = 0;
        }

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            // Position-bearing packets are normal movement; only zero-position
            // packets can serve as "empty" charge padding.
            if (!flying.hasPositionChanged()) {
                if (windowStart == 0L) windowStart = now;
                packets++;
                if (!flying.hasRotationChanged()) bare++;
            }
            return;
        }

        if (type != PacketType.Play.Client.PLAYER_DIGGING) {
            return;
        }

        WrapperPlayClientPlayerDigging digging = new WrapperPlayClientPlayerDigging(event);
        if (digging.getAction() != DiggingAction.RELEASE_USE_ITEM) {
            return;
        }

        boolean inWindow = windowStart != 0L && now - windowStart < windowMs;
        if (inWindow && packets >= maxPackets && bare >= minBare) {
            if (flagWithSetback("packets=" + packets + " bare=" + bare + "/" + windowMs + "ms")
                    && shouldModifyPackets()) {
                event.setCancelled(true);
                player.onPacketCancel();
            }
        } else {
            reward();
        }
        windowStart = 0L;
        packets = 0;
        bare = 0;
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        maxPackets = config.getIntElse(path + "max-packets", 12);
        minBare = config.getIntElse(path + "min-bare", 6);
        windowMs = config.getIntElse(path + "window-ms", 100);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

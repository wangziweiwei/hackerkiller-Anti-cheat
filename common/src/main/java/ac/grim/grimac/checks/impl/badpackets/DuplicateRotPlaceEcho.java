package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects the duplicate-rotation placement echo used by SilenceFix's
 * {@code Disabler.GrimDuplicateRotPlace} and {@code SilenceTelly.DuplicateRotPlace}
 * (the "布吉岛" 1.20.1 Forge client configuration bundle).
 *
 * <p>Grim's stock {@code DuplicateRotPlace} compares the yaw delta of consecutive
 * block placements. To break that chain, the disabler emits two rotation-bearing
 * movement packets in the same tick immediately before each placement: the extra
 * look packet consumes Grim's {@code rotated} flag and resets the recorded delta,
 * so every placement appears to have a fresh, non-repeating rotation. The same
 * trick also hides scripted Telly rotations from {@code AimDuplicateLook} when
 * the injected look is given a slightly different angle.
 *
 * <p>Vanilla Java Edition sends at most one rotation-bearing movement packet per
 * tick, regardless of version: a turning player writes one
 * {@code PLAYER_POSITION_AND_ROTATION} or one {@code PLAYER_ROTATION}, never two
 * in the same tick, and a placement always follows the single movement packet of
 * its own tick. Two distinct look packets inside one tick followed right away by
 * a placement therefore cannot come from a legitimate client. Teleport responses,
 * the 1.17 duplicate position packet, vehicles and the join grace window are
 * excluded, and a single occurrence is never enough: the pattern must repeat
 * several times inside the evaluation window.
 */
@CheckData(name = "DuplicateRotPlaceEcho", stableKey = "grim.hardened.duplicate_rot_place_echo", description = "Two same-tick rotation packets echoed before each block placement (SilenceFix GrimDuplicateRotPlace)", setback = 6, decay = 0.15)
public class DuplicateRotPlaceEcho extends Check implements PacketReceiveListener {

    private long pairWindowMs = 20;
    private long placeWindowMs = 35;
    private long evalWindowMs = 2000;
    private int minEvents = 3;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    /** Rotation packets seen inside the current same-tick window. */
    private int looksInTick;
    private long firstLookAt;
    /** A completed duplicate-look pair waiting for its placement. */
    private boolean pendingPair;
    private long pairAt;

    private long evalStart;
    private int events;
    private long lastFlag;

    public DuplicateRotPlaceEcho(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (evalStart != 0L && now - evalStart >= evalWindowMs) {
            evalStart = 0L;
            events = 0;
        }
        if (pendingPair && now - pairAt > placeWindowMs) {
            pendingPair = false;
        }

        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            looksInTick = 0;
            pendingPair = false;
            return;
        }

        PacketTypeCommon type = event.getPacketType();
        if (type == PacketType.Play.Client.USE_ITEM
                || type == PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) {
            if (pendingPair && now - pairAt <= placeWindowMs) {
                pendingPair = false;
                looksInTick = 0;
                if (evalStart == 0L) evalStart = now;
                if (++events >= minEvents && now - lastFlag >= flagCooldownMs) {
                    if (flagWithSetback("echoes=" + events + "/" + evalWindowMs + "ms")) {
                        lastFlag = now;
                        events = 0;
                        evalStart = 0L;
                    }
                }
            }
            return;
        }

        if (!WrapperPlayClientPlayerFlying.isFlying(type)) {
            return;
        }
        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasRotationChanged()) {
            return;
        }

        if (looksInTick == 0 || now - firstLookAt > pairWindowMs) {
            firstLookAt = now;
            looksInTick = 1;
        } else {
            looksInTick++;
            if (looksInTick >= 2) {
                pendingPair = true;
                pairAt = now;
            }
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        pairWindowMs = config.getIntElse(path + "pair-window-ms", 20);
        placeWindowMs = config.getIntElse(path + "place-window-ms", 35);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 2000);
        minEvents = config.getIntElse(path + "min-events", 3);
        flagCooldownMs = config.getIntElse(path + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientUseItem;

/**
 * Detects the {@code silencefix$syncUseItemRotation} rewrite used by the
 * SilenceFix Heypixel Edition 261226 (1.21.11 NeoForge) client.
 *
 * <p>Since 1.21.2, {@code ServerboundUseItemPacket} carries a yaw and pitch
 * alongside the hand and sequence id. A vanilla client fills those with the
 * current camera rotation, so they match the rotation of the movement packet
 * sent immediately before the use-item action in the same tick.
 *
 * <p>The 261226 client injects {@code ClientCommonPacketListenerImpl.send} and
 * replaces the use-item packet with a new one whose yaw/pitch come from a
 * separate internal rotation state (driven by its aim / rotation-sync pipeline)
 * rather than the camera rotation of the movement packet. On the wire this shows
 * up as a repeated, significant mismatch between the use-item rotation and the
 * last movement rotation, often echoing an older rotation instead of the current
 * one. Neither a vanilla client nor ordinary mods produce that discrepancy.
 *
 * <p>Only 1.21.2+ clients are inspected (older protocols have no yaw/pitch in
 * the packet). Teleports, the 1.17 duplicate packet, vehicles, creative and
 * spectator modes and the join grace window are excluded, and a stale movement
 * reference is ignored. A single mismatch is never enough: the pattern must
 * repeat inside the evaluation window, and an echo of an older rotation lowers
 * the required mismatch threshold because it is a much stronger signal.
 */
@CheckData(name = "UseItemRotationSync", stableKey = "grim.hardened.use_item_rotation_sync", description = "Use-item rotation desynced from movement rotation (SilenceFix Heypixel 261226 syncUseItemRotation)", setback = 6, decay = 0.15)
public class UseItemRotationSync extends Check implements PacketReceiveListener {

    private double mismatchDeg = 8.0;
    private double echoDeg = 1.0;
    private double echoMismatchDeg = 3.0;
    private long maxRotationAgeMs = 120;
    private long evalWindowMs = 2000;
    private int minMismatches = 3;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    /** Recent rotation-bearing movement packets, newest at index 0 (max 4). */
    private final float[] recentYaw = new float[4];
    private final float[] recentPitch = new float[4];
    private int recentCount;
    private long lastRotationAt;

    private long evalStart;
    private int mismatches;
    private long lastFlag;

    public UseItemRotationSync(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.getClientVersion().isOlderThan(ClientVersion.V_1_21_2)) return;

        long now = System.currentTimeMillis();
        if (evalStart != 0L && now - evalStart >= evalWindowMs) {
            evalStart = 0L;
            mismatches = 0;
        }
        if (recentCount > 0 && now - lastRotationAt > maxRotationAgeMs) {
            recentCount = 0;
        }

        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null) {
            recentCount = 0;
            evalStart = 0L;
            mismatches = 0;
            return;
        }

        PacketTypeCommon type = event.getPacketType();
        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (!flying.hasRotationChanged()) return;

            for (int i = Math.min(recentCount, recentYaw.length - 1); i > 0; i--) {
                recentYaw[i] = recentYaw[i - 1];
                recentPitch[i] = recentPitch[i - 1];
            }
            recentYaw[0] = flying.getLocation().getYaw();
            recentPitch[0] = flying.getLocation().getPitch();
            recentCount = Math.min(recentCount + 1, recentYaw.length);
            lastRotationAt = now;
            return;
        }

        if (type != PacketType.Play.Client.USE_ITEM || recentCount == 0) return;

        WrapperPlayClientUseItem useItem = new WrapperPlayClientUseItem(event);
        float useYaw = useItem.getYaw();
        float usePitch = useItem.getPitch();
        if (!Float.isFinite(useYaw) || !Float.isFinite(usePitch)) return;

        double deltaToLast = Math.max(
                angleDiff(useYaw, recentYaw[0]),
                angleDiff(usePitch, recentPitch[0]));

        // Does the use-item rotation echo one of the older movement rotations?
        boolean echoesOlder = false;
        for (int i = 1; i < recentCount; i++) {
            double oldDelta = Math.max(
                    angleDiff(useYaw, recentYaw[i]),
                    angleDiff(usePitch, recentPitch[i]));
            if (oldDelta <= echoDeg) {
                echoesOlder = true;
                break;
            }
        }

        boolean desynced = echoesOlder
                ? deltaToLast >= echoMismatchDeg
                : deltaToLast >= mismatchDeg;

        if (!desynced) {
            reward();
            return;
        }

        if (evalStart == 0L) evalStart = now;
        if (++mismatches >= minMismatches && now - lastFlag >= flagCooldownMs) {
            if (flagWithSetback("mismatches=" + mismatches + "/" + evalWindowMs
                    + "ms delta=" + String.format("%.1f", deltaToLast)
                    + "deg echo=" + echoesOlder)) {
                lastFlag = now;
                evalStart = 0L;
                mismatches = 0;
            }
        }
    }

    /** Absolute smallest angular difference between two yaw/pitch values in degrees. */
    private static double angleDiff(float a, float b) {
        double d = (a - b) % 360.0;
        if (d > 180.0) d -= 360.0;
        if (d < -180.0) d += 360.0;
        return Math.abs(d);
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        mismatchDeg = config.getDoubleElse(path + "mismatch-deg", 8.0);
        echoDeg = config.getDoubleElse(path + "echo-deg", 1.0);
        echoMismatchDeg = config.getDoubleElse(path + "echo-mismatch-deg", 3.0);
        maxRotationAgeMs = config.getIntElse(path + "max-rotation-age-ms", 120);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 2000);
        minMismatches = config.getIntElse(path + "min-mismatches", 3);
        flagCooldownMs = config.getIntElse(path + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

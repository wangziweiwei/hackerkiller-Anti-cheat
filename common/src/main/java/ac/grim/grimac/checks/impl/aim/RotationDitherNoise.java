package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.AttackPacketUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects the random aim-assist dither advertised as "Grim AC v3 bypass" by Meteor addons
 * such as glazed ({@code AimAssist: randomize-rotation / random-noise 0.5 / max-rotation-delta 2.5})
 * and ghost clients such as marlowwwclient ({@code AimAssist: Jitter / Aim Deviation}).
 *
 * <p>Unlike the constant-amplitude sawtooth caught by {@link RotationJitterPattern} and the
 * sub-pixel drift caught by {@link SubPixelRotationNoise}, these modules add a zero-mean
 * uniform random offset to the target angle on every tick. While the player is fighting, the
 * yaw stream therefore keeps oscillating: consecutive small deltas flip sign at nearly every
 * packet, the magnitudes vary randomly (large spread, so the constant-jitter check misses it),
 * and every step stays inside a few degrees. A human aiming with a mouse produces mostly
 * one-directional deltas while tracking and stops rotating entirely when holding still; a
 * machine dither keeps flipping sign packet after packet around its target.
 *
 * <p>The check needs a full window of consecutive small rotation packets near an attack,
 * a high sign-flip ratio and a non-trivial magnitude spread. Large flicks, teleports,
 * vehicles, gliding and the join grace period reset the window.
 */
@CheckData(name = "RotationDitherNoise", stableKey = "grim.hardened.rotation_dither_noise", description = "Random small-amplitude aim dither around a target (Grim v3 bypass)", setback = 5, decay = 0.15)
public class RotationDitherNoise extends Check implements PacketReceiveListener {

    private int windowSize = 20;
    private int minFlips = 12;
    private double minStep = 0.02;
    private double maxStep = 3.0;
    private double minSpread = 0.08;
    private long attackWindowMs = 1000;
    private long flagCooldownMs = 2000;
    private long joinGraceMs = 5000;

    private final double[] deltas = new double[64];
    private int count;

    private float lastYaw = Float.NaN;
    private long lastAttack;
    private long lastFlag;

    public RotationDitherNoise(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (AttackPacketUtil.isAttack(event)) {
            lastAttack = now;
            return;
        }
        if (event.getPacketType() == PacketType.Play.Client.INTERACT_ENTITY) {
            return;
        }
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()
                || player.isGliding || player.wasGliding) {
            clear();
            return;
        }
        if (now - player.joinTime < joinGraceMs) {
            return;
        }

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasRotationChanged()) {
            clear();
            return;
        }

        float yaw = flying.getLocation().getYaw();
        if (!Float.isFinite(yaw)) {
            clear();
            return;
        }
        if (Float.isNaN(lastYaw)) {
            lastYaw = yaw;
            return;
        }

        double delta = wrap(yaw - lastYaw);
        lastYaw = yaw;
        double magnitude = Math.abs(delta);

        if (magnitude < minStep || magnitude > maxStep) {
            clear();
            reward();
            return;
        }

        if (count < windowSize) {
            deltas[count++] = delta;
        } else {
            System.arraycopy(deltas, 1, deltas, 0, windowSize - 1);
            deltas[windowSize - 1] = delta;
        }

        if (count < windowSize) return;

        int flips = 0;
        double minMagnitude = Double.MAX_VALUE;
        double maxMagnitude = 0;
        for (int i = 0; i < windowSize; i++) {
            double magnitudeAt = Math.abs(deltas[i]);
            if (magnitudeAt < minMagnitude) minMagnitude = magnitudeAt;
            if (magnitudeAt > maxMagnitude) maxMagnitude = magnitudeAt;
            if (i > 0 && deltas[i] * deltas[i - 1] < 0) flips++;
        }

        if (flips >= minFlips
                && maxMagnitude - minMagnitude >= minSpread
                && now - lastAttack <= attackWindowMs
                && now - lastFlag >= flagCooldownMs) {
            if (flagWithSetback(String.format("flips=%d/%d spread=%.3f step=%.3f",
                    flips, windowSize - 1, maxMagnitude - minMagnitude, maxMagnitude))) {
                lastFlag = now;
                clear();
            }
        } else {
            reward();
        }
    }

    private void clear() {
        count = 0;
        lastYaw = Float.NaN;
    }

    private static double wrap(float deg) {
        double d = deg % 360.0;
        if (d > 180.0) {
            d -= 360.0;
        } else if (d < -180.0) {
            d += 360.0;
        }
        return d;
    }

    @Override
    public void onReload(ConfigManager config) {
        windowSize = Math.min(64, Math.max(4, config.getIntElse(getConfigName() + ".window-size", 20)));
        minFlips = config.getIntElse(getConfigName() + ".min-flips", 12);
        minStep = config.getDoubleElse(getConfigName() + ".min-step", 0.02);
        maxStep = config.getDoubleElse(getConfigName() + ".max-step", 3.0);
        minSpread = config.getDoubleElse(getConfigName() + ".min-magnitude-spread", 0.08);
        attackWindowMs = config.getIntElse(getConfigName() + ".attack-window-ms", 1000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 2000);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

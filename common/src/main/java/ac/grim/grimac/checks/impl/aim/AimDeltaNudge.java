package ac.grim.grimac.checks.impl.aim;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects the sub-millidegree "epsilon nudge" that modern clients add to an otherwise
 * constant yaw delta so that repeated-delta checks never observe two equal values.
 *
 * <p>Two independent 2026 clients ship the same idea with different constants:
 * <ul>
 *   <li>Sigma-Modern ({@code Disabler.DisDuplicateRotPlace}, in {@code GrimDisablerState}):
 *       when the logical yaw delta repeats a previous placement delta within 0.0001 it adds
 *       {@code +0.0002} to the outgoing yaw, so on the wire the delta changes by exactly
 *       0.0002 and no longer compares equal;</li>
 *   <li>Gemini ({@code Scaffold.RotationVariation}, {@code varyRepeatedPlacementYawChange}):
 *       when the clamped yaw change equals the previous placement change it subtracts
 *       {@code 0.001} from the magnitude, so every tick of the run shrinks by 0.001
 *       (10.000, 9.999, 9.998 ...).</li>
 * </ul>
 *
 * <p>Humans cannot produce this. A mouse yaw delta is quantised by the sensitivity step
 * (0.15 * sensitivity degrees per count, larger than 0.001 for any usable sensitivity), so
 * two consecutive turning deltas above two degrees either differ by well over a
 * millidegree or are identical - landing inside [0.00005, 0.0015] requires a script.
 * The check looks only at consecutive rotation-bearing packets inside one tick cadence,
 * so a paused pipeline (lag, teleport, vehicle) restarts the baseline instead of pairing
 * stale deltas.
 */
@CheckData(name = "AimDeltaNudge", stableKey = "grim.hardened.aim_delta_nudge", description = "Consecutive yaw deltas separated by a fixed sub-millidegree nudge", setback = 5, decay = 0.15)
public class AimDeltaNudge extends Check implements PacketReceiveListener {

    private double minDelta = 2.0;
    private double minStep = 0.00005;
    private double maxStep = 0.0015;
    private int requiredEvents = 3;
    private long evalWindowMs = 3000;
    private long consecutiveGapMs = 150;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private boolean hasLast;
    private float lastYaw;
    private double lastDelta;
    private long lastRotationAt;

    private long evalStart;
    private int events;
    private long lastFlag;

    public AimDeltaNudge(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            return;
        }
        if (player.packetStateData.lastPacketWasTeleport) {
            hasLast = false;
            return;
        }

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasRotationChanged()) {
            return;
        }

        float yaw = flying.getLocation().getYaw();
        if (!Float.isFinite(yaw)) {
            hasLast = false;
            return;
        }

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.compensatedEntities.self.getRiding() != null) {
            hasLast = false;
            return;
        }

        boolean continuous = hasLast && now - lastRotationAt <= consecutiveGapMs;
        double delta = continuous ? wrapYaw((double) yaw - lastYaw) : 0.0;

        if (continuous
                && Math.abs(delta) >= minDelta
                && Math.abs(lastDelta) >= minDelta
                && Math.signum(delta) == Math.signum(lastDelta)) {
            double step = Math.abs(Math.abs(delta) - Math.abs(lastDelta));
            if (step >= minStep && step <= maxStep) {
                if (evalStart == 0L || now - evalStart > evalWindowMs) {
                    evalStart = now;
                    events = 0;
                }
                if (++events >= requiredEvents && now - lastFlag >= flagCooldownMs) {
                    if (flagWithSetback("step=" + String.format("%.6f", step)
                            + ", delta=" + String.format("%.4f", delta)
                            + ", events=" + events + "/" + evalWindowMs + "ms")) {
                        lastFlag = now;
                        events = 0;
                        evalStart = 0L;
                    }
                }
            }
        }

        hasLast = true;
        lastYaw = yaw;
        lastDelta = delta;
        lastRotationAt = now;
    }

    private static double wrapYaw(double value) {
        double wrapped = value % 360.0;
        if (wrapped >= 180.0) wrapped -= 360.0;
        if (wrapped < -180.0) wrapped += 360.0;
        return wrapped;
    }

    @Override
    public void onReload(ConfigManager config) {
        String path = getConfigName() + ".";
        minDelta = config.getDoubleElse(path + "min-delta", 2.0);
        minStep = config.getDoubleElse(path + "min-step", 0.00005);
        maxStep = config.getDoubleElse(path + "max-step", 0.0015);
        requiredEvents = config.getIntElse(path + "required-events", 3);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 3000);
        consecutiveGapMs = config.getIntElse(path + "consecutive-gap-ms", 150);
        flagCooldownMs = config.getIntElse(path + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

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
 * Detects pitch-only snap-back rotations around item use.
 *
 * <p>LiquidBounce 0.43.1's AutoBuff {@code Pot} throws splash potions straight down
 * (simulated trajectory picks a pitch of 85..90 degrees) and, in {@code ON_TICK}
 * rotation timing, immediately restores the player's previous pitch after the
 * use-item packet. The new {@code InterceptElytra} module does the same for wind
 * charges aimed at a gliding player, and AutoPearl uses the same explicit-rotation
 * pipeline.
 *
 * <p>A vanilla client sends at most one rotation packet per tick (50 ms). Even a
 * very fast flick that lands back on the exact previous pitch inside 100-150 ms is
 * not humanly reproducible, and a sequence A -> B -> A inside that window is the
 * classic silent-aim snapshot. This check looks only at pitch, complementing
 * {@link RotationSnapBack}, which tracks yaw and deliberately skips pitch values
 * pinned near +-90 degrees.
 */
@CheckData(name = "AimPitchSnapBack", stableKey = "grim.hardened.aim_pitch_snap_back", description = "Pitch snaps to a target angle and back within one tick (LiquidBounce AutoBuff Pot / InterceptElytra)", setback = 6, decay = 0.1)
public class AimPitchSnapBack extends Check implements PacketReceiveListener {

    private float minSwing = 25.0f;
    private float returnTolerance = 2.5f;
    private long windowMs = 150;
    private int requiredEvents = 2;
    private long evalWindowMs = 5000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private float prevPrevPitch;
    private float prevPitch;
    private long prevPrevMs;
    private long prevMs;
    private int samples;

    private long evalStart;
    private int events;
    private long lastFlag;

    public AimPitchSnapBack(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasRotationChanged()) return;

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.compensatedEntities.self.getRiding() != null
                || player.isGliding || player.wasGliding) {
            samples = 0;
            return;
        }

        float pitch = flying.getLocation().getPitch();
        if (!Float.isFinite(pitch)) {
            samples = 0;
            return;
        }

        if (samples >= 2) {
            float outbound = prevPitch - prevPrevPitch;
            float inbound = pitch - prevPitch;
            boolean swing = Math.abs(outbound) >= minSwing;
            boolean reversed = outbound * inbound < 0.0f;
            boolean returned = Math.abs(pitch - prevPrevPitch) <= returnTolerance;
            long span = now - prevPrevMs;

            if (swing && reversed && returned && span <= windowMs) {
                if (evalStart == 0L || now - evalStart > evalWindowMs) {
                    evalStart = now;
                    events = 0;
                }
                events++;

                if (events >= requiredEvents && now - lastFlag >= flagCooldownMs) {
                    lastFlag = now;
                    events = 0;
                    evalStart = 0L;
                    if (flagWithSetback("swing=" + String.format("%.1f", outbound)
                            + " return=" + String.format("%.2f", pitch - prevPrevPitch)
                            + " span=" + span + "ms")) {
                        samples = 0;
                        return;
                    }
                }
            } else {
                reward();
            }
        }

        push(pitch, now);
    }

    private void push(float pitch, long now) {
        prevPrevPitch = prevPitch;
        prevPrevMs = prevMs;
        prevPitch = pitch;
        prevMs = now;
        if (samples < 2) samples++;
    }

    @Override
    public void onReload(ConfigManager config) {
        minSwing = (float) config.getDoubleElse(getConfigName() + ".min-swing", 25.0);
        returnTolerance = (float) config.getDoubleElse(getConfigName() + ".return-tolerance", 2.5);
        windowMs = config.getIntElse(getConfigName() + ".window-ms", 150);
        requiredEvents = config.getIntElse(getConfigName() + ".required-events", 2);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 5000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

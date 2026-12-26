package ac.grim.grimac.checks.impl.vehicle;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects WurstB+ Plus v1.6.0's {@code VehicleBoost}: the tick the client leaves a
 * vehicle it calls {@code player.setDeltaMovement(horizontal, vertical, ...)} with
 * defaults 2.0 and 1.0, which launches the player both forward and upward on the
 * first movement packet after dismounting.
 *
 * <p>Leaving a vehicle legitimately only hands over the vehicle's own velocity, so
 * a boat dismount keeps at most a little horizontal speed and never gains an upward
 * impulse of ~0.8 blocks/tick (a vanilla jump is 0.42, and that requires pressing
 * jump on the ground, not leaving a seat). The check therefore looks for a single
 * movement packet within {@code window-ms} after the vehicle state flipped to
 * "not riding" that moves the player at least {@code min-horizontal} blocks
 * sideways AND {@code min-vertical} blocks upward at the same time. Flying,
 * gliding, creative/spectator and teleports are ignored.
 */
@CheckData(name = "DismountBoost", stableKey = "grim.hardened.dismount_boost", description = "Leaving a vehicle injects simultaneous horizontal and upward velocity (WurstB+ VehicleBoost)", setback = 8, decay = 0.1)
public class DismountBoost extends Check implements PacketReceiveListener {

    private double minHorizontal = 1.7;
    private double minVertical = 0.8;
    private long windowMs = 400;
    private int requiredEvents = 2;
    private long evalWindowMs = 6000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private boolean wasInVehicle;
    private long dismountAt;
    private boolean hasPrev;
    private double prevX, prevY, prevZ;

    private long evalStart;
    private int events;
    private long lastFlag;

    public DismountBoost(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs) {
            reset();
            return;
        }

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasPositionChanged()) return;

        Location pos = flying.getLocation();
        double x = pos.getX(), y = pos.getY(), z = pos.getZ();
        if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) {
            reset();
            return;
        }

        if (player.packetStateData.lastPacketWasTeleport
                || player.gamemode == GameMode.SPECTATOR
                || player.gamemode == GameMode.CREATIVE
                || player.isGliding || player.wasGliding) {
            wasInVehicle = player.inVehicle();
            dismountAt = 0L;
            hasPrev = false;
            return;
        }

        boolean inVehicle = player.inVehicle() || player.compensatedEntities.self.getRiding() != null;
        if (inVehicle) {
            wasInVehicle = true;
            dismountAt = 0L;
            prevX = x; prevY = y; prevZ = z;
            hasPrev = true;
            return;
        }

        if (wasInVehicle) {
            wasInVehicle = false;
            dismountAt = now;
        }

        if (hasPrev && dismountAt > 0L && now - dismountAt <= windowMs) {
            double dy = y - prevY;
            double horizontal = Math.hypot(x - prevX, z - prevZ);
            if (dy >= minVertical && horizontal >= minHorizontal) {
                recordEvent(now, dy, horizontal);
            }
        }

        prevX = x; prevY = y; prevZ = z;
        hasPrev = true;
    }

    private void recordEvent(long now, double dy, double horizontal) {
        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            events = 0;
        }
        events++;
        if (events >= requiredEvents && now - lastFlag >= flagCooldownMs) {
            lastFlag = now;
            evalStart = 0L;
            events = 0;
            flagWithSetback(String.format("dy=%.2f horizontal=%.2f", dy, horizontal));
        }
    }

    private void reset() {
        wasInVehicle = false;
        dismountAt = 0L;
        hasPrev = false;
    }

    @Override
    public void onReload(ConfigManager config) {
        minHorizontal = config.getDoubleElse(getConfigName() + ".min-horizontal", 1.7);
        minVertical = config.getDoubleElse(getConfigName() + ".min-vertical", 0.8);
        windowMs = config.getIntElse(getConfigName() + ".window-ms", 400);
        requiredEvents = config.getIntElse(getConfigName() + ".required-events", 2);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 6000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

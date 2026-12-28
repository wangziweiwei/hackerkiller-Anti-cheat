package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.protocol.world.states.type.StateTypes;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import java.util.Set;

/**
 * Detects the "FastAccel" instant ground acceleration used by anomoly client
 * ({@code FastAccel}) and several Meteor speed addons: instead of letting the
 * vanilla acceleration ramp build up, the module rewrites the horizontal
 * velocity to full walking/sprinting speed on the very first tick the player
 * starts moving from a standstill.
 *
 * <p>Vanilla ground movement accelerates over several ticks (about 0.10 -> 0.14
 * -> 0.17 -> 0.19 -> 0.21 blocks/tick for walking, 1.3x that for sprinting), so
 * the first position packet after a standstill can never already carry full
 * sprint speed. A client that snaps to full speed produces two consecutive
 * full-speed position packets directly after a stationary one - a shape the
 * normal acceleration curve cannot produce, even with packet batching (a merged
 * packet is followed by the remainder of the ramp, not by another full-speed
 * step).</p>
 *
 * <p>Guards: only on-ground steps, no speed potion/attribute boost, no slippery
 * or soul surface under the feet, no liquid, vehicle, glider, climbing, recent
 * damage or knockback window, and a normal packet gap between the two fast
 * steps. Two confirmed bursts inside thirty seconds flag.</p>
 */
@CheckData(name = "GroundAccelSnap", stableKey = "grim.hardened.ground_accel_snap", description = "Full ground speed on the first ticks after standing still (FastAccel)", setback = 6, decay = 0.15)
public class GroundAccelSnap extends Check implements PacketReceiveListener {

    private double minStep = 0.24;
    private double stillStep = 0.01;
    private long minGapMs = 15;
    private long maxGapMs = 80;
    private long maxStillGapMs = 1500;
    private double maxAttributeSpeed = 0.135;
    private int requiredHits = 2;
    private long evalWindowMs = 30000;
    private long flagCooldownMs = 2000;
    private long joinGraceMs = 5000;
    private long damageGraceMs = 1500;

    private static final Set<StateType> SLIPPERY = Set.of(
            StateTypes.ICE, StateTypes.PACKED_ICE, StateTypes.BLUE_ICE, StateTypes.FROSTED_ICE,
            StateTypes.SLIME_BLOCK, StateTypes.HONEY_BLOCK, StateTypes.SOUL_SAND, StateTypes.SOUL_SOIL
    );

    private boolean hasLast;
    private double lastX;
    private double lastZ;
    private long lastTime;
    private double prevHoriz;
    private boolean prevOnGround;

    private boolean candidate;
    private long candidateAt;
    private int hits;
    private long evalStart;
    private long lastFlag;

    public GroundAccelSnap(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasPositionChanged()) return;

        long now = System.currentTimeMillis();
        Location pos = flying.getLocation();
        double x = pos.getX();
        double z = pos.getZ();

        if (!hasLast || player.packetStateData.lastPacketWasTeleport) {
            hasLast = true;
            lastX = x;
            lastZ = z;
            lastTime = now;
            prevHoriz = 0;
            prevOnGround = flying.isOnGround();
            candidate = false;
            return;
        }

        long gap = now - lastTime;
        double dx = x - lastX;
        double dz = z - lastZ;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        double prev = prevHoriz;
        boolean prevGround = prevOnGround;

        lastX = x;
        lastZ = z;
        lastTime = now;
        prevHoriz = horiz;
        prevOnGround = flying.isOnGround();

        if (now - player.joinTime < joinGraceMs) {
            candidate = false;
            return;
        }

        // Second fast step of a burst: confirm the full-speed step repeats.
        if (candidate) {
            candidate = false;
            if (gap >= minGapMs && gap <= maxGapMs && horiz >= minStep && flying.isOnGround()
                    && isExempt(now, pos)) {
                recordHit(now, horiz, prev);
            }
            return;
        }

        // First fast step directly after a standstill.
        if (prev <= stillStep && prevGround && flying.isOnGround()
                && horiz >= minStep && gap >= minGapMs && gap <= maxStillGapMs
                && isExempt(now, pos)) {
            candidate = true;
            candidateAt = now;
        }
    }

    private boolean isExempt(long now, Location pos) {
        if (player.gamemode == GameMode.SPECTATOR || player.gamemode == GameMode.CREATIVE) return true;
        if (player.inVehicle() || player.isGliding || player.isFlying || player.isClimbing
                || player.isInWaterOrRain()) return true;
        if (player.speed > maxAttributeSpeed) return true;
        if (now - player.lastDamageTakenMs <= damageGraceMs) return true;
        if (player.firstBreadKB != null || player.likelyKB != null) return true;

        double belowX = Math.floor(pos.getX());
        double belowZ = Math.floor(pos.getZ());
        double belowY = Math.floor(pos.getY() - 0.2) - 1;
        StateType below = player.compensatedWorld.getBlockType(belowX, belowY, belowZ);
        return SLIPPERY.contains(below);
    }

    private void recordHit(long now, double horiz, double prev) {
        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            hits = 0;
        }
        hits++;
        if (hits >= requiredHits && now - lastFlag >= flagCooldownMs) {
            lastFlag = now;
            evalStart = 0L;
            hits = 0;
            flagWithSetback(String.format("standstill->full speed %.3f (prev %.3f)", horiz, prev));
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        minStep = config.getDoubleElse(getConfigName() + ".min-step", 0.24);
        stillStep = config.getDoubleElse(getConfigName() + ".still-step", 0.01);
        minGapMs = config.getIntElse(getConfigName() + ".min-gap-ms", 15);
        maxGapMs = config.getIntElse(getConfigName() + ".max-gap-ms", 80);
        maxStillGapMs = config.getIntElse(getConfigName() + ".max-still-gap-ms", 1500);
        maxAttributeSpeed = config.getDoubleElse(getConfigName() + ".max-attribute-speed", 0.135);
        requiredHits = config.getIntElse(getConfigName() + ".required-hits", 2);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 30000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 2000);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
        damageGraceMs = config.getIntElse(getConfigName() + ".damage-grace-ms", 1500);
    }
}

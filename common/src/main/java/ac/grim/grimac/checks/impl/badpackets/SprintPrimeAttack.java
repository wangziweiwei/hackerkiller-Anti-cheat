package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.AttackPacketUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects the "SuperKnockback" sprint priming used by anomoly client's
 * {@code SuperKnockback} module (and the same trick shipped in several Meteor
 * addons): while standing still and NOT sprinting, the client sends a single
 * {@code START_SPRINTING} entity action and immediately attacks, so the server
 * grants the sprint knockback bonus without the player ever accelerating.
 *
 * <p>A vanilla client only sends {@code START_SPRINTING} when the sprint key is
 * pressed while a movement key is held, and the very same tick the player starts
 * accelerating - so the position packets after the action show the normal
 * acceleration ramp (0.1 -> 0.14 -> 0.17 ...). The module instead fires the
 * action from a standstill (no position change for several packets), attacks
 * inside the same tick or the next few, and the player never actually starts
 * moving - the sprint flag is purely a knockback amplifier.</p>
 *
 * <p>Server-side signature: {@code START_SPRINTING} while the tracked sprint
 * state is idle, the player has not moved for {@code min-still-packets}
 * consecutive position packets, an attack arrives within
 * {@code prime-window-ms}, and the player is still stationary
 * {@code confirm-ms} later. A player who simply starts sprinting from rest
 * moves right after the action and cancels the candidate. Three confirmed
 * events inside a minute flag.</p>
 */
@CheckData(name = "SprintPrimeAttack", stableKey = "grim.hardened.sprint_prime_attack", description = "Stationary sprint-start packet immediately followed by an attack (SuperKnockback priming)", setback = 6, decay = 0.15)
public class SprintPrimeAttack extends Check implements PacketReceiveListener {

    private double stillDistSq = 0.0001;
    private int minStillPackets = 3;
    private long primeWindowMs = 150;
    private long confirmMs = 300;
    private double confirmMoveSq = 0.0025;
    private int requiredEvents = 3;
    private long evalWindowMs = 60000;
    private long flagCooldownMs = 3000;
    private long joinGraceMs = 5000;
    private long damageGraceMs = 800;

    private boolean hasLast;
    private double lastX;
    private double lastZ;
    private int stillPackets;
    private boolean trackedSprinting;

    private boolean primed;
    private long primeAt;
    private boolean pending;
    private long attackAt;
    private double pendingX;
    private double pendingZ;

    private long evalStart;
    private int events;
    private long lastFlag;

    public SprintPrimeAttack(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (now - player.joinTime < joinGraceMs) {
            resetAll();
            return;
        }

        PacketTypeCommon type = event.getPacketType();

        if (WrapperPlayClientPlayerFlying.isFlying(type)) {
            WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
            if (!flying.hasPositionChanged()) return;

            if (player.packetStateData.lastPacketWasTeleport) {
                hasLast = false;
                stillPackets = 0;
                primed = false;
                pending = false;
                return;
            }

            Location loc = flying.getLocation();
            double x = loc.getX();
            double z = loc.getZ();
            double dx = hasLast ? x - lastX : 0;
            double dz = hasLast ? z - lastZ : 0;
            hasLast = true;
            lastX = x;
            lastZ = z;

            double horizSq = dx * dx + dz * dz;
            if (horizSq <= stillDistSq) {
                stillPackets++;
            } else {
                stillPackets = 0;
            }

            if (pending) {
                double mx = x - pendingX;
                double mz = z - pendingZ;
                if (mx * mx + mz * mz > confirmMoveSq) {
                    // Player actually started running - normal sprint start.
                    pending = false;
                } else if (now - attackAt >= confirmMs) {
                    pending = false;
                    recordEvent(now);
                }
            }
            return;
        }

        if (AttackPacketUtil.isAttack(event)) {
            if (primed && now - primeAt <= primeWindowMs) {
                primed = false;
                pending = true;
                attackAt = now;
                pendingX = player.x;
                pendingZ = player.z;
            }
            return;
        }

        if (type != PacketType.Play.Client.ENTITY_ACTION) return;

        WrapperPlayClientEntityAction.Action action =
                new WrapperPlayClientEntityAction(event).getAction();
        if (action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
            trackedSprinting = false;
            return;
        }
        if (action != WrapperPlayClientEntityAction.Action.START_SPRINTING) return;

        boolean wasSprinting = trackedSprinting;
        trackedSprinting = true;

        if (wasSprinting) return;
        if (stillPackets < minStillPackets) return;
        if (now - player.lastDamageTakenMs <= damageGraceMs) return;
        if (player.firstBreadKB != null || player.likelyKB != null) return;
        if (!player.packetStateData.packetPlayerOnGround) return;
        if (player.inVehicle() || player.isGliding || player.isFlying
                || player.isClimbing || player.isInWaterOrRain()) return;

        primed = true;
        primeAt = now;
    }

    private void recordEvent(long now) {
        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            events = 0;
        }
        events++;
        if (events >= requiredEvents && now - lastFlag >= flagCooldownMs) {
            lastFlag = now;
            evalStart = 0L;
            events = 0;
            flagWithSetback("stationary sprint prime + attack, stillPackets=" + stillPackets);
        }
    }

    private void resetAll() {
        hasLast = false;
        stillPackets = 0;
        primed = false;
        pending = false;
        trackedSprinting = false;
    }

    @Override
    public void onReload(ConfigManager config) {
        stillDistSq = config.getDoubleElse(getConfigName() + ".still-dist-sq", 0.0001);
        minStillPackets = config.getIntElse(getConfigName() + ".min-still-packets", 3);
        primeWindowMs = config.getIntElse(getConfigName() + ".prime-window-ms", 150);
        confirmMs = config.getIntElse(getConfigName() + ".confirm-ms", 300);
        confirmMoveSq = config.getDoubleElse(getConfigName() + ".confirm-move-sq", 0.0025);
        requiredEvents = config.getIntElse(getConfigName() + ".required-events", 3);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 60000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 3000);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
        damageGraceMs = config.getIntElse(getConfigName() + ".damage-grace-ms", 800);
    }
}

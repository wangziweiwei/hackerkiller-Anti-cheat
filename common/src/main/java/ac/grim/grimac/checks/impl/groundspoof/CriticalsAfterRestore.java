package ac.grim.grimac.checks.impl.groundspoof;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.AttackPacketUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects Meteor Client's {@code Criticals} packet modes (Packet / UpdatedNCP / OldNCP, and the
 * mace "smash attack" path) which send a same-tick vertical excursion and restore the original
 * position <b>before</b> the attack packet.
 *
 * <pre>
 *   Meteor Criticals "Packet"   : Pos(y + 0.0625) -> Pos(y) -> ATTACK
 *   Meteor Criticals "OldNCP"   : Pos(y + 0.11)   -> Pos(y + 0.1100013579) -> Pos(y + 0.0000013579) -> ATTACK
 *   Meteor mace "smash attack"  : Pos(y + 1.501+extra) -> Pos(y) -> ATTACK
 * </pre>
 *
 * <p>{@link FakeCritPacket} only matches the opposite order (excursion, ATTACK, restore): it
 * requires the attack timestamp to fall between the excursion and the restore packet. Meteor
 * restores first and sends the attack last, so the attack happens after the yoyo window closed.
 * {@link GroundRiseCriticals} and {@link CriticalsAttackSync} require the rise packet to carry
 * {@code onGround = true}; Meteor explicitly sends {@code onGround = false}.
 *
 * <p>Signature: within a short window, a stationary player rises by {@code [min-offset,
 * max-offset]} and returns to the baseline (horizontal movement stays below tolerance the whole
 * time), then attacks before the attack window expires. Physics cannot produce that shape:
 * standing still never moves Y, a real jump needs 0.42 initial velocity and ~700 ms to return
 * to ground, and horizontal movement would break the "still" condition. Teleports, vehicles,
 * elytra and liquids clear state, and two hits inside the reset window are required.
 */
@CheckData(name = "CriticalsAfterRestore", stableKey = "grim.hardened.criticals_after_restore", description = "Attack right after a same-tick vertical yoyo restored the baseline (packet criticals / mace smash)", setback = 8, decay = 0.15)
public class CriticalsAfterRestore extends Check implements PacketReceiveListener {

    private double minOffset = 1.0E-6;
    private double maxOffset = 128.0;
    private double restoreTolerance = 0.002;
    private double horizontalTolerance = 0.03;
    private long maxWindowMs = 200;
    private long attackWindowMs = 120;
    private int minHits = 2;
    private long resetMs = 5000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private boolean hasBase;
    private double baseX, baseY, baseZ;
    private long baseTime;
    private double maxRise;

    private long pendingUntil;
    private double pendingX, pendingY, pendingZ;
    private long pendingRestoreAt;
    private String pendingVerbose = "";

    private int hits;
    private long hitsStart;
    private long lastFlagMs;

    public CriticalsAfterRestore(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (AttackPacketUtil.isAttack(event)) {
            if (pendingUntil > 0 && now >= pendingRestoreAt && now <= pendingUntil) {
                if (hitsStart == 0L || now - hitsStart > resetMs) {
                    hitsStart = now;
                    hits = 0;
                }
                hits++;
                String reason = pendingVerbose + " attack+" + (now - pendingRestoreAt) + "ms";
                pendingUntil = 0;
                if (hits >= minHits && now - lastFlagMs >= flagCooldownMs) {
                    if (flagWithSetback(reason)) {
                        hits = 0;
                        hitsStart = now;
                        lastFlagMs = now;
                    }
                }
            }
            return;
        }

        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        if (now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.CREATIVE
                || player.gamemode == GameMode.SPECTATOR
                || player.packetStateData.lastPacketWasTeleport
                || player.inVehicle()
                || player.isGliding
                || player.wasTouchingWater
                || player.wasTouchingLava) {
            reset();
            return;
        }

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasPositionChanged()) return;

        Location loc = flying.getLocation();
        double x = loc.getX();
        double y = loc.getY();
        double z = loc.getZ();

        // Drop a pending attack if the player moved away from the restored baseline.
        if (pendingUntil > 0) {
            if (now > pendingUntil
                    || Math.abs(x - pendingX) > horizontalTolerance
                    || Math.abs(y - pendingY) > restoreTolerance
                    || Math.abs(z - pendingZ) > horizontalTolerance) {
                pendingUntil = 0;
            }
        }

        if (!hasBase) {
            setBase(x, y, z, now);
            return;
        }

        double horizontal = Math.hypot(x - baseX, z - baseZ);
        double dy = y - baseY;

        // Not the same stationary burst anymore: start a new baseline here.
        if (horizontal > horizontalTolerance || now - baseTime > maxWindowMs || now < baseTime) {
            setBase(x, y, z, now);
            return;
        }

        if (dy > maxRise) {
            maxRise = dy;
        }

        if (dy < -restoreTolerance) {
            // Went below the baseline: a fall, not a yoyo.
            setBase(x, y, z, now);
            return;
        }

        if (maxRise >= minOffset && maxRise <= maxOffset && Math.abs(dy) <= restoreTolerance) {
            pendingUntil = now + attackWindowMs;
            pendingX = baseX;
            pendingY = baseY;
            pendingZ = baseZ;
            pendingRestoreAt = now;
            pendingVerbose = String.format("rise=%.4f restore=%.4f", maxRise, dy);
            // Restart the run at the restored position so one yoyo is only counted once.
            setBase(x, y, z, now);
        }
    }

    private void setBase(double x, double y, double z, long now) {
        hasBase = true;
        baseX = x;
        baseY = y;
        baseZ = z;
        baseTime = now;
        maxRise = 0;
    }

    private void reset() {
        hasBase = false;
        maxRise = 0;
        pendingUntil = 0;
        hits = 0;
        hitsStart = 0;
    }

    @Override
    public void onReload(ConfigManager config) {
        String prefix = getConfigName() + ".";
        minOffset = config.getDoubleElse(prefix + "min-offset", 1.0E-6);
        maxOffset = config.getDoubleElse(prefix + "max-offset", 128.0);
        restoreTolerance = config.getDoubleElse(prefix + "restore-tolerance", 0.002);
        horizontalTolerance = config.getDoubleElse(prefix + "horizontal-tolerance", 0.03);
        maxWindowMs = config.getIntElse(prefix + "max-window-ms", 200);
        attackWindowMs = config.getIntElse(prefix + "attack-window-ms", 120);
        minHits = config.getIntElse(prefix + "min-hits", 2);
        resetMs = config.getIntElse(prefix + "reset-ms", 5000);
        flagCooldownMs = config.getIntElse(prefix + "flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(prefix + "join-grace-ms", 5000);
    }
}

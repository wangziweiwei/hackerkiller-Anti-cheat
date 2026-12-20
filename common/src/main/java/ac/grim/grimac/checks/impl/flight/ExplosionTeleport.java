package ac.grim.grimac.checks.impl.flight;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.Location;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects CrossSine's {@code Flight: GrimDamage} (and the same explosion-teleport trick in
 * other 1.8.9 clients).
 *
 * <p>That mode waits for the server's {@code S27PacketExplosion} / {@code EXPLOSION} packet,
 * then in the next client tick calls {@code setPositionAndRotation(posX + 50, posY, posZ + 50)}
 * — a single movement packet jumping ~70 blocks horizontally. The client relies on the
 * explosion handling exempting the following move from prediction so it can "fly" off the blast.
 * A vanilla explosion knockback is at most ~2.6 blocks/tick horizontally; 12+ blocks inside one
 * movement packet right after an explosion is impossible without a server teleport, which is
 * already flagged by {@code lastPacketWasTeleport} and skipped here.
 *
 * <p>Server teleports, 1.17 duplicate movement packets, vehicles, gliding, creative/spectator
 * and the join grace period are exempt. The first violation after an explosion is enough; a
 * cooldown prevents alert flooding while the module keeps firing.
 */
@CheckData(name = "ExplosionTeleport", stableKey = "grim.hardened.explosion_teleport", description = "Position jump right after an explosion packet (explosion flight)", setback = 10, decay = 0.1)
public class ExplosionTeleport extends Check implements PacketReceiveListener, PacketSendListener {

    private double minBlocks = 12.0;
    private long explosionWindowMs = 300;
    private long flagCooldownMs = 3000;
    private long joinGraceMs = 5000;

    private long lastExplosion;
    private long lastFlag;
    private double lastX = Double.NaN;
    private double lastZ = Double.NaN;
    private boolean hasPrev;

    public ExplosionTeleport(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() == PacketType.Play.Server.EXPLOSION) {
            lastExplosion = System.currentTimeMillis();
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) {
            return;
        }

        if (player.packetStateData.lastPacketWasTeleport
                || player.packetStateData.lastPacketWasOnePointSeventeenDuplicate
                || player.inVehicle()) {
            reset();
            return;
        }

        WrapperPlayClientPlayerFlying flying = new WrapperPlayClientPlayerFlying(event);
        if (!flying.hasPositionChanged()) {
            return;
        }

        Location loc = flying.getLocation();
        double x = loc.getX();
        double z = loc.getZ();
        long now = System.currentTimeMillis();

        if (hasPrev
                && now - player.joinTime >= joinGraceMs
                && player.gamemode != GameMode.CREATIVE
                && player.gamemode != GameMode.SPECTATOR
                && !player.isGliding && !player.wasGliding
                && lastExplosion != 0L && now - lastExplosion <= explosionWindowMs) {
            double horizontal = Math.hypot(x - lastX, z - lastZ);
            if (horizontal >= minBlocks && now - lastFlag >= flagCooldownMs) {
                lastFlag = now;
                flagWithSetback(String.format("dist=%.1f after explosion %.0fms",
                        horizontal, now - lastExplosion));
            }
        }

        lastX = x;
        lastZ = z;
        hasPrev = true;
    }

    private void reset() {
        hasPrev = false;
        lastX = Double.NaN;
        lastZ = Double.NaN;
    }

    @Override
    public void onReload(ConfigManager config) {
        minBlocks = config.getDoubleElse(getConfigName() + ".min-blocks", 12.0);
        explosionWindowMs = config.getIntElse(getConfigName() + ".explosion-window-ms", 300);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 3000);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

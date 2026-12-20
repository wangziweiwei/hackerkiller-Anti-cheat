package ac.grim.grimac.checks.impl.combat;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.collisions.CollisionData;
import ac.grim.grimac.utils.collisions.datatypes.CollisionBox;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.protocol.world.states.WrappedBlockState;
import com.github.retrooper.packetevents.protocol.world.states.type.StateType;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerBlockPlacement;

import java.util.Optional;
import java.util.Set;

/**
 * Detects block interactions that the vanilla client cannot produce.
 *
 * <p>Covered are two packet-level tricks used by Meteor Client's {@code GhostHand}
 * ("Opens containers through walls") and Nuker-style modules:
 *
 * <ul>
 *   <li><b>Fake inside flag</b>: Meteor builds {@code new BlockHitResult(center, UP, pos, true)}
 *       for every container it finds along the look ray and sends that as a use-item-on
 *       packet. Vanilla sets the {@code inside} boolean only when the player's eye is actually
 *       inside the clicked block's shape; sending it for a block several blocks away is a
 *       deterministic rewrite, independent of rotation or world latency.</li>
 *   <li><b>Fully occluded target</b>: the interaction target is behind full opaque cubes on
 *       every sight line from the eye. Vanilla raytraces blocks before choosing the interaction
 *       target, so it can never click a container hidden behind a solid wall - no matter how
 *       the rotation packets are spoofed.</li>
 * </ul>
 *
 * <p>The occlusion test is deliberately conservative, mirroring {@link AttackThroughWall}:
 * only full cubes count as occluders, transparent full cubes (glass, leaves, ice, ...) are
 * ignored, nine sight lines must all be blocked, and the player's own eye block and the
 * target block itself are skipped. Multiple violations inside the window are required so a
 * single ghost block / desync cannot flag.
 */
@CheckData(name = "InteractThroughWall", stableKey = "grim.hardened.interact_through_wall", description = "Interacted with a block through a wall or falsified the inside-block flag", setback = 8, decay = 0.15)
public class InteractThroughWall extends Check implements PacketReceiveListener {

    /** Full cubes that do not block the vanilla raytrace / should not count as walls. */
    private static final Set<String> SEE_THROUGH = Set.of(
            "minecraft:glass", "minecraft:stained_glass", "minecraft:glass_pane",
            "minecraft:stained_glass_pane", "minecraft:leaves", "minecraft:leaves2",
            "minecraft:ice", "minecraft:packed_ice", "minecraft:beacon", "minecraft:slime",
            "minecraft:barrier", "minecraft:water", "minecraft:flowing_water",
            "minecraft:lava", "minecraft:flowing_lava");

    private double maxDistance = 4.5;
    private double step = 0.2;
    private double insideTolerance = 0.25;
    private int minHits = 3;
    private long windowMs = 10000;
    private long flagCooldownMs = 3000;
    private long joinGraceMs = 5000;

    private long windowStart;
    private int hits;
    private long lastFlagMs;

    public InteractThroughWall(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.PLAYER_BLOCK_PLACEMENT) return;
        if (player.gamemode == GameMode.SPECTATOR) return;

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs) return;

        WrapperPlayClientPlayerBlockPlacement place = new WrapperPlayClientPlayerBlockPlacement(event);
        Vector3i pos = place.getBlockPosition();
        if (pos == null) return;

        WrappedBlockState state = player.compensatedWorld.getBlock(pos);
        if (state == null) return;
        StateType type = state.getType();
        if (type == null || type.isAir()) return;

        double[] eyeHeights = player.getPossibleEyeHeights();
        if (eyeHeights == null || eyeHeights.length == 0) return;

        // 1) inside-block flag falsification (1.14+ packets carry this boolean)
        Optional<Boolean> inside = place.getInsideBlock();
        if (inside.isPresent() && inside.get()) {
            boolean eyeInside = false;
            for (double h : eyeHeights) {
                double ey = player.y + h;
                if (player.x >= pos.getX() - insideTolerance && player.x <= pos.getX() + 1 + insideTolerance
                        && ey >= pos.getY() - insideTolerance && ey <= pos.getY() + 1 + insideTolerance
                        && player.z >= pos.getZ() - insideTolerance && player.z <= pos.getZ() + 1 + insideTolerance) {
                    eyeInside = true;
                    break;
                }
            }
            if (!eyeInside) {
                double dist = centerDistance(pos, eyeHeights);
                violation("inside-flag dist=" + String.format("%.2f", dist), now);
                return;
            }
        }

        if (player.inVehicle()) return;

        // 2) fully occluded target
        double dist = centerDistance(pos, eyeHeights);
        if (dist < 0.8 || dist > maxDistance + 0.5) return;

        if (fullyOccluded(pos, eyeHeights)) {
            violation("occluded dist=" + String.format("%.2f", dist), now);
        }
    }

    private double centerDistance(Vector3i pos, double[] eyeHeights) {
        double cx = pos.getX() + 0.5;
        double cy = pos.getY() + 0.5;
        double cz = pos.getZ() + 0.5;
        double best = Double.MAX_VALUE;
        for (double h : eyeHeights) {
            double dx = cx - player.x;
            double dy = cy - (player.y + h);
            double dz = cz - player.z;
            best = Math.min(best, Math.sqrt(dx * dx + dy * dy + dz * dz));
        }
        return best;
    }

    private boolean fullyOccluded(Vector3i pos, double[] eyeHeights) {
        final double lo = 0.1, hi = 0.9;
        double[][] targets = new double[9][3];
        targets[0] = new double[]{pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5};
        int idx = 1;
        for (int i = 0; i < 8; i++) {
            targets[idx++] = new double[]{
                    pos.getX() + (((i & 1) == 0) ? lo : hi),
                    pos.getY() + (((i & 2) == 0) ? lo : hi),
                    pos.getZ() + (((i & 4) == 0) ? lo : hi)};
        }

        for (double h : eyeHeights) {
            double ex = player.x;
            double ey = player.y + h;
            double ez = player.z;

            // Eye is effectively inside the target block: interaction is legitimate.
            if (ex >= pos.getX() - 0.05 && ex <= pos.getX() + 1.05
                    && ey >= pos.getY() - 0.05 && ey <= pos.getY() + 1.05
                    && ez >= pos.getZ() - 0.05 && ez <= pos.getZ() + 1.05) {
                return false;
            }

            for (double[] t : targets) {
                if (!blocked(ex, ey, ez, t[0], t[1], t[2], pos)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean blocked(double ex, double ey, double ez, double tx, double ty, double tz, Vector3i target) {
        double dx = tx - ex, dy = ty - ey, dz = tz - ez;
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 0.6) return false;

        int steps = (int) Math.ceil(len / step);
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            double travelled = t * len;
            // Own body / immediately next to the clicked face.
            if (travelled < 0.6 || travelled > len - 0.25) continue;

            int bx = (int) Math.floor(ex + dx * t);
            int by = (int) Math.floor(ey + dy * t);
            int bz = (int) Math.floor(ez + dz * t);

            if (bx == target.getX() && by == target.getY() && bz == target.getZ()) continue;

            WrappedBlockState state = player.compensatedWorld.getBlock(bx, by, bz);
            if (state == null) continue;

            StateType type = state.getType();
            if (type == null || type.isAir()) continue;
            if (SEE_THROUGH.contains(type.getName())) continue;

            try {
                CollisionBox cb = CollisionData.getData(type)
                        .getMovementCollisionBox(player, player.getClientVersion(), state, bx, by, bz);
                if (cb != null && cb.isFullBlock()) return true;
            } catch (Exception ignored) {
                // Unknown block state: never let an exception become a flag.
            }
        }
        return false;
    }

    private void violation(String reason, long now) {
        if (windowStart == 0L || now - windowStart > windowMs) {
            windowStart = now;
            hits = 0;
        }
        hits++;

        if (hits < minHits || now - lastFlagMs < flagCooldownMs) return;

        if (flagWithSetback(reason + " hits=" + hits)) {
            hits = 0;
            windowStart = now;
            lastFlagMs = now;
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        String prefix = getConfigName() + ".";
        maxDistance = config.getDoubleElse(prefix + "max-distance", 4.5);
        step = config.getDoubleElse(prefix + "step", 0.2);
        insideTolerance = config.getDoubleElse(prefix + "inside-tolerance", 0.25);
        minHits = config.getIntElse(prefix + "min-hits", 3);
        windowMs = config.getIntElse(prefix + "window-ms", 10000);
        flagCooldownMs = config.getIntElse(prefix + "flag-cooldown-ms", 3000);
        joinGraceMs = config.getIntElse(prefix + "join-grace-ms", 5000);
    }
}

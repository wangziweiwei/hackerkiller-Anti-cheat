package ac.grim.grimac.checks.impl.scaffolding;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.BlockPlaceCheck;
import ac.grim.grimac.checks.type.BlockPlaceListener;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.BlockPlace;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.player.GameMode;
import com.github.retrooper.packetevents.util.Vector3i;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

/**
 * Detects a five-block flat bridging opener: five blocks placed in a single
 * straight horizontal row inside one airborne jump.
 *
 * <p>Speed Telly 1.7.13 added a "5BF opener" to its sprint-bridge automation
 * ({@code SprintBridge}/{@code FlatStrokePlanner}/{@code FlatBridge}). The
 * previous 4-block jump ("4BF") is the vanilla limit: a sprint-jump carries the
 * player across about four block widths, and a human can time four face clicks
 * during the airtime. The opener fits a fifth click by planning yaw/pitch over
 * five consecutive ticks to five different faces, requiring the state machine
 * to decide the stroke before the jump even starts. The auto tool also locks
 * the row's axis so every block lands at the same Y and advances exactly one
 * block in one compass direction.
 *
 * <p>On the wire the row looks identical to ordinary flat bridging except for
 * its length: {@code min-blocks} collinear same-height placements, each adjacent
 * to the last in the same horizontal direction, all inside one airtime and one
 * {@code max-chain-span-ms}. Ground-touch resets the row (a flying packet with
 * {@code onGround} or a placement made on the ground), so two consecutive legal
 * 4-block jumps can never merge into a run of eight. Creative/spectator flight,
 * elytra, climbing, vehicles, teleports and the join grace reset the chain.
 */
@CheckData(name = "BridgeFiveBlock", stableKey = "grim.hardened.bridge_five_block", description = "Five collinear blocks placed in one airborne jump (5BF auto-bridge opener)", setback = 6, decay = 0.15, experimental = true)
public class BridgeFiveBlock extends BlockPlaceCheck implements BlockPlaceListener, PacketReceiveListener {

    private int minBlocks = 5;
    private long maxChainGapMs = 400;
    private long maxChainSpanMs = 1200;
    private long joinGraceMs = 5000;

    private int count;
    private int rowY;
    private int lastX;
    private int lastZ;
    private int dirX;
    private int dirZ;
    private long chainStart;
    private long lastPlaceAt;

    public BridgeFiveBlock(GrimPlayer player) {
        super(player);
    }

    private void reset() {
        count = 0;
        dirX = 0;
        dirZ = 0;
    }

    private void start(Vector3i pos, long now) {
        count = 1;
        rowY = pos.y;
        lastX = pos.x;
        lastZ = pos.z;
        dirX = 0;
        dirZ = 0;
        chainStart = now;
        lastPlaceAt = now;
    }

    @Override
    public void onBlockPlace(BlockPlace place) {
        long now = System.currentTimeMillis();

        if (!place.isBlock) {
            return;
        }

        if (player.gamemode == GameMode.CREATIVE || player.gamemode == GameMode.SPECTATOR
                || player.inVehicle()
                || player.isGliding
                || player.isClimbing
                || player.isFlying
                || player.packetStateData.lastPacketWasTeleport
                || player.onGround
                || now - player.joinTime < joinGraceMs) {
            reset();
            return;
        }

        Vector3i pos = place.position;

        if (count == 0
                || now - lastPlaceAt > maxChainGapMs
                || now - chainStart > maxChainSpanMs
                || pos.y != rowY) {
            start(pos, now);
            return;
        }

        int dx = pos.x - lastX;
        int dz = pos.z - lastZ;
        if (Math.abs(dx) + Math.abs(dz) != 1) {
            start(pos, now);
            return;
        }

        if (dirX == 0 && dirZ == 0) {
            dirX = dx;
            dirZ = dz;
        } else if (dx != dirX || dz != dirZ) {
            start(pos, now);
            return;
        }

        count++;
        lastX = pos.x;
        lastZ = pos.z;
        lastPlaceAt = now;

        if (count >= minBlocks) {
            flagWithSetback("blocks=" + count + ", span=" + (now - chainStart) + "ms");
            reset();
        }
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())
                && new WrapperPlayClientPlayerFlying(event).isOnGround()) {
            // Any ground contact ends the airtime; the next placement starts a new row.
            reset();
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        String path = getConfigName() + ".";
        minBlocks = config.getIntElse(path + "min-blocks", 5);
        maxChainGapMs = config.getIntElse(path + "max-chain-gap-ms", 400);
        maxChainSpanMs = config.getIntElse(path + "max-chain-span-ms", 1200);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

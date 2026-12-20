package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.checks.type.PacketSendListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.event.PacketSendEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientTeleportConfirm;
import com.github.retrooper.packetevents.wrapper.play.server.WrapperPlayServerPlayerPositionAndLook;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerFlying;

import java.util.ArrayDeque;
import java.util.Iterator;

/**
 * Detects clients that swallow a server teleport / setback instead of acknowledging it.
 *
 * <p>Since 1.9 (and strictly since 1.19.4 where the packet carries the teleport id
 * unconditionally) a vanilla client answers every {@code PLAYER_POSITION_AND_LOOK}
 * with a {@code TELEPORT_CONFIRM} carrying the same id, before it sends anything
 * else. Clients that cancel the incoming packet to keep their own rotation or
 * velocity - MoonLight's {@code Velocity: Grim2 (Fake S08)}, its {@code Disabler:
 * Spectate}, the {@code Miniblox} / {@code Block} modes that replay a position
 * instead - never send that confirmation.</p>
 *
 * <p>The ordering makes this deterministic without any timing assumption: the
 * server's TCP stream delivered the teleport to the client before the client's
 * later movement packets arrive at the server. A client that is still alive and
 * moving therefore must already have produced the confirmation somewhere in its
 * outbound stream. Seeing {@code min-moves} movement packets after the teleport
 * without the matching confirmation is a deliberate suppression, not latency, and
 * not a dropped packet (TCP retransmits).</p>
 *
 * <p>Only clients at or above 1.19.4 are checked: older clients confirm through
 * ViaVersion translation layers that may rewrite ids, and 1.8 has no confirmation
 * packet at all. The check needs {@code min-buffer} offending teleports before
 * flagging so a single odd plugin teleport cannot produce an alert, ignores the
 * join grace period and any negative teleport ids, and evicts stale entries so the
 * queue stays bounded.</p>
 */
@CheckData(name = "TeleportAcceptMissing", stableKey = "grim.hardened.teleport_accept_missing", description = "Kept moving after a server teleport without sending its confirmation (swallowed S08)", setback = 10, decay = 0.15)
public class TeleportAcceptMissing extends Check implements PacketReceiveListener, PacketSendListener {

    private int minMoves = 8;
    private long minAgeMs = 400;
    private int minBuffer = 2;
    private int maxPending = 8;
    private long joinGraceMs = 5000;

    private static final class Pending {
        final int id;
        final long sentAt;
        int moves;

        Pending(int id, long sentAt) {
            this.id = id;
            this.sentAt = sentAt;
        }
    }

    private final ArrayDeque<Pending> pending = new ArrayDeque<>();
    private int buffer;

    public TeleportAcceptMissing(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.PLAYER_POSITION_AND_LOOK) return;

        int id = new WrapperPlayServerPlayerPositionAndLook(event).getTeleportId();
        if (id < 0) return;

        // Drop stale copies so a resize / reconnect storm cannot pile up.
        long now = System.currentTimeMillis();
        pending.removeIf(p -> now - p.sentAt > 15000L || p.id == id);
        pending.addLast(new Pending(id, now));
        while (pending.size() > maxPending) pending.removeFirst();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (player.disableGrim
                || player.getClientVersion().isOlderThan(ClientVersion.V_1_19_4)) {
            pending.clear();
            buffer = 0;
            return;
        }

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs) {
            pending.clear();
            buffer = 0;
            return;
        }

        if (event.getPacketType() == PacketType.Play.Client.TELEPORT_CONFIRM) {
            int id = new WrapperPlayClientTeleportConfirm(event).getTeleportId();
            Iterator<Pending> it = pending.iterator();
            while (it.hasNext()) {
                if (it.next().id == id) {
                    it.remove();
                    break;
                }
            }
            reward();
            return;
        }

        if (!WrapperPlayClientPlayerFlying.isFlying(event.getPacketType())) return;

        Pending first = pending.peekFirst();
        if (first == null) return;

        first.moves++;
        if (first.moves < minMoves || now - first.sentAt < minAgeMs) return;

        pending.removeFirst();
        if (++buffer >= minBuffer) {
            buffer = 0;
            flagWithSetback("teleport id=" + first.id + " unanswered after " + first.moves
                    + " movement packets, age=" + (now - first.sentAt) + "ms");
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        String prefix = getConfigName() + ".";
        minMoves = config.getIntElse(prefix + "min-moves", 8);
        minAgeMs = config.getIntElse(prefix + "min-age-ms", 400);
        minBuffer = config.getIntElse(prefix + "min-buffer", 2);
        maxPending = config.getIntElse(prefix + "max-pending", 8);
        joinGraceMs = config.getIntElse(prefix + "join-grace-ms", 5000);
    }
}

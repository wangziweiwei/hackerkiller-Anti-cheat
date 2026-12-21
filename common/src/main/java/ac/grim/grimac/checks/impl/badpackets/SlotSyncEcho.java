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

/**
 * Detects the server-slot-sync echo used by LiquidBounce NextGen's {@code NoSlotSet}.
 *
 * <p>In modern versions the server forces the client's carried slot with a
 * {@code ClientboundSetHeldSlotPacket} (PacketEvents: {@code Play.Server.HELD_ITEM_CHANGE}),
 * for example after a consumable is spent or a plugin changes the held item. A vanilla
 * client simply adopts that slot locally: it never answers a server slot sync with a
 * {@code ServerboundSetCarriedItemPacket} (C09) of its own.
 *
 * <p>{@code NoSlotSet} cancels every incoming {@code ClientboundSetHeldSlotPacket} and
 * immediately fires {@code sendHeldItemChange(SilentHotbar.serversideSlot)}. This keeps
 * the silent-hotbar slot the server believes in (used by {@code AutoGapple FullSilent},
 * silent Scaffold and PacketMine), but it leaves a deterministic wire signature: a
 * server slot sync followed within a few milliseconds by a client C09. The legitimate
 * direction is the opposite (client C09 first, server confirming afterwards), so a
 * tight server-then-client coupling cannot come from a real player.
 *
 * <p>A single coincidence (a manual slot change at the same instant as a rare server
 * sync) is absorbed by requiring several echoes inside an evaluation window.
 */
@CheckData(name = "SlotSyncEcho", stableKey = "grim.hardened.slot_sync_echo", description = "Client echoed C09 right after a server slot sync (NoSlotSet)", setback = 6, decay = 0.15)
public class SlotSyncEcho extends Check implements PacketReceiveListener, PacketSendListener {

    private long echoWindowMs;
    private long evalWindowMs;
    private int minEchoes;
    private long joinGraceMs;

    private long lastServerSync;
    private long evalStart;
    private int echoes;

    public SlotSyncEcho(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketSend(PacketSendEvent event) {
        if (event.getPacketType() != PacketType.Play.Server.HELD_ITEM_CHANGE) return;
        lastServerSync = System.currentTimeMillis();
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.HELD_ITEM_CHANGE) return;

        long now = System.currentTimeMillis();
        if (lastServerSync == 0L || now - lastServerSync > echoWindowMs) {
            // No recent server-initiated slot sync -> an ordinary player hotbar switch.
            reward();
            lastServerSync = 0L;
            return;
        }

        // Consume the sync so one server packet cannot be echoed twice.
        lastServerSync = 0L;

        if (player.packetStateData.lastPacketWasTeleport
                || now - player.joinTime < joinGraceMs) {
            return;
        }

        if (evalStart == 0L || now - evalStart >= evalWindowMs) {
            evalStart = now;
            echoes = 0;
        }
        if (++echoes >= minEchoes) {
            if (flagWithSetback("echoes=" + echoes + "/" + evalWindowMs + "ms")) {
                echoes = 0;
                evalStart = 0L;
            }
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        echoWindowMs = config.getIntElse(path + "echo-window-ms", 80);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 2000);
        minEchoes = config.getIntElse(path + "min-echoes", 2);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

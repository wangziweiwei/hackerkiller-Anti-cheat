package ac.grim.grimac.checks.impl.misc;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.wrapper.configuration.client.WrapperConfigClientPluginMessage;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPluginMessage;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Fingerprints the raw plugin-message channel names used by hacked clients.
 *
 * <p>BetterMyau 1.18.4's NoSlow modes emit a C17 custom-payload packet as part of
 * their "use-state reset" sequence: {@code PREDICTION} sends {@code woshijiejue},
 * {@code GRIM} sends {@code 许锦良} and {@code HYTBW32} sends {@code sbhyt}. These are
 * empty payloads on client-only channels; no vanilla client or ordinary mod ever
 * opens them. Unlike the brand/mod-list audit in {@link ModListAudit}, this check
 * looks at the channel name itself rather than scanning payload strings, so a
 * Chinese channel name (which the ASCII string extractor would discard) is caught.
 *
 * <p>A match is a direct, non-statistical fingerprint: one observation is enough
 * to flag and set back. Channels are exact-matched (case-insensitively) to avoid
 * accidentally flagging an innocent channel that merely contains a blacklisted
 * substring.
 */
@CheckData(name = "CheatPayloadChannel", stableKey = "grim.hardened.cheat_payload_channel", description = "Known hacked-client custom plugin channels (BetterMyau C17)", setback = 10, decay = 0.05)
public class CheatPayloadChannel extends Check implements PacketReceiveListener {

    private static final List<String> DEFAULT_CHANNELS = Arrays.asList(
            "woshijiejue",   // BetterMyau NoSlow PREDICTION
            "sbhyt",         // BetterMyau NoSlow HYTBW32
            "\u8bb8\u9526\u826f",   // 许锦良 - BetterMyau NoSlow GRIM
            "minecraft:test", // EdMoonlight b20261222 NoSlowdown HYT / InventoryUtil.swap DiscardedPayload
            "test:test",      // EdMoonlight b20261222 InventoryUtil.swap DiscardedPayload
            "test"            // SilenceFix-hyt Disabler 1.8.9 C17("test") empty payload on RELEASE_USE_ITEM cancel
    );

    private List<String> banned = DEFAULT_CHANNELS;

    /** One alert per channel per session is enough for a deterministic fingerprint. */
    private final Set<String> reported = new HashSet<>();

    public CheatPayloadChannel(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() == PacketType.Play.Client.PLUGIN_MESSAGE) {
            handle(new WrapperPlayClientPluginMessage(event).getChannelName());
        } else if (event.getPacketType() == PacketType.Configuration.Client.PLUGIN_MESSAGE) {
            handle(new WrapperConfigClientPluginMessage(event).getChannelName());
        }
    }

    private void handle(String channel) {
        if (channel == null || channel.isEmpty()) return;
        String lower = channel.toLowerCase(Locale.ROOT);
        for (String bannedChannel : banned) {
            if (bannedChannel != null && !bannedChannel.isEmpty() && lower.equals(bannedChannel.toLowerCase(Locale.ROOT))) {
                if (reported.add(lower)) {
                    flagWithSetback("custom channel " + channel);
                }
                return;
            }
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        List<String> configured = config.getStringListElse(getConfigName() + ".banned-channels", DEFAULT_CHANNELS);
        List<String> normalized = new ArrayList<>();
        for (String value : configured) {
            if (value != null && !value.isEmpty()) normalized.add(value.toLowerCase(Locale.ROOT));
        }
        banned = normalized;
    }
}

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

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Fingerprints the private "Rewound" plugin-message protocol shipped by Moon Client 4.1.1.
 *
 * <p>In the reconstructed 4.1.1 source ({@code MoonClass_bImpl_vn} and
 * {@code MoonClass_a}), the client registers a family of private channels at join:
 * {@code rewound:hello}, {@code rewound:register}, {@code rewound:ping},
 * {@code rewound:party_info}, {@code rewound:player_info}, {@code rewound:location},
 * {@code rewound:game_start}, {@code rewound:game_finish}, {@code rewound:game_rejoin}
 * and {@code rewound:pit_events}. Registration is sent as
 * {@code C17("REGISTER", "rewound:...\0rewound:...")} and the handshake as
 * {@code C17("rewound:hello")}; outbound payloads go through the same channel family.</p>
 *
 * <p>{@link CheatPayloadChannel} exact-matches individual channel names, which cannot
 * cover a versioned channel family without enumerating every suffix. Rewound is a
 * Moon-Client-only protocol (The Pit / Rewound servers): no vanilla client or ordinary
 * Fabric/Forge mod implements it, so either a {@code rewound:*} channel name or a
 * {@code rewound:*} entry inside a REGISTER payload is a deterministic, zero-false-positive
 * fingerprint. One alert per session is sufficient.</p>
 */
@CheckData(name = "RewoundProtocolFingerprint", stableKey = "grim.hardened.rewound_protocol_fingerprint", description = "Moon Client 4.1.1 private rewound:* plugin-message protocol", setback = 10, decay = 0.05)
public class RewoundProtocolFingerprint extends Check implements PacketReceiveListener {

    private static final List<String> DEFAULT_PREFIXES = Arrays.asList("rewound:");
    private static final List<String> REGISTER_CHANNELS = Arrays.asList("register", "minecraft:register");

    private List<String> prefixes = DEFAULT_PREFIXES;
    private boolean reported;

    public RewoundProtocolFingerprint(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (reported) return;
        if (event.getPacketType() == PacketType.Play.Client.PLUGIN_MESSAGE) {
            WrapperPlayClientPluginMessage packet = new WrapperPlayClientPluginMessage(event);
            handle(packet.getChannelName(), packet.getData());
        } else if (event.getPacketType() == PacketType.Configuration.Client.PLUGIN_MESSAGE) {
            WrapperConfigClientPluginMessage packet = new WrapperConfigClientPluginMessage(event);
            handle(packet.getChannelName(), packet.getData());
        }
    }

    private void handle(String channel, byte[] data) {
        if (channel == null || channel.isEmpty()) return;
        String lower = channel.toLowerCase(Locale.ROOT);

        String evidence = matchPrefix(lower);
        if (evidence == null && REGISTER_CHANNELS.contains(lower) && data != null && data.length > 0) {
            // 1.8.9 REGISTER payload is a NUL-separated list of channel names.
            String payload = new String(data, StandardCharsets.UTF_8);
            for (String entry : payload.split("\0")) {
                evidence = matchPrefix(entry.toLowerCase(Locale.ROOT));
                if (evidence != null) break;
            }
        }

        if (evidence != null) {
            reported = true;
            flagWithSetback("channel " + evidence);
        }
    }

    private String matchPrefix(String lower) {
        if (lower == null) return null;
        for (String prefix : prefixes) {
            if (prefix != null && !prefix.isEmpty() && lower.startsWith(prefix)) return lower;
        }
        return null;
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        List<String> configured = config.getStringListElse(getConfigName() + ".prefixes", DEFAULT_PREFIXES);
        List<String> normalized = new ArrayList<>();
        for (String value : configured) {
            if (value != null && !value.isEmpty()) normalized.add(value.toLowerCase(Locale.ROOT));
        }
        prefixes = normalized;
    }
}

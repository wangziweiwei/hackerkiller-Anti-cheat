package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PreViaPacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientPlayerInput;
import org.jetbrains.annotations.NotNull;

/**
 * Detects epsilon's {@code InputDisabler} (and the equivalent CubeCraft GuiMove
 * disabler): while a container GUI is open and the player is walking (gui move),
 * the client sends an all-empty {@code ServerboundPlayerInputPacket} right before a
 * container click and restores the real input one tick later.
 *
 * <p>In vanilla 1.21.2+ the input packet is only sent on change. Opening a GUI
 * clears the input and closing it (CLOSE_WINDOW) restores it. While the GUI stays
 * open, vanilla can never go from an empty input back to a non-empty one:
 * keyboard movement is captured by the screen. The spoof therefore leaves the
 * exact sequence
 * {@code PLAYER_INPUT(empty) -> CLICK_WINDOW -> PLAYER_INPUT(non-empty)}
 * with no CLOSE_WINDOW in between, which a real client cannot produce.
 *
 * <p>Aggregated: two complete sequences within the evaluation window.
 */
@CheckData(name = "ContainerInputSpoof", stableKey = "grim.hardened.container_input_spoof",
        description = "Empty player input before a container click, then non-empty input restored while the GUI stayed open",
        setback = 6, decay = 0.15)
public class ContainerInputSpoof extends Check implements PreViaPacketReceiveListener {

    private int clickWindowMs = 250;
    private int restoreWindowMs = 300;
    private int minHits = 2;
    private int evalWindowMs = 60000;
    private long joinGraceMs = 5000;

    private boolean lastInputEmpty;
    private long lastEmptyAt;
    private boolean pendingClick;
    private long pendingClickAt;
    private long evalStart;
    private int hits;

    public ContainerInputSpoof(GrimPlayer player) {
        super(player);
    }

    @Override
    public boolean isApplicable() {
        return player.getClientVersion().isNewerThanOrEquals(ClientVersion.V_1_21_2);
    }

    @Override
    public void onPreViaPacketReceive(@NotNull PacketReceiveEvent event) {
        if (event.isCancelled()) return;
        long now = System.currentTimeMillis();
        PacketTypeCommon type = event.getPacketType();

        if (type == PacketType.Play.Client.CLOSE_WINDOW) {
            pendingClick = false;
            return;
        }

        if (type == PacketType.Play.Client.CLICK_WINDOW) {
            // Clicking outside the GUI (slot -999) closes the screen without a
            // container close packet in some versions; do not arm on it.
            WrapperPlayClientClickWindow click = new WrapperPlayClientClickWindow(event);
            if (click.getSlot() == -999) return;
            pendingClick = lastInputEmpty && now - lastEmptyAt <= clickWindowMs;
            pendingClickAt = now;
            return;
        }

        if (type != PacketType.Play.Client.PLAYER_INPUT) return;

        WrapperPlayClientPlayerInput input = new WrapperPlayClientPlayerInput(event);
        boolean empty = !input.isForward() && !input.isBackward() && !input.isLeft() && !input.isRight()
                && !input.isJump() && !input.isShift() && !input.isSprint();

        if (empty) {
            lastInputEmpty = true;
            lastEmptyAt = now;
            return;
        }

        boolean restored = lastInputEmpty && pendingClick && now - pendingClickAt <= restoreWindowMs;
        lastInputEmpty = false;
        pendingClick = false;
        if (!restored) return;
        if (now - player.joinTime < joinGraceMs) return;

        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            hits = 0;
        }
        if (++hits >= minHits) {
            hits = 0;
            evalStart = now;
            flagWithSetback("non-empty input restored " + (now - pendingClickAt) + "ms after click");
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        clickWindowMs = config.getIntElse(path + "click-window-ms", 250);
        restoreWindowMs = config.getIntElse(path + "restore-window-ms", 300);
        minHits = config.getIntElse(path + "min-hits", 2);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 60000);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

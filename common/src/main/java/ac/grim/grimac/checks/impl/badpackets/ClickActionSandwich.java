package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientClickWindow;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

/**
 * Detects an inventory click sandwiched between two opposite sprint/sneak entity
 * actions within a few milliseconds - the signature of OpenHachimi's
 * {@code Disabler.multiActionsC} and similar Grim inventory-state desync modules.
 *
 * <p>OpenHachimi's {@code onSendImmediately} emits, for every {@code ClickSlot}
 * (CLICK_WINDOW), the exact sequence
 * {@code ClientCommand(START_SPRINTING) -> ClickSlot -> ClientCommand(STOP_SPRINTING)}
 * (or the reverse) to make the server's predicted sprint/inventory state diverge
 * from the client's. Vanilla never emits an opposite sprint toggle immediately
 * before AND after a single inventory click, let alone repeatedly.
 *
 * <p>Duplicate sprint/sneak states are already covered by {@code BadPacketsF/G},
 * and rapid valid-alternating bursts around an attack by {@code SprintToggleSpam}.
 * This check targets the deterministic click-in-the-middle packet order, which
 * neither of those sees: the two toggles are legitimate opposites and there is no
 * attack involved.
 */
@CheckData(name = "ClickActionSandwich", stableKey = "grim.hardened.click_action_sandwich", description = "Inventory click sandwiched by opposite sprint/sneak toggles (OpenHachimi Disabler)", setback = 6, decay = 0.15)
public class ClickActionSandwich extends Check implements PacketReceiveListener {

    private long sandwichWindowMs = 30;
    private long evalWindowMs = 2000;
    private int minSandwiches = 3;

    /** Direction of the most recent sprint/sneak toggle: +1 start, -1 stop, 0 none. */
    private int lastState;
    private long lastStateAt;

    /** A click that occurred immediately after a toggle, waiting for its opposite partner. */
    private boolean pendingClick;
    private int pendingDirection;
    private long pendingClickAt;

    private long evalStart;
    private int sandwiches;

    public ClickActionSandwich(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();
        if (evalStart == 0L || now - evalStart >= evalWindowMs) {
            evalStart = now;
            sandwiches = 0;
        }

        PacketTypeCommon type = event.getPacketType();

        if (type == PacketType.Play.Client.CLICK_WINDOW) {
            if (new WrapperPlayClientClickWindow(event).getWindowId() < 0) return;
            if (lastState != 0 && now - lastStateAt <= sandwichWindowMs) {
                pendingClick = true;
                pendingDirection = lastState;
                pendingClickAt = now;
            }
            return;
        }

        if (type != PacketType.Play.Client.ENTITY_ACTION) return;
        WrapperPlayClientEntityAction.Action action = new WrapperPlayClientEntityAction(event).getAction();
        int direction;
        if (action == WrapperPlayClientEntityAction.Action.START_SPRINTING
                || action == WrapperPlayClientEntityAction.Action.START_SNEAKING) {
            direction = 1;
        } else if (action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING
                || action == WrapperPlayClientEntityAction.Action.STOP_SNEAKING) {
            direction = -1;
        } else {
            return;
        }

        if (pendingClick && now - pendingClickAt <= sandwichWindowMs
                && direction != pendingDirection) {
            // Opposite toggle right after the click: a complete sandwich.
            if (++sandwiches >= minSandwiches) {
                if (flagWithSetback("sandwiches=" + sandwiches + "/" + evalWindowMs + "ms")) {
                    reset();
                }
            }
            pendingClick = false;
            lastState = direction;
            lastStateAt = now;
            return;
        }

        // A non-opposite toggle (or one too late) invalidates the pending click.
        pendingClick = false;
        lastState = direction;
        lastStateAt = now;
    }

    private void reset() {
        evalStart = 0L;
        sandwiches = 0;
        pendingClick = false;
        lastState = 0;
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        sandwichWindowMs = config.getIntElse(path + "sandwich-window-ms", 30);
        evalWindowMs = config.getIntElse(path + "eval-window-ms", 2000);
        minSandwiches = config.getIntElse(path + "min-sandwiches", 3);
    }
}

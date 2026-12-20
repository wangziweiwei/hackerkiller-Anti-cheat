package ac.grim.grimac.checks.impl.movement;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PostPredictionListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.update.PredictionComplete;
import com.github.retrooper.packetevents.protocol.player.GameMode;

import java.util.ArrayDeque;

/**
 * Detects NoSlow modes that cancel the item-use slowdown only every other tick.
 *
 * <p>MoonLight's {@code NoSlow: Grim30} (and its Prime ancestor, rewritten against
 * Grim 2.3.65) never skips the slowdown on two consecutive ticks. The stock
 * {@link NoSlow} check only flags when {@code bestOffset} is above the threshold on
 * two consecutive predictions, so a client that alternates "full speed" and "slowed"
 * ticks - literally {@code cancelledLast = !cancelledLast} - never trips it even
 * though it keeps roughly half of the movement speed while eating, blocking or
 * drawing a bow.</p>
 *
 * <p>On the wire the pattern is a prediction offset that spikes above a wide
 * threshold on every other tick of an active item use. A legitimate client's
 * prediction matches to within a fraction of a millimetre (the threshold here is
 * 0.01 blocks, two orders of magnitude above the movement epsilon). Network jitter
 * can produce a single bad prediction, but not a staircase of isolated spikes that
 * never appears twice in a row. A run of two consecutive spikes is deliberately
 * ignored here - that pattern is what {@link NoSlow} and Simulation already flag,
 * and keeping this check to the strict alternation shape avoids duplicate alerts.</p>
 *
 * <p>State is dropped whenever the server no longer believes an item is being used,
 * so a different use session cannot borrow spikes from the previous one. Exemptions:
 * join grace, spectator, vehicles and gliding.</p>
 */
@CheckData(name = "NoSlowAlternation", stableKey = "grim.hardened.no_slow_alternation", description = "Alternating item-use prediction offsets (pulsing NoSlow that dodges the consecutive-tick check)", setback = 8, decay = 0.15)
public class NoSlowAlternation extends Check implements PostPredictionListener {

    private double minOffset = 0.01;
    private int minHigh = 5;
    private int windowTicks = 24;
    private long joinGraceMs = 5000;

    private final ArrayDeque<Boolean> window = new ArrayDeque<>();
    private int highCount;

    public NoSlowAlternation(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPredictionComplete(final PredictionComplete predictionComplete) {
        if (!predictionComplete.isChecked()) return;

        long now = System.currentTimeMillis();
        if (player.disableGrim
                || now - player.joinTime < joinGraceMs
                || player.gamemode == GameMode.SPECTATOR
                || player.inVehicle()
                || player.isGliding || player.wasGliding
                || !player.packetStateData.isSlowedByUsingItem()) {
            reset();
            return;
        }

        boolean high = predictionComplete.getOffset() >= minOffset;
        window.addLast(high);
        if (high) highCount++;
        while (window.size() > windowTicks) {
            if (Boolean.TRUE.equals(window.removeFirst())) highCount--;
        }

        if (highCount < minHigh) return;

        // Count the longest run of consecutive high ticks currently in the window.
        int run = 0;
        int maxRun = 0;
        for (Boolean b : window) {
            if (Boolean.TRUE.equals(b)) {
                run++;
                if (run > maxRun) maxRun = run;
            } else {
                run = 0;
            }
        }

        // Two consecutive spikes belong to the stock NoSlow / Simulation pipeline.
        if (maxRun >= 2) return;

        if (flagWithSetback(String.format("high=%d/%d alternating, offset=%.4f",
                highCount, window.size(), predictionComplete.getOffset()))) {
            reset();
        }
    }

    private void reset() {
        window.clear();
        highCount = 0;
    }

    @Override
    public void onReload(ConfigManager config) {
        String prefix = getConfigName() + ".";
        minOffset = config.getDoubleElse(prefix + "min-offset", 0.01);
        minHigh = config.getIntElse(prefix + "min-high", 5);
        windowTicks = config.getIntElse(prefix + "window-ticks", 24);
        joinGraceMs = config.getIntElse(prefix + "join-grace-ms", 5000);
    }
}

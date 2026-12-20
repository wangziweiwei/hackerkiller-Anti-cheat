package ac.grim.grimac.checks.impl.misc;

import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.player.GrimPlayer;

/**
 * Violation source for the {@code /rp <number>} player report system.
 *
 * <p>A report is not a cheat detection, but it is conclusive player-supplied evidence that
 * has to add to the reported player's VL so the tiered suspicion system can react to mass
 * reports. The check has no packet listener: the report command invokes
 * {@link #flagReport(int, String, String, int)} explicitly.
 *
 * <p>The visible flag adds one VL to this check (and emits the usual staff alert), while the
 * remaining {@code vl - 1} points are folded into the suspicion manager's bonus VL pool so a
 * single report adds exactly the configured {@code report.vl} amount.
 */
@CheckData(name = "PlayerReport", stableKey = "grim.hardened.player_report", description = "Player was reported by another player", setback = 10, decay = 0.0)
public class PlayerReport extends Check {

    public PlayerReport(GrimPlayer player) {
        super(player);
    }

    public boolean flagReport(int number, String reporter, String reason, int vl) {
        String detail = "reporter=" + reporter + ", target=#" + number
                + (reason == null || reason.isBlank() ? "" : ", reason=" + reason);
        boolean flagged = flag(detail);
        if (flagged && vl > 1) {
            player.punishmentManager.getSuspicion().addBonusVl(vl - 1);
        }
        return flagged;
    }
}

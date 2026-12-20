package ac.grim.grimac.command.commands;

import ac.grim.grimac.GrimAPI;
import ac.grim.grimac.checks.impl.misc.PlayerReport;
import ac.grim.grimac.command.BuildableCommand;
import ac.grim.grimac.platform.api.manager.cloud.CloudPlatformCommandArguments;
import ac.grim.grimac.platform.api.player.PlatformPlayer;
import ac.grim.grimac.platform.api.sender.Sender;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.anticheat.MessageUtil;
import org.incendo.cloud.CommandManager;
import org.incendo.cloud.context.CommandContext;
import org.incendo.cloud.parser.standard.IntegerParser;
import org.incendo.cloud.parser.standard.StringParser;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@code /rp} — report an online player by their assigned number.
 *
 * <ul>
 *   <li>{@code /rp} lists every online player together with their number;</li>
 *   <li>{@code /rp <number> [reason]} reports that player and adds {@code report.vl} VL
 *       to them (see {@link PlayerReport}).</li>
 * </ul>
 *
 * Numbers are managed by {@link ac.grim.grimac.manager.PlayerNumberManager} and are always a
 * compact {@code 1..N} range based on the online player count.
 */
public class PlayerReportCommand implements BuildableCommand {

    private final Map<UUID, Long> lastReport = new ConcurrentHashMap<>();

    @Override
    public void register(CommandManager<Sender> commandManager, CloudPlatformCommandArguments arguments) {
        commandManager.command(
                commandManager.commandBuilder("rp")
                        .optional("number", IntegerParser.integerParser(1, Integer.MAX_VALUE))
                        .optional("reason", StringParser.greedyStringParser())
                        .handler(this::handle));
    }

    private void handle(@NotNull CommandContext<Sender> context) {
        Sender sender = context.sender();
        Integer number = context.getOrDefault("number", null);
        String reason = context.getOrDefault("reason", "");

        if (number == null) {
            sendList(sender);
            return;
        }

        if (reason == null) reason = "";
        if (reason.length() > 100) reason = reason.substring(0, 100);

        GrimAPI.INSTANCE.getPlayerNumberManager().syncWithOnline();
        UUID targetUuid = GrimAPI.INSTANCE.getPlayerNumberManager().getPlayer(number);

        if (targetUuid == null) {
            send(sender, "report-not-found",
                    "%prefix% &cNo player with report number #%number% is online.",
                    "%number%", String.valueOf(number));
            return;
        }

        if (sender.isPlayer() && targetUuid.equals(sender.getUniqueId())) {
            send(sender, "report-self", "%prefix% &cYou cannot report yourself.");
            return;
        }

        PlatformPlayer targetPlatformPlayer = GrimAPI.INSTANCE.getPlatformPlayerFactory().getFromUUID(targetUuid);
        GrimPlayer target = GrimAPI.INSTANCE.getPlayerDataManager().getPlayer(targetUuid);
        if (targetPlatformPlayer == null || !targetPlatformPlayer.isOnline() || target == null) {
            send(sender, "report-not-found",
                    "%prefix% &cNo player with report number #%number% is online.",
                    "%number%", String.valueOf(number));
            return;
        }

        long now = System.currentTimeMillis();
        if (sender.isPlayer()) {
            long cooldownMs = Math.max(0, GrimAPI.INSTANCE.getConfigManager().getConfig()
                    .getIntElse("report.cooldown-ms", 30000));
            Long last = lastReport.get(sender.getUniqueId());
            if (last != null && now - last < cooldownMs) {
                long remaining = (cooldownMs - (now - last) + 999L) / 1000L;
                send(sender, "report-cooldown",
                        "%prefix% &cPlease wait %seconds%s before reporting again.",
                        "%seconds%", String.valueOf(remaining));
                return;
            }
            if (lastReport.size() > 512) {
                lastReport.entrySet().removeIf(e -> now - e.getValue() >= cooldownMs);
            }
            lastReport.put(sender.getUniqueId(), now);
        }

        int vl = Math.max(1, GrimAPI.INSTANCE.getConfigManager().getConfig().getIntElse("report.vl", 5));

        PlayerReport check = null;
        for (ac.grim.grimac.api.AbstractCheck candidate : target.getChecks()) {
            if (candidate instanceof PlayerReport report) {
                check = report;
                break;
            }
        }
        if (check != null) {
            check.flagReport(number, sender.getName(), reason, vl);
        } else {
            // Should not happen: PlayerReport is registered in CheckManager for every player.
            target.punishmentManager.getSuspicion().addBonusVl(vl);
        }

        send(sender, "report-success",
                "%prefix% &fReported &b%player% &7(#%number%)&f. Their VL increased by &c%vl%&f.",
                "%player%", Objects.requireNonNullElse(targetPlatformPlayer.getName(), "?"),
                "%number%", String.valueOf(number),
                "%vl%", String.valueOf(vl));
    }

    private void sendList(Sender sender) {
        GrimAPI.INSTANCE.getPlayerNumberManager().syncWithOnline();
        Map<Integer, String> players = GrimAPI.INSTANCE.getPlayerNumberManager().snapshot();
        if (players.isEmpty()) {
            send(sender, "report-list-empty", "%prefix% &7No players are currently numbered.");
            return;
        }

        send(sender, "report-list-header", "%prefix% &fOnline players:");
        for (Map.Entry<Integer, String> entry : players.entrySet()) {
            send(sender, "report-list-entry", "&b#%number% &f%player%",
                    "%number%", String.valueOf(entry.getKey()),
                    "%player%", entry.getValue());
        }
    }

    private void send(Sender sender, String key, String fallback, String... replacements) {
        String message = GrimAPI.INSTANCE.getConfigManager().getConfig().getStringElse(key, fallback);
        for (int i = 0; i + 1 < replacements.length; i += 2) {
            message = message.replace(replacements[i], replacements[i + 1]);
        }
        message = Objects.requireNonNullElse(MessageUtil.replacePlaceholders(sender, message), message);
        sender.sendMessage(MessageUtil.miniMessage(message));
    }
}

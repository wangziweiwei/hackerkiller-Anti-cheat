package ac.grim.grimac.checks.impl.badpackets;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import ac.grim.grimac.utils.AttackPacketUtil;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.packettype.PacketTypeCommon;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

/**
 * Detects the short SuperKnockback burst used by WurstB+ Plus v1.6.0 (and its
 * SuperbounceCRK ancestor): on an attack the client stops sprinting and then
 * re-sends the sprint state a couple of times inside the same tick, for example
 * {@code STOP_SPRINTING -> START_SPRINTING -> STOP_SPRINTING -> START_SPRINTING}
 * (three or four action packets), to re-trigger the knockback boost.
 *
 * <p>{@link SprintToggleSpam} was tuned for the six-plus toggle storm and needs
 * {@code max-toggles = 6} in a 150 ms window, so a single attack producing only
 * four toggles never reaches it and the attack cadence (about once per 600 ms)
 * keeps resetting the window. This check sits below that threshold: a vanilla
 * client sends at most one sprint action per tick and a human cannot alternate
 * the sprint flag three times within 120 ms of an attack. Two such bursts inside
 * the evaluation window flag.
 */
@CheckData(name = "SprintFlipBurst", stableKey = "grim.hardened.sprint_flip_burst", description = "Attack followed by three or more sprint toggles inside a tick (WurstB+ SuperKnockback packet mode)", setback = 6, decay = 0.15)
public class SprintFlipBurst extends Check implements PacketReceiveListener {

    private long windowMs = 120;
    private int minActions = 3;
    private int requiredEvents = 2;
    private long evalWindowMs = 5000;
    private long flagCooldownMs = 1500;
    private long joinGraceMs = 5000;

    private long attackAt;
    private int actionsAfterAttack;
    private boolean sawStop;
    private boolean sawStart;
    private boolean recorded;

    private long rollingStart;
    private int rollingCount;
    private boolean rollingStop;
    private boolean rollingStartSeen;

    private long evalStart;
    private int events;
    private long lastFlag;

    public SprintFlipBurst(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        long now = System.currentTimeMillis();

        if (now - player.joinTime < joinGraceMs) {
            clearAll();
            return;
        }

        if (AttackPacketUtil.isAttack(event)) {
            // actions may also arrive just before the attack packet
            if (now - rollingStart <= windowMs && rollingCount >= minActions
                    && rollingStop && rollingStartSeen) {
                recordEvent(now, rollingCount, now - rollingStart);
            }
            attackAt = now;
            actionsAfterAttack = 0;
            sawStop = false;
            sawStart = false;
            recorded = false;
            return;
        }

        PacketTypeCommon type = event.getPacketType();
        if (type != PacketType.Play.Client.ENTITY_ACTION) return;

        WrapperPlayClientEntityAction.Action action =
                new WrapperPlayClientEntityAction(event).getAction();
        if (action != WrapperPlayClientEntityAction.Action.START_SPRINTING
                && action != WrapperPlayClientEntityAction.Action.STOP_SPRINTING) {
            return;
        }

        if (now - rollingStart > windowMs) {
            rollingStart = now;
            rollingCount = 0;
            rollingStop = false;
            rollingStartSeen = false;
        }
        rollingCount++;
        if (action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) rollingStop = true;
        else rollingStartSeen = true;

        if (attackAt != 0L && now - attackAt <= windowMs) {
            actionsAfterAttack++;
            if (action == WrapperPlayClientEntityAction.Action.STOP_SPRINTING) sawStop = true;
            else sawStart = true;

            if (!recorded && actionsAfterAttack >= minActions && sawStop && sawStart) {
                recorded = true;
                recordEvent(now, actionsAfterAttack, now - attackAt);
            }
        }
    }

    private void recordEvent(long now, int count, long spanMs) {
        if (evalStart == 0L || now - evalStart > evalWindowMs) {
            evalStart = now;
            events = 0;
        }
        events++;
        if (events >= requiredEvents && now - lastFlag >= flagCooldownMs) {
            lastFlag = now;
            evalStart = 0L;
            events = 0;
            flagWithSetback("sprint flips=" + count + " in " + spanMs + "ms");
        }
    }

    private void clearAll() {
        attackAt = 0L;
        actionsAfterAttack = 0;
        sawStop = false;
        sawStart = false;
        recorded = false;
        rollingStart = 0L;
        rollingCount = 0;
        rollingStop = false;
        rollingStartSeen = false;
    }

    @Override
    public void onReload(ConfigManager config) {
        windowMs = config.getIntElse(getConfigName() + ".window-ms", 120);
        minActions = config.getIntElse(getConfigName() + ".min-actions", 3);
        requiredEvents = config.getIntElse(getConfigName() + ".required-events", 2);
        evalWindowMs = config.getIntElse(getConfigName() + ".eval-window-ms", 5000);
        flagCooldownMs = config.getIntElse(getConfigName() + ".flag-cooldown-ms", 1500);
        joinGraceMs = config.getIntElse(getConfigName() + ".join-grace-ms", 5000);
    }
}

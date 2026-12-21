package ac.grim.grimac.checks.impl.elytra;

import ac.grim.grimac.api.config.ConfigManager;
import ac.grim.grimac.checks.Check;
import ac.grim.grimac.checks.CheckData;
import ac.grim.grimac.checks.type.PacketReceiveListener;
import ac.grim.grimac.player.GrimPlayer;
import com.github.retrooper.packetevents.event.PacketReceiveEvent;
import com.github.retrooper.packetevents.protocol.packettype.PacketType;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.play.client.WrapperPlayClientEntityAction;

/**
 * Detects the doubled elytra deploy sent by LiquidBounce NextGen's {@code AutoMace}.
 *
 * <p>{@code ModuleAutoMace.startGlide()} equips an elytra and then does:
 * <pre>{@code
 *   if (!usableWings(...) || !p.tryToStartFallFlying()) { restoreChest(p); return false; }
 *   p.connection.send(new ServerboundPlayerCommandPacket(p, Action.START_FALL_FLYING));
 * }</pre>
 * On modern versions {@code LocalPlayer.tryToStartFallFlying()} already emits a
 * {@code START_FALL_FLYING} command when it flips the shared flag; the explicit
 * {@code send(...)} then emits a second one. The server therefore receives two
 * {@code START_FALL_FLYING} entity actions within the same tick / a few milliseconds.
 *
 * <p>A vanilla client sends exactly one deploy per glide and must land before it can
 * deploy again, so two deploys inside {@code window-ms} are impossible. The existing
 * {@link FlyElytraAbuse} only counts deploys over a whole second with a threshold of
 * three, so this fast double-deploy slips past it. Requiring {@code min-pairs}
 * occurrences absorbs a rare one-off duplicate caused by a client resend.
 */
@CheckData(name = "ElytraDeployDesync", stableKey = "grim.hardened.elytra_deploy_desync", description = "Two START_FALL_FLYING actions in one tick (AutoMace forced glide)", setback = 4, decay = 0.2)
public class ElytraDeployDesync extends Check implements PacketReceiveListener {

    private long windowMs;
    private int minPairs;
    private long joinGraceMs;

    private long firstDeploy;
    private int deploysInWindow;
    private int pairs;
    private long lastFlag;

    public ElytraDeployDesync(GrimPlayer player) {
        super(player);
    }

    @Override
    public void onPacketReceive(PacketReceiveEvent event) {
        if (event.getPacketType() != PacketType.Play.Client.ENTITY_ACTION) return;
        // 1.8 clients have no elytra deploy packet at all.
        if (player.getClientVersion().isOlderThanOrEquals(ClientVersion.V_1_8)) return;
        if (new WrapperPlayClientEntityAction(event).getAction()
                != WrapperPlayClientEntityAction.Action.START_FLYING_WITH_ELYTRA) return;

        long now = System.currentTimeMillis();
        if (now - player.joinTime < joinGraceMs) return;

        if (firstDeploy == 0L || now - firstDeploy > windowMs) {
            firstDeploy = now;
            deploysInWindow = 1;
            return;
        }

        // Second deploy inside the window: no normal client can do this.
        pairs++;
        firstDeploy = 0L;
        deploysInWindow = 0;

        if (pairs >= minPairs) {
            if (now - lastFlag >= windowMs) {
                if (flagWithSetback("deploys<= " + windowMs + "ms pairs=" + pairs)) {
                    pairs = 0;
                    lastFlag = now;
                }
            } else {
                pairs = 0;
            }
        } else {
            reward();
        }
    }

    @Override
    public void onReload(ConfigManager config) {
        super.onReload(config);
        String path = getConfigName() + ".";
        windowMs = config.getIntElse(path + "window-ms", 50);
        minPairs = config.getIntElse(path + "min-pairs", 2);
        joinGraceMs = config.getIntElse(path + "join-grace-ms", 5000);
    }
}

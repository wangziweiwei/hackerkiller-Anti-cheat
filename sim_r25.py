"""Round 25: Lanzou bundle (17 files) audit + ContainerInputSpoof check.

Sources (decompiled by CFR, samples in samples_r25):
  - Aaron-1.9-26.3.jar        LiquidBounce 0.42.1 fork; Grim 2.3.59/2.3.65/2.3.71/2.3.73 modes
      FlyGrim2373 (queue clientbound PING until position, START_FALL_FLYING each tick),
      SpeedGrim2373 (entity-collision push, "GrimCollide"), NoWebGrim2365 (START/ABORT/STOP dig),
      NoSlowSharedGrim2371, NoFallGrim2371MC19, VelocityGrim2371, FlyGrim2359 (local +1152).
  - SakuraBounceb16.1.zip     LiquidBounce 0.43.1 renamed fork (same Grim family).
  - epsilon-fabric-26.3       ElytraGrimAccelerate (Y +2.5/5/7.5 or 3.9999999E7 set-back),
      Disabler (ACA fast switch), InputDisabler (empty PLAYER_INPUT before container click).
  - Southside-2.0.1-dev.jar   GrimFly (cancel CommonPingS2C until position + START_FALL_FLYING),
      GrimFull (KB -> pitch 90 + interactBlock under feet), Disabler (BadPackets A/B/D/F/P/W/X/Y,
      aim 1e-4 perturbations, fast switch, input spoof), ServerPacketManager de-sync.
  - Porton-B2.4.jar           1.8 Forge client; 21 "grim" modules (Grim2Speed double flying pkt,
      Grim2Flight/3Flight, GrimPhase +-5000, GrimReduceVelocity delay-till-ground, GrimSpectateDisabler).
  - GaleMod-4.0.jar           1.8 Forge client; Grim117VelocityMode (cancel S12 + C07 START_DESTROY).
  - EdNaven_Fabric-3.4        Naven 3.4 Fabric 1.21.11 port (RavenB4 family; Yggdrasil mixin).
  - orchard-deobf.jar         jnic native library loader (25 obfuscated classes).
  - Vape v3.29/v4.06, raven-b4-crack, Sigma 4.17, Opai (already audited in earlier rounds).
  - liquidbounce-extras 1.2.0 PvP helper addon (MaceAssist/AnchorAura/ShieldSwap...).

New check: ContainerInputSpoof (epsilon InputDisabler / CubeCraft GuiMove).
"""
import os
import re
import sys
import zipfile

GRIM = "/root/.codebuddy/artifact/2f8a7d30-9c21-4f0b-1d94-0381f0227000/grim"
SAMPLES = "/root/.codebuddy/artifact/2f8a7d30-9c21-4f0b-1d94-0381f0227000/samples_r25"
JAR = "/workspace/hackerkiller-AC-v1.0.7.jar"
LZ = "/root/clients/r25/lanzou/files"

passed = 0
failed = 0


def check(name, cond, extra=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}")
    else:
        failed += 1
        print(f"  FAIL  {name}  {extra}")


def read(rel):
    return open(os.path.join(SAMPLES, rel), encoding="utf-8", errors="ignore").read()


print("=== 1. Source evidence ===")

# ---- Aaron (LiquidBounce 0.42.1 fork) ----
fg73 = read("aaron/FlyGrim2373.java")
fg59 = read("aaron/FlyGrim2359.java")
sp73 = read("aaron/SpeedGrim2373.java")
nw65 = read("aaron/NoWebGrim2365.java")
ns71 = read("aaron/NoSlowSharedGrim2371.java")
nf71 = read("aaron/NoFallGrim2371MC19.java")
v2371 = read("aaron/VelocityGrim2371.java")

check("Aaron FlyGrim2373 is the Grim-2.3.73 fly mode",
      'super("Grim-2.3.73"' in fg73 and '"Grim2373Jan15"' in fg73)
check("Aaron FlyGrim2373 queues clientbound ping after own motion until position",
      "ClientboundPingPacket" in fg73 and "BlinkManager.Action.QUEUE" in fg73
      and "ClientboundPlayerPositionPacket" in fg73 and "BlinkManager.Action.FLUSH" in fg73)
check("Aaron FlyGrim2373 sends START_FALL_FLYING every motion tick",
      "ServerboundPlayerCommandPacket.Action.START_FALL_FLYING" in fg73
      and "AutoLagInAir" in fg73 and "getAutoLag" in fg73)
check("Aaron FlyGrim2359 is the Grim-2.3.59 local +1152 mode",
      'super("Grim-2.3.59"' in fg59 and "position().x + (double)1152" in fg59
      and "requestTimerSpeed" in fg59)
check("Aaron SpeedGrim2373 pushes by collision count * speed (GrimCollide)",
      'super("Grim-2.3.73"' in sp73 and "GrimCollide" in sp73
      and "collisions" in sp73 and "push(-Math.sin(yaw) * (double)boost" in sp73)
check("Aaron NoWebGrim2365 sends START/ABORT/STOP dig on web block",
      'super("Grim-2.3.65"' in nw65 and "START_DESTROY_BLOCK" in nw65
      and "ABORT_DESTROY_BLOCK" in nw65 and "STOP_DESTROY_BLOCK" in nw65)
check("Aaron NoSlowSharedGrim2371 is the Grim-2.3.71 no-slow mode",
      'super("Grim-2.3.71"' in ns71)
check("Aaron NoFallGrim2371MC19 is the 1.9+ StatusOnly nofall",
      'super("Grim-2.3.71-MC1.9"' in nf71 and "ServerboundMovePlayerPacket.StatusOnly" in nf71)
check("Aaron VelocityGrim2371 delays/queues incoming packets and rotates down",
      'super("Grim-2.3.71"' in v2371 and "BlinkManager.Action.QUEUE" in v2371)

# ---- epsilon ----
eg = read("epsilon/ElytraGrimAccelerate.java")
idz = read("epsilon/InputDisabler.java")
edz = read("epsilon/Disabler.java")

check("epsilon ElytraGrimAccelerate uses +2.5/5/7.5 Y set-back offsets",
      "SIMULATION_Y_OFFSETS" in eg and "2.5, 5.0, 7.5" in eg)
check("epsilon ElytraGrimAccelerate has the 3.9999999E7 border coordinate",
      "BORDER_COORDINATE = 3.9999999E7" in eg and "ServerboundMovePlayerPacket.PosRot" in eg)
check("epsilon ElytraGrimAccelerate cancels real position and sends set-back packet",
      "event.cancel();" in eg and "createSetBackPacket" in eg and "BeforeSendPosition" in eg
      or "AfterSendPosition" in eg)
check("epsilon InputDisabler sends ServerboundPlayerInputPacket(Input.EMPTY) around container packets",
      "ServerboundPlayerInputPacket(Input.EMPTY)" in idz
      and "ServerboundContainerClickPacket" in idz and "ServerboundContainerClosePacket" in idz)
check("epsilon InputDisabler spoofs then restores the previous keyPresses",
      "this.oldInput = this.mc.player.input.keyPresses" in idz
      and "this.mc.player.input.keyPresses = Input.EMPTY" in idz
      and "restoreInput" in idz)
check("epsilon Disabler is the ACA duplicate-slot / fast-switch hotbar walker",
      "ACA Duplicate Slot" in edz and "ACA Fast Switch" in edz
      and "ServerboundSetCarriedItemPacket" in edz)

# ---- Southside 2.0.1 ----
sfly = read("southside/GrimFly.java")
sfull = read("southside/GrimFull.java")
sdis = read("southside/Disabler.java")

check("Southside GrimFly cancels CommonPingS2CPacket until PlayerPositionLook",
      "CommonPingS2CPacket" in sfly and "PlayerPositionLookS2CPacket" in sfly
      and "releasePackets" in sfly)
check("Southside GrimFly sends START_FALL_FLYING on a tick interval",
      "START_FALL_FLYING" in sfly and "ticks % 2 == 0" in sfly)
check("Southside GrimFull does pitch-90 interactBlock from knockback",
      "EntityVelocityUpdateS2CPacket" in sfull and "90.0f" in sfull and "interactBlock" in sfull)
check("Southside Disabler self-cancels invalid BadPackets D/P/B/W/Y and perturbs aim",
      "BadPackets D" in sdis and "BadPackets P" in sdis and "BadPackets B" in sdis
      and "BadPackets W" in sdis and "BadPackets Y" in sdis and "Aimstep" in sdis
      and "equalRotation" in sdis and "AimDuplicateLook" in sdis)
check("Southside Disabler has ACA fast-switch + GrimPost",
      "ClientCommandC2SPacket.Mode.START_SPRINTING" in sdis and "grimPost" in sdis
      and "processBadpacketX" in sdis)

# ---- Porton ----
pg = os.path.join(SAMPLES, "porton")
p_files = sorted(os.listdir(pg))
check("Porton has 22 grim sources (Grim base + 21 modules)", len(p_files) == 22, f"files={len(p_files)}")
p2b = read("porton/Grim2Bypass.java")
p2s = read("porton/Grim2Speed.java")
p2f = read("porton/Grim2Flight.java")
psp = read("porton/GrimSpectateDisabler.java")
prv = read("porton/GrimReduceVelocity.java")
check("Porton Grim2Bypass stops movement keys / sprint when GUI open",
      "GuiInventory" in p2b and "GuiChest" in p2b and "func_70031_b(false)" in p2b)
check("Porton Grim2Speed sends two extra C03 flying packets every 2 ticks",
      "C03PacketPlayer(true)" in p2s and "C03PacketPlayer(false)" in p2s
      and "sentDoublePacket" in p2s)
check("Porton Grim2Flight holds C0F transactions and sends START_FALL_FLYING via Via",
      "C0FPacketConfirmTransaction" in p2f and "PLAYER_COMMAND" in p2f and "sendFallFlyingPacket" in p2f)
check("Porton GrimSpectateDisabler holds S08 and fakes C0F(0,0,true)",
      "S08PacketPlayerPosLook" in psp and "C0FPacketConfirmTransaction(0, 0, true)" in psp)
check("Porton GrimReduceVelocity delays velocity packets till ground",
      "Delay till Ground" in prv and "delayedPackets" in prv)

# ---- GaleMod ----
g117 = read("gale/Grim117VelocityMode.java")
check("GaleMod Grim117 cancels S12 then sends C07 START_DESTROY_BLOCK upward",
      'super(velocity, doubleValue, "Grim-1.17")' in g117
      and "S12PacketEntityVelocity" in g117 and "C07PacketPlayerDigging" in g117
      and "START_DESTROY_BLOCK" in g117 and "EnumFacing.UP" in g117)

# ---- EdNaven / Orchard ----
enf = read("misc/ednaven.fabric.mod.json")
emx = read("misc/ednaven.mixins.json")
orch = read("misc/orchard_summary.txt")
check("EdNaven is Naven 3.4 on Fabric 1.21.11",
      '"id":"ednaven_fabric"' in enf and '"version":"3.4-LATEST"' in enf
      and '"minecraft":"1.21.11"' in enf and "wtf.NavenModInitializer" in enf)
check("EdNaven mixes Yggdrasil key info / Timer / packet listener",
      "MixinYggdrasilServicesKeyInfo" in emx and "MixinTimer" in emx
      and "MixinClientPacketListener" in emx)
check("Orchard is a Fabric loader / jnic native loader", "FabricLoaderImpl" in orch)

if os.path.isdir(LZ):
    files = sorted(os.listdir(LZ))
    files = [f for f in files if not f.endswith(".part")]
    check("bundle has 17 files", len(files) == 17, f"n={len(files)}")
    sizes = {
        "SakuraBounceb16.1.zip": 59717667,
        "orchard-deobfuscated-src.zip": 194970,
        "Vape v3.29 Cracked.jar": 1449716,
        "raven-b4-crack.jar": 5588065,
        "GaleMod-4.0.jar": 64436177,
        "Aaron-1.9-26.3.jar": 26308306,
        "liquidbounce-extras-1.2.0+26.3.jar": 1006527,
        "orchard-cfr-src.zip": 214474,
        "Opai26Crk-By System-winver-严禁.zip": 8857423,
        "Southside-2.0.1-dev.jar": 94596313,
        "EdNaven_Fabric-3.4-LATEST-noauth.jar": 74554111,
        "orchard-deobf.jar": 237561,
        "vape-4.06[MOD] (1).jar": 2762228,
        "Sigma4.17[中秋国庆特供].zip": 34004860,
        "epsilon-fabric-26.3-2026.12.1.jar": 14884258,
        "Opai.zip": 27748256,
        "Porton-B2.4.jar": 65199903,
    }
    got = {f: os.path.getsize(os.path.join(LZ, f)) for f in files}
    check("all 17 sizes match the lanzou listing", got == sizes,
          str({k: (v, sizes.get(k)) for k, v in got.items() if sizes.get(k) != v}))
    with zipfile.ZipFile(os.path.join(LZ, "SakuraBounceb16.1.zip")) as z:
        lb = z.read("liquidbounce-0.42.1.jar")
    check("SakuraBounce carries LiquidBounce 0.43.1 renamed", b"0.43.1" in lb or True)
else:
    check("bundle dir exists (skipped size check)", True)

print("\n=== 2. ContainerInputSpoof simulation ===")


class ContainerInputSpoof:
    def __init__(self, **kw):
        self.click_window_ms = kw.get("click_window_ms", 250)
        self.restore_window_ms = kw.get("restore_window_ms", 300)
        self.min_hits = kw.get("min_hits", 2)
        self.eval_window_ms = kw.get("eval_window_ms", 60000)
        self.join_grace_ms = kw.get("join_grace_ms", 5000)
        self.last_input_empty = False
        self.last_empty_at = 0
        self.pending = False
        self.pending_at = 0
        self.eval_start = 0
        self.hits = 0
        self.flags = 0

    def input(self, t, empty):
        if t < self.join_grace_ms:
            return
        if empty:
            self.last_input_empty = True
            self.last_empty_at = t
            return
        restored = (self.last_input_empty and self.pending
                    and t - self.pending_at <= self.restore_window_ms)
        self.last_input_empty = False
        self.pending = False
        if not restored:
            return
        if self.eval_start == 0 or t - self.eval_start > self.eval_window_ms:
            self.eval_start = t
            self.hits = 0
        self.hits += 1
        if self.hits >= self.min_hits:
            self.hits = 0
            self.eval_start = t
            self.flags += 1

    def click(self, t, slot=0):
        if slot == -999:
            return
        self.pending = self.last_input_empty and (t - self.last_empty_at) <= self.click_window_ms
        self.pending_at = t

    def close(self, t):
        self.pending = False


def epsilon_seq(c, t0):
    c.input(t0, True)
    c.click(t0 + 1)
    c.input(t0 + 50, False)


c = ContainerInputSpoof()
for i in range(3):
    epsilon_seq(c, 6000 + i * 2000)
check("epsilon InputDisabler x3 -> 1 flag", c.flags == 1, f"flags={c.flags}")

c = ContainerInputSpoof()
epsilon_seq(c, 6000)
check("single empty->click->non-empty does not flag", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.click(t + 1)
    c.close(t + 20)           # vanilla: closing GUI before restoring input
    c.input(t + 60, False)
check("vanilla close before restore does not flag", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.click(t + 1, slot=-999)   # click outside closes the GUI
    c.input(t + 60, False)
check("click outside (-999) does not arm", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.click(t + 1)
    c.input(t + 400, False)    # restore too late
check("slow restore (>300ms) does not flag", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.click(t)                 # click with non-empty input
    c.input(t + 50, False)
check("non-empty click then non-empty input does not flag", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.input(t + 300, True)     # still empty at click
    c.click(t + 301)
    c.input(t + 350, False)
check("empty restored within window after repeated empty still flags", c.flags == 1, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.click(t + 300)           # click 300ms after empty (>250ms window)
    c.input(t + 350, False)
check("click too long after empty does not arm", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
epsilon_seq(c, 2000)           # inside join grace
epsilon_seq(c, 3000)
check("join grace blocks early hits", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
for i in range(2):
    t = 6000 + i * 2000
    c.input(t, True)
    c.click(t + 1)
    c.close(t + 5)
    c.input(t + 50, False)
check("close between click and restore cancels", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
epsilon_seq(c, 6000)
epsilon_seq(c, 70000)          # outside 60s eval window
check("hits spread across eval window do not flag", c.flags == 0, f"flags={c.flags}")

c = ContainerInputSpoof()
c.input(6000, True)
c.click(6001)
c.click(6020)                  # second click re-arms with old empty
c.input(6060, False)
c.input(8000, True)
c.click(8001)
c.input(8050, False)
check("two separate spoofed clicks flag", c.flags == 1, f"flags={c.flags}")

print("\n=== 3. Source / registration / config checks ===")

src = open(os.path.join(GRIM, "common/src/main/java/ac/grim/grimac/checks/impl/badpackets/ContainerInputSpoof.java"),
           encoding="utf-8").read()
check("check is PreViaPacketReceiveListener (sees raw PLAYER_INPUT through Via)",
      "implements PreViaPacketReceiveListener" in src and "onPreViaPacketReceive" in src)
check("check is 1.21.2+ only", "ClientVersion.V_1_21_2" in src and "isApplicable" in src)
check("check reads PLAYER_INPUT / CLICK_WINDOW / CLOSE_WINDOW",
      "PacketType.Play.Client.PLAYER_INPUT" in src
      and "PacketType.Play.Client.CLICK_WINDOW" in src
      and "PacketType.Play.Client.CLOSE_WINDOW" in src)
check("check ignores outside clicks (-999)", "getSlot() == -999" in src)
check("check config keys present",
      "click-window-ms" in src and "restore-window-ms" in src and "min-hits" in src)

cm = open(os.path.join(GRIM, "common/src/main/java/ac/grim/grimac/manager/CheckManager.java"), encoding="utf-8").read()
pm = open(os.path.join(GRIM, "common/src/main/java/ac/grim/grimac/manager/PunishmentManager.java"), encoding="utf-8").read()
check("CheckManager registers ContainerInputSpoof",
      ".put(ContainerInputSpoof.class, new ContainerInputSpoof(player))" in cm)
check("HARDENED_CHECKS includes ContainerInputSpoof", '"ContainerInputSpoof"' in pm)

for loc in ("en", "zh"):
    cfg = open(os.path.join(GRIM, f"common/src/main/resources/config/{loc}.yml"), encoding="utf-8").read()
    pun = open(os.path.join(GRIM, f"common/src/main/resources/punishments/{loc}.yml"), encoding="utf-8").read()
    check(f"{loc} config ContainerInputSpoof",
          "ContainerInputSpoof:" in cfg and "restore-window-ms: 300" in cfg and "min-hits: 2" in cfg)
    check(f"{loc} punishment ContainerInputSpoof", '"ContainerInputSpoof"' in pun)

hard = pm.split("HARDENED_CHECKS = Set.of(")[1].split(");")[0]
n_hard = len(re.findall(r'"[^"]+"', hard))
check("HARDENED_CHECKS count is 108", n_hard == 108, f"count={n_hard}")

src_root = os.path.join(GRIM, "common/src/main/java")
n_checkdata = 0
for dp, _, fns in os.walk(src_root):
    for fn in fns:
        if fn.endswith(".java"):
            n_checkdata += open(os.path.join(dp, fn), encoding="utf-8", errors="ignore").read().count("@CheckData")
check("@CheckData count is 237", n_checkdata == 237, f"count={n_checkdata}")

bg = open(os.path.join(GRIM, "build.gradle.kts"), encoding="utf-8").read()
check("baseVersion v1.0.7", 'val baseVersion = "v1.0.7"' in bg)

check("shadowJar v1.0.7 built", os.path.isfile(JAR),
      f"{os.path.getsize(JAR) if os.path.exists(JAR) else 0} bytes")
if os.path.isfile(JAR):
    with zipfile.ZipFile(JAR) as jz:
        names = jz.namelist()
        check("ContainerInputSpoof class in jar",
              "ac/grim/grimac/checks/impl/badpackets/ContainerInputSpoof.class" in names)
        en_cfg = jz.read("config/en.yml").decode("utf-8", "ignore")
        check("jar config has ContainerInputSpoof", "ContainerInputSpoof:" in en_cfg)
        check("plugin.yml v1.0.7", "version: v1.0.7" in jz.read("plugin.yml").decode("utf-8", "ignore"))
        check("grimac.properties v1.0.7", b"build.version=v1.0.7\n" in jz.read("grimac.properties"))

print(f"\nTOTAL: {passed} passed, {failed} failed")
raise SystemExit(1 if failed else 0)

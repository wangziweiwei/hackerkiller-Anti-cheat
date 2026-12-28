"""Round 24: PVPUtils (script bridge) + previous-round repos + Solstice/Procyon configs.

Repos checked:
  - bakabaicai/PVPUtils            Fabric 1.21.11 utility mod, 432 Java files. Not a cheat by itself,
      but ships a script plugin runtime: PluginPlayerBridge.call(...) exposes setRotation,
      setVelocity, setSprinting, jump, attack, attackTarget, place, click, useItem ... so scripts can
      automate aim/attack/movement. AntiCheat.java only fingerprints OTHER mods installed locally.
      Server-side there is no fixed packet signature; scripted killaura/autoclicker land on existing
      families (AttackDirection / AimSnapTracking / AttackIntervalLock / UseItemFlood ...).
  - pivosos2007/combatant-client  Velocity GRIM_2371 -> already DamageFootUse; GRIM_2344 -> already
      VelocityDigExempt; Flight GRIM_2859_V (local +1152 offset, one jump) / Timer GRIM (withholds
      pings, 1 pong per tick) / NoStun (web/slime/use-item speed) -> covered by CobwebSpeed,
      TransactionBacklogBurst, NoSlowAlternation.
  - DistilledSlop/anomoly         SuperKnockback (NEW, SprintPrimeAttack), FastAccel (NEW,
      GroundAccelSnap), PacketFly, ClickAura, AutoDisable, ElytraRecast.
  - Aspw-w/Krs                     Grim19To1181Fly (StatusOnly + cancel move + cancel velocity) ->
      NoFall / FlyStationaryPacket / NoFallDescentSpoof; NoFall Grim 1.9+ -> NoFall.
  - ZiLin466/Samsara               Disabler (cancel keepalive / sprint actions / inv-move input),
      Backtrack (withhold ping+keepalive), LagRange (PacketBlinkQueue), Stasis, MovementCorrection.
  - Itsme-64/solstice-master       Bedrock (Windows UWP) C++ client (Solstice): BedrockPlatformUWP,
      RakNet hooks, Bedrock PlayerAuthInputPacket. Disabler Mode=2 (Lifeboat) spoofs Bedrock
      PlayerAuthInput inputData jump bits + y lerp; Flareon ping spoof / NetworkStackLatency cancel;
      Mode=Custom onGround spoof (mPosDelta.y = -0.0784). BoarDisabler targets Boar (Geyser-side
      Bedrock prediction anticheat). Not applicable to Java-side GrimAC (no RakNet parsing).
  - Zhangzy-54/Procyon              NetEase Bedrock Solstice fork (SDK/Minecraft/Bedrock):
      PyEditionFaker hides device info in the Python layer, IQBoost is a joke module -> not
      applicable to Java servers.
  - 3 share-html Solstice configs   138 modules each, all enable BoarDisabler / Disabler Mode=2 /
      FakeLag Mode=2; Solstice config is a Bedrock client profile.
  - Eabusham2/Shama-Addon           Bypass (rotation smoothing/noise, macro jitter, translation guard),
      Godmode (no-fall + anti-knockback), InstantMine (raw START+STOP / ABORT, nuker), NoBreakDelay
      (client-only cooldown), Wallbang (silent aim through walls).
  - Uploaded zip "服务器辅助模组（1）1.20.1 forge.zip": actually the stock GeckoLib 4.8.6 Forge 1.20.1
      library jar (modId geckolib, 262 classes, only mclib-20 jarjar, mixins LevelRenderer/
      TextureManager/AbstractContainerMenu/ItemStack) - no cheat/helper code. Reported to the user.

New checks (v1.0.6):
  1. SprintPrimeAttack (badpackets): a START_SPRINTING action while the tracked sprint state is idle
     and the player has been stationary for >= 3 position packets, an attack within 150 ms, and the
     player still stationary 300 ms after the attack (SuperKnockback priming). 3 events / 60 s.
  2. GroundAccelSnap (movement): a full-speed step (>= 0.24 b/t) directly after a stationary packet
     (<= 0.01), followed by a second full-speed step with a normal packet gap (15-80 ms), on ground,
     no speed potion / slippery / damage / knockback. 2 hits / 30 s.

Pure Python mirror of both decision paths + source evidence + wiring/jar assertions.
"""
import json
import math
import os
import re
import zipfile

SAMPLES = "/root/.codebuddy/artifact/2f8a7d30-9c21-4f0b-1d94-0381f0227000/samples_r24"
GRIM = "/root/.codebuddy/artifact/2f8a7d30-9c21-4f0b-1d94-0381f0227000/grim"
JAR = "/workspace/hackerkiller-AC-v1.0.6.jar"

passed = failed = 0


def check(name, cond, detail=""):
    global passed, failed
    if cond:
        passed += 1
        print(f"  PASS  {name}" + (f"  ({detail})" if detail else ""))
    else:
        failed += 1
        print(f"  FAIL  {name}" + (f"  ({detail})" if detail else ""))


def read(rel):
    with open(os.path.join(SAMPLES, rel), encoding="utf-8", errors="replace") as f:
        return f.read()


# --------------------------------------------------------------------------------------
# 1. Source evidence
# --------------------------------------------------------------------------------------
print("=== 1. Repository evidence ===")
sk = read("anomoly/SuperKnockback.java")
fa = read("anomoly/FastAccel.java")
pf = read("anomoly/PacketFly.java")
ca = read("anomoly/ClickAura.java")
check("SuperKnockback sends START_SPRINTING before a normal melee hit",
      "ServerboundPlayerCommandPacket.Action.START_SPRINTING" in sk
      and "client.player.setSprinting(true)" in sk and "Prime sprint knockback" in sk)
check("SuperKnockback only primes when not already sprinting",
      "client.player.isSprinting()" in sk and "player.setSprinting(true)" in sk)
check("FastAccel rewrites horizontal speed to speed * 2.1585",
      "MoveUtil.setHorizontal(player, MoveUtil.direction(player, player.getSpeed() * 2.1585))" in fa)
check("PacketFly sends 0.06 Pos steps with noPhysics + zero delta",
      "player.noPhysics = true" in pf and "ServerboundMovePlayerPacket.Pos(next, false, false)" in pf
      and "0.06F" in pf)
check("ClickAura attacks nearest entity without aiming (hasLineOfSight only)",
      "client.gameMode.attack(player, best)" in ca and "hasLineOfSight(living)" in ca
      and "keyAttack.isDown()" in ca)

cv = read("combatant/Velocity.java")
cf = read("combatant/Flight.java")
ct = read("combatant/Timer.java")
check("combatant Velocity has GRIM_2371 and GRIM_2344 modes",
      'GRIM_2371("grim_2371")' in cv and 'GRIM_2344("grim_2344_117")' in cv)
check("combatant GRIM_2371 cancels velocity then useOnBlock under feet",
      "grim2371CancelNextVelocity" in cv and "event.cancel();" in cv
      and "traceDownToPlayerBlock(player)" in cv and "BlockInteractionPipeline.INSTANCE.useOnBlock" in cv)
check("combatant GRIM_2344 cancels velocity + sendFullMovePacket + sendStopDestroyBlock",
      "sendFullMovePacket(player());" in cv and "sendStopDestroyBlock(player());" in cv)
check("combatant Flight GRIM_2859_V jumps once and offsets +1152 client-side",
      'GRIM_2859_V -> "Grim"' in cf and "player.setPos(original.x + 1152.0" in cf
      and "player.jumpFromGround()" in cf)
check("combatant Timer GRIM withholds pings and releases one pong per tick",
      "heldPongs.add(ping.getId())" in ct and "flushOneHeldPong()" in ct
      and "e.cancel();" in ct and "0.005f" in ct)

kr = read("krs/Grim19To1181Fly.java")
kn = read("krs/NoFall.java")
check("Krs Grim19To1181Fly sends StatusOnly(true) and cancels motion packets",
      "ServerboundMovePlayerPacket.StatusOnly(true, player.horizontalCollision)" in kr
      and "event.cancel();" in kr and "waitingVelocity = false" in kr)
check("Krs NoFall Grim 1.9+ sends silent StatusOnly and cancels move",
      '"Grim 1.9+"' in kn and "sendPacketAsSilent(new ServerboundMovePlayerPacket.StatusOnly(true" in kn)

sd = read("samsara/Disabler.java")
sbt = read("samsara/Backtrack.java")
slr = read("samsara/LagRange.java")
sst = read("samsara/Stasis.java")
check("Samsara Disabler cancels KeepAlive / sprint actions",
      "packet instanceof ServerboundKeepAlivePacket" in sd and "event.setCancelled(true)" in sd
      and "Action.START_SPRINTING" in sd)
check("Samsara Backtrack withholds Ping and KeepAlive packets then flushes",
      "ClientboundPingPacket" in sbt and "ClientboundKeepAlivePacket" in sbt
      and "queuedPackets.add(deferred)" in sbt)
check("Samsara LagRange enables PacketBlinkQueue while a target is near",
      "PacketBlinkQueue.enable()" in slr and "blinkTicks" in slr)
check("Samsara Stasis freezes rotations for 'delay' ticks (default 15)",
      "event.setCancelled(true)" in sst and "this.elapsedTicks >= this.delay.getValue()" in sst)

so = read("solstice/Disabler.cpp")
check("Solstice (Bedrock) Disabler Lifeboat spoofs PlayerAuthInputPacket jump bits + y lerp",
      "AuthInputAction::JUMPING | AuthInputAction::WANT_UP | AuthInputAction::JUMP_DOWN" in so
      and "packet->mPos.y = newY;" in so)
check("Solstice Disabler Flareon ping spoof / NetworkStackLatency cancel",
      "Mode::Flareon" in so and "NetworkStackLatency" in so and "mCancel" in so)
check("Solstice Disabler Custom onGround spoof sets mPosDelta.y = -0.0784",
      "packet->mPosDelta.y = -0.0784000015258789f" in so)

pr = read("procyon/Disabler.hpp")
py = read("procyon/PyEditionFaker.hpp")
check("Procyon is the NetEase Bedrock fork (PyEditionFaker hides device info in Python layer)",
      "网易" in py and "Python" in py or "python" in py)
check("Procyon Disabler is only a Heypixel health display fix",
      "Heypixel Health Fix" in pr)

pb = read("pvputils/PluginPlayerBridge.java")
pd = read("pvputils/PLUGINS.md")
pac = read("pvputils/AntiCheat.java")
check("PVPUtils plugin bridge exposes setRotation / setVelocity / setSprinting / attack / place",
      'case "setRotation"' in pb and 'case "setVelocity"' in pb and 'case "setSprinting"' in pb
      and 'case "attack"' in pb and 'case "place"' in pb)
check("PVPUtils scripts can drive combat + movement (docs)",
      "setRotation" in pd and "attack" in pd)
check("PVPUtils AntiCheat only fingerprints other locally installed clients",
      "Meteor Client" in pac and "LiquidBounce" in pac and "Wurst" in pac)

by = read("shama/Bypass.java")
gm = read("shama/Godmode.java")
im = read("shama/InstantMine.java")
check("Shama Bypass++ smooths rotations / adds noise / jitters macro timing",
      "rotation-smoothing" in by and "rotation-noise" in by and "macro-timing-jitter" in by)
check("Shama Godmode does no-fall (on-ground spoof) + anti-knockback (cancel velocity)",
      "no-fall-damage" in gm and "anti-knockback" in gm)
check("Shama InstantMine has Packet (START+STOP) / Abort / Nuker modes",
      'Mode { Multiplier, Packet, Abort, Vanilla, Sequenced, Nuker, SpeedMine }' in im)

# Configs: three Solstice (Bedrock) profiles, 138 modules, shared enabled set
enabled_sets = []
for name in ("baoling.json", "shen.json", "blantwentl.json"):
    data = json.load(open(os.path.join(SAMPLES, "configs", name), encoding="utf-8"))
    mods = data["modules"]
    en = {m.get("name") for m in mods if m.get("enabled")}
    enabled_sets.append(en)
check("three share-html configs are Solstice 20250817 with 138 modules",
      all(json.load(open(os.path.join(SAMPLES, "configs", n), encoding="utf-8"))["client"] == "Solstice"
          and len(json.load(open(os.path.join(SAMPLES, "configs", n), encoding="utf-8"))["modules"]) == 138
          for n in ("baoling.json", "shen.json", "blantwentl.json")))
check("all three enable BoarDisabler / Disabler / FakeLag",
      all({"BoarDisabler", "Disabler", "FakeLag"} <= s for s in enabled_sets))
check("all three enable PyEditionFaker (NetEase layer spoof)",
      all("PyEditionFaker" in s for s in enabled_sets))

# The uploaded zip is stock GeckoLib, not a helper mod
gz = "/root/uploads/1798455565195467849-服务器辅助模组（1）1.20.1 forge.zip"
if os.path.isfile(gz):
    with zipfile.ZipFile(gz) as z:
        names = z.namelist()
        mt = z.read("META-INF/mods.toml").decode("utf-8", "ignore")
        classes = [n for n in names if n.endswith(".class")]
        check("uploaded zip is GeckoLib 4.8.6 (modId geckolib), no helper classes",
              'modId="geckolib"' in mt and 'version="4.8.6"' in mt
              and all(c.startswith("software/bernie/") for c in classes) and len(classes) == 262,
              f"{len(classes)} classes")

# --------------------------------------------------------------------------------------
# 2. SprintPrimeAttack simulation
# --------------------------------------------------------------------------------------
print("\n=== 2. SprintPrimeAttack simulation ===")


class SprintPrimeAttack:
    def __init__(self, **kw):
        self.still_dist_sq = kw.get("still_dist_sq", 0.0001)
        self.min_still_packets = kw.get("min_still_packets", 3)
        self.prime_window_ms = kw.get("prime_window_ms", 150)
        self.confirm_ms = kw.get("confirm_ms", 300)
        self.confirm_move_sq = kw.get("confirm_move_sq", 0.0025)
        self.required_events = kw.get("required_events", 3)
        self.eval_window_ms = kw.get("eval_window_ms", 60000)
        self.flag_cooldown_ms = kw.get("flag_cooldown_ms", 3000)
        self.join_grace_ms = kw.get("join_grace_ms", 5000)
        self.damage_grace_ms = kw.get("damage_grace_ms", 800)
        self.has_last = False
        self.last_x = self.last_z = 0.0
        self.still_packets = 0
        self.tracked_sprinting = False
        self.primed = False
        self.prime_at = 0
        self.pending = False
        self.attack_at = 0
        self.pending_x = self.pending_z = 0.0
        self.eval_start = 0
        self.events = 0
        self.last_flag = -10 ** 9
        self.flags = 0
        self.last_damage = -10 ** 9

    def damage(self, t):
        self.last_damage = t

    def pos(self, t, x, z, teleport=False):
        if t < self.join_grace_ms:
            self.has_last = False
            self.still_packets = 0
            self.primed = False
            self.pending = False
            return
        if teleport:
            self.has_last = False
            self.still_packets = 0
            self.primed = False
            self.pending = False
            return
        dx = x - self.last_x if self.has_last else 0.0
        dz = z - self.last_z if self.has_last else 0.0
        self.has_last = True
        self.last_x, self.last_z = x, z
        if dx * dx + dz * dz <= self.still_dist_sq:
            self.still_packets += 1
        else:
            self.still_packets = 0
        if self.pending:
            mx, mz = x - self.pending_x, z - self.pending_z
            if mx * mx + mz * mz > self.confirm_move_sq:
                self.pending = False
            elif t - self.attack_at >= self.confirm_ms:
                self.pending = False
                self.record(t)

    def attack(self, t):
        if self.primed and t - self.prime_at <= self.prime_window_ms:
            self.primed = False
            self.pending = True
            self.attack_at = t
            self.pending_x, self.pending_z = self.last_x, self.last_z

    def action(self, t, start=True, on_ground=True, exempt=False):
        if not start:
            self.tracked_sprinting = False
            return
        was = self.tracked_sprinting
        self.tracked_sprinting = True
        if was:
            return
        if self.still_packets < self.min_still_packets:
            return
        if t - self.last_damage <= self.damage_grace_ms:
            return
        if not on_ground or exempt:
            return
        self.primed = True
        self.prime_at = t

    def record(self, t):
        if self.eval_start == 0 or t - self.eval_start > self.eval_window_ms:
            self.eval_start = t
            self.events = 0
        self.events += 1
        if self.events >= self.required_events and t - self.last_flag >= self.flag_cooldown_ms:
            self.last_flag = t
            self.eval_start = 0
            self.events = 0
            self.flags += 1


def prime_cycle(c, t0, still_ms=250, after_ms=400, attack_delay=0, move_after=False):
    """Stand still for still_ms, send START_SPRINTING, attack, stay still (or move)."""
    n = max(2, still_ms // 50)
    for i in range(n):
        c.pos(t0 + i * 50, 0.0, 0.0)
    t = t0 + n * 50
    c.action(t, True)
    c.attack(t + attack_delay)
    if move_after:
        for i in range(1, 8):
            c.pos(t + attack_delay + i * 50, 0.0, 0.15 * i)
    else:
        for i in range(1, after_ms // 50 + 1):
            c.pos(t + attack_delay + i * 50, 0.0, 0.0)
    c.action(t + attack_delay + after_ms + 50, False)   # vanilla stops sprint again without movement


c = SprintPrimeAttack()
for i in range(3):
    prime_cycle(c, 6000 + i * 2000)
check("SuperKnockback priming x3 flags", c.flags == 1, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(2):
    prime_cycle(c, 6000 + i * 2000)
check("two primed attacks do not flag", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    prime_cycle(c, 6000 + i * 2000, move_after=True)
check("normal sprint start (moves after action) never flags", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    prime_cycle(c, 6000 + i * 2000, attack_delay=250)
check("attack later than prime window does not flag", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    t0 = 6000 + i * 2000
    for j in range(4):
        c.pos(t0 + j * 50, 0.0, 0.0)
    c.action(t0 + 250, True, on_ground=False)     # airborne sprint start
    c.attack(t0 + 250)
    for j in range(1, 9):
        c.pos(t0 + 250 + j * 50, 0.0, 0.0)
check("airborne sprint start not primed", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    t0 = 6000 + i * 2000
    c.damage(t0)
    prime_cycle(c, t0, attack_delay=50)
check("hurt/knockback grace blocks priming", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    prime_cycle(c, 6000 + i * 2000, still_ms=100)   # only 2 still packets
check("fewer than 3 stationary packets does not flag", c.flags == 0, f"flags={c.flags}")

c = SprintPrimeAttack()
for i in range(3):
    t0 = 6000 + i * 2000
    for j in range(4):
        c.pos(t0 + j * 50, 0.0, 0.0)
    c.action(t0 + 250, True)          # already sprinting: START ignored
    c.attack(t0 + 260)
    c.pos(t0 + 300, 0.0, 0.0)
    for j in range(4):
        c.pos(t0 + 350 + j * 50, 0.0, 0.0)
    c.attack(t0 + 400)                # second attack without a new START
    c.pos(t0 + 450, 0.0, 0.0)
    c.action(t0 + 500, False)
check("repeated attack while sprint state already set not flagged", c.flags == 0, f"flags={c.flags}")

# --------------------------------------------------------------------------------------
# 3. GroundAccelSnap simulation
# --------------------------------------------------------------------------------------
print("\n=== 3. GroundAccelSnap simulation ===")


class GroundAccelSnap:
    def __init__(self, **kw):
        self.min_step = kw.get("min_step", 0.24)
        self.still_step = kw.get("still_step", 0.01)
        self.min_gap_ms = kw.get("min_gap_ms", 15)
        self.max_gap_ms = kw.get("max_gap_ms", 80)
        self.max_still_gap_ms = kw.get("max_still_gap_ms", 1500)
        self.required_hits = kw.get("required_hits", 2)
        self.eval_window_ms = kw.get("eval_window_ms", 30000)
        self.flag_cooldown_ms = kw.get("flag_cooldown_ms", 2000)
        self.join_grace_ms = kw.get("join_grace_ms", 5000)
        self.damage_grace_ms = kw.get("damage_grace_ms", 1500)
        self.has_last = False
        self.last_x = self.last_z = 0.0
        self.last_t = 0
        self.prev_horiz = 0.0
        self.prev_ground = True
        self.candidate = False
        self.hits = 0
        self.eval_start = 0
        self.last_flag = -10 ** 9
        self.flags = 0
        self.last_damage = -10 ** 9
        self.kb = False

    def damage(self, t):
        self.last_damage = t

    def pos(self, t, x, z, on_ground=True, exempt=False, teleport=False):
        if not self.has_last or teleport:
            self.has_last = True
            self.last_x, self.last_z = x, z
            self.last_t = t
            self.prev_horiz = 0.0
            self.prev_ground = on_ground
            self.candidate = False
            return
        gap = t - self.last_t
        dx, dz = x - self.last_x, z - self.last_z
        horiz = math.sqrt(dx * dx + dz * dz)
        prev, prev_ground = self.prev_horiz, self.prev_ground
        self.last_x, self.last_z = x, z
        self.last_t = t
        self.prev_horiz = horiz
        self.prev_ground = on_ground
        if t < self.join_grace_ms:
            self.candidate = False
            return
        blocked = (exempt or t - self.last_damage <= self.damage_grace_ms or self.kb)
        if self.candidate:
            self.candidate = False
            if self.min_gap_ms <= gap <= self.max_gap_ms and horiz >= self.min_step and on_ground and not blocked:
                self.record(t, horiz, prev)
            return
        if (prev <= self.still_step and prev_ground and on_ground
                and horiz >= self.min_step and self.min_gap_ms <= gap <= self.max_still_gap_ms
                and not blocked):
            self.candidate = True

    def record(self, t, horiz, prev):
        if self.eval_start == 0 or t - self.eval_start > self.eval_window_ms:
            self.eval_start = t
            self.hits = 0
        self.hits += 1
        if self.hits >= self.required_hits and t - self.last_flag >= self.flag_cooldown_ms:
            self.last_flag = t
            self.eval_start = 0
            self.hits = 0
            self.flags += 1


def still_then_burst(c, t0, steps, gaps=(50, 50), x0=0.0, z0=0.0, **kw):
    """Stand still (two identical packets 500 ms apart), then move by steps with given gaps."""
    c.pos(t0, x0, z0)
    c.pos(t0 + 500, x0, z0)
    x = x0
    t = t0 + 500
    for i, s in enumerate(steps):
        x += s
        t += gaps[i] if i < len(gaps) else gaps[-1]
        c.pos(t, x, z0, **kw)
    return t


c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.286, 0.286, 0.286])
check("FastAccel (0.286,0.286 after standstill) x2 flags", c.flags == 1, f"flags={c.flags}")

c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.10, 0.14, 0.17, 0.19, 0.21, 0.215])
check("vanilla acceleration ramp never flags", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.30, 0.10, 0.12])
check("single merged packet followed by slow step does not flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.286, 0.286], gaps=(100, 100))
check("packet gap > max-gap-ms (batching) does not flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.286, 0.286], exempt=True)
check("speed potion / slippery exemption blocks flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.286, 0.286], on_ground=False)
check("airborne steps never flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
c.kb = True
for i in range(2):
    still_then_burst(c, 6000 + i * 5000, [0.286, 0.286])
check("knockback window blocks flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
still_then_burst(c, 6000, [0.286, 0.286])
check("single burst below required-hits does not flag", c.flags == 0, f"flags={c.flags}")

c = GroundAccelSnap()
still_then_burst(c, 6000, [0.20, 0.22, 0.24])
check("sub-threshold step (0.24 only as third tick) does not flag", c.flags == 0, f"flags={c.flags}")

# --------------------------------------------------------------------------------------
# 4. Registration + config wiring + jar
# --------------------------------------------------------------------------------------
print("\n=== 4. Registration + config wiring ===")
cm = open(os.path.join(GRIM, "common/src/main/java/ac/grim/grimac/manager/CheckManager.java"), encoding="utf-8").read()
pm = open(os.path.join(GRIM, "common/src/main/java/ac/grim/grimac/manager/PunishmentManager.java"), encoding="utf-8").read()
for cls in ("SprintPrimeAttack", "GroundAccelSnap"):
    check(f"CheckManager registers {cls}", f".put({cls}.class, new {cls}(player))" in cm)
    check(f"HARDENED_CHECKS includes {cls}", f'"{cls}"' in pm)

for loc in ("en", "zh"):
    cfg = open(os.path.join(GRIM, f"common/src/main/resources/config/{loc}.yml"), encoding="utf-8").read()
    pun = open(os.path.join(GRIM, f"common/src/main/resources/punishments/{loc}.yml"), encoding="utf-8").read()
    check(f"{loc} config SprintPrimeAttack",
          "SprintPrimeAttack:" in cfg and "prime-window-ms: 150" in cfg and "min-still-packets: 3" in cfg)
    check(f"{loc} config GroundAccelSnap",
          "GroundAccelSnap:" in cfg and "min-step: 0.24" in cfg and "max-gap-ms: 80" in cfg)
    for name in ("SprintPrimeAttack", "GroundAccelSnap"):
        check(f"{loc} punishment {name}", f'"{name}"' in pun)

hard = pm.split("HARDENED_CHECKS = Set.of(")[1].split(");")[0]
check("HARDENED_CHECKS count is 107", len(re.findall(r'"[^"]+"', hard)) == 107,
      f"count={len(re.findall(chr(34) + '[^' + chr(34) + ']+' + chr(34), hard))}")

src_root = os.path.join(GRIM, "common/src/main/java")
n_checkdata = 0
for dp, _, fns in os.walk(src_root):
    for fn in fns:
        if fn.endswith(".java"):
            n_checkdata += open(os.path.join(dp, fn), encoding="utf-8", errors="ignore").read().count("@CheckData")
check("@CheckData count is 236", n_checkdata == 236, f"count={n_checkdata}")

bg = open(os.path.join(GRIM, "build.gradle.kts"), encoding="utf-8").read()
check("baseVersion v1.0.6", 'val baseVersion = "v1.0.6"' in bg)

check("shadowJar v1.0.6 built", os.path.isfile(JAR),
      f"{os.path.getsize(JAR) if os.path.exists(JAR) else 0} bytes")
if os.path.isfile(JAR):
    with zipfile.ZipFile(JAR) as jz:
        names = jz.namelist()
        for cls, path in (("SprintPrimeAttack", "ac/grim/grimac/checks/impl/badpackets/SprintPrimeAttack.class"),
                          ("GroundAccelSnap", "ac/grim/grimac/checks/impl/movement/GroundAccelSnap.class")):
            check(f"{cls} class in jar", path in names)
        en_cfg = jz.read("config/en.yml").decode("utf-8", "ignore")
        check("jar config has SprintPrimeAttack/GroundAccelSnap",
              "SprintPrimeAttack:" in en_cfg and "GroundAccelSnap:" in en_cfg)
        plugin = jz.read("plugin.yml").decode("utf-8", "ignore")
        check("plugin.yml v1.0.6", "version: v1.0.6" in plugin and "name: hackerkiller AC" in plugin)
        check("grimac.properties v1.0.6", b"build.version=v1.0.6\n" in jz.read("grimac.properties"))

print(f"\nTOTAL: {passed} passed, {failed} failed")
raise SystemExit(1 if failed else 0)

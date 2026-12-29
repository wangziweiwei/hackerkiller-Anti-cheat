# hackerkiller AC v1.0 反绕过加固说明（基于 GrimAC 2.3.74 加固更名，含全部历史轮次记录）

## 目标与交付物

对 **GrimAC 本体**做检测加固，让以下客户端的绕过失效：

- **Leader Lite**（你上传的源码）：`KeepSprint`、`Velocity`、`Disabler`
- **LiquidBounce**（你给的 commit）：`KeepSprint`、`Velocity-*-Grim`、`Disabler/Spectate`
- **NeoRaven**（`Matr1ze/NeoRaven`）：`FakeLag`、`LagRange`、`Blink`、`Backtrack` 等缓冲重放类 hack
- **LiquidBounce Fly / PojavBounce 0.43.0**（手机端 LB）：`FlyGrim2359`、`FlyGrim2373`、`NoWebGrim2365`、`SpeedGrim2373`、`Spectate` disabler、ConsoleSpammer
- **Speed Telly**（`DanielAtiasYT/speed-telly`）：自动搭桥的机械化放置节奏
- **拉弓包洪泛**：1.19+ `ServerboundUseItemPacket` 海量发送使预测窗口失效（"发一亿拉弓包"绕过）
- **SuperbounceCRK**（你上传的源码，NekoBanka）：`GrimFly`、`FastBow`、`SuperKnockback`、`AntiVelocity`、`Backtrack`、`FakeLag`、`TimerRange` 等
- **OpenZen**（`Margele/OpenZen`，Zen 客户端 1.20.1 反混淆源码）：`Fly`、`AntiKB`(NoXZ/Mix/JumpReset)、`NoSlow` offhand 交换、`AntiBots`、`Disabler`、`Backtrack`、`CollisionSpeed` 等
- **Myau-OpenTelly / Nattalie / OpenAstolfo / FrogClient(AlienV4)**：见第十一章
- **Leader Lite**（`woshijiejue/Leader-Lite` 完整源码）：`Disabler`(Inventory/C09)、`NoSlow`(BlinkSemi/Prediction/Float)、`Blink`(PULSE)、`Velocity`(GrimReduce)，见第十二章
- **Naven-NoAuth**：仓库 404，其内核 Naven 属 RavenB4 分支，Unfair 已合并 RavenB4 代码，相关手法在第四轮已覆盖

交付物：

| 文件 | 说明 |
|---|---|
| **`GrimAC-Hardened-2.3.72.jar`** | **官方 Gradle 真正编译 + shadowJar 打包的可运行插件 jar**（9.20MB，`unzip -t` 无错误；含 **41 个自研检测** + 蜜罐 + 原生 `BadPacketsY`，全部接入 VL） |
| `GrimAC-hardened.zip` | 完整加固源码（与 jar 完全一致） |

> 插件基于 `GrimAnticheat/Grim` v2.3.71 源码，`plugin.yml` 版本标记为 2.3.72，主类 `ac.grim.grimac.GrimAC`，`api-version: 1.13`，依赖已 shade 进 jar（含 PacketEvents）。直接放到服务端 `plugins/` 目录即可。

---

## 一、为什么这样设计

KeepSprint 类 hack 的减速偏差是 `0.6 + ε`（ε≈0.0005），**低于 Grim 0.001 的预测阈值**。单纯调低阈值会误伤大量正常玩家，因此所有新检测都基于**确定性行为签名**（而非亚阈值数值），并统一采用**缓冲计数 + 衰减**：单 tick 的网络抖动/GC 停顿不会触发，只有持续、可复现的绕过模式才 flag。

---

## 二、16 个新增检测 + 1 套蜜罐假人机制

全部注册进 `CheckManager`，并在 `config/en.yml` 与 `config/zh.yml` 加了配置块。前 5 个针对 Leader Lite / LB / NeoRaven，中间 6 个针对 Fly/拉弓/搭桥/NoWeb，最后一套为蜜罐假人反 KillAura/AntiBot。

| # | 检测类 | 针对目标 |
|---|---|---|
| 1 | `KeepSprintB` | Leader Lite / LB KeepSprint |
| 2 | `VelocityAttackAbuse` | Leader Lite / LB / NeoRaven Velocity |
| 3 | `TransactionBypass` | LB Spectate disabler / 延迟 transaction |
| 4 | `InventoryPacketDesync` | Leader Lite Disabler 库存补发 |
| 5 | `PacketBufferFlush` | NeoRaven FakeLag / LagRange / Blink / Backtrack |
| 6 | `FlyUnloadedChunk` | LB / PojavBounce FlyGrim2359 未加载区块跳变 |
| 7 | `FlyElytraAbuse` | LB / PojavBounce 伪造 elytra / START_FALL_FLYING |
| 8 | `UseItemFlood` | 拉弓/用物品包洪泛 desync 预测 |
| 9 | `BridgeCadence` | speed-telly 机械化搭桥节奏 |
| 10 | `NoWebSequenceAbuse` | PojavBounce 瞬时挖掘序列 |
| 11 | `BadPacketsY` | 上游原生（沿用） |
| 12 | `HoneypotBot` + 蜜罐假人 | KillAura / AntiBot（含反侦察伪装） |
| 13 | `FlyStationaryPacket` | SuperbounceCRK GrimFly 吞击退包 + 静止包飞行 |
| 14 | `FastBowPackets` | SuperbounceCRK FastBow 灌视角包伪造蓄力 |
| 15 | `SprintToggleSpam` | SuperbounceCRK SuperKnockback 状态翻转风暴 |
| 16 | `UseItemHandSwap` | OpenZen NoSlow 同 sequence 换手重发跳过减速 |

### 1. `KeepSprintB` — 攻击后 sprint 状态反同步
`checks/impl/combat/KeepSprintB.java`　→ Leader Lite `KeepSprint` / LB `KeepSprint`

- **1.8 sprint 反同步**：≤1.8 客户端攻击生物后必须发 `STOP_SPRINTING`；攻击时 sprint、无该包、事后仍 sprint → 可疑（1.9+ 按版本放行）。
- **attack-slow 未生效**：服务端判定本次必须减速（`minAttackSlow > 0`），预测却回退到未减速向量且 offset > 0.01。

### 2. `VelocityAttackAbuse` — 击退窗口内攻击刷屏
`checks/impl/velocity/VelocityAttackAbuse.java`　→ Leader Lite `Velocity` GrimReduce / LB Velocity-Grim / NeoRaven `Velocity2`

击退窗口内连续多 tick 向附近实体发送 ATTACK 并重新施加 hit-slow，把击退 offset 压回阈值内。统计击退窗口内的攻击频率，超过阈值且 offset 异常小才 flag。

### 3. `TransactionBypass` — 伪造/延迟 transaction 回复
`checks/impl/misc/TransactionBypass.java`　→ LB `Disabler/Spectate` / Leader Lite `Velocity` 延迟

自维护"已发出 transaction id"队列：客户端回复了 Grim 从未发出的 id（或延迟缓冲到 stale 队列）即判定。不依赖监听器优先级，健壮。

### 4. `InventoryPacketDesync` — 库存包缓冲补发
`checks/impl/misc/InventoryPacketDesync.java`　→ Leader Lite `Disabler` Prediction/Inventory

单 tick 库存点击爆发、关窗后仍补发点击（ClickWindow burst around CLOSE_WINDOW），对应缓冲后 `sendPacketNoEvent` 一次性冲出的签名。

### 5. `PacketBufferFlush` — 缓冲移动包重放（本次新增，针对 NeoRaven）
`checks/impl/badpackets/PacketBufferFlush.java`　→ NeoRaven `FakeLag` / `LagRange` / `Blink` / `Backtrack`

这四个模块共同手法：停发 movement(flying) 包一段时间 → 队列缓存 → 一次性 flush。正常客户端每 tick 稳定发 1 个 flying 包（约 50ms 间隔）；缓冲重放表现为**长静默（≥150ms）后极短窗口（≤30ms）内爆发多个 flying 包**。

- 用**到达时间戳**实现，不依赖 `CLIENT_TICK_END`（仅 1.9+ 有），因此对 **1.8.9 客户端经 ViaVersion 连服同样有效**（这正是 NeoRaven 的典型环境）。
- 配置：`burst-threshold:3`、`burst-window-ms:30`、`silent-gap-ms:150`、`min-bursts:2`。连续多次 burst 才 flag，健康节奏 reward 衰减。

> NeoRaven 的 `Timer` 模块走 `MoveUtils.setTimer`，已由 Grim 原生 `Timer`/`TickTimer`/`NegativeTimer` 覆盖；`AntiKnockback`/`Reduce` 由 `KnockbackHandler` + `VelocityAttackAbuse` 覆盖；`AntiVoid` 各模式由原生 `NoFall`/`GroundSpoof`/`Phase` 部分覆盖。故新增重点放在未被覆盖的缓冲重放签名上。

### 6. `FlyUnloadedChunk` — 未加载区块坐标跳变
`checks/impl/flight/FlyUnloadedChunk.java`　→ PojavBounce/LB `FlyGrim2359`

该模式在 `PlayerNetworkMovementTickEvent` 的 PRE 把坐标临时改成 `x+1152, z+1152`（未加载区块，Grim 跳过模拟），POST 再恢复。因为改的是事件里的位置而非包本身，`BadPacketsN` 抓不到。服务端签名：相邻移动包 X 或 Z 相差 ≥256 格且无服务端 teleport。

### 7. `FlyElytraAbuse` — 伪造/高频重复开鞘翅
`checks/impl/elytra/FlyElytraAbuse.java`　→ PojavBounce/LB `FlyGrim2373`

该模式在空中几 tick 后（或收到 `SetEntityMotion` 后）每个 tick 重发一次 `START_FALL_FLYING`，配合 Blink 把 `PING` 包入队、`Position` 包 flush，让 Grim 基于 transaction 的预测永远不结算。Grim 原生 `ElytraA-I` **全部是 experimental（默认关闭）**，所以开箱即用抓不到。本检测**非 experimental、默认开启**：① 无可用鞘翅却开滑翔（1.8 服务端绝无鞘翅，确定性）；② 1 秒内重复开翅 >3 次（原生只发 1 次）。命中立即 setback，不等预测结算。

### 8. `UseItemFlood` — 拉弓/用物品包洪泛
`checks/impl/badpackets/UseItemFlood.java`　→ "发一亿拉弓包"绕过

1.19+ 的 `ServerboundUseItemPacket`（拉弓、吃东西、格挡）都带自增 sequence，Grim 为每个 sequence 维护一条预测条目并驱动物品使用补偿。瞬间灌入海量拉弓包会淹没预测队列、使补偿状态错位、依赖它的检查静默失效。真实客户端最多约 20 个/秒，本检测按滑动 1 秒窗口计数，>60 个即 flag + 取消包。

### 9. `BridgeCadence` — 机械化搭桥节奏
`checks/impl/scaffolding/BridgeCadence.java`　→ `speed-telly` 自动搭桥

`speed-telly` 的 `ClickCadence` 用固定速率表（36/38/39 cps）算放置时刻，导致服务端看到的放置到达间隔方差极低。真人边搭桥边点击有明显抖动（标准差/均值较大），脚本则塌缩到很小。本检测用滑动窗口计算放置间隔的变异系数（cv），需连续多个窗口都低于阈值才 flag，正常手工快速搭桥/网络抖动不会误伤。

### 10. `NoWebSequenceAbuse` — 瞬时挖掘序列
`checks/impl/breaking/NoWebSequenceAbuse.java`　→ PojavBounce/LB `NoWebGrim2365`

为穿蜘蛛网不减速，客户端在同一 tick 对同一位置连发 `START_DESTROY_BLOCK` → `ABORT` → `STOP`，只为骗过 `BadPacketsX`。真实挖掘绝不会在几毫秒内对同一方块走完 start-cancel-finish。服务端签名：三动作同位置、极短窗口内完成。

### 11–12. 蜜罐假人机制 — KillAura / AntiBot（本次新增，主动防御）

与前面被动检测不同，这是一套**主动蜜罐**：服务端给每个玩家单独发送一个"仅客户端可见"的假玩家实体，正常玩家看不见也不会主动攻击；KillAura/AntiBot 靠扫描客户端实体列表攻击一切"像玩家"的实体，于是打到假人并暴露。服务器从不创建真实实体，故零副作用。

四个新文件（`manager/honeypot/` 下 3 个 + `checks/impl/misc/HoneypotBot.java`）：

- **`HoneypotManager`**（`Initable`，已接入 `InitManager`）：每 tick 为在线玩家生成/回收假人，并持续跟随玩家移动转向。假人在玩家周围的**随机方位**（每次回收重掷 0–360°），覆盖"只打前方"的光环；叠加基于时间的微动（~0.07 格）避免"静止=假人"检测。
- **`HoneypotProfile`**：给假人生成带**皮肤纹理**的真人档案 + 正常名字，破解 AntiBot 的"无皮肤/空名字=bot"检查。
- **`HoneypotRegistry`**：共享假人 id → 拥有者/位置/方位/档案的线程安全注册表。
- **`HoneypotBot`**（`PacketCheck`）：监听 `INTERACT_ENTITY` ATTACK，命中假人时按行为特征判定——**瞬间反应**（生成后 ≤150ms 被攻击）或**窗口内多次命中**（2 秒内 ≥3 次）；单次缓慢的孤立命中视为"对空气打拳扫过"而 reward 放行，避免误报。

**反 AntiBot 对抗要点**（对应你说的"让 antibot 失效"）：
1. 发送 `PlayerInfo ADD_PLAYER` 把假人塞进客户端 Tab 列表 → 破解"不在玩家列表=bot"；
2. 假人带 Mojang 皮肤纹理属性 → 破解"无皮肤=bot"；
3. spawn 实体 UUID 与 Tab 档案 UUID 一致 → 破解"UUID 校验"；
4. 每次回收换新 entity id + 新方位 → 破解"假人 id 黑名单"；
5. 持续跟随 + 微动 → 破解"静止实体=bot"。

**针对 OpenZen `AntiBots` 的追加加强**：反混淆源码显示它按三条规则识别假人，逐条破解——
- 规则 `entityId >= 1_000_000_000 || <= -1` → bot：假人 id 从 `2_000_000_000` 改到正常段 `100_000..300_000`（`ID_BASE`/`ID_SPREAD`）；
- 规则"进 Tab 列表 < 2.5 秒 → bot"（`newPlayerTimeout`）：spawn 后立即给假人发一个 `SWING_MAIN_ARM` 动画包，OpenZen 收到 animate(action=0) 会把该 uuid 从 suspect 表移除，从而不再判 bot；
- 规则"displayName 含 siblings / 非 SURVIVAL → bot"：档案用纯文本 `Component.text` + SURVIVAL + 皮肤，并把名字表改成自然随机名（去掉可能被特征匹配的名字）。

> 注意：`HoneypotBot.enabled` 默认 `true`，但蜜罐会主动向客户端发包，上线前建议先在测试服观察误报；配置项见 `HoneypotBot` 段（`spawn-distance`、`decoy-lifespan-ms`、`instant-hit-ms`、`hits-to-flag` 等）。

### 16. `UseItemHandSwap` — 同 sequence 换手重发（本次新增，针对 OpenZen）

OpenZen 的 `NoSlow / Grim V3` 会取消自己的 `UseItem` 包、把物品换到副手，再用**同一个 sequence** 从另一只手重发 use-item，让服务端以为开启了新的物品使用、从而跳过减速补偿，且覆盖 Grim 的逐 sequence 预测条目。原版客户端不会用同一 sequence 从两只手各发一次。本检测在短窗口内跟踪 `sequence → hand`，同一 sequence 换手即累计，达阈值 flag。sequence ≤0（1.8 及更早无序号）直接忽略以防误报。

### 13–15. SuperbounceCRK 专项检测（本次新增）

你上传的 `SuperbounceCRK-Source3`（NekoBanka）里的绕过分三档处理：

**已被现有检测覆盖**（无需新增）：`AntiVelocity` 的 `GrimNoXZ` 击退窗口连发攻击 → `VelocityAttackAbuse` + `KeepSprintB`；`CancelC0F` / `S32Packet` / `Vulcan` 吞改 transaction → `TransactionBypass`；`FakeLag` / `Backtrack` / `TimerRange` 缓冲重放 → `PacketBufferFlush` + 原生 `Timer`；`MatrixReduce` 改的是客户端本地 motion，服务端不可见。

**新增 3 个**：
- `FlyStationaryPacket` — `GrimFly` 在每个 POST-motion hook 多发一个静止 C03 包（无位置无旋转），真实移动包则带着脚本写入的速度。检测"同一 tick 内既有位置移动包又有静止包"且持续多 tick 处于空中。原版客户端每 tick 最多一个 flying 包，不会这样配对。
- `FastBowPackets` — `FastBow` 拉弓时按 `Packets=20` 灌 C05 视角包撑满蓄力时间，再发一次 `RELEASE_USE_ITEM`。检测短窗口内视角包数量超过阈值 + 紧接释放包；真实玩家瞄准时每 tick 最多一个视角包。
- `SprintToggleSpam` — `SuperKnockback` 的 WTap/SprintTap/Packet/SneakPacket 模式在攻击瞬间爆发式交替发 sprint/sneak 状态包（如 STOP→START→STOP→START）。检测短窗口内含 ATTACK 且状态切换次数超阈值；`BadPacketsF/G` 只抓重复状态，抓不到这种合法交替风暴。

> 这 3 个检测默认开启，阈值（`min-pairs`、`max-rotations`、`max-toggles` 及各 `window-ms`）都可在配置里调。SuperbounceCRK 的碰撞加速（`EntitySpeed`/`SpeedNew`）走原版实体碰撞，与 PojavBounce 的 `SpeedGrim2373` 同理，仍由预测体系约束，未硬加。

### 说明：未单独加检测的绕过
- `SpeedGrim2373`（碰撞 leniency 加速）：走实体碰撞，已由 Grim 预测/offset 体系约束，硬加易误伤合法碰撞加速。
- `GrimConsoleSpammer`（畸形包 id）：PacketEvents 解码层即拦截，服务端检查无需重复。
- `NoFallGrim2371MC19` / `NoSlowSharedGrim2371`：分别由原生 `NoFall`/`GroundSpoof` 与 `NoSlow`/`TransactionBypass` 覆盖。

---

## 三、构建过程（本次真正跑通）

之前无法编译是因为上游依赖失效 + 缺 JDK 21，本次全部解决：

1. **JDK 21**：通过 SDKMAN 安装 `21.0.13.1-tem`（项目 toolchain 要求 Java 21）。
2. **grimapi 依赖**：上游 JitPack 坐标 `com.github.grimanticheat:grimapi:05e31d62f2` 已 404（该 commit 从仓库历史删除）。解决：用 codeload 取回该 commit 源码 → 本地构建 `GrimAPI:1.0` → 发布到 `~/.m2` → 在 `build.gradle.kts` 加 `mavenLocal()` 并把坐标改为 `ac.grim.grimac:GrimAPI:1.0`（老版 API 与 v2.3.71 源码完全匹配）。
3. **geysermc:common 传递依赖**：floodgate api 的旧传递坐标 `org.geysermc:common:1.4.3-SNAPSHOT` 已下架；源码并未直接使用它，故在 floodgate 依赖上加 `exclude`。
4. **修正新代码 1 处类型错误**（`minKbOffsetFloor` int→double）。
5. `./gradlew shadowJar` → **BUILD SUCCESSFUL**，产出 `grimac-2.3.72.jar`。
6. 2026-12-12 追加 6 个检测后再次 `./gradlew shadowJar` → **BUILD SUCCESSFUL**，重新产出 jar（8.7MB），`unzip -t` 校验无错误，5 个新 class + 原 6 个 class 全部在内，中英配置块均已打进 jar。
7. 2026-12-12 追加蜜罐假人（4 个新 class：`HoneypotManager`/`HoneypotRegistry`/`HoneypotProfile`/`HoneypotBot`）后再次 `./gradlew shadowJar` → **BUILD SUCCESSFUL**，`unzip -t` 无错误，蜜罐 class 与 `HoneypotBot` 配置块均已打进 jar。
8. 2026-12-12 追加 SuperbounceCRK 3 个检测（`FlyStationaryPacket`/`FastBowPackets`/`SprintToggleSpam`）后再次 `./gradlew shadowJar` → **BUILD SUCCESSFUL**，`unzip -t` 无错误，17 个新增 class 全部在内，3 个新配置块均已打进 jar。修正 1 处编译错误：`getPacketType()` 返回 `PacketTypeCommon`，不能用局部变量 `PacketType` 接收，改为直接内联比较。
9. 2026-12-12 针对 OpenZen 追加 `UseItemHandSwap` 检测并按其 `AntiBots` 三条规则加强蜜罐（id 改正常段 + 生成即发挥手动画 + 名字去特征化）后再次 `./gradlew shadowJar` → **BUILD SUCCESSFUL**，`unzip -t` 无错误，18 个新增 class 全部在内，`UseItemHandSwap` 配置块已打进 jar。

编译仅剩的告警是 GrimAC 原生的 `sun.misc.Unsafe` 内部 API 提示，与新增代码无关，不影响运行。

---

## 四、上线建议

1. **先观察再收紧**：刚上线时把各项 `setbackvl` 调高（或只告警），跑几天看误报，再逐步调低。
2. **尤其关注 `PacketBufferFlush`**：高延迟/移动网络下可能出现偶发 burst，建议 `min-bursts` 从 2 起，`silent-gap-ms` 视服务器 tick 稳定度微调。
3. 反作弊是持续对抗，没有补丁能保证 100% 无法绕过；建议随客户端更新持续补充签名。

---

## 五、备注

- 过程中 NeoRaven README 鸣谢的 OpenExpo / OpenRise / OpenB4 等仓库多数已下架（404/429）；NeoRaven 本体已整合这些项目代码（README 明确说明），因此直接分析 NeoRaven 源码即可覆盖其绕过手法。
- Leader Lite 界面/ESC 的排查结论另见 `ClickGUI按Shift无界面-精确诊断.md` 等文档，与本加固无关。

---

## 六、Moonlight / Myau / ScreenFaceMarker 专项加固（本次新增）

本轮按提供的蓝奏云文件夹（`arc`）内 3 个文件继续加固：

### 素材解析
- **EdMoonlight-src**：MoonLight 1.8.9 的 GPL 修改版（作者"小杜"）完整可编译源码，内含大量 Grim 专用绕过 mode：`Grim2Flight`/`Grim3Flight`/`Grim191181Flight`、`GrimSpeed`/`Grim2Speed`、`GrimVelocity`/`GrimReduceVelocity`、`GrimNoSlow`/`Grim19NoSlow`/`Grim30NoSlow`、`GrimPhase`、`GrimWallClimb`、`GrimLongJump`、`GrimServer19NoFall`、`GrimSpectateDisabler`/`GrimInventoryMoveDisabler`，以及专门的 `GrimPlaceComponent`。
- **Myau-250910+10.jar**：1.8.9 Forge 客户端，核心模块 `KillAura`（SILENT/LOCK_VIEW 旋转）、`Velocity`/`AntiVelocity`（CancelC0F、击退缓冲）、`Fly`/`Speed`/`Scaffold`/`NoSlow`、`BlinkUtil`。
- **ScreenFaceMarker（ai附加）**：屏幕人脸/身体识别 + 光标吸附头部的**外部 AI 自瞄**（Python + ONNX），只发合法 look 包，不靠畸形包。

### 已被现有检测覆盖（无需新增）
- `Grim2Flight`/`GrimPhase`/`GrimVelocity`/`GrimSpectateDisabler` 的入站包缓冲（S12/S32/S08/S18/S14/S1C）与击退窗口取消 → `PacketBufferFlush` + `TransactionBypass` + `VelocityAttackAbuse`。
- `GrimInventoryMoveDisabler` 开/关背包时的 sprint 翻转 → `SprintToggleSpam`。
- `Myau AntiVelocity` 的 `CancelC0FCounts` 吞 transaction → `TransactionBypass`；`BlinkUtil` 缓冲 C0A/C02 → `PacketBufferFlush`。
- `GrimServer19NoFall` → 原生 `NoFall`/`GroundSpoof`；`GrimPlaceComponent` 的放置 desync → `BridgeCadence`/`RotationPlace` + 原生放置体系。

### 新增 4 个检测
- `FlyingPacketBurst` — `Grim2Speed` 每隔一 tick 多发一对 `C03(true)+C03(false)`、`GrimLongJump` 一帧灌 20 个 `C03(false)`。检测单 tick/短窗口内带位置的 flying 包数量超阈值（真实客户端每 tick 一个），传送/setback 响应豁免。
- `HoverMotionY` — `Grim191181Flight` 把 motionY 钉在 -1.1e-4/-2e-4 悬空飞行。检测空中（非水中/岩浆/骑乘/地面）连续多 tick 垂直位移接近 0，重力下不可能。
- `SilentRotationSpoof` — `GrimSpeed`/`Grim30NoSlow` 的 `setRotation(yaw + 45° + random, SILENT)` 与 Myau SILENT 模式脚本化旋转偏移。检测短串内重复出现的 ~45° yaw 跳变（±随机抖动），真实鼠标不会持续复现固定偏移。
- `AimSnapTracking` — **针对 ScreenFaceMarker 外部 AI 自瞄的旋转特征检测**（用户指定）。检测攻击前后的瞬时锁定尖峰（单个旋转包跳变 ≥40°）叠加持续高角速度跟踪（连续多 tick ≥3°），两者同时出现才判定，降低误报。需说明：外部自瞄发出的包结构合法，服务端只能靠旋转统计提高识别率，无法保证 100% 覆盖。

以上 4 个检测默认开启，阈值（`max-per-tick`、`min-hover-ticks`、`min-offset-degrees`、`snap-degrees`、`track-ticks`、`attack-window-ms` 等）均可在中英文配置里调。

### 构建记录补记
10. 2026-12-12 追加 Moonlight/Myau/AI 自瞄 4 个检测（`FlyingPacketBurst`/`HoverMotionY`/`SilentRotationSpoof`/`AimSnapTracking`）后再次 `./gradlew shadowJar` → **BUILD SUCCESSFUL**，`unzip -t` 无错误，22 个新增 class 全部在内，4 个新配置块已打进 jar。

### 关于 AI 自瞄的能力边界
ScreenFaceMarker 这类工具在客户端本地识别屏幕并模拟鼠标，发出的全是合法 `look` 包，服务端 AC 无法从包结构判定。`AimSnapTracking` 只能基于"瞬时锁定 + 平滑跟踪"的旋转统计特征**提高识别率并辅助人工审核**，不能保证完全封禁；彻底治理需结合服务端回放审核/命中判定容错调整。

---

## 七、VL（违规等级）接入：19 个自研检测全部生效

### 问题根因
Grim 的 `PunishmentManager.reload()` 会先把**所有** check `setEnabled(false)`，之后只有被 `punishments.yml` 里某个 `Punishments` 组 `checks` 列表匹配到的 check 才会重新 `setEnabled(true)`。匹配是 `checkName.contains(command)` 子串匹配。

一个 check 若不属于任何组，后果是：
- `handleViolation()` 不累计组内 VL；
- `handleAlert()` 不发送任何告警；
- 玩家看到的 `%vl%` 恒为 0，永远不会触发 `[webhook]`/`[proxy]`/`kick`。

上一轮的 19 个自研检测里有 **15 个命中这个坑**（只有 `KeepSprintB`、`FlyElytraAbuse`、`SprintToggleSpam`、`AimSnapTracking` 因名字碰巧含 `sprint`/`elytra`/`aim` 被匹配）。

### 修复一：punishments 分组（en.yml + zh.yml）
按检测性质归入现有组，每个检测**只进一个组**（避免重复告警）：

| 组 | 追加的检测 | 说明 |
|---|---|---|
| `Simulation` | `FlyUnloadedChunk`、`FlyStationaryPacket`、`HoverMotionY` | 飞行/GrimFly 类 |
| `BadPackets` | `TransactionBypass`、`PacketBufferFlush`、`UseItemFlood`、`FastBowPackets`、`UseItemHandSwap`、`FlyingPacketBurst`、`InventoryPacketDesync` | 包洪泛/缓冲重放/库存与事务异常 |
| `Misc` | `BridgeCadence`、`NoWebSequenceAbuse` | 机械搭桥、NoWeb 挖掘序列 |
| `Combat` | `VelocityAttackAbuse`、`SilentRotationSpoof` | 击退窗口攻击风暴、静默旋转伪造 |
| `Honeypot`（新增组） | `HoneypotBot` | 命中蜜罐即为确定作弊，`1:1` 立刻告警/推送/跨服 |

`Combat` 组的命令同步补上 `[webhook]`/`[proxy]`（原本只有 `[alert]`）。

### 修复二：代码兜底（PunishmentManager）
`reload()` 末尾新增安全网：19 个自研检测名写死在 `HARDENED_CHECKS` 集合里，凡是没有被任何配置组匹配到的，自动 `setEnabled(true)` 并塞进一个 fallback 组（`5:5 [alert]` / `10:10 [webhook]` / `10:10 [proxy]`），并在控制台打印一行 `[GrimAC-Hardened] ... received a fallback VL group`。

兜底覆盖的场景：
- 服务器用了 de/es/fr/it/ja/nl/pt/ru/tr 等**其他语言**的 punishments 文件（这些文件本轮未逐个追加）；
- 服主自己改过 `punishments.yml` 漏掉了新检测；
- 旧服务器升级 jar 后没有替换配置。

### 升级后如何生效
- **全新安装**：jar 内已含新配置，首次启动自动释放到 `plugins/GrimAC/punishments/`。
- **已有服务器**：要么手动替换 `plugins/GrimAC/punishments/en.yml` 与 `zh.yml` 后 `/grim reload`；要么什么都不做——代码兜底会自动给这 19 个检测建 fallback 组，VL 和告警立即恢复。

### 构建记录补记
11. 2026-12-12 完成 VL 分组 + 代码兜底后 `./gradlew shadowJar` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；已清除误打包的 `*.bak` 备份文件；jar 内 `punishments/en.yml` 含 `Honeypot` 组与全部 15 个新条目，`PunishmentManager.class` 内含 `HARDENED_CHECKS` 名单。

---

## 八、RiseGrim / EdMoonlight NextGen / Flux-NG 专项（第二轮）

### 素材解析
| 来源 | 内容 | 结论 |
|---|---|---|
| **RiseGrim 模块礼包** | 20 个 `Grim*.java`，包名 `com.alan.clients`，是 MoonLight 的 Grim 模块移植到 **Rise** 客户端 | 手法与 MoonLight 旧版同源，已基本覆盖 |
| **EdMoonlight NextGen b20161211** | 编译后的 class 包（0 个 java），反编译出 `GrimResyncNoFall`、`AltGrimDisabler`、`EdgeGrimFlight`、`GrimHopSpeed`、`OldGrimSpeed`、`GrimTestVelocity`、`ArmorBreakerGrimReach`、`GrimPostComponent` 等新模块 | 出现 **4 个全新信号** |
| **Flux-NG-master** | 1.8.9 源码，包名 `today.flux` | 无任何 `grim` 引用；`Disabler` 是 Hypixel fast-fall（`x += 0.095` 位移注入），`Phase` 是 Skip/Clip/Glitch 经典系列，均由 Grim 原生 prediction + Phase 覆盖，无需新增 |
| **PojavBounceNew-AddPlus** | Android 启动器移植源码 | `grep grim` 无结果，作弊模块仍是原 PojavBounce 那套，已覆盖 |

### 本轮新手法（EdMoonlight NextGen 反编译）
- **EdgeGrimFlight（Flat）**：判定 `abs(y % 1 - 0.24919) < 1e-4` 后持续 `START_FALL_FLYING`，把空中高度精确钉在 0.24919。
- **EdgeGrimFlight（Ping hold）**：拦截 `ClientboundPingPacket` 缓存，收到传送包才释放，属于入站包 hold 变体。
- **GrimResyncNoFall**：落地时取消移动包 + 发 `START_FALL_FLYING`；取消 `AcceptTeleportation` 后自己重发 `y + 1.0E-8`、`onGround=false` 的位置包。
- **Grim2Velocity / GrimTestVelocity（Grim Full）**：yaw/pitch 落在 90° 网格（`abs(v%90)<0.01`）时，**两轴同时**加 `±(0.001~0.1)` 随机噪声重写包。
- **GrimPhase（Rise）**：`A → (x±5000,z±5000) → A` 的坐标配对跳变。
- **GrimTestVelocity / GrimReduceVelocity**：收到 S12 后取消并缓存**所有入站包**，结束延迟时一次性 `BlinkComponent.dispatch()`。
- **ArmorBreakerGrimReach**：用 `lastYaw` 判定命中，只发"客户端认为命中"的攻击包。
- **AltGrimDisabler**：主动修正 BadPacketsA/D/Y 的非法值（重复 held slot、NaN pitch、越界 slot），并给重复 rotation 差值做"一格灵敏度"偏移以绕过 RotationPlace。

### 已被现有检测覆盖
- EdgeGrimFlight / GrimResyncNoFall 的 `START_FALL_FLYING` → `FlyElytraAbuse`（无鞘翅 + 高频开翅，默认 3 次/秒）。
- GrimHopSpeed 的额外 `StatusOnly` 包 → `FlyingPacketBurst`。
- GrimTestVelocity 的 `START_SPRINTING→多攻击→STOP_SPRINTING` → `SprintToggleSpam` + `VelocityAttackAbuse`。
- GrimTestVelocity 的入站包批量延迟 → `PacketBufferFlush` + `TransactionBypass`（延迟事务侧）。
- AltGrimDisabler 修正后的包已是合法值，服务端无从判定；其"重复 rotation 差值"绕过依赖灵敏度格，属低价值，未单独新增。

### 新增 4 个检测（全部带 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `FlyYSig` | 空中 Y 小数精确等于 **0.24919**（±2e-4）连续 5 个位置包 | EdgeGrimFlight Flat |
| `MicroYOffset` | 空中 `0 < dy ≤ 1e-5` 的极小正向上移，连续 3 次 | GrimResyncNoFall |
| `RotationGridNoise` | yaw **和** pitch 同时落在 90° 网格 ±0.2°、且带 4e-4~0.2 微偏、符号交替翻转 ≥2 次、连续 ≥6 次 | Grim2Velocity / GrimTestVelocity |
| `PhaseTeleportPair` | 水平跳变 ≥1000 格后 2 秒内回到跳变前位置 ±3 格 | GrimPhase |

### VL 接入
新增专用惩罚组 **`Hardened`**（`punishments/en.yml` + `zh.yml`），阈值刻意压低，因为 4 个信号都是确定性特征：

```yaml
  Hardened:
    remove-violations-after: 300
    checks:
      - "FlyYSig"
      - "MicroYOffset"
      - "RotationGridNoise"
      - "PhaseTeleportPair"
    commands:
      - "5:5 [alert]"
      - "15:15 [webhook]"
      - "15:15 [proxy]"
```

`PunishmentManager.HARDENED_CHECKS` 兜底名单同步加入这 4 个名字，配置缺失或使用其他语言文件时仍会自动建 fallback 组（`5:5 alert / 10:10 webhook / 10:10 proxy`）。至此 **23 个自研检测全部有 VL**（验证脚本：23 项 OK、0 重复、0 遗漏）。

### 构建记录补记
12. 2026-12-12 新增 `FlyYSig` / `MicroYOffset` / `RotationGridNoise` / `PhaseTeleportPair` 4 个检测 + `Hardened` 惩罚组，`./gradlew shadowJar` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar 9,100,345 字节；源码 396 个 java；jar 内无 `.bak`，`punishments/zh.yml` 含 `Hardened` 组，`PunishmentManager.class` 含 23 个兜底名单。

---

## 九、WurstB+ Plus（WurstBClient）专项（第三轮）

### 仓库解析
`xiegeezr886/WurstBClient` 是 **WurstB+ Plus v1.5.2**：基于 Wurst7 结构扩展的 1.20.1 客户端，同一套代码移植到 Forge / NeoForge / Fabric 与 23 个 MC 版本（67 个 Gradle 工程）。根工程 `src/` 为 Forge 1.20.1。全仓 498 个 Hack 模块，其中与 Grim 直接相关的有 6 处：

| 模块 | 手法 |
|---|---|
| **ElytraGrimAccelerate** | 滑翔时把每个位置包的 Y 改写成 `realY + 2.5*((tick%3)+1)`（+2.5/+5.0/+7.5 循环），并取消服务端下发的减速 velocity 包 |
| **GTpAura + TPServerEquivalent** | 把传送拆成 10 格/包的多包路径（100 格光环 = 单 tick 约 10 个位置包），传送到目标旁攻击再传回 |
| **Criticals（Grim / GrimAC 模式）** | 空中发 `y - 1e-6` 的极小下移，制造 fallDistance 吃暴击但躲开移动模拟 |
| **Killaura（Grim Keep Sprint）** | 攻击后 2 tick 强制 `setSprinting(true)`；受伤后 4 tick 窗口内收到 velocity 则保持 sprint 6 tick |
| **LeavesUtils 静默旋转 + restoreLook** | 发包转向目标 → 交互/攻击 → 立即发回正包（A→B→A），`fullRotation` 用 PosRot、`snapBack` 控制是否回正 |
| **FireworkElytraFly（GrimDurability）** | 无鞘翅时用库存点击把鞘翅临时换到胸甲槽 → START_FALL_FLYING → 用烟花 → 换回 |

另：`ScaffoldUtils.patchConstantRotation` 把旋转量化到鼠标灵敏度网格（这是**合法的**模拟真实鼠标，不检测）；`RotationFaker` 是常规 silent rotation 基础设施。

### 新增 3 个检测（全部带 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `ElytraYSpike` | 滑翔状态（`isGliding/wasGliding`）下，位置包 Y 向上增量 ≥2.4 格且恰为 **2.5 的整数倍**（±0.02），连续 2 次 | ElytraGrimAccelerate。鞘翅即使加烟花单 tick 垂直速度也不足 1.0，+2.5 以上并落在 2.5 网格上不可能来自物理 |
| `TeleportAuraPath` | 50 ms 窗口内按包间差累计的水平位移 ≥6 格，且紧随其后收到 ATTACK | GTpAura / TPServerEquivalent。拆包只骗过逐包预测，拆不开"一个 tick 内累计 6+ 格" |
| `RotationSnapBack` | 三个旋转包在 ≤120 ms 内构成 `A → B → A`：|B−A|≥60°、B→A 反向、回到 A±2° | LeavesUtils 静默旋转回正。真实客户端每 tick 最多 1 个旋转包（50 ms），百毫秒内三次且精确回弹是脚本行为 |

### 扩展 1 个已有检测
`MicroYOffset` 原本只抓 `0 < dy ≤ 1e-5` 的**向上**重写（MoonLight GrimResyncNoFall）。WurstB+ Criticals 的 Grim/GrimAC 模式是 `dy = -1e-6` 的**向下**重写，故改为双向 `|dy| ≤ max-offset`，同一个检测同时覆盖两类"极小位置改写吃 fall 状态"的手法。

### 已被现有检测覆盖（未重复新增）
- **FireworkElytraFly** 的无鞘翅 START_FALL_FLYING → `FlyElytraAbuse`；胸甲槽 3 连击 swap → `InventoryPacketDesync`。
- **Killaura Grim Keep Sprint** 攻击后保持 sprint、跳过 0.6 减速 → `KeepSprintB` 的 signal-2（mandatory slow 未应用且 offset>0.01，1.9+ 同样适用）。
- **RotationFaker** 的 silent rotation → `AimSnapTracking` / `SilentRotationSpoof`。
- **PushCrystal / Place** 的 `isGrimDirection` 只是挑选服务端认为合法的面，本身是合法放置，由原生放置/RotationPlace 体系处理。

### VL 接入
- `Hardened` 惩罚组追加 `TeleportAuraPath`、`RotationSnapBack`（继续用 `5:5 alert / 15:15 webhook / 15:15 proxy` 的低阈值）。
- `ElytraYSpike` 名字含 `Elytra`，自动归入 `Misc` 组（`10:5 alert`），已具备 VL 与告警，故不再重复加入 Hardened（避免一个检测落进两组重复告警）。
- `PunishmentManager.HARDENED_CHECKS` 兜底名单加入这 3 个名字。
- 验证脚本：**26 个自研检测全部 OK，0 重复、0 遗漏**（en + zh 双配置）。

### 构建记录补记
13. 2026-12-12 新增 `ElytraYSpike` / `TeleportAuraPath` / `RotationSnapBack`，`MicroYOffset` 改双向，`./gradlew shadowJar` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar 9,108,238 字节；源码 399 个 java；jar 内无 `.bak`，`punishments/zh.yml` 的 `Hardened` 组含 6 项，`PunishmentManager.class` 含 26 项兜底名单。

---

## 十、Unfair / open-zio 专项（第四轮）

### 素材解析
| 仓库 | 内容 |
|---|---|
| **UnfairGaming/Unfair** | Java 25 构建的 1.8.9 MCP 客户端（261 MB，含 libs/natives）。README 列出合并了 RavenB4、Leader Lite、OpenMyau、LiquidBounce Legacy、Epilogue、Naven、Demise、Augustus 的代码，并内嵌 ViaVersion/ViaBackwards/ViaRewind。Grim 相关模块：`GrimReduceVelocity`、`Disabler`（GrimAC 模式）、`Scaffold`（Grim 模式）、`LegitTelly`、`NoSlow`、`KillAura`、`Velocity` |
| **AIexJonny/open-zio** | **Open Zio 2.4.4**：Mio 2.4.4 的重写，Minecraft **1.21.11**、Fabric（18 MB 源码，`dev.zio`）。Grim 相关：`GrimSpeedHandler`、`GrimVelocityHandler`、`NewGrimElytraFlyHandler`、`GrimDisablerModule`、`GrimOverflow`、`NoSlowInventoryGrimStrictMode`、`ReachGrimPredicate`、`CriticalsModule`、`FireworksModule` |
| **minecraftlover74/open-zio** | clone 返回 404 / 需认证（仓库不存在或已私有）。但 `AIexJonny/open-zio` 的 README 与图片均指向该仓库，两者为同一项目（迁移/镜像关系），分析 `AIexJonny/open-zio` 即可覆盖 |

### Unfair（1.8.9）手法
- **Disabler → GrimDuplicateRotPlace**：给出站 `C03PacketPlayer` 的 yaw **加 720°**（360 的整数倍，wrap 后朝向不变但原始 float 越界），用来打乱 Grim「相邻两次放置 rotation 差值相同」的判定；当两次放置差值相差 <1e-4 时再补 `yaw + 0.002`。
- **Disabler → ACAAimStep / ACAPerfectRotation**：某轴 delta≈0 而另一轴 >1°（阶梯旋转）时给静止轴加 `±0.001` 高斯噪声；delta 恰为 **0.1 / 0.25 的整数倍**时加 `±0.005` 噪声。
- **Disabler → Hypixel 模式**：`C16PacketClientStatus` / `C0EPacketClickWindow` 缓存到 `C0DPacketCloseWindow` 才一次性发出。
- **GrimReduceVelocity**：空中收到自身 S12 时**取消并缓存**，最多悬停 12 tick，落地瞬间 release 并「发攻击包 + `motionX/Z *= 0.6` + `setSprinting(false)`」，用攻击减速抵掉击退。
- **Scaffold → Grim 模式**：放置前额外发一个 `C06PacketPlayerPosLook`（带坐标+旋转）到目标朝向，再放置。

### open-zio（1.21.11）手法
- **NewGrimElytraFlyHandler**：滑翔时把服务端 pitch 钉死为常量（平飞 `-1.0`，上升 `-45/-90`，下降 `45/90`），yaw 由输入向量 `atan2(...) - 90` 直接算出，并每 tick 交替 `±ROTATION_JITTER_STEP` 抖动；静止空中时 velocity 归零（STATIC）或 Timer 0.02 倍（TIMER）。
- **GrimVelocityHandler**：收到自身 `SetEntityMotion` / 爆炸速度时**取消**，随后发一个位置包 + `STOP_DESTROY_BLOCK`（对玩家包围盒内的空气/流体方块），用「正在挖方块」的状态给击退位移缺失找合法解释。
- **GrimSpeedHandler**：统计周围可推动实体 / 船 / 打开状态的潜影盒，按 `0.06/0.08 × 权重` 叠加水平加速，吃 Grim 对碰撞的容错。
- **GrimDisablerModule**：**延迟入站 `ClientboundPingPacket`**（最多 45 s / 90 格），鞘翅+烟花起飞后冻结移动，收到传送包才解除。
- **GrimStrict / GrimOverflow / GrimStartPacket / GrimItemUse**：NoSlow 严格库存序列、物品使用溢出、开翅包时序等细分绕过。

### 新增 3 个检测（全部带 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `RotationOvershoot` | 飞行包 yaw 的绝对值 > **360.5**，连续 2 次 | Unfair `Disabler` 的 `yaw + 720`。原版客户端 yaw 恒在 [-180,180]（`Entity#setAngles` 会 wrap），部分客户端用 [0,360)，**没有任何客户端会发出 ±360 以外的 yaw**，因此这是零误报的确定性信号 |
| `GlidePitchLock` | 滑翔状态（`isGliding/wasGliding`）下 pitch 连续 15 tick 落在 **-1.0 ± 0.02** | zio `NewGrimElytraFly`。`-1.0` 是脚本硬编码常量，人类滑翔的 pitch 由鼠标采样，不会长期精确等于 -1.000 |
| `RotationJitterPattern` | 连续 ≥8 次 yaw delta **符号交替**、且相邻幅度差 ≤0.02、幅度在 0.01~3.0 之间 | zio 的 `±ROTATION_JITTER_STEP` 锯齿。人类抖动的幅度随速度变化，恒定幅度的正负翻转是机器特征 |

> 命名说明：`GlidePitchLock` 原拟名 `ElytraPitchLock`，因名字含 `Elytra` 会同时命中 `Misc` 组的 `"Elytra"` 条目和 `Hardened` 组，造成一个检测落两组重复告警，故改为不含 `Elytra` 的新名。

### 已被现有检测覆盖（未重复新增）
- **GrimReduceVelocity / GrimVelocityHandler** 的击退位移缺失 → 原生 `KnockbackHandler`（AntiKB，用 transaction 夹住 ENTITY_VELOCITY 后比对预测位移）+ `VelocityAttackAbuse`。
- **GrimVelocityHandler** 的 `STOP_DESTROY_BLOCK` 无 START → `WrongBreak`（FINISHED_DIGGING 与 lastBlock 不匹配即 flag）+ `NoWebSequenceAbuse`。
- **Disabler Hypixel 库存缓存**、**GrimDisabler 延迟 ping** → `InventoryPacketDesync` + `TransactionBypass` + `PacketBufferFlush`。
- **Scaffold Grim 的 sendGrimPosLook** → `FlyingPacketBurst`（同 tick 多位置包）+ `RotationSnapBack`（转出去再回正）。
- **Disabler 的 0.001/0.005 微噪声、0.1/0.25 网格** → `RotationGridNoise`（网格微偏+符号翻转）+ `AimDuplicateLook`（重复旋转）。
- **GrimSpeedHandler 碰撞加速**：加速依赖真实存在的实体/潜影盒，属于 Grimm 碰撞容错范围内的合法行为，不做臆测性封禁。

### VL 接入
`Hardened` 组追加 `RotationOvershoot`、`RotationJitterPattern`、`GlidePitchLock`（沿用 `5:5 alert / 15:15 webhook / 15:15 proxy` 低阈值，因为三者都是确定性特征）。`PunishmentManager.HARDENED_CHECKS` 同步加入这 3 个名字。验证脚本：**29 个自研检测全部 OK，0 重复、0 遗漏**（en + zh）。

### 构建记录补记
14. 2026-12-12 新增 `RotationOvershoot` / `GlidePitchLock` / `RotationJitterPattern`，`./gradlew shadowJar` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,115,094** 字节；源码 **402** 个 java；jar 内无 `.bak`，`Hardened` 组 9 项，`PunishmentManager.class` 含 29 项兜底名单。

## 十一、Myau-OpenTelly / Nattalie / OpenAstolfo / FrogClient 专项（第五轮）

### 素材解析
| 来源 | 内容 |
|---|---|
| **qinuan01/Myau-OpenTelly** | 单文件 `Telly.java`（1.8.9 OpenMyau 模块）。注释写明是「Raven/Flux cadence adapted to OpenMyau」：每 tick 先跑 `onPreUpdate()` 生成脚本化 yaw，再 `event.setRotation(state.yaw, pitch, 5)` 把同一组角度同时喂给 move-fix 与出站包。特征是**角度由脚本计算、tick 级精确**，与人类鼠标轨迹完全不同 |
| **Pursue525/Nattalie-1.12.2** | 1.12.2 Forge 客户端。`Disabler` 含 `GrimPost-Dis`（缓存入站包延后 `processPacket`）、`GrimBadPacketA-Dis`（同 slot 重复 C09 直接吞掉）、`fixC0F`（把缓存的 transaction id 依次补答）；`NoSlow` 有 `Grim/DropC07`（吃金苹果时发 C07 DROP_ITEM 并取消 RELEASE）、`Grim/C0E`（使用时发 `/lizi open` 再取消 SPacketOpenWindow）、`HighGrim/ItemDrop`（切 slot + drop，200ms 后切回） |
| **Dotoryy/OpenAstolfo** | Astolfo 1.8.9 源码。`Disabler` 十种模式（FLAG/FAITHFUL/WATCHDOG/PACKET/PING/VERUS/SPARTAN/TELEPORT），`PACKET`/`PING` 用 `heldTransactions` + `heldKeepAlives` 两条队列积压后统一释放；`PingSpoofer` 单独伪造 keep-alive；`NoSlow (NCP)` 在 PRE 发 `RELEASE_USE_ITEM`、POST 再 `C08 face=255` 重开使用 |
| **IDhammaI/FrogClient** | 仓库本身 `git ls-remote` 返回认证失败/404（私有或已删），QQ 群 1057574673 无可访问通道。按用户说明追到内核 **Alien V4** 的公开源码：`2542142034qqcom/Alien-V4`（fork 自 `GzSakura/Alien-V4`，Fabric 1.21.1，442 个 java）。FrogClient 即其二次开发，模块行为直接继承，故以 Alien V4 源码为准做检测 |
| **Dotoryy/OpenAstolfo 与 Nattalie 的关系** | 两者都是 1.8/1.12 的 Raven/Astolfo 系分支，Disabler 与 NoSlow 实现高度同源，检测只需按「包序列」而非按客户端名下手 |

### 手法归纳与可检测点
1. **事务积压冲答（lag disabler）**：transaction 不在到达时回答，而是攒在客户端队列里，等队列够深再按顺序一次性补答。`TransactionBypass` 只抓「服务端从没发过的 id」，`TransactionOrder` 只抓「跳过中间 id」，按序补答两者都不触发。唯一破绽是**时间**：每条回答都对应数百毫秒前发出的事务，而与此同时玩家的位置包仍然每 tick 正常到达——真卡顿会连位置包一起停。
2. **Ping 伪造**：只延迟 keep-alive（或只延迟事务），让两条独立 RTT 时钟长期分叉。真 lag 时两条时钟一起升高，分叉本身就是伪造。
3. **脚本 telly**：放置瞬间 yaw 精确落在 45° 网格、pitch 全程冻结在同一值，且一次跑动中切换 ≥3 个朝向。
4. **NoSlow 丢弃中断**：使用食物/药水后 200ms 内发 DROP_ITEM 取消使用，服务端永远看不到干净的 release，减速补偿被跳过。
5. **NoSlow 点击重置（AlienV4 GrimPacket）**：不打断进食，而是在同一 tick 向当前容器发 `CLICK_WINDOW(slot 1, PICKUP)`，用库存事务把服务端的 use-item 状态顶掉，减速随之失效；原版打开背包会先发 release，因此「use 未 release 就 click」不可能由正常客户端产生。

### Alien V4 源码要点（FrogClient V1 的实际行为）
| 模块 | 实现 | 对应检测 |
|---|---|---|
| `Velocity / Grim` | `EntityVelocityUpdateEvent` 里直接 `event.cancel()`（仅当 `x==0 && z==0` 放行）；置 `flag=true`，`lagPause`（默认 50ms）后补发 `PlayerMoveC2SPacket.Full`，并写入 `Alien.ROTATION` 的静默 yaw/pitch；可选 `Static`、`FlagInWall`、`NoRotation` | 击退位移缺失 → 原生 `KnockbackHandler` + `VelocityAttackAbuse`；延迟补发位置包 → `FlyingPacketBurst`；补发包携带静默角 → `SilentRotationSpoof` / `RotationSnapBack` |
| `NoSlow / GrimPacket` | 进食时 `clickSlot(currentScreenHandler.syncId, 1, 0, PICKUP)`，靠库存事务顶掉 use 状态 | 新增 `ItemUseInventoryClick` |
| `NoSlow / Drop` | 进食时发 `PlayerActionC2SPacket.Action.DROP_ITEM` | 新增 `ItemUseDropCycle` |
| `NoSlow / clickBypass` | 点击后立刻 `CloseHandledScreen(0)`，或在落地/贴墙瞬间补 `ClickSlot` | `ItemUseInventoryClick`（click 阶段）+ 原生 `BadPackets` 系列 |
| `AntiCheat / GrimRotation` | 对 rotation 做限速与步进约束，配合静默角使用 | `RotationGridNoise`、`RotationJitterPattern`、`AimDuplicateLook` |


### 新增 5 个检测（全部带 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `TransactionBacklogBurst` | 事务回答的 age ≥ **400ms**，且该回答到达时距上一个移动包 ≤ **150ms**（连接明显健康）；**2000ms** 窗口内累计 ≥ **6** 次 | Nattalie `fixC0F` / `GrimPost-Dis`、OpenAstolfo `Disabler(Packet/Ping)`、AlienV4/FrogClient 的延迟 disabler |
| `PingClockMismatch` | `getKeepAlivePing()` 与 `getTransactionPing()` 的差值 ≥ **500ms**，每 2s 采样一次、连续 **4** 次 | OpenAstolfo `PingSpoofer`、只延迟单侧时钟的 disabler。不 setback，只累计 VL 与告警 |
| `TellyRotationPhase` | 连续 **10** 次放置（间隔 ≤250ms）yaw 均在 45° 网格 ±**0.02°**、pitch 极差 ≤**0.01°**、且出现 ≥**3** 个不同朝向 | Myau-OpenTelly（`event.setRotation` 脚本角度）、Raven/Flux cadence、telly 类 scaffold |
| `ItemUseDropCycle` | `USE_ITEM` 后 **200ms** 内收到 `DROP_ITEM`/`DROP_ITEM_STACK`，在 **10s** 内重复 **3** 次 | Nattalie `NoSlow Grim/DropC07`、`HighGrim/ItemDrop`、AlienV4 `NoSlow/Drop`、Astolfo 系 drop-NoSlow |
| `ItemUseInventoryClick` | `USE_ITEM` 后 **250ms** 内收到 `CLICK_WINDOW`，且中间没有 `RELEASE_USE_ITEM`；**10s** 内重复 **3** 次 | AlienV4 `NoSlow/GrimPacket`（`clickSlot(syncId, 1, PICKUP)` 重置使用状态）、FrogClient V1 继承实现、Astolfo 系 `clickBypass`（click 后立刻 `CloseHandledScreen(0)`） |

### 检测阈值为何这样取
- **移动包新鲜度**是 `TransactionBacklogBurst` 的核心判据。GC 停顿、服务器卡顿、客户端掉帧都会同时冻结位置包，因此这类「一次性补 4~8 条」的爆发永远伴随 `lastMove` 变旧，被 `max-move-gap-ms=150` 挡掉；disabler 只扣 transaction，位置包照发，计数才会累积。
- **Ping 分叉采样 4 次**（约 8 秒）而非单次，是因为 keep-alive 间隔长、代理层偶发抖动可能让单次差值超过 500ms。
- **pitch 极差 0.01°** 的依据：人类在同一跑动中即使「不特意动鼠标」，手部微动与鼠标传感器噪声也在 0.05° 以上；脚本把常量直接写进 rotation，才会出现 0.00 的极差。同时要求 3 个不同朝向，排除「站着不动连放 10 块」的合法情形。
- **ItemUseDropCycle 要求 3 次**：吃食物同时按 Q 丢垃圾是可能的，但连续三个进食会话都被 drop 打断没有合法解释。

### 已被现有检测覆盖（未重复新增）
- **Nattalie `GrimBadPacketA-Dis`（重复 C09）** → 原生 `BadPackets` 系列 + `UseItemHandSwap`。
- **Nattalie `C0E`（`/lizi open` + 取消窗口）** → 依赖特定服务器插件命令，服务器侧无法普适判定；其效果（使用中移动不减速）在 1.9+ 已由预测引擎的 use-item 减速补偿覆盖，1.8 下不做臆测封禁。
- **OpenAstolfo `NoSlow(NCP)` 的 `RELEASE_USE_ITEM` + `C08 face=255` 重开** → `UseItemFlood`（同窗口 use-item 计数）+ `MultiActionsB`（使用中挖掘）+ `ItemUseDropCycle` 的 release 分支。
- **FrogClient（AlienV4）的 Velocity/Timer** → 原生 `KnockbackHandler`、`Timer`/`TickTimer`、`VelocityAttackAbuse`；`lagPause` 后补发的 `PlayerMoveC2SPacket.Full` 由 `FlyingPacketBurst` 覆盖（见上表）。

### VL 接入
`Hardened` 组追加 5 项（沿用 `5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步加入。复验脚本：**34 个自研检测全部唯一命中一个组，0 重复、0 遗漏**（en + zh 各 34/34，`Hardened` 组 14 项）。

### 构建记录补记
15. 2026-12-12 新增 `TransactionBacklogBurst` / `PingClockMismatch` / `TellyRotationPhase` / `ItemUseDropCycle` / `ItemUseInventoryClick`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,127,372** 字节（md5 `eed18c76424c8cfe916801c8f0c93331`）；源码 **407** 个 java；jar 内无 `.bak`，`Hardened` 组 14 项，`PunishmentManager.class` 含 34 项兜底名单。
16. 逻辑自测（Python 复刻判定）：正常回包 0 次命中；单次 GC 停顿 0 次；真 lag（位置包同时停止）0 次；disabler 每 tick 补 1 条 → 命中 10 次；每 tick 补 3 条 → 命中 10 次。阈值方向正确。

## 十二、Leader Lite 完整源码 / Naven 专项（第六轮）

### 素材获取
| 来源 | 结果 |
|---|---|
| `woshijiejue/Leader-Lite` | **完整源码**（77 MB，378 个 java，Forge 1.8.9）。核心模块：`Disabler`(Prediction/Inventory/C09)、`NoSlow`(Sword: BlinkSemi/Prediction/Test；Food/Bow: Float)、`Blink`(DEFAULT/PULSE)、`Velocity`(GrimReduce)、`KeepSprint`(Grim)、`InvWalk`、`InvManager` |
| `Yuxing-Murasame/Naven-NoAuth` | **404**（`git ls-remote` 与网页均返回 404，仓库已删或私有）。Naven 属 RavenB4 分支，而 Unfair 已合并 RavenB4 源码，第四轮已针对其 rotation/velocity 手法加固，本轮不重复 |

### Leader Lite 的四个可检测手法
1. **`Disabler / Inventory`**：拦截 `C16PacketClientStatus`（PERF_RESPAWN 除外）与 `C0EPacketClickWindow` 存入列表，直到 `C0DPacketCloseWindow` 或重生才 `sendPacketNoEvent` 整批刷出，让 Grim 的延迟补偿库存时间线与实际点击错位。
   → 已有 `InventoryPacketDesync`（同 tick 点击爆发 + 关闭后陈旧点击）覆盖。
2. **`Disabler / C09` + `NoSlow / Prediction`**：格挡或进食时向 `getAltSlot()`、`handle%7+2`、原槽连发 3 个 `C09PacketHeldItemChange`（间隔 <1 ms），末位回到原槽；`NoSlow / BlinkSemi` 则「`C08` 重开使用 → 2 tick 后随机槽 `C09` → 切回 → `C07 RELEASE_USE_ITEM`」循环。
   → 新增 **`HeldSlotBurstCycle`**。
3. **`Blink / PULSE`**（`ticks` 默认 20）：`BlinkManager` 把 `C03PacketPlayer` 全部压入 `blinkedPackets`，到 20 tick 时一次性 `sendPacketNoEvent` 刷出，然后重新开始。缓存队列里同时含 `C0FPacketConfirmTransaction`，因此会连带触发上一轮的 `TransactionBacklogBurst`。
   → 新增 **`MovementBlinkPulse`**。
4. **`NoSlow / Food-Float`、`Bow-Float`**：`FloatManager` 在「下落且已着地」的 tick 把 Y 改写为 `posY + 0.001`，让客户端永远差 1 毫米不落地，落地减速因此永不触发。
   → 新增 **`FloatHoverOffset`**。

### 新增 3 个检测（全部带 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `HeldSlotBurstCycle` | **200ms** 内 ≥**3** 个 `HELD_ITEM_CHANGE`，且末位 slot 等于首位 slot；连续 **2** 次爆发 | Leader `Disabler/C09`、`NoSlow/Prediction`(3 连 C09)、`NoSlow/BlinkSemi` 的切槽段、Nattalie/Astolfo 的 C09 绕过 |
| `MovementBlinkPulse` | 位置包间隔 >**150ms** 的停顿后，紧接一个间隔 ≤**30ms** 的包（队列冲刷）；**4** 个此类周期的极差 ≤**60ms** 且周期在 **400–2500ms** | Leader `Blink/PULSE`、所有复用 `BlinkManager` 的 float/disabler 缓冲 |
| `FloatHoverOffset` | 有水平位移（≥0.02）时出现 `dy ∈ 0.001 ± 3e-5` 的精确上移，连续 **2** 次；跳过传送 | Leader `NoSlow / Float`（+0.001 悬空） |

### 为什么这些阈值不会误伤
- **`HeldSlotBurstCycle`**：原版一次按键只发一个 C09；玩家滚轮从 1 滚到 3 再滚回 1，需要 3 个包落在 200ms 内且首尾相同，正常手感做不到，且要求连续两次爆发（两次都在 200ms 内回原槽）。单独一次误触不会 flag。
- **`MovementBlinkPulse`**：真实网络抖动也会造成「停顿 + 成簇」，但**周期不固定**。判据的核心是 4 个连续周期的极差 ≤60ms，即抖动必须像定时器一样精确；GC、区块加载、服务器卡顿都只产生一次停顿，凑不出 4 个等周期。
- **`FloatHoverOffset`**：精确 +0.001 不是任何物理路径的结果（跳跃 0.42、重力 0.0784、碰撞吸附 0），也刻意避开了 1/4096≈0.000244 的旧协议量化格，因此不会与 ViaVersion 的精度截断混淆。要求玩家正在水平移动（≥0.02），站立不动的位置同步不会命中。

### 与既有检测的联动
- Leader `Blink` 缓存队列里同时压着 `C0F`，所以同一玩家通常会先触发 `TransactionBacklogBurst`（上一轮）再触发 `MovementBlinkPulse`；两条日志并存即可确认是「blink」而非「lag」。
- `Velocity / GrimReduce`（收到击退后 4 tick 内每 tick 补 `C02PacketUseEntity(ATTACK)` + `applyHitSlowDown`）已由上一轮的 `VelocityAttackAbuse` 覆盖，本轮未重复新增。
- `KeepSprint / Grim`（ground only + slow factor）由原生 `KeepSprint` + `KeepSprintB` 覆盖。
- `InvWalk` / `InvManager` 的库存时序由 `InventoryPacketDesync` + `MultiActions` 系列覆盖。

### VL 接入
`Hardened` 组追加 3 项（`5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步加入。复验：**37 个自研检测全部唯一命中一个组，0 重复、0 遗漏**（en + zh 各 37/37，`Hardened` 组 17 项）。

### 构建记录补记
17. 2026-12-12 新增 `HeldSlotBurstCycle` / `MovementBlinkPulse` / `FloatHoverOffset`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,134,674** 字节（md5 `0f362410549923c07539b7042d7c0f73`）；源码 **410** 个 java；jar 内无 `.bak`。
18. 逻辑自测（Python 复刻）：`MovementBlinkPulse` 在 20 TPS 正常包序 0 命中、随机抖动 0 命中、Blink PULSE（1000ms 周期、每轮 20 包）8 个周期内命中 1 次。

## 十三、BetterMyau 补充 / Yuri / Skyrim 专项（第七轮）

### 素材获取
| 来源 | 结果 |
|---|---|
| `BetterMyau-1.8.9-v1.18.2-src.zip`（蓝奏云 `b01i638myj`，密码 h25l） | **完整源码** 39 MB，`NoSlow` 有六个 Grim 专用模式、`XwVelocity` 有五个 Grim 专用模式，是本轮信息量最大的样本 |
| `unleg1t/Yuri`（饭桶大厅） | **完整源码** 542 MB / 2362 个源码文件，1.8.9 Optifine 客户端。README 自称 bypass Watchdog / Polar / Grim；实际代码不按反作弊命名，全部是行为型模式（Velocity 四模式、NoSlow 两模式、Flight 两模式、Speed 六模式、Stasis / Phase / Blink） |
| `JustSecret1337/Skyrim_alpha_b4-2-2-` | 反混淆源码 217 个 java。Vineflower 对 `AntiVelocity` 的 `UpdateEvent` 反编译失败，改用仓库自带 `libs/skyrim-classes.jar` + CFR 补全 |

### BetterMyau 的 NoSlow 模式矩阵（全部为真实可发包行为）
| 模式 | 发包序列 | 覆盖 |
|---|---|---|
| `GRIM` | 每 tick：`C09(slot%8+1)` → `C17("许锦良")` 自定义 payload → `C09(slot)`，再 `C08(use)` + `C08(held)` | **新增 `HeldSlotRoundTripCycle`** |
| `GRIM_NEW` | 每 tick：`C09(slot%8+1)` → `C09(slot%7+2)` → `C09(slot)` | 已有 `HeldSlotBurstCycle`（三包） |
| `GRIM_TICK` | `ticksExisted % 32 % 4 < 2` 时发 `C07 RELEASE_USE_ITEM`，全程不重新 use | **新增 `ReleaseUseFlood`** |
| `SWITCH_ITEM` | `C09((slot+1)%9)` → `C09(slot)` | **新增 `HeldSlotRoundTripCycle`** |
| `UPDATED_NCP` | 同上双包 + `C08(face=255)` | **新增 `HeldSlotRoundTripCycle`** |
| `GRIMAC_1_9` | 发一次 `C08(use)` 后不再发任何 use 包，靠本地状态维持格挡 | 原生 `UseItemFlood` + 预测引擎 use 补偿 |
| `BLOCKS_MC` | `C08(new BlockPos(x, y±255, z), face=0, stack, 0, randomCursorY, 0)` | 原生 `InvalidPlace` 系列（距离 255 格、face 越界） |
| `INVALID_C08` | `C08(BlockPos(-1,-1,-1), face=1, null)` | 原生 `BadPackets`（空手 + 非 255 face） |

`XwVelocity` 的 `GrimTest` / `GrimReduce` / `GrimCombat` 都是"击退期间补 ATTACK 并给 motion 乘系数"，由上一轮 `VelocityAttackAbuse` 覆盖；`GrimC03` 调 timer 并在空气块发 `C07 STOP_DESTROY_BLOCK`，由原生 `Timer` + `InvalidBreak` 覆盖；`Grim2FakeS08` 取消服务端位置同步，由预测引擎的 setback 覆盖。

### Yuri 的可检测点
| 模块 | 实现 | 覆盖 |
|---|---|---|
| `NoSlow / NCP` | 每 tick 在 `MotionEvent.PRE` 且 `isUsingItem()` 时发 `C07 RELEASE_USE_ITEM`（本地 use 状态不重置，所以每 tick 都发） | **新增 `ReleaseUseFlood`** |
| `NoSlow / Hypixel`（代码保留，默认注释） | 剑模式每 tick 发 `C09(slot%7 + rand(0,1) + 1)` → `C09(slot)`，且 `onSlowdown` 再来一对 | **新增 `HeldSlotRoundTripCycle`** |
| `Velocity / Intave Latest` | `hurtTime>0` 且冲刺时 `motionX/Z *= 0.6` + `setSprinting(false)` | 已有 `VelocityAttackAbuse` |
| `Velocity / Intave 13` | 地面 `motionX/Z *= 0.52`、空中 `*= 0.8` | 原生 `KnockbackHandler` |
| `Flight / NCP` | `motionY = 0`，每 tick 包内 Y 加 `±(1e-10 ~ 1e-5)` 随机值 | 原生 `Fly`/`Prediction`（悬空 + 零垂直速度）；`MicroYOffset` 兜住 `≤1e-5` 的部分 |
| `Flight / Motion` | `motionY = ±0.5`，`StrafeEvent.setSpeed(可调)` | 原生 `Fly` |
| `Stasis` | 45 tick 取消全部非 look 的 `C03`，第 46 tick 恢复 | 值低（视觉上是静止 AFK），未新增；若连续使用可被 `MovementBlinkPulse` 抓到 |
| `Phase / Normal` | 贴墙时每 tick `setPosition(posX - sin(yaw)*0.005, ...)`；墙内时发 `C04` 前推 1.5 格 | 原生 `Prediction`（碰撞内位移） |
| `AutoSwap / Server` | 服务端切槽到最佳工具，再切回 | 间隔通常 > 15ms，不触发双包检测；原生 `InventoryPacketDesync` 兜底 |

### Skyrim 的可检测点
`AntiVelocity / GrimAC`：收到自己的 `S12` 后置标记，下一 tick 把 `motionX/Z *= 0.07776`（正好是 `0.6^5`，即连续五次 0.6 削减）。这是纯本地削减，服务端看到的击退位移只有应有的 7.8%，由原生 `KnockbackHandler` 直接抓。
`Disabler`（2029 行）经 CFR 还原后只看到 `C09` / `C0F` / `S08` 的**记录**逻辑，没有发现新的可观测出站序列，且高度混淆，本轮不基于它新增检测。

### 新增 3 个检测（全部接入 VL）
| 检测 | 信号 | 针对 |
|---|---|---|
| `HeldSlotRoundTripCycle` | 两个 `HELD_ITEM_CHANGE` 间隔 ≤**15ms**，且第二个回到第一个之前的槽位；**3 秒**内累计 **3** 次 | BetterMyau `GRIM` / `SWITCH_ITEM` / `UPDATED_NCP`、Yuri `HypixelNoSlow`；与抓三包以上的 `HeldSlotBurstCycle` 互补 |
| `ReleaseUseFlood` | **1200ms** 窗口内 `RELEASE_USE_ITEM` ≥**8** 次，且 release 次数 > use 次数 ×**3** | BetterMyau `GRIM_TICK`、Yuri `NoSlow/NCP` |
| `SubPixelRotationNoise` | 连续 **12** 个带 rotation 的包，yaw 与 pitch **同时**变化且每次变化都 ≤**0.003°** | BetterMyau `Grim2FullRotationFix`（`xw-grim2-rotation-noise` 默认 0.001，双轴独立加噪） |

### 阈值依据
- **15ms 双包窗口**：原版一次按键只产生一个 `C09`；人手从按下一个数字键到按下另一个至少 40-60ms，滚轮一格也需 30ms 以上。15ms 留出了 TCP 合包与网络抖动的余量，又远低于人手极限。要求"回到起点槽"进一步排除真实的连续切槽。
- **release : use > 3**：原版每个 use 会话最多一个 release（松手时），连点格挡是 1:1，快速切弓箭是 1:1。只有客户端主动每 tick 补 release 才会出现 20:1 这类比例。要求同时 ≥8 次，避免一次受伤打断产生的孤立 release。
- **0.003° 双轴**：Grim2 默认噪声 0.001（±0.001），上限可调到 0.1。0.003 覆盖默认值并留 3 倍余量；人类鼠标一个 count 在 800DPI / 灵敏度 0.5 下约 0.15°，最高灵敏度也在 0.03° 以上，比 0.003 大一个数量级。要求两轴同时变化，是因为单轴 float 舍入（在 90° 附近约 7.6e-6）可能产生偶发微小 delta，两轴独立同时命中只能是注入。

### VL 接入
`Hardened` 组追加 3 项（`5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步加入。复验：**40 个自研检测全部唯一命中一个组，0 重复、0 遗漏**（en + zh 各 40/40，`Hardened` 组 20 项）。

### 构建记录补记
19. 2026-12-12 新增 `HeldSlotRoundTripCycle` / `ReleaseUseFlood` / `SubPixelRotationNoise`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,141,275** 字节（md5 `f22257dc6b056895108f2956c8212e0c`）；源码 **413** 个 java；jar 内无 `.bak`。

---

## 十四、Nucleus / OpenNilore / Sigma 专项（第八轮）

### 样本来源
- `nucleus.dpdns.org`：宣称 1.21.11 Fabric 客户端，卖点是“千赫兹求解器 + feed-forward tracking / tremor / flick / overshoot”，宣传语为“Aim that reads like a hand, not a snap”。
- `github.com/Pickbowen/OpenNilore`：NeoForge 1.21.11 客户端（`tech.nilore`），ASM 注入 + `Disabler` 模块，`RotationSmoother` / `RotationManager` / `Aura` 全源码可读。
- `github.com/HanKzS/Minecraft-Client-SRC`：1.8.9 全量反编译 + Sigma 模块（`AimAssist` / `Killaura` / `AntiVelocity`）。

### 结论：没有神经网络
所谓“神经网络机器学习模拟真人”只是包装。三方源码里没有任何模型、推理或训练代码，只有三样传统手艺：

1. **一阶低通（速度滤波）**：`vel += (target - vel) * resp; vel = clamp(vel, 0, dist)`，`RESP_UP=0.8 / RESP_DOWN=0.4`。
2. **乘性抖动**：`vel *= 1 + U(-1,1) * 0.2`（±20% 相对噪声）、`rotation += U(-0.5,0.5) * 0.002`。
3. **灵敏度量化**：`round(delta / step) * step`，`step = ((sens*0.6+0.2)^3) * 8 * 0.15`。

它防的是**人工审核**（录像里“像手”），不是数学检测。因此加固点不是“找模型痕迹”，而是**运动学不变量**——拟人会模仿“像人”，却漏掉人手真实存在的过冲、加性抖动和比值随机性。

### 三方共用的收敛律
| 客户端 | 代码 | 每步保留比例 |
|---|---|---|
| Sigma `smoothAim` | `yawFactor = targetYaw / 1.7` | 41.2% |
| Sigma `AAC` | `yawFactor = \|targetYaw\| / 4.7` | 78.7% |
| Nucleus `RotationSmoother` | `targetVel = max(maxVel, dist*0.5)` | 50%（远距段） |

即 `delta(n) = delta(0) * r^n`，`r` 恒定，且 **`vel >= 0` + `clamp(vel, 0, dist)` 使它在物理上不可能过冲**。

### 新增检测 1：`AimGeometricConvergence`
对收敛段做 `log|delta|` 对步序的线性回归，要求 `R² ≥ 0.985`、斜率 ∈ `[-1.0, -0.2]`、符号恒定、单调递减、末值 ≤ 首值 35%、首值 ≥ 0.35°、≥ 6 步、包间隔 ≤ 120ms。
乘性抖动只会让点散布在直线附近，不破坏 R²；人手的减速是指数状但**过冲会反号**（直接中断 run），且比值散布大。实测（每项 2000 次）：Sigma 两种模式 **100%** 命中，真人（ζ=0.55/0.7/0.9/1.0、极平滑、慢速悬停、静止抖动）与正常鼠标 **0%**。

### 新增检测 2：`AimSubMouseStep`
MC 把鼠标 count 转成 `step = s³ * 8 * 0.15`，最小 0.0096°（灵敏度 0），且 `mouseDelta` 是整数，**非零旋转 delta 不可能小于一个 count**。因此 `(0, 0.004)` 内的单轴 delta 只能由代码写入。连续 4 次即 flag。
直接命中 `Disabler` 的全部“藏静止轴”分支：
- `AimStep`：未动轴 `+1.0E-4`；
- `Equal Rotation`：双轴 `+0.001 / +0.0001`；
- `Duplicate Look`：yaw 重复时 `+ nextFloat(1e-4, 1e-3)`。

实测：Equal Rotation **100%**，正常鼠标 / 真人 **0%**。阈值 0.004 比一个 count（0.0096）低 58%，比 float 舍入（1e-6 级）高三个数量级。

### Nucleus 本体的覆盖边界（如实说明）
`RotationSmoother` 的大幅转向在 wire 上只有 **3–4 个包**（`dist*0.5` 收敛极快），且 ±20% 抖动让相邻比值在 `0.35 / 0.68 / 0.98` 间跳变，**天然破坏了“恒定比例”判据**——这正是它过审的设计目的。纯包统计下它与人类快速定位重叠，不再强行加检测（避免误判）。它的可抓路径是附加件：
| 路径 | 命中检测 |
|---|---|
| `Aura.jitter()` ±0.002 / ±0.001 双轴 | `SubPixelRotationNoise`（第七轮，双轴同时 ≤0.003×12 包） |
| `Disabler` AimStep / Equal Rotation / Duplicate Look | **`AimSubMouseStep`（本轮）** |
| `Disabler` Fast Switch（补发中间槽位） | `HeldSlotBurstCycle`（≥3 包） |
| `Disabler` BadPackets A/B/D/F/P/W/Y 系列 | 原生同名检测（它只是 cancel 掉重复包，不产生新序列） |

下一轮若要做“精确到达”判定，需要服务端已知目标坐标（`compensatedEntities` 算理想 yaw，比较最终 yaw 误差），而不是纯包统计。

### VL 接入
`Hardened` 组追加 `AimGeometricConvergence` / `AimSubMouseStep`（`5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步。复验：en / zh 各 **61** 个 check 配置项、**0 重复 0 遗漏**，`Hardened` 组 **22** 项。

### 构建记录
20. 2026-12-12 新增 `AimGeometricConvergence` / `AimSubMouseStep`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,147,790** 字节（md5 `904eed4f8cb7595407382d71f34592e5`）；源码 **415** 个 java。

---

## 十五、Ordinary 2.9（LiquidBounce Forge 1.8.9）专项（第九轮）

### 样本来源与链路
蓝奏云单文件分享 `wwt.lanzouj.com/iGg2d1oakbgd`（密码 84h6）→ `最强GRIM客户端.7z`（22.4 M）→ `Ordinary２－９ｃｒｋ.jar`（25,024,266 字节，4778 个条目，2024-02-09）。

链路本身值得记录：页面先是 `acw_sc__v2` 挑战（`arg1` 40 位 hex 按固定 permutation 重排后与固定 key 逐位 XOR）；过挑战后拿到 `apifile2.woozooo.com/ajaxfile.php` 的 `sign`；提交密码换到 `developer4.lanrar.com/file/?…`，该域**再**来一次 acw 挑战；二次页面是"验证并下载"（`down_r(1|2)` → `ajax.php`），桌面参数直接返回 `SignError`，最终用无头 Chromium 点 `down_r(2)` 拿到 `zip3.webgetstore.com` 的 CDN 直链。

### 身份与结构
`META-INF/MANIFEST.MF` 里 `FMLCorePlugin: net.ccbluex.liquidbounce.injection.forge.TransformerLoader`、`MixinConfigs: liquidbounce.forge.mixins.json`、`liquidbounce_at.cfg`，即 **LiquidBounce 的 1.8.9 Forge 分支改名版**。除 1315 个 `net/ccbluex` 类之外，另有作者自研的 `lose/` 包（`Velocity`、`NewVelocity`、`Disabler`、`AutoPlay`、`AutoLeos` 等）。

### 全部 Grim 相关模块（源码实测）
| 模块 | 手法 | 出站特征 |
|---|---|---|
| `GrimDisabler` / `Disabler2` | 死亡、`GuiDownloadTerrain`、`ticksExisted<10` 时**缓存全部 S 包**，状态恢复后一次性 `func_148833_a` 投递；`fixC0F` 把负 id 的 C0F 用 `pingPackets` 队列里的 id **逐个补发**，直到命中 | 旧事务在移动仍活跃时被回答 |
| `Velocity` / `NewVelocity` | 取消 S08（自身）/S0C，随后 `grimTCancel = cancelPacket` 个 tick 内**吞掉所有 S 包**进 `inBus`，计数归零后一次 flush | 击退期位置与无击退轨迹一致，随后突变 |
| `Disabler`（`HuaYuTing`） | `!isMoving()` 时取消**所有 `CPacketPlayer`（含 C00）**；`c0EMap` 缓存 C0F，开始移动时整批重放；`cancelNextC02` 吞攻击 | **静止期完全没有移动包，但动作包照发** |
| `Disabler`（`PingSpoof`） | C0F / C00 / C01 延迟 400–500 ms 后重发 | 事务 RTT 与 keep-alive RTT 背离 |
| `NoSlow`（`Grim`） | 手持非空时取消 `SPacketWindowItems(windowId=0)` | 背包与服务端不同步 |
| `NoSlow2`（`GrimAC`） | blink 期间缓存 C03/C07/C08/C02/C0A 后 flush | 静默后突发 |
| **`NoSlow2`（`InvalidC0F`）** | 每 tick 发 `CPacketConfirmTransaction(100, 100, true)` | **windowId=100 从未被打开过** |
| `SuperKnockback`（`Grim`） | 攻击时 `STOP_SPRINT → START_SPRINT → STOP_SPRINT → START_SPRINT` | 4 连 sprint 切换 |
| `Criticals`（`grim` / `C04-GrimAC`） | 同 tick 连发多个 `C03(x, y+0.2133…, z, false)`、`y+0.1755…` 后回真实位置 | 单 tick 多位置包 + 上升 V 形 |
| `NoLagBack`（`Grim`） | 爬梯且按住跳跃时 `setMotionY(0.11)` | 梯上恒定上升 |
| `KillAura` | `AutoBlock` 七种模式、`NoDuplicateAttack`、`SimulateCooldown` | C07/C08 与 C09 的时序组合 |

### 覆盖情况核对
逐条对照已有检测，**九成重合**：`TransactionBacklogBurst` 接管 post-flush 与 C0F 补发，`TransactionBypass` 接管伪造 id，`PingClockMismatch` 接管 ping spoof，`PacketBufferFlush` 接管 blink flush，`InventoryPacketDesync` 接管 S30 取消，`SprintToggleSpam` 接管 4 连 sprint，`FlyingPacketBurst` 接管 criticals 多包，`HeldSlotBurstCycle`/`ReleaseUseFlood`/`UseItemFlood`/`UseItemHandSwap`/`ItemUseDropCycle`/`ItemUseInventoryClick` 接管 AutoBlock 的各种 C07/C08/C09 组合。

剩下两个**真实盲区**，本轮补齐。

### 新增检测 1：`WindowConfirmationSpoof`
`InvalidC0F` 发的是 `CPacketConfirmTransaction(100, 100, true)`。`TransactionBypass` 看不见它，因为该检测为了避开插件事务，主动 `if (id > 0) return;`，而这里的 actionId 正是 100。

但 **windowId 是确定性的**：它只能是 0（玩家背包，也是 Grim 自己发 ping 事务用的 id）、服务端 `OPEN_WINDOW` 给出的唯一容器 id，或负数（1.8 的"无窗口"标记）。其余任何 id，原版客户端在结构上不可能发出。

判据：跟踪 `OPEN_WINDOW` / `CLOSE_WINDOW`，收到 C0F 时若 `windowId > 0` 且不等于当前容器、也不在关闭后 `grace-ms=750` 的宽限内，则计数；**同一个非法 id 在 `pair-ms=1000` 内连续出现 2 次**才 flag，避免容器快速切换时的 in-flight 包误判。

### 新增检测 2：`MovementSilenceWithActions`
`HuaYuTing` 在 `!isMoving()` 时取消**每一个** `CPacketPlayer` —— 包括纯 onGround 的 C00。原版客户端的移动包由 tick 循环发出，与输入无关：站着、骑乘、开容器、看菜单、创造飞行，每 tick 必有一包。所以"很久没有移动包，却有多个动作包到达"不是网络属性 —— TCP 无法在同一字节流里把先发的移动包扣下、把后发的动作包送达。

Genuine lag 也做不到：连接停顿时动作包与移动包**同时**延迟，二者到达间隔依旧很小。

判据：`silent-ms=800` 内没有任何 flying 包（含 C05 rotation，因此骑乘安全），此后在 `window-ms=2000` 内累计 `min-actions=4` 个动作包（C0A / C02 / C07 / C08 / C09 / C08-use / C0E）则 flag。进服 5 秒内与 `lastPacketWasTeleport` 后自动重置。

### 实测（Python 同构复刻，9 个场景全过）
| 场景 | 结果 |
|---|---|
| 正常静止 10 s，每 tick C00 + 每 500 ms 挥剑 | 0 |
| 真卡顿：C00 与动作同时延迟 900 ms | 0 |
| 正常连点：1 tick 内 5 个动作，C00 照发 | 0 |
| HuaYuTing 静默 + 6 动作 | **1** |
| 静默但仅 2 动作 / 静默 1 次后恢复 / 动作分散超 2 s 窗口 / 进服 5 s 内 | 0 |
| 正常容器确认（0 / 当前 id） | 0 |
| `InvalidC0F(100,100)` | **1** |
| 切换容器（in-flight 确认落在 grace 内） | 0 |
| 背包与负 id 确认 / 随机 id 交替不连击 | 0 |

### VL 接入
`Hardened` 组追加 `WindowConfirmationSpoof` / `MovementSilenceWithActions`（`5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步。复验：en / zh 各 **63** 个 check 配置项、**0 重复 0 遗漏**，`Hardened` 组 **24** 项。

### 构建记录
21. 2026-12-12 新增 `WindowConfirmationSpoof` / `MovementSilenceWithActions`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,152,247** 字节（md5 `6090d034b1c94efdcadc32a6ea8ae714`）。

---

## 十六、VL 分级头顶标记 + 阶梯封禁（第十一轮）

### 需求与语义
前三轮把各个客户端的 bypass 逐条堵死，剩下的问题是"封得不分级"：VL 涨到 100 和涨到 5 走的是同一条命令。本轮加的是**处罚展示层**，不再新增检测：

| 档位 | 触发 VL | 头顶显示 | 展示结束后处罚 |
|---|---|---|---|
| 中度 `moderate` | 40 | `疑似外挂 VL 42 \| 15s` | `tempban … 1h` |
| 重度 `heavy` | 90 | `外挂 VL 95 \| 10s` | `tempban … 1d` |
| 超级暴力 `extreme` | 200 | 不展示（`display-seconds: 0`） | `tempban … 30d` |

"结束后 ban"按字面实现为**倒计时**：名牌上直接显示剩余秒数，归零才发命令，中途管理员可以看清是谁、什么档位、还剩几秒。超级暴力按"直接"语义把 `display-seconds` 设为 0，命中即封。

### 实现
- 新类 `manager/SuspicionTierManager.java`（357 行），由 `PunishmentManager` 持有，每个 `GrimPlayer` 一个实例。
- 汇总 VL：`PunishmentManager#getTotalViolations()` 一次遍历所有 `PunishGroup` 的 `violations` map，按 check 去重（同一 check 被多个组匹配时取最大值），得到**当前仍处于 `remove-violations-after` 窗口内的总 VL**。
- 触发点：`handleViolation(check)` 末尾调用 `suspicion.onFlag()`，即每个 flag 都会结算一次，不依赖任何单个检测。
- 展示：`EntityType.ARMOR_STAND`，`marker + small + invisible + no-gravity + silent + non-persistent`，`addPassenger(player)` 骑在玩家头上；只有名牌可见，无碰撞箱、不掉落、不写入区块。若 `addPassenger` 被其他插件拒绝（例如玩家正在骑乘且被拦截），退化为独立悬浮实体，每 tick 用 `teleport(loc + 2.35)` 跟随。
- 倒计时：`FoliaScheduler.getEntityScheduler().runAtFixedRate(..., 20L, 20L)`，在实体所属线程每秒 tick 一次（非 Folia 自动落到主线程 `runTaskTimer`），文本用 `%seconds%` 渲染。
- 处罚：`FoliaScheduler.getGlobalRegionScheduler()` 里 `Bukkit.dispatchCommand(console, cmd)`，与项目原有 `[alert]` 命令走同一条路径；`dispatchCommand` 返回 `false` 时打印配置提示（默认命令是 Essentials / LiteBans / CMI 的 `/tempban`）。
- 清理：`PacketPlayerJoinQuit#onUserDisconnect` 调用 `getSuspicion().cleanup()`，退服即移除盔甲架并取消任务；tick 中检测 `!isOnline() || isDead()` 同样清理，避免死亡/换世界后名牌残留。

### 关键设计决策
| 问题 | 处理 | 原因 |
|---|---|---|
| VL 会随时间衰减，停手就能躲？ | 档位按**本次会话峰值 VL** 判定 | 否则挂 20 秒、停 5 分钟即可永远停在阈值下 |
| 同档持续 flag 会不会一直续命？ | 同档只刷新名牌文字，**不重置倒计时** | 否则持续作弊永远等不到封禁 |
| 展示期升档怎么办？ | 立即切到新档，倒计时按新档重算 | 中度展示期间冲进重度，应当按重度处罚 |
| 会不会误伤管理员？ | 权限 `grim.suspicion.bypass` 直接跳过整条链路 | 无需改配置即可豁免 |
| 服务器还在调参阶段？ | `test-mode: true` 时只打印"本应执行的命令" | 与既有 `[alert]` 测试模式语义一致 |
| Folia？ | 实体操作全部走 `EntityScheduler`，命令派发走 `GlobalRegionScheduler` | 避免跨 region 操作实体 |
| 名牌会不会被当实体攻击/推动？ | marker + invulnerable + collidable(false) + silent | 不可交互、不可见、无声音 |

### 配置（config.yml，en / zh 均已内置，其余语言走代码默认值）
```yaml
suspicion-tiers:
  enabled: true
  moderate: { enabled: true, vl: 40,  duration: "1h",  display-seconds: 15, label: "...", command: "tempban %player% %duration% [GrimAC] ..." }
  heavy:    { enabled: true, vl: 90,  duration: "1d",  display-seconds: 10, ... }
  extreme:  { enabled: true, vl: 200, duration: "30d", display-seconds: 0,  ... }
```
占位符：`%player%` `%vl%`（峰值）`%duration%` `%tier%` `%seconds%`（仅 label）。三档都可单独 `enabled: false`；`vl: 0` 等同于关闭该档。阈值由低到高排序，**允许自定义档位数量**（改成两档或四档都能正确排序与升级）。配置缓存 2 秒 TTL，`/grim reload` 会立即失效。

### 仿真（Python 同构复刻，14 项断言全过）
| 场景 | 期望 | 结果 |
|---|---|---|
| VL 一直 38（未到 40） | 无标签、无封禁 | PASS |
| VL=40 | 中度标签，15 s 后 1h | PASS |
| VL=40，5 s 时涨到 120 | 立刻升重度，第 15 s 封 1d | PASS |
| VL=210 | 0 s 立即 30d，无标签 | PASS |
| VL=40 后衰减到 5 | 仍按峰值封 1h | PASS |
| 40 之后每秒继续 flag | 倒计时不被重置，仍 15 s 封 | PASS |
| `grim.suspicion.bypass` | 完全不触发 | PASS |
| `test-mode` | 只打印不执行 | PASS |
| 总开关关闭 | 不触发 | PASS |
| 跨组重复计数 | 去重后总分正确（5+3+2=10） | PASS |

### 附：第十轮三项检测（补记）
上一轮交付的 `InvalidPlaceFace`（C08 faceId ∉ {0..5, 255}）、`DropItemFlood`（1 s 内 16 次 drop 或 60 ms 间隔连发 8 次）、`YawFullTurnOffset`（单包 \|Δyaw\| ≥ 600° 且贴合 n·360）已在 jar 内，VL 分别挂在 `BadPackets` 与 `Hardened` 组，此处补记以免文档断档。

### 构建记录
22. 2026-12-12 新增 `SuspicionTierManager` + 配置 `suspicion-tiers`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,167,964** 字节（md5 `309e12de93ad144482d18b1b886645ec`）；源码 **421** 个 java；`config/en.yml`、`config/zh.yml` YAML 解析通过，`suspicion-tiers` 三档键齐全。

---

## 十七、Skyrim alpha b4-2-2（Alien 四改 / Astra 再改）专项（第十二轮）

### 样本
- 源码：`github.com/JustSecret1337/Skyrim_alpha_b4-2-2-`（211 个 java + `libs/skyrim-classes.jar`，ZKM 混淆后由 CFR 还原，关键方法在 Vineflower 下反编译失败，改用 CFR 直接反编译 class 才拿到逻辑）。
- 蓝奏云单文件 `wwanm.lanzouq.com/iDQ8l4a31otc`（密码 aawa）为同一版本的发行 jar。
- 结构：Forge 1.8.9 + ViaVersion/ViaBackwards/ViaRewind（`cc.foodbyte` 为 Via 移植）；客户端本体 `cc.paimon.skyrim`，模块 21 个：`Disabler` `Blink` `Stuck` `NoSlow` `AntiVelocity` `Critical` `Scaffold` `KillAura` `ThrowableAura` `Speed` `Timer` `InvMove` `ChestStealer` `InvManager` 等。

### 与已有检测的重合度（实测）
| 模块 | 手法 | 归属 |
|---|---|---|
| `NoSlow` | C09 切到 `slot%8+1` 再切回、C07 RELEASE、C08 空手重放 | `HeldSlotRoundTripCycle` / `ReleaseUseFlood` / `UseItemFlood` / `UseItemHandSwap` |
| `Critical` | 改写 C03 的 Y 做假暴击 | `FlyingPacketBurst` / `MicroYOffset` / `Simulation` |
| `AntiVelocity`（GrimAC 模式） | `hurtTime==6` 时 `motion *= 0.07776`（保留 7.8% 击退以躲"完全不动"判定） | `Knockback` / `VelocityAttackAbuse` |
| `Scaffold` | `RotationManager` + `PlaceRotation` 强制朝向放置 | `RotationPlace` / `DuplicateRotPlace` / `InvalidPlaceFace` |
| `Blink` | 入站 S 包队列 + `C0F(-114,-514,false)` 假确认 | `PacketBufferFlush` / `TransactionBacklogBurst` / `BadPacketsS`（accepted=false 直接 flag） |
| `Disabler` | C0F 用队列里的旧 id 回放、重复 C09 直接取消 | `TransactionBacklogBurst` / `TransactionOrder` / `HeldSlotBurstCycle` |

`Stuck` 是本轮唯一两个**没有归属**的行为，因此只补这两处，不重复造轮子。

### 新增检测 1：`PositionSpike`
`Stuck` 激活时先发一个 `C04PacketPlayerPosition(x + 10000, y, z, onGround)`，随后把**所有** C03 取消（`packetEvent.a(true)`），于是服务端停在万格之外、客户端仍在原地继续游戏。

判据：单个 flying 包的水平位移 ≥ `min-blocks`（默认 **1000** 格）即 flag 并 setback。原版单 tick 上限是创造飞行约 10 格、鞘翅约 30 格；服务器传送（`/tp`、传送门、载具传送）由 `lastPacketWasTeleport` 跳过，进服 5 秒内不判。之所以不用 `PhaseTeleportPair`：那条检测要求"跳出去再跳回原位"，而 `Stuck` 取消后续 C03，永远不会跳回，正好漏掉。

### 新增检测 2：`TransactionStarve`
`Disabler` 在 netty 层丢弃入站 S32（`channelRead0` 里返回 true 就不投递），`Stuck` 则把出站 C0F 全部取消并塞进 `w` 队列。表现是：**移动包每 tick 照发，事务确认一个都没有**。

判据基于 TCP 的不可分割性：1.8 客户端的 C03 与 C0F 由同一个主线程 tick 循环产出、走在同一条有序字节流里。若某个由 Grim 下发的事务（`transactionsSent` 队首）超过 `min-age-ms`（默认 **800 ms**）仍未确认，且其后又到达了 `min-moves`（默认 **12**）个移动包，那么"只丢确认、不丢移动"不可能由网络造成，只能是人为压制。

高延迟安全：只要回执到达一次，队首 id 变化 / 队列清空就会让计数归零；400 ms 延迟的玩家在仿真中为 0。真卡顿时移动包同时停止，计数同样不会累积。

### 仿真（Python 同构复刻，14 项断言全过）
| 场景 | 期望 | 结果 |
|---|---|---|
| 正常疾跑 / 创造飞行 10 格/tick / 鞘翅 30 格/tick | 0 | PASS |
| 服务器传送 5000 格（`lastPacketWasTeleport`） | 0 | PASS |
| 进服 5 s 内大跳 | 0 | PASS |
| `Stuck` `C04 x+10000` | **1** | PASS |
| 900 格（低于阈值 1000） | 0 | PASS |
| 原版 50 ms 回执 | 0 | PASS |
| 400 ms 高延迟玩家 | 0 | PASS |
| `Stuck`/`Disabler` 取消 C0F（移动照发） | **≥1** | PASS |
| 1 s 后才回执（仍会回执） | 0 | PASS |
| 真卡顿（移动同时停止） | 0 | PASS |
| 进服 5 s 内不回执 | 0 | PASS |
| 没有未确认事务 | 0 | PASS |

### VL 接入
`Hardened` 组追加 `PositionSpike` / `TransactionStarve`（`5:5 alert / 15:15 webhook / 15:15 proxy`），`PunishmentManager.HARDENED_CHECKS` 同步。复验：en / zh 各 **68** 个 check 配置项、**0 重复 0 遗漏**，`Hardened` 组 **29** 项。两项检测同时进入上一轮的 VL 分级体系：`PositionSpike` 单次即 +1，`TransactionStarve` 每轮打击 +1。

### 构建记录
23. 2026-12-13 新增 `PositionSpike` / `TransactionStarve`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,172,878** 字节（md5 `910e0eec84a257cc9cdea0db9934c3a9`）；源码 **423** 个 java；`config/*.yml` 与 `punishments/*.yml` YAML 解析通过。

---

## 十八、Astra Daily 1.21.1 真实发行版专项（第十三轮）

### 样本与关键更正
蓝奏云 `wwanm.lanzouq.com/iDQ8l4a31otc`（密码 `aawa`）下载到的真实文件名是 **`AstraDaily-1.0.0-mc1.21.1-obf.jar`**——这是 `dev.Astra` 包的 **Fabric 1.21.1** 客户端，与第十七章分析的 GitHub 仓库 Skyrim（Forge 1.8.9 + ViaVersion）**不是同一个目标**。因此第十七章的 `PositionSpike` / `TransactionStarve` 依赖 1.8 的 C0F 事务机制，对 1.21.1 无效，本轮针对真实发行版单独加固。

### 反混淆
客户端 README 宣称"核心方法转译成 x86 机器码存在 native 库、字符串 AES-256 加密、控制流不透明谓词，继续逆向只会浪费时间"。实测：
- **核心方法确实是 native**（`Velocity.applyScale`、`Criticals.doCrit`、`NoSlow.getMovementMultiplier`、`AntiPhase.targetFacing` 等都是 `native`），静态看不到实现。
- 但**字符串加密是纯本地算法**：`com.kbox.runtime.KBoxRuntime.d/e/f/g/h/a` 六个方法，key 就是 byte 数组前 4 字节（AES 分支的 key 由该 int 经 SHA-256 派生，IV 也在数组里），没有任何硬件绑定或外部密钥。用 Python 复刻（注意 Java int 移位量 mod 32，`shift=0` 时 `key<<32==key<<0` 导致 XOR 为 0，这正是首字符偏差的根因）后批量还原 **3244 处**加密串。

### 还原出的 Grim 对抗手法
| 模块 | 还原出的模式/配置名 | 手法 | 现有检测是否覆盖 |
|---|---|---|---|
| `Velocity` | `Plain`/`Grim`/`GrimV3`/`Wall`、`LagPause`、`IgnorePearlLag`、`PhaseTime`、`CancelAll`、`NoEntityPush/NoBlockPush/NoFishBob` | native 缩放或取消击退事件；Grim 模式取消后主动发位置同步包 | `KnockbackHandler`（看 offset）覆盖位移，但不看同步包结构 |
| `NoSlow` | `SoulSand`/`Sneak`/`Climb`/`Gui`、`AllowSneak`、`GrimV3` | native 改移动乘数 | `NoSlow` 类覆盖 |
| `Criticals` | `Mini`/`MotionY`/`Flight`/`Freeze`/`SetNoGround`/`HeadBlock` | native 改移动包 Y 做假暴击 | `MicroYOffset`/`FlyingPacketBurst` 覆盖 |
| `AntiPhase` | `Scaffolding`/`Rotate`/`InventorySwap`/`Forecast`/`CollideSkip` | packet-place + 预测朝向切装 | `HeldSlotRoundTripCycle` 覆盖切槽循环 |

真正没有归属的是 `Velocity.å()` / `AntiPhase.à()` **从 native 注入的"当前位置"同步包**：用 `PlayerPositionAndRotationC2SPacket(getX,getY,getZ,yaw,pitch,onGround)` 构造，坐标相对上一包 Δ≈0；`Velocity.å()` 随后还对脚下方块发 `START_DIGGING`（`class_2846(Action.START_DESTROY_BLOCK, blockPos.down(), facing, hand)`）。

### 新增检测 1：`KnockbackSyncSpoof`（velocity）
`Velocity` 的 `Grim`/`GrimV3` 模式在击退事件里 `cancelled()`，服务端仍发了 `ENTITY_VELOCITY`（`KnockbackHandler` 建立了 bread），但客户端为防位置预测漂移会注入"零位移完整位置包 + 立刻挖脚下方块"。判据：在击退窗口内（`firstBreadKB != null || likelyKB != null || wouldFlag()`）出现 Δ² ≤ `zero-distance-sq`（默认 **1e-4**）的完整位置包，且 `sync-window-ms`（默认 **120 ms**）内出现脚下方块（距离² ≤ `foot-block-max-sq=4.0`）的 `START_DIGGING` 包，即 flag 并 setback。原版玩家被击退时不会在原地瞬间挖脚下方块，也不会重发零位移带坐标包。与 `KnockbackHandler` 互补：后者看 offset，本检测看注入包结构。

### 新增检测 2：`ZeroDistancePositionSync`（badpackets）
`AntiPhase` / `Velocity` 反复注入坐标完全不变的完整位置包（`PLAYER_POSITION` / `PLAYER_POSITION_AND_ROTATION`）。原版静止时只发 flying/look 包，不会连发带坐标却零位移的包。`window-ms`（默认 **1000 ms**）内累计 `min-syncs`（默认 **4**）次 Δ² ≤ `zero-distance-sq` 即 flag。`FlyingPacketBurst` 只统计包数量不看坐标，本检测互补。排除服务器传送、setback 响应、1.17 合法重复包、骑乘。

### 仿真（Python 同构复刻，15 项断言全过）
| 场景 | 期望 | 结果 |
|---|---|---|
| Astra 击退同步注入（零位移 + 脚下方块） | 1 | PASS |
| 原版击退有位移 + 挖方块 | 0 | PASS |
| 非 START_DIGGING / 远处挖方块 / 超 120ms 窗口 | 0 | PASS |
| 非击退窗口 / 传送后零位移 | 0 | PASS |
| Astra 连续注入零位移包 / 跨窗口累计 | ≥1 | PASS |
| 正常移动 / 静止 flying / 传送重复 / 骑乘重复 / 仅 3 次未达阈值 | 0 | PASS |

### VL 接入
`Hardened` 组追加 `KnockbackSyncSpoof` / `ZeroDistancePositionSync`（5:5 alert / 15:15 webhook / 15:15 proxy），`PunishmentManager.HARDENED_CHECKS` 同步。复验：en / zh 各 **70** 个 check 配置项、**0 重复 0 遗漏**，`Hardened` 组 **31** 项。两项检测同时进入 VL 分级体系，可推动中度/重度/超级暴力三档的头顶标记与阶梯封禁。

### 构建记录
24. 2026-12-13 新增 `KnockbackSyncSpoof` / `ZeroDistancePositionSync`，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；jar **9,179,279** 字节（md5 `ea7643e9c11ba45a07bd928ff692370f`）；源码 **425** 个 java；`config/*.yml` 与 `punishments/*.yml` YAML 解析通过。

---

## 十九、SafeDog 式客户端审查 + 统一 Scaffold 检测（第十四轮）

### 需求
1. 做一套类似 **KK Craft "SafeDog"** 的服务端客户端审查：**直接从握手阶段读取客户端品牌与 Forge 模组列表**做指纹比对，而不是靠行为统计去猜。
2. 审查命中接入已有的 VL 分级体系，可推动中度(1h) / 重度(1d) / 超级暴力(30d) 三档阶梯封禁。
3. 补做此前中断的 "所有客户端 Scaffold 统一检测"。

### 关键认知
服务端反作弊只能看到客户端发来的包；视觉类作弊（X-Ray / ESP）无从判断，但**客户端身份无法隐藏**：
- Forge / 部分 Fabric 客户端在握手时通过插件消息上报 `minecraft:brand`（旧版 `MC|Brand`）以及完整模组列表（`FML|HS` / `fml:handshake`，discriminator 2）。
- 外挂客户端要完成原版握手就必须上报这些字段，否则直接连不上服务器 —— 这是比行为 VL 更硬的直接证据。
- KK Craft 之所以能"直接检测到模组"，原理就是把这份列表和已知外挂 modid 做比对，本轮把同样的能力内建进 Grim。

### 新增检测 1：`ModListAudit`（misc，客户端审查）
- 监听 Play 与 Configuration 两个阶段的 `PLUGIN_MESSAGE`，覆盖 1.13+ 与 1.8 握手。
- Forge 模组列表的字节格式跨版本不同（1.7–1.12 为 UTF-16 short 前缀，1.13+ 为 varint 前缀 UTF-8），因此不硬编码布局，而是**从原始 payload 抽取所有可打印 ASCII 串**再与黑名单子串匹配 —— 版本无关，仍精确命中 modid 与版本串。
- 三路比对：`brand`、`modlist`、以及外挂自开的自定义 `channel`（`ModListAudit.audit-channels`，默认 true；合法握手频道白名单排除）。
- 每个指纹本次会话只上报一次，避免重发刷屏。
- **VL 接入方式**：命中后发一次带证据的 alert，再通过新增的 `SuspicionTierManager.addBonusVl(vl-per-hit)` 一次性注入 VL。之所以不用连续 `flag()`，是因为 `PunishmentManager.handleViolation` 以当前毫秒为 Map key，同一 tick 内的连续 flag 会被合并成 1 票 —— 审查证据必须走独立的加分通道。默认 `vl-per-hit=12`，命中 2 处（brand+模组名）即达 24，继续累积即可推进中度乃至更高档。

### 新增检测 2：`ScaffoldPathLock`（scaffolding，统一搭桥）
此前逆向的 B5 / Skyrim(Alien) / Kevin / Telly / TenSine 的 Scaffold 各不相同（点击延迟随机化、方向旋转 45°、silent rotation 等），躲得过节奏与旋转类检测，但**躲不过搭桥几何**。判据（全部满足才 flag）：
1. 连续快速放置（间隔 ≤ `max-interval-ms=140`）形成不中断的运行段；
2. 高度锁定：放置点 Y 的方差 ≤ `max-height-variance=0.35`（同一层或固定台阶）；
3. 等步长：相邻放置的水平步长在 `min-step=0.7`~`max-step=1.5` 且变异系数 ≤ `max-step-variation=0.12`；
4. 共线：连续方向向量的二维叉积 ≤ `max-cross-product=0.35`（直线，非游走式建筑）；
5. 玩家沿线跟随：玩家水平位置距最新放置点 ≤ `max-follow-distance=1.8`。
需连续 `required-runs=2` 段成立才 flag 并 setback。随机延迟与 45° 整体旋转都不改变上述不变量，因此一次覆盖全部上述客户端；人工慢放、高度跳变、非共线游走均不误报。

### 仿真（Python 同构复刻，8 项断言全过）
| 场景 | 期望 | 结果 |
|---|---|---|
| 原版 / OptiFine / JEI 模组列表 | 不命中 | PASS |
| Skyrim + Alien 模组列表 | 命中 skyrim | PASS |
| `Fabric (meteor)` 品牌 | 命中 meteor | PASS |
| 直线等步长搭桥（B5/Skyrim） | ≥1 flag | PASS |
| 45° 旋转搭桥（随机化后） | ≥1 flag | PASS |
| 高度漂移 / 非共线人工建筑 | 0 | PASS |
| 人工慢速放置（400ms 间隔） | 0 | PASS |
| 高度跳变人工建筑 | 0 | PASS |

### 配置与接入
- `config/en.yml`、`config/zh.yml` 新增 `ModListAudit`（`banned-mods` 33 项 / `banned-brands` 19 项 / `vl-per-hit` 等）与 `ScaffoldPathLock` 两段；两份 YAML 解析通过。
- `punishments/en.yml`、`zh.yml` 的 `Hardened` 组追加两项；`PunishmentManager.HARDENED_CHECKS` 同步（现 33 项）。
- `CheckManager`：`ModListAudit` 注册进 `packetCheck`、`ScaffoldPathLock` 注册进 `blockPlaceCheck`。
- `SuspicionTierManager` 新增 `bonusVl` 字段与 `addBonusVl(int)` 方法，`onFlag()` 总分改为 `getTotalViolations() + bonusVl`。

### 构建记录
25. 2026-12-13 新增 `ModListAudit` / `ScaffoldPathLock` + 分级加分通道，`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**（9s，仅既有 Unsafe/deprecation 警告）；仿真 `sim_modlist_scaffold.py` 8 项断言全过；新 jar **9,189,229** 字节。

---

## 二十、1.8.9 Forge 客户端新批次专项（第十四轮 · 续）

### 样本（蓝奏云 `b01i63afhc` / `f6vn`，文件夹 10 项，成功下载 8 项）
| 文件 | 性质 | 内核 / 关键模块 |
|---|---|---|
| **Xylitol-OpenSource-master.zip** | 完整 Java 源码 | `shop.xiaoda`，含 `GrimVelocity` / `GrimAC` / `Disabler` / `OldScaffold` / `Fly/GrimGhostBlock` / `NoWeb/Grim` |
| **opel-1.10.5-src.zip** | 完整 Java 源码（CFR 还原） | `opel.module.modules`，Velocity 有 Vanilla~Polar 10 模式含 `Grim`/`Grim_2`，Disabler 有 `grimInventoryMove` |
| **Opal-v2-main.zip** | 完整 Java 源码 | `wtf.opal`，Fabric 现代版，`WatchdogDisabler` / `WatchdogScaffold` / `WatchdogTellyBlink`（针对 Watchdog，非 Grim） |
| **Teto-b8-NoObf.jar** | 未混淆 class | `wtf.oraculus.client`，Backtrack / FakeLag / AutoClicker 等 |
| **NewMoonLight.zip / EdMoonlight NextGen b261212.jar** | MoonLight 家族新版 | 已在此前章节覆盖 |
| **NekoBounce-5.8 / Evolution-100126** | 1.8.9 Forge 成品 | 混淆 jar，手法与上述同源 |

> 另 2 项（lizz-Public8.0、Remix1.7.2）直链签名反复 `SignError`，本轮未取到，不影响结论。

### 逐手法覆盖核对（关键：只新增真正缺口的检测）
| 客户端手法 | 服务端可见签名 | 现有检测 | 结论 |
|---|---|---|---|
| Xylitol `GrimVelocity` 2.4.40/43：取消击退后发 C0F + flying + 挖脚上方块 | 击退窗口零位移完整位置包 + 挖脚下方块 | `KnockbackSyncSpoof` | 已覆盖 |
| Xylitol `GrimVelocity` 2.3.45：每个动作包补发 C0F、缓存入站包 | 事务包 age / backlog | `TransactionBacklogBurst` / `TransactionBypass` | 已覆盖 |
| Xylitol `Disabler` `fakePing`：keepalive 延迟 200s~2.7h 重发 | 单侧时钟异常 | `PingClockMismatch`（>3s 跳过）+ 服务器 timeout | 实际无效/不新增 |
| Xylitol `Disabler` `OldGrimPost`：动作包后补 C0F | 事务 age | `TransactionBacklogBurst` | 已覆盖 |
| Xylitol `Disabler` `badPacketsA`：取消重复 C09 切槽 | 切槽循环 | `HeldSlotBurstCycle` / `HeldSlotRoundTripCycle` | 已覆盖 |
| Xylitol `NoWeb/Grim`：对 5 格内每个 web 发 ABORT→STOP 挖掘包 | 瞬时挖掘序列 | `NoWebSequenceAbuse` | 基本覆盖 |
| opel `Disabler.grimInventoryMove`：开背包取消带坐标 C03 | 静止但背包操作 | 行为层预测 | 不新增（低可观测） |
| opel Velocity `Grim`/`Grim_2`：延迟应用击退 motion | 击退 offset | `KnockbackHandler` | 已覆盖 |
| **Xylitol `Fly/GrimGhostBlock`：C06 三连 A(x,y,z)→(x,y−0.1,z)→A，旋转完全相同** | 三个完整 PosLook 包 Y 精确 −0.1 回弹 | `ZeroDistancePositionSync` 只抓零位移，δ=0.1 落空 | **新增 `GhostBlockYoyo`** |

### 新增检测：`GhostBlockYoyo`（badpackets）
Xylitol 的 `GrimGhostBlock` 在假装落地的那一 tick 连发三个**完整** `PLAYER_POSITION_AND_ROTATION` 包：第一与第三个坐标、朝向完全相同，中间的仅 Y 减 **0.1**（源码里 `posY - 0.1` 硬编码）。这 0.1 的短暂下沉让服务端误以为碰到方块（接地/清除掉落高度），玩家实际仍悬空。原版客户端一次爆发内绝不会发出仅差 0.1  Y 回弹、旋转逐字节相同的三个 PosLook 包——这是确定性机器签名。判据：`min-dip=0.05`/`max-dip=0.15`、x/z 与 yaw/pitch 容差 `0.01`、`max-window-ms=300`，严格 A→A−δ→A 三段状态机；排除传送、setback、1.17 重复包、骑乘。

### 仿真（Python 同构复刻，6 项断言全过）
Xylitol 三连包命中；正常水平移动 / 原地跳跃 / 下沉 0.5 格 / 转头 / 传送 均不误报。

### 接入与构建
`CheckManager.packetCheck` 注册，`PunishmentManager.HARDENED_CHECKS` + en/zh `config`/`punishments` 同步。`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；新 jar **9,192,771** 字节（md5 `42bcea2810174f3beab8fbaec7f06f9c`），`unzip -t` 无错误。

---

## 二十一、Vape v4.21 源码逆向专项（第十五轮）

### 源码来源
GitHub 公开泄露的恢复源码 `0n4u/vape-v4.21-unlocker`（基于 `RSSeeker/Vape-v4.21` / `OpenVapeCN/OpenVape` 的 Java 层重建，2997 个 java 文件，完整可读）。其余几个镜像（Vape-V4 破解版、Vape-Lite）只有 jar/dump 或已被 DMCA，无Java源码价值。

### 覆盖度核对结论（诚实结论：绝大多数已覆盖）
逐模块对照现有 160 项检测，Vape 的手法几乎全部命中已有规则，**未堆砌重复规则**：

| Vape 模块 | 手法 | 现有检测 |
|---|---|---|
| `Velocity` | 篡改服务端→客户端击退包 | `VelocityAttackAbuse`/`KnockbackHandler`（行为层） |
| `Scaffold`/`TellyBridgeScaffoldMode` | 搭桥路径几何 | `ScaffoldPathLock`/`BridgeCadence`/`TellyRotationPhase` |
| `Blink`/`FakeLag` | `PacketDispatchGuard` 憋包延迟 | `MovementBlinkPulse`/`PacketBufferFlush`/`TransactionBacklogBurst` |
| `NoFall`(AntiCheat) | 空中发 `C03(true)` 伪落地 | `NoFall`/`GroundSpoof` |
| `Reach` | 距离放宽/misplace | `Reach`/`PositionPlace` |
| `SilentAura` | 静默攻击+旋转 | `AimProcessor`/`AimSnapTracking`/`SilentRotationSpoof` |
| `AntiFML` | 取消 FML 握手包 | `ModListAudit`（brand 指纹） |
| `AdaptiveRotationController` | 双正弦抖动 | 仅作用于**渲染层**，服务端不可见，不加检测 |
| `AutoClickerTimingState` | 正态抖动+漂移+疲劳 | 拟人化，间隔本身不可确定性抓 |

其中 `AdaptiveRotationController` 的 `sin(phase)*amp + sin(phase*2.7+1.3)*amp*0.3` 只写回 `getRenderedYaw/getRenderedPitch`（本地渲染），不进发包旋转——服务端看不到，故**明确放弃**此项以免误报。

### 新增检测：`AttackIntervalLock`（badpackets）
从 Vape `RandomClickDelayValue.calculateNextDelayMillis()` 提取到真正的服务端可见确定性签名：burst 阶段把 `currentDelayMillis` 锁定为 **`1000/selectedCps` 的 Java 整数除值**（如 1000/13=76、1000/10=100），在一次 burst（1~15 次点击）内**零抖动、完全重复**。服务端看到的是连续挥臂包（`ANIMATION`）的到达间隔全部落在同一个 `1000/n` 整数毫秒值上。人类点击即使 CPS 稳定也有 ±20ms 运动噪声，物理连点器亦有抖动，不可能连续 6 次落在同一整数值。判据：`required-run=6`、`min-cps=4`/`max-cps=20`、`tolerance-ms=1`（容忍网络抖动下 76→77）。排除传送、CPS 越界、非 `1000/n` 值；间隔变化即重置 run 并 `reward()`。

> 注意：`AutoClickerTimingState`（新预设）带 `nextInt(35)` 微抖动，走的是另一条更难抓的路径；本检测针对默认/legacy 与 SilentAura 使用的 `RandomClickDelayValue` 路径——即实际分发的 ghost client 默认配置。

### 仿真（Python 同构复刻，11 项断言全过）
Vape 13/10/20/12cps burst 全部命中；人类抖动、稳定 3ms 波动、慢速点击、非除数重复值、run 数不足、被抖动打断 均不误报。

### 接入与构建
`CheckManager.packetCheck` 注册，`PunishmentManager.HARDENED_CHECKS` + en/zh `config`/`punishments` 同步。`./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；新 jar **9,195,461** 字节（md5 `c415fc3ac33e879e69aadec90a823a97`），`unzip -t` 无错误，源码 **429** 个 java。

> 诚实边界：Vape 是 ghost client，设计目标就是"看起来像人"。它的多数绕过要么服务端不可见（改入站击退包、渲染抖动），要么已被行为层覆盖。本轮只新增 1 项真正站得住脚的确定性检测，没有为凑数而制造误报规则。

---

## 二十二、Opai / Opal 1.8 安卓整合客户端分析（第十六轮）

### 样本来源
- 蓝奏云单文件 `Opai.zip`（27,748,256 字节），内含 `Opai.jar`（29.8MB）+ `Opai.json`。
- `tensine.duziemd.cn/client` 源站当前返回 Cloudflare 522（源站超时），暂时不可用；以蓝奏云样本为准。

### 架构解剖
- `Opai.json` 是标准 **Minecraft 1.8** 版本启动配置（`mainClass: net.minecraft.client.main.Main`，assets `1.8`，libraries 含 netty/oshi）。即这是一个**完整 1.8 整合客户端**，不是 Forge mod——它直接替换 MC 主类，专为安卓 PojavLauncher 一类启动器设计。
- `Opai.jar` 结构：`today/opai/`（140 类，公开 **OpenAPI**，供扩展调用，含 `ModuleScaffold/ModuleKillAura/ModuleDisabler/ModuleAntiCheat` 等接口）+ **`MatrixShield/`（3938 个混淆类，客户端主体 = `wtf.opal` 内核）** + `com/viaversion/`（3105 类，跨版本协议，能连 1.21 服）+ `net/minecraft/client/main/Main.class`（被替换的主类）。`MANIFEST` 的 `Main-Class: wtf.opal.Main`。
- 判断：**Opai = Opal 客户端的 1.8 整合版**（同一 `wtf.opal` 内核、同一套模块；之前第十六轮已逆向 `newbatch/opal` 的 1.21 源码）。

### 反逆向手法
混淆类用**控制流平坦化 + 字符串运行时解密**（静态 `grep "Grim"/"Watchdog"` 全部为 0，字符串在运行时才解出）+ **JNIC native（DLL）**，核心 Disabler 逻辑部分落在外置 DLL。因此对 1.8 混淆体做完整语义还原性价比低——改从**同内核 1.21 源码**取手法（产品同源，逻辑一致）。

### 模块手法对照（基于同内核 Opal 1.21 源码）
| Opal 模块 | 手法 | 现有检测 | 覆盖 |
|---|---|---|---|
| `ScaffoldModule`(Vanilla/Watchdog) | 标准 raycast 放置 + `InstantRotationModel`/`HypixelRotationModel`，backward `cameraYaw + 44°·sign` | `ScaffoldPathLock` / `TellyRotationPhase` / `BridgeCadence` | ✅ |
| `NormalVelocity` | `InboundNetworkBlockage` 拦截入站击退包，delayUntilGround | `VelocityAttackAbuse` / `KnockbackSyncSpoof`（行为层） | ✅ |
| `DisablerModule` | **仅 Watchdog / CubeCraft 两模式，无 Grim**；CubeCraft 拦 KeepAlive/Ping + 憋预移动包 | `TransactionStarve` / `PingClockMismatch` / `PacketBufferFlush` | ✅ |
| `KillAuraModule` | 目标选择 + silent/instant 旋转 | `AimProcessor` / `SilentRotationSpoof` / `AimSnapTracking` | ✅ |
| `BlinkModule` | 憋包 | `MovementBlinkPulse` / `PacketBufferFlush` | ✅ |
| `NoSlow`(Vanilla/Watchdog) | 用物品/格挡保持全速 | `NoSlow` | ✅ |

**结论：Opai/Opal 没有针对 Grim 的专属 bypass 模块（Disabler 只面向 Hypixel Watchdog 与 CubeCraft），其通用模块手法已被现有检测覆盖，本轮不新增行为检测（避免误报）。**

### 本轮两项加固
1. **Opai 指纹入库**：`ModListAudit` 的 `banned-mods` 增加 `opai / opalclient / opal-client / wtf.opal`，`banned-brands` 增加 `opai / opal`（en/zh config 与 Java DEFAULT 同步）。Forge 版 Opal 或自定义 brand 会被 SafeDog 式审查直接命中。
2. **修复一处致命误报**：审查 `ModListAudit` 时发现 `DEFAULT_BRANDS` 里混入了 `"forge"`——而任何原版 Forge 客户端的品牌就是 `fml,forge`，`contains("forge")` 会把**所有正常 Forge 玩家**判为外挂。已从 DEFAULT 与 en/zh config 中移除 `forge`（config 原本就未含，移除的是 DEFAULT 兜底）。这是本轮顺带发现的真实 bug，比任何新增检测都重要。

### 验证与构建
- 仿真 `sim_modlist_fp.py` 13 项全过：`fml,forge`/`vanilla`/`fabric`/`lunarclient`/`optifine` 均不误报；`Opai`/`wtf.opal`/`opalclient`/`wurst`/`meteor`/`skyrim`/`vape` 全部命中。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；jar 完整性 `unzip -t` 无错误；新 jar **9,195,561** 字节（md5 `7780a98d49204cba35400630d7ab843b`），config 含 opai、无 forge，`AttackIntervalLock` 等既有检测完好。

> 诚实边界：Opai 的 1.8 整合版替换了 MC 主类、伪装成原版、不走 Forge modlist，因此 ModListAudit（品牌/模组审查）对它**抓不到**，只能依赖行为层——而行为层已覆盖。若要对这类"整包替换"客户端做静态审查，只能靠客户端侧审查 Mod（命中进程/文件特征），那是另一条技术路线。

---

## 二十三、"抑制 TeleportConfirm" desync 专项（第十七轮）

### 样本来源
- **TESTR**（`test7032/TESTR`，GPLv3）：仓库里只有一个 `noslow` 源码文件，是 Alan/LiquidBounce 系的 `Grim2374NoSlow`，对应视频「Grim 1tick blink full noslow for sword」。核心是 Blink 队列 + Timer Burst（8 tick @ 最高 1.5x）+ C09/C08/C07/C0F 组合。
- **EdGrim**（`jiuxian1337/EdGrim`）：实际是 **WatchNeko**，一个基于 Grim 修改的开源反作弊（707 个 Java 文件）。它**没有**传送超时检测，`SetbackTeleportUtil` 与原版 Grim 一致。
- 两个 B 站视频：纯手动 timer fly（75% 成功率）、1tick blink full noslow。

### 手法本质
视频作者给出的思路是：**收到 `PlayerPositionLook` 后阻止客户端发送 `TeleportConfirm`**（1.8 则是吞掉对应的 C06 位置回应）。

这一手打的不是某个具体检查，而是 Grim 的传送握手本身：

1. 服务端发出 `PlayerPositionLook`，`SetbackTeleportUtil.addSentTeleport()` 把目标写入 `pendingTeleports`，并设置 `requiredSetBack`（`isComplete=false`）。
2. 客户端不回确认（或回的位置与目标不符）时，`checkTeleportQueue()` 永远不会走"接受"分支，`requiredSetBack.isComplete()` 保持 `false`。
3. `shouldBlockMovement()` 因此返回 `true`，`SetbackBlocker` 把玩家的**每一个移动包都取消**——服务端位置被冻结，客户端本地却照常行走/飞行。
4. 攻击时，服务端的 reach 检查按**冻结的旧位置**计算距离，所以目标只要落在旧位置 6 格内就合法。这正是"只能打 6 格，因为 Vanilla 硬编码就 6 格"的原因——客户端看起来在很远处，服务端却认为两人贴脸。
5. 同理，移动预测因 `shouldBlockMovement()` 被整体跳过，fly / noslow / timer 也就都有了发挥空间。

### 为什么现有检测没抓住
- `TransactionStarve` 只看"移动包持续流入但事务完全无回应"。攻击者只要**周期性回一次 Pong/C0F**，把事务 age 压回 800ms 以内，就能绕开。
- `BadPacketsN` 只在 `lastTransactionReceived > teleportTransaction` 时触发重发 setback，是"补救"而不是"判定"。
- `SetbackBlocker` 只负责拦包，不做统计，玩家可以无限期停在 pending 状态。

### 新检测：`TeleportConfirmStarve`
直接读 Grim 自己的握手状态，不再猜测事务：

```
requiredSetBack != null && !requiredSetBack.isComplete()
```

在此基础上要求两个条件同时成立才 flag：

| 条件 | 默认值 | 含义 |
|---|---|---|
| 持续 pending | ≥ 2000 ms | 正常客户端 1–2 tick 就完成握手 |
| 偏离包数 | ≥ 20 个 | 窗口内位置包与传送目标的距离 ≥ 0.5 格 |

即：**握手长期不完成，同时客户端还在不断把位置推离传送目标**。这正是 desync 的可观测后果，与客户端用什么方式抑制确认无关。

误报防护：
- 进服 8 秒宽限（区块加载 + 出生点传送）；
- 载具、旁观者直接排除；
- 玩家被卡住后**静止不动**不计数（没有偏离包）；
- 高延迟玩家在 2 秒内完成握手即清零；
- 只在退出 pending 状态时 `reward()`，不会因为每包调用把 VL 反复抹平。

接入：`CheckManager.packetCheck` 注册；`PunishmentManager.HARDENED_CHECKS` 收录；en/zh `config` 与 `punishments` 的 Hardened 组同步，`setbackvl: 15`。

### 视频里的另外两个手法
- **纯手动 timer fly**：`Timer` 是 Grim 原版的"交易时钟"平衡式实现，`timerBalanceRealTime` 按 50ms/tick 累加并与玩家 ping 时钟对齐。TESTR 的 Timer Burst（8 tick、最高 1.5x）会稳定累积余额，超过 120ms 漂移即 flag，不需要额外规则。
- **1tick blink full noslow**：憋包由 `MovementBlinkPulse` / `PacketBufferFlush` 覆盖，NoSlow 的 C09/C08/C07 组合由 `NoSlow` / `UseItemHandSwap` / `HeldSlotBurstCycle` 覆盖。

### 验证与构建
- 仿真 `sim_teleport_confirm.py` **10 项全过**：原版 1 tick 完成、高延迟 1.5s 完成、pending 但静止、载具、旁观者、进服宽限、每 1.9s 周期确认、drift 0.3、包数不足均不误报；只有"pending + 持续本地移动"命中（12000ms 时 `pending=2000ms, moves=41, drift=7.0`）。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**（9s，仅既有 Unsafe/deprecation 警告）；`unzip -t` 无错误；源码 **430** 个 java。
- 新 jar **9,199,007** 字节（md5 `4f3f890463dc8939f520ece0b52a558e`），class / config / punishments 三处均含 `TeleportConfirmStarve`。

> 诚实边界：`TeleportConfirmStarve` 抓的是"握手长期不完成 + 本地位置持续漂移"这一**服务端可观测后果**，不是读客户端内存。若攻击者把"挂起—确认"周期压到 2 秒以内，单窗口不会触发，但这种高频确认会在事务/位置包节律上留下其他痕迹（`TransactionStarve`、`Timer`、`MovementBlinkPulse` 共同覆盖）。另外，该检测的价值不止于抓人：它把"靠 pending 状态冻结服务端位置"这条路径从"无限期可用"压缩到"最多 2 秒"，即使不封号，bypass 的窗口也被截断。

---

## 二十四、Loftily `GrimDisabler` 逆向分析（第十八轮）

### 样本
`GrimDisabler.java`（`loftily.module.impl.exploit.disablers`，1.8.9 Forge/MCP 客户端 Loftily）。只有一个模式：`Grim`，带两个子开关 `GrimPost` 与 `GrimPost-NoScaffold`。

### 实际行为
它不是"改包"，而是**扣留入站包再重放**：

1. `grimPostDelay(packet)` 决定哪些 S2x 包要进 `storedPackets`：
   - **放行**：ServerInfo、EncryptionRequest、PlayerListItem、Disconnect、ChunkData、Pong、WorldBorder、JoinGame、EntityHeadLook、Teams、Chat、SetSlot、EntityMetadata、EntityProperties、UpdateTileEntity、TimeUpdate、PlayerListHeaderFooter；
   - **扣留**：`ServerInfo` 之外的 `EntityVelocity`（且**仅当 `entityID == 自己`**）、`Explosion`、`ConfirmTransaction`、`PlayerPosLook`、`EntityTeleport`、`EntityStatus`、`EntityEquipment`、`BlockChange`、`MultiBlockChange`、`DestroyEntities`、`KeepAlive`、`UpdateHealth`、`Entity`、`SpawnMob`、`OpenWindow`、`WindowItems`、`CustomPayload`、`CloseWindow`。
2. `processPackets()` 在 `UpdateEvent`（客户端 tick）里把队列按原顺序重放，并重新派发 `PacketReceiveEvent`。

关键在于它的调度条件 `getGrimPost()`：

```java
boolean result = parent.isToggled() && has("Grim") && alive && ticksExisted >= 10
        && !(screen instanceof GuiDownloadTerrain) && (!Scaffold.isToggled() || !scaffold);
if (lastResult && !result) { lastResult = false; mc.addScheduledTask(this::processPackets); }
return lastResult == result;
```

`lastResult` 初始为 `false` 且**全类没有任何地方把它设为 `true`**，所以 `if (lastResult && !result)` 是死代码。于是：

| 状态 | 返回值 | `onUpdate` 行为 |
|---|---|---|
| `result == true`（正常开启） | `false` | 每 tick flush → **入站包统一晚 1 tick** |
| `result == false`（Scaffold 开启/死亡/进服 10 tick 内） | `true` | **永不 flush**，包无限累积 |

### 服务端可观测后果
- **每 tick flush 的 1 tick 延迟**：传送、击退、事务、心跳都晚一个 tick 应用。Grim 的击退预测与传送握手都以事务对齐、本来就能容忍 1–2 tick，因此这一模式**不产生确定性签名**——响应延迟仍在正常网络抖动的分布内，硬做检测会误伤高延迟玩家。
- **`result == false` 时不 flush**：`PlayerPosLook` 被无限期扣留，客户端永远不回 C06/TeleportConfirm → `requiredSetBack` 永久 `!isComplete()` → 正是上一章 `TeleportConfirmStarve` 的判定条件。也就是说，这个 disabler 在 Scaffold 同时开启时会**自己踩进新检测**。

### 结论：不新增检测，改为补指纹
1. **不新增行为检测**：`GrimPost` 的核心是 1 tick 后置重放，属于 Grim 已有容忍窗口内的时序扰动；现有的 `TransactionStarve`（事务扣留）、`TransactionBacklogBurst`（事务积压突发）、`KnockbackSyncSpoof`（击退窗口零位移）、`MovementBlinkPulse`（出站憋包）覆盖的是它的"放大版"，再为 1 tick 版本加规则只会带来误报。
2. **指纹入库**：`ModListAudit` 的 `banned-mods` 与 `banned-brands` 增加 `loftily`（Java DEFAULT 与 en/zh config 同步）。Loftily 是 1.8 Forge 客户端，会走 FML 握手，这条路径可以直接命中。
3. **新检测顺带收益**：`TeleportConfirmStarve` 恰好覆盖它"Scaffold + GrimPost"组合下 S08 冻结的路径。

### 验证与构建
- `sim_modlist_fp.py` **15 项全过**：`fml,forge`/`vanilla`/`fabric`/`lunarclient`/`optifine` 不误报；`loftily`、`loftily-client` 命中。
- `sim_teleport_confirm.py` 扩到 **12 项全过**：新增"GrimDisabler 每 tick 后置（1 tick）"不误报、"GrimDisabler S08 被 Scaffold 冻结"命中。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；新 jar **9,199,043** 字节（md5 `b69cfa10a727d8483bcc1ccaed5bc487`），config 含 `loftily`，`TeleportConfirmStarve` 完好。

> 诚实边界：这个 disabler 的 `lastResult` 恒 `false` 是源码层面的逻辑缺陷（`if (lastResult && !result)` 永不成立），意味着它的"智能调度"实际上退化成"要么每 tick flush、要么永远不 flush"。前者效果轻微，后者会被 `TeleportConfirmStarve` 抓——所以它并不是一个成熟的 Grim bypass，更像半成品。


---

## 二十五、FluxRecode 1.0plus + SouthsideFix 2.3.4 专项（第十九轮）

### 25.1 样本

| 样本 | 形态 | 规模 |
|---|---|---|
| `fluxrecode1.0plus release1` | 1.8.9 整包（`Main-Class: net.minecraft.client.main.Main`），内含 ViaVersion | 31.4 MB，22 个模块 |
| `SouthsideFix2.3.4.jar` | OneConfig 客户端，1.20.5+/1.21 协议栈（`class_2828` 等 Mojang 映射名） | 96.9 MB，约 110 个模块 |

两份都没有做名称混淆（Flux 用 `Flux/` 包名，Southside 用官方映射），逻辑可以直接读。

### 25.2 FluxRecode：小客户端，三个硬签名

**AntiVelocity（本轮重点）**：收到水平强度 > 1000 的 `S12PacketEntityVelocity` 后，在 `hurtTime > 0` 期间对射线命中的实体**一 tick 内连发 8 组 attack + swing**，然后把自身水平速度乘 `0.07776`：

```java
for (int i = 0; i < 8; ++i) {
    addToSendQueue(new C0APacketAnimation());
    addToSendQueue(new C02PacketUseEntity(entity, Action.ATTACK));
}
thePlayer.motionX *= 0.07776;
thePlayer.motionZ *= 0.07776;
```

**Stuck**：取消所有出站 `C03`；`C08` 被取消后补一个 `C05PacketPlayerLook` 再把 `C08` 重发一遍——服务端长时间收不到移动包，却持续收到动作包。

**Blink**：所有出站包进 `LinkedList`，关闭时一次性 flush（单机时直接放行）。

**Scaffold**：`theWorld.skipTicks++` 后递归调用 `onUpdate()` 连续补 `C05` 旋转再放置，命中点每轴 ±0.3 随机。

代码层判定：

| 手法 | 现有覆盖 |
|---|---|
| 8 连击消击退 | 无 → **新增 `AttackFlood`** |
| Stuck（移动包静默 + 动作包） | `MovementSilenceWithActions`、`BadPackets` 系列 |
| Blink 队列 | `PacketBufferFlush`、`MovementBlinkPulse`、`FlyingPacketBurst` |
| Scaffold（递归旋转 + 随机 hitvec） | `ScaffoldPathLock`、`BridgeCadence`、`RotationPlace`、`DuplicateRotPlace` |

### 25.3 SouthsideFix：明确冲着 Grim 来

- **GrimFly**：入站扣留 `PlayerPositionLook` / `PlayerPosition`（`class_2708`），每 2 tick 发一次 `START_FALL_FLYING`（`PlayerCommandC2SPacket`），收到位置包时才放行队列；三种模式（1 平 / 2 随意 / 3 一直）靠 `abs(y % 1 - 0.24919) < 1e-4` 维持高度。
- **GrimFull**：延迟入站 velocity，落地后贴方块、pitch 锁 90°，在 `RotationAppliedEvent` 里补放置取消击退。
- **Disabler**：对出站 `C03` 改包——`AimStep` 检测（一轴冻结、另一轴 >1°）时给该轴加 `1e-4`，`equalRotation` 时双轴加 `0.001`，重复 look 时加 `0.0001~0.001` 随机；另有 BadPackets A/B/D/F/P/W/X/Y 与 `GrimPost`。
- **Scaffold**：Telly / Normal / NoRotation 三模式，`DuplicateRotPlace`、`PacketOrderManager` 包序管理、sprint 包重排；自带 4 个自检，阈值本身就是它"要看起来像人"的目标：Batch 正常 238ms、斜向 138ms、潜行 +90ms，Jumping 连续 3 次，Rotation 35°/360°/70°。

| 手法 | 现有覆盖 | 结论 |
|---|---|---|
| `PlayerPositionLook` 扣留 | `TeleportConfirmStarve` | 覆盖（第十七轮建立） |
| 单轴 `1e-4` 旋转扰动 | `RotationGridNoise` 的 `min-offset=0.0004` 抓不到；`SubPixelRotationNoise` 要求双轴同时动 | **灰区，不加规则**：只在另一轴冻结时触发一次，硬做必然误伤 |
| `equalRotation` 双轴 `0.001` | `SubPixelRotationNoise`（`max-delta=0.003`、12 连击） | 理论覆盖，待实机验证 |
| Scaffold 238ms 慢节奏 | `BridgeCadence` 要求间隔 < 90ms | 节奏侧放行；路径侧仍由 `ScaffoldPathLock` 判断 |
| `START_FALL_FLYING` 滥用 | `FlyElytraAbuse` / `FlyYSig` 只看飞行状态 | **待实测**，本轮不下结论 |

结论：这份客户端的大部分"Grim 专用"手法都在已建检测的射程内，唯一确定性缺口是**单 tick 多次攻击**——它同时被 Flux 和 Southside 的击退模块使用。

### 25.4 新增 `AttackFlood`

```java
if (isTickPacket(event.getPacketType())) { attacks = 0; return; }
if (event.getPacketType() != PacketType.Play.Client.INTERACT_ENTITY) return;
if (player.gamemode == GameMode.SPECTATOR) return;
if (interact.getAction() != InteractAction.ATTACK) return;
attacks++;
if (attacks > maxPerTick) flagAndAlert("attacks=" + attacks + ", entity=" + id);
```

阈值依据：1.8 客户端每 tick 最多调用一次 `clickMouse()`，1.9+ 还有攻击冷却；客户端/服务端 tick 错位最多让 2 个 attack 落进同一个服务端 tick，因此 `max-per-tick: 2`，第 3 个即判定。计数只统计 `ATTACK`，挖掘、吃东西、切目标、动画都不计入，遇到移动/tick 包立即清零；同一 tick 持续超限时 400ms 内只报一次。

配置（en/zh 同步）：

```yaml
AttackFlood:
  max-per-tick: 2
  flag-cooldown-ms: 400
  setbackvl: 8
```

已加入 `HARDENED_CHECKS` 与 punishments 的 Hardened 组（约 104 项）。

### 25.5 验证

- `sim_attack_flood.py` **8/8 全过**：原版 1 次/tick、边界 2 次、2+2 跨 tick、切目标、挖掘/吃东西均不报；Flux 8 连击、Southside 6 连击、9 连击（冷却内只报一次）均命中。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；`unzip -t` 无错误；新 jar **9,201,144** 字节（md5 `e1b02296005ab18e5d42e668119c3dc6`），`config/en.yml`、`config/zh.yml`、`punishments/*.yml` 均含 `AttackFlood`。

> 诚实边界：本轮只新增 1 条检测。Southside 的 `1e-4` 单轴扰动、`START_FALL_FLYING` 连发这两项没有足够把握区分"正常高延迟/原版滑翔"，写进默认配置只会制造误报；已记录为待实测项，需要真实服务端抓包再定阈值。


---

## 二十六、100 个客户端清查 + 两条新检测（第二十轮）

### 26.1 清查方法与结果

用 8 组关键词扫 GitHub 客户端类仓库（`minecraft cheat client`、`hacked client 1.8.9`、`grim bypass`、`disabler anticheat`、`ghost client` 等），去重后 356 个仓库，按“是不是完整客户端”筛出 100 个，逐个 `git ls-remote` 验证可访问性：

| 结果 | 数量 |
|---|---|
| 闭源商业客户端（Vape / Rise / Tenacity 5.1 / Astolfo） | 4 |
| 开源源码、此前轮次已分析 | 3 |
| LiquidBounce / Raven / Unfair 同源，已有覆盖 | 10 |
| **本轮新增检测** | **2**（Truppware、SkidBounce） |
| 已拉取源码并全局扫描，无新签名 | 68 |
| 仓库可访问但体积过大（40–200 MB）未拉取 | 13 |

96 个 GitHub 仓库全部可下载。实际克隆 102 个仓库，91 个含 Java/Kotlin 源码，逐个跑了 `grim` 引用扫描、`Short.MIN_VALUE` 事务伪造、`setOnGround(true)`、`pitch=90`、`C08/C0F` 队列等模式匹配。

完整清单见 `GrimAC-客户端清查-100.md` / `.csv`。

### 26.2 值得读的样本

**Truppware-Client（1.21.11 Fabric，189 个类）**——本轮唯一需要新增检测的样本。它有三个专门针对 Grim 的工具：

- `VelocityGrim2371`：受伤后丢掉 velocity、扣住所有入站包，下一 tick 站在方块上时**右键自己脚下那块方块的顶面**，紧接着发一个 `pitch=90` 的旋转包，然后冻结玩家（只取消带位置的移动包，pong 照常回）直到服务器确认脚下方块更新且 Grim 的下一个 ping 被回答，最多 20 tick。
- `TickBase`：敌人靠近时不 tick，攒最多 18 tick，然后一帧内连续跑完，且**先把 ping 回复放出去**再发动作——专门绕 `Post` 检查。
- `GrimUse`：完整复刻 Grim 的 `MultiActionsA/E` using-item 状态机（含 ping/echo 顺序），确保自己从不在“服务器认为你在用物品”时攻击。

**SkidBounce-Old 的 `NoSlow / Grim2.3.65`**：每 tick 从 0–8 槽找一个**不可使用**的物品（方块），把本地 `serverSlot` 指过去，发 `C08PacketPlayerBlockPlacement(heldItem)`，再指回来——**不发送 C09**。服务器眼里主手还是剑，使用包里却是方块，于是这次“右键”不构成 item use，block slowdown 被清掉，同时绕开 `HeldSlotRoundTripCycle` 的换槽往返特征。

**其余样本**：Minty `GrimVelocityLongJump` 扣 velocity + 全部事务最长 10 秒（`TransactionStarve` 覆盖）；LeaderClient（Unfair 分支）`grimPostDelay` 把入站包压到下一 tick（`TransactionBacklogBurst` 覆盖）；demise `AntiFlag` 直接取消 S08（`TeleportConfirmStarve` 覆盖）；BThack 每个动作前发一个脚本旋转的 Full 包、动作后再发一个真实旋转的 Full 包（`ZeroDistancePositionSync` 覆盖）；CrossSine `UniversocraftDisabler` 把 C0F 的 uid 改成 `±Short.MAX`（事务校验覆盖）。

### 26.3 新增 `PlaceItemMismatch`

针对 `Grim2365` 这类“使用包里的物品 ≠ 服务器认为你手里的物品”：

```java
if (type != PLAYER_BLOCK_PLACEMENT) return;
if (!player.getClientVersion().isOlderThan(V_1_9)) return;   // 1.9+ 包内没有 ItemStack
ItemStack inPacket = place.getItemStack().orElse(EMPTY);
if (inPacket.isEmpty()) return;
ItemStack held = player.getInventory().getHeldItem();
if (held.isEmpty()) return;
if (inPacket.getType() == held.getType()) { mismatches = 0; return; }
if (++mismatches >= minMismatches) flagAndAlert(...);
```

1.8 的使用/放置包带完整 `ItemStack`，原版只会用 `getHeldItem()` 填它；而 `getHeldItem()` 由同一条 TCP 上的 C09 更新，真正的换槽延迟会把 C08 一起延迟，顺序不会倒。因此**物品类型不同**只能是客户端自己拼的包。阈值 4 次 / 10 秒，2 秒报警冷却，进服 5 秒宽限，创造/旁观跳过。

### 26.4 新增 `DamageFootUse`

针对 `VelocityGrim2371` 的“受伤 → 点脚下 → 看正下方”链条：

```java
if (place.getFace() != BlockFace.UP) return;
if (pos != 脚下那块方块) return;
if (!onGround) return;
if (now - player.lastDamageTakenMs > 1500) return;
if (|player.xRot| >= 89) hit();            // 旋转已在飞行包里
else arm();                                 // 否则等 300ms 内跟进来的旋转包
// 60 秒内累计 3 次才判定
```

原版确实会在搭桥/搭塔时点脚下的方块，但那是**跳着、移动着、一秒点很多次**，且不会把俯仰钉死在 `±90` 的钳制值上；这个模块是**每受一次伤、站着不动、只点一次**。三条一起才计数，单次只进缓冲。受伤时间戳在 `PacketEntityReplication` 处理 `ENTITY_STATUS(2)` 时写入 `GrimPlayer.lastDamageTakenMs`（出站包在 `PacketCheck` 里看不到，只能在那里记）。

### 26.5 明确不做的三件事

- **GrimSlack**：Truppware 利用了 Grim `hasHardCollision` 对船/潜影盒/快乐恶魂的 1.2 格宽容，站在船边无视击退。要抓就得推翻 Grim 自己的不确定性模型，正常被船卡住的玩家会一起误判，收益为负。
- **GrimUse 的 ping/echo 操纵**：它不是在“作弊”，而是在**避免**触发 `MultiActionsA/E`。服务端状态仍以实际包序为准，现有检查已经按同一套规则判定。
- **Truppware Scaffold 的主动规避**：它按 `AirLiquidPlace` 的液体/可替换方块规则校验支撑、按 `AimModulo360` 处理 yaw wrap、把旋转步长上限抖动 ±12% 躲 `DuplicateRotPlace`、点击后补发对应旋转骗 `RotationPlace`。这是“照着我们的检查写”的客户端，除非改判定模型，否则没有单点签名。

### 26.6 验证

- `sim_round20.py` **13/13 全过**：原版手持方块放置、空手右键、正常换槽后放置、3 次不一致均不报；Grim2365 连续异槽包命中且只报 1 次；VG2371 三次“受伤→脚下→pitch90”命中；单次受伤、空中搭塔、侧面放置、2 秒后点击、pitch 60–75、40 秒一次均不报。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；新 jar **9,207,549** 字节（md5 `1f68127b485f602ce38d001bf71d785e`），两个新类与 en/zh 配置、punishments 均已打包。
- `HARDENED_CHECKS` 与 punishments Hardened 组已追加 `PlaceItemMismatch`、`DamageFootUse`（约 106 项）。

---

## 二十七、Southside 1.8.9 源码（`SYNB666-blip`）+ `AttackInvalidEntity`（第二十一轮）

### 27.1 样本

| 链接 | 状态 | 规模 |
|---|---|---|
| `SYNB666-blip/Southside-sell-source` | **公开**，444 MB，最后推送 2025-07-18，描述「南方开源 不服来打」 | 1.1 GB 工作区，`dev/diona/southside` 下 136 个模块 |
| `jiuxianqwq/QuickMarcoBounce` | **不可访问**（API 返回 `Not Found`，仓库私有或已删除） | — |

这是 Southside 的 **1.8.9 分支**（`net/minecraft/...` MCP 名、`SPacketConfirmTransaction`、ViaVersion 兼容层），与第十九轮分析的 `SouthsideFix2.3.4.jar`（1.20.5+，`class_xxxx` 官方映射）是同一个团队的两套代码，模块名字对得上，实现完全不同。

`Disabler` 只有 `Grim` 一个模式，四个开关：`Grim Post`、`Grim No Slow`、`Grim Rotation`、`Grim Blink`。

### 27.2 逐条手法

**① `Grim Post`：入站包整体延后一 tick + 事务重放队列。**
`SPacketConfirmTransaction.readPacketData` 里，只要 `actionNumber < 0` 就把 id 塞进 `pingPackets` 队列；`NetHandlerPlayClient` 不再立即回 `C0F`，等 `fixC0F` 被调用时把队列里的 id **按顺序一次性回出去**。配合 `mc.preProcessedTasks` 把 S08/S19/S0C 等入站包整体推到下一 tick 处理。

**② `Grim Blink`：每 tick 硬编码 `CPacketConfirmTransaction(1, (short) 1, true)`。**
窗口 1 从未被打开，action 1 也从未下发过，纯粹是拿一个不存在的确认包刷服务端记账。

**③ `Grim No Slow`（默认关闭）：点击一个不存在的物品。**
```java
new CPacketClickWindow(0, 36, 0, ClickType.SWAP, new ItemStack(Block.getBlockById(166)), (short) 0)
```
窗口 0 的 36 号槽（快捷栏第一格）做 SWAP，但**包里带的点击物品是屏障方块（id 166）**——玩家手里根本没有屏障。代码里 `count % 4 == 0` 触发，也就是边吃东西边每 4 tick 点一次。

**④ `Grim No Slow` 的另一半：干脆不发使用包。**
把 `CPacketPlayerTryUseItem` 换成对 `(998, 244, 353)`、面朝 EAST 的 `TryUseItemOnBlock`——一个一千格外、永远不存在的方块。

**⑤ `Velocity · Grim`：6 连击 + 冲刺开关 + 打空气。**
`attackNull()` 直接 `CPacketUseEntity(-123123)`——对负数实体 ID 发 ATTACK。前面再补 6 组 `swing + attack`，中间夹 `START_SPRINTING` / `STOP_SPRINTING`。

**⑥ `Flight · GrimVertical`：瞬移包 + 2 倍加速。**
```java
sendPacketNoEvent(new CPacketPlayer.Position(posX + 114514, -1, posZ + 1919180, false));
mc.getTimer().tickLength = 50F / timerValue;   // timerValue 最大 2.0
```
收到 S08 后触发一次，之后靠 `playerStuckTicks++` 维持。

**⑦ `Timer`：余额制加速。** `balance += 50`（每个 C03）、`balance -= release.passed()`，只有余额低于 -200 才把 `tickLength` 压到 `50 / min(2.0, 1 + balanceTick/20)`，也就是**把加速摊平到 2 倍以内**，专门躲固定倍率检测。

**⑧ `Stuck`：取消全部 `C03` + 扣住 `C0F`，直到 S08 到达才恢复；关闭时补一个 `x + 1000` 的位置包。**

**⑨ `AutoPhase`：`CPacketConfirmTransaction(0, (short) 0, true)` 用于相位。**

### 27.3 覆盖判定

| 手法 | 现有检测 | 结论 |
|---|---|---|
| 入站延后 + 事务重放 | `TransactionOrder`、`TransactionBacklogBurst`、`TransactionStarve` | 覆盖 |
| `C0F(1, 1)` 每 tick | `WindowConfirmationSpoof`（窗口 1 从未打开） | 覆盖 |
| 边吃边点 `ClickWindow` | `ItemUseInventoryClick`（3 次「使用中点击」即判定） | 覆盖，第 ③ 条也落在里面 |
| 点 1000 格外的方块 | `FarPlace`（超出 `BLOCK_INTERACTION_RANGE` 即判） | 覆盖 |
| 6 连击消击退 | `AttackFlood`（单 tick 第 3 个 ATTACK 即判） | 覆盖 |
| 冲刺开关抖动 | `SprintToggleSpam` | 覆盖 |
| `CPacketUseEntity(-123123)` | **无** | → **新增 `AttackInvalidEntity`** |
| 瞬移包 `x + 114514` | `PositionSpike`（>256 格，跳过 S08 后的包） | 覆盖 |
| 余额制 2 倍 Timer | 原生 `Timer`（余额制，同一套模型） | 覆盖，客户端只是把额度摊平 |
| 取消 C03 + 扣 C0F | `MovementSilenceWithActions`、`TeleportConfirmStarve` | 覆盖 |
| `C0F(0, 0)` 相位 | 窗口 0 被 `WindowConfirmationSpoof` 放行，`TransactionBypass` 也跳过非负 id | **灰区，不加**：`C0F(0,0)` 与插件自己的事务无法区分 |

### 27.4 新增 `AttackInvalidEntity`

```java
// 负数 id：协议层不可能出现，一个包即判
if (entityId < 0) { flagAndAlert("negative id=" + entityId); return; }

// 正数 id：服务端从未生成过
if (player.compensatedEntities.getEntity(entityId) != null) { unknownHits = 0; return; }
Long removed = destroyedAt.get(entityId);          // 监听 DESTROY_ENTITIES 记录
if (removed != null && now - removed <= 2000) return;   // 已在途的点击
if (++unknownHits >= 3 && now - lastFlagMs >= 1000) flagAndAlert(...);
```

判定依据是协议本身：实体 ID 从 0 开始的单调计数器分配（单机和所有服务端实现都一样，Bukkit 的实体 id 就是网络 id），**负数不可能出现在包里**；而 TCP 保证 spawn 一定在处理攻击之前到达，所以打一个从未进过实体表的 id 也不是原版行为。`DESTROY_ENTITIES` 后 2 秒的宽限用来吸收「点击已经在途、实体刚好死亡」这一正常竞态；进服 5 秒内的追踪未就绪同样跳过；旁观者与载具上的玩家不判。

配置（en/zh 同步）：

```yaml
AttackInvalidEntity:
  min-unknown-hits: 3
  window-ms: 10000
  destroy-grace-ms: 2000
  join-grace-ms: 5000
  setbackvl: 8
```

### 27.5 验证

- `sim_attack_invalid_entity.py` **11/11 全过**：`-123123` 单包命中、500 ms 内 10 个 `-1` 只报 1 次；跟踪中的实体连打 5 次不报；未知 id 两次不报、三次命中、9 次只报 1 次、35 秒摊开不报；实体销毁后 300 ms 内的点击不报、5 秒后命中；进服宽限内不报、宽限外命中。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；jar **9,210,748** 字节（md5 `f069748b6545971408e692472b951ec4`），四个 YAML 均 `yaml.safe_load` 通过，新类与 en/zh 配置、punishments 均已打包。
- `HARDENED_CHECKS` 与 punishments Hardened 组追加 `AttackInvalidEntity`（约 107 项）。

> 边界说明：本轮只加 1 条检测。第 ③ 条的「点击物品是屏障」这一层没单独做——真正的换槽/拾取延迟会让客户端和服务端的槽内容短暂不一致，按内容比对必然误伤，而「使用中点击」的时序特征已经足够定性。`CPacketCustomPayload("test", {1})` 也不做通用拦截：1.8 上 Waila 一类模组走自定义通道是正常行为，只能靠 `ModListAudit` 的 brand/modlist 判定。

---

## 二十八、B 站客户端清查：NightX / Vapa PVP 的包级暴击

### 28.1 样本来源

B 站搜索接口抓 23 组关键词共 444 条视频，筛出 187 条客户端相关，逐条取简介 + WBI 签名评论区，得到 12 个可直链下载的客户端（其余只发 QQ 群/KOOK/Discord）。蓝奏云横跨八个域名和两代页面（新版 `isngis`+`apifile2`，旧版 `/fn?`+`ajaxfiles.php`），两条链路都实现后成功取到 9 个样本。完整 24 条清单见 `GrimAC-B站客户端清查.csv`，分析报告见 `GrimAC-B站客户端清查.md`。

9 个样本里 6 个是纯 FPS/PVP 客户端（Melon、LabyMod、CMPack、Ares、BlazingPack、PixelClient），jar 内没有任何战斗模块；CMClient 是 Electron 启动器壳；真正带作弊模块的只有两个：

- **NightX b131**（1.8.9 Forge，`net.aspw.client`，Augustus 分支，117 个模块）
- **Vapa PVP 1.0.0**（1.20.4 Fabric，44 个模块）

### 28.2 NightX 的模块对照

| 模块 | 现有检测 |
| --- | --- |
| `KillAura` / `KillAuraRecode`（range 3.0–6.0） | `Reach`、`Hitboxes`、`MultiInteractA/B`、`AttackIntervalLock`、`AttackFlood` |
| `AntiVelocity`（17 模式）/ `Velocity` / `LegitVelocity` | `Velocity`、`KnockbackHandler`、`VelocityAttackAbuse`、`KnockbackSyncSpoof` |
| `Scaffold` / `LegitScaffold` | `RotationPlace`、`ScaffoldPathLock`、`TellyRotationPhase`、`BridgeCadence` |
| `NoSlow`（custom / packetTrigger） | `NoSlow`、`UseItemHandSwap`、`ItemUseInventoryClick` |
| `Speed` / `Flight`（aac/ncp/verus/vulcan/matrix） | `PredictionRunner`、`FlyYSig`、`VehiclePredictionRunner` |
| `TPAura` | `TeleportAuraPath`、`PhaseTeleportPair` |
| `BackTrack` / `FakeLag` / `Blink` | `PacketBufferFlush`、`MovementBlinkPulse`、`TransactionBacklogBurst` |
| `PingSpoofer` | `PingClockMismatch` |
| `Timer` | `Timer`、`NegativeTimer`、`TickTimer` |
| `KeepSprint` / `WTap` | `KeepSprintB`、`SprintA–F` |
| `AntiVoid`（illegalDupe） | `PositionSpike`、`ExploitA–C` |
| `PacketMine` / `CivBreak` | `FastBreak`、`MultiBreak`、`NoSwingBreak` |
| **`Criticals`（Packet / MiniJump）** | **无 → 本轮新增两条** |

`Disabler` 的六个分支（aac/verus/matrix/vulcan/watchdog/ncp）里**没有 Grim**，说明 NightX 并未针对 Grim 做专门适配。

### 28.3 为什么 Criticals 是空的

`MicroYOffset` 只抓 ≤1e-5 的亚微米偏移，`NoFall` 只抓"声称在地面但不带坐标"的包。NightX 的微跳是 **0.0015–0.0625 米、带坐标、首包还标着 `onGround=true`**，正好从两个检测中间穿过去：

```
y + 0.0625 (onGround = true)
y + 0.0015 (onGround = false)
y + 0.0140 (onGround = false)
y + 0.0015 (onGround = false)
```

物理事实只有一条：`onGround=true` 表示站在方块上，Y 不可能上升；真起跳初速 0.42、上台阶 0.5，都远大于 0.12。所以"原地不动 + 标地面 + 上升 3 mm~12 cm"只可能是重写过的包。

### 28.4 新增 `GroundRiseCriticals`

```java
// 真移动、真跳、传送都会在这里被打断
if (horizontal > maxHorizontal || Math.abs(dy) > maxRise) { reset(); return; }

if (dy != 0.0) {
    micro++;
    if (flying.isOnGround() && dy > minRise) rises++;
    if (micro >= requiredMicro && rises >= 1) flagAndAlert(...);
}
```

判据不是统计而是几何：3 个微跳包里只要有 1 个标着 `onGround=true` 且上升，就不可能来自原版客户端。真实跳跃的 `0.42→0.33→0.24→0.15→0.08` 里后两包会被计入 `micro`，但 `rises` 恒为 0（空中），因此不判定；传送和进服 5 秒宽限直接清空状态。

### 28.5 新增 `CriticalsAttackSync`

部分客户端只用两个包：一个 `y+0.0625(onGround=true)` 紧跟一个 ATTACK，凑不满 3 个微跳包。单次"地面上升"本身已经是铁证，只要 500 ms 内有攻击跟进就判定：

```java
if (flying.isOnGround() && dy > 0.003 && dy <= 0.12 && horizontal <= 0.003) lastRiseMs = now;

if (interact.getAction() == InteractAction.ATTACK
        && now - lastRiseMs <= attackWindowMs) flagAndAlert("rise→attack in " + (now - lastRiseMs) + "ms");
```

配置（en/zh 同步）：

```yaml
GroundRiseCriticals:
  min-rise: 0.003
  max-rise: 0.12
  max-horizontal: 0.003
  required-micro: 3
  window-ms: 400
  flag-cooldown-ms: 2000
  join-grace-ms: 5000
  setbackvl: 8

CriticalsAttackSync:
  min-rise: 0.003
  max-rise: 0.12
  max-horizontal: 0.003
  attack-window-ms: 500
  flag-cooldown-ms: 2000
  join-grace-ms: 5000
  setbackvl: 8
```

### 28.6 验证

- `sim_bili_clients.py` **17/17 全过**：NightX 四包序列命中；原版跳跃、站立、行走、上台阶、传送、进服宽限、慢速微跳、空中微堆、冷却节流均不误报；单包上升 + 250 ms 攻击命中，攻击在窗口外、真实跳跃、带水平位移、传送、冷却、进服宽限均不误报。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；jar **9,216,996** 字节（md5 `e3f76688efdf97b02cd550eca2d41ad3`），四个 YAML `yaml.safe_load` 通过，新类与 en/zh 配置已确认打包。
- `HARDENED_CHECKS` 追加两项（约 **109** 项）。

> 边界说明：刻意没做"自动 JumpReset"检测。1.8 的击退 Y 分量 0.4 与跳跃初速 0.42 只差 0.02，被击退抬起与主动起跳在服务端不可区分；写过一版统计检测，仿真里"击退抬起"用例直接失败（会误判所有被打飞的玩家），遂放弃。同理，`dbf` / Parrot / Solar Eclipse / Astralis / XiaoMa / Xylitol 只发群链接，拿不到二进制，不做结论。

---

## 二十九、向 NoCheatPlus 与 Intave 借来的三条几何检测

### 29.1 为什么要向外看

前面二十八轮基本是"拿到样本 → 找缺口 → 补阈值"。这一轮换了方向：去读别家反作弊的源码，把已经验证过的**判定范式**搬过来。完整对比见 `GrimAC-反作弊横向对比与借鉴.md`。

能读到实现的只有两家：NoCheatPlus（GPLv3，完整源码）和 Intave（source-available，11 个 check 的公开文档 + 源码镜像）。Matrix / Vulcan / Polar 闭源，Frequency / Themis 仓库已 401，只作为覆盖面参照。

### 29.2 读出来的结论

NoCheatPlus 真正的价值不是阈值，而是它**把"服务端不校验什么"列成了一张清单**：

- `fight.direction` —— 服务端不看攻击时的朝向
- `fight.visible` —— 服务端不看目标是否被方块挡住
- `blockplace.fastPlace` —— 服务端不看两次放置的间隔

Intave 把这套思路推到极致：`AttackRaytrace` 和 `InteractionRaytrace` 把客户端该做的射线全部重算一遍，并且**用客户端观测到的实体位置**来重放，从而不受延迟影响。

而 Grim 这边：`Reach` 只量眼睛到命中盒最近点的距离（方向无关，背后 1.2 格的目标照样通过），`Hitboxes` 是一个空类，`MultiPlace` 只处理同一 tick。三条缝全在。

### 29.3 `AttackDirection`

```java
look = (-sin(yaw)·cos(pitch), -sin(pitch), cos(yaw)·cos(pitch))
dir  = normalize(hitboxCentre - eye)
if (dot(look, dir) < cos(100°)) hits++;
```

- 100° 而不是 90°：多出的 10° 吸收高延迟下服务端位置与客户端所见位置的偏差。
- 只判 `dist ≤ 4.5`，更远的攻击角度误差没有意义。
- 单次不判，5 s 内 2 次才 flag —— 一次不同步（传送、区块重载）不会误封。
- 排除旁观、载具、坐骑、死亡/非生物实体，进服 5 s 宽限。

### 29.4 `AttackThroughWall`

直接学 NCP `fight.visible` 最关键的取舍：**完全不读 yaw/pitch**，只问"眼睛到目标是否被挡"。这让假旋转、静默瞄准、rotation 不同步全部失效。

- 九条视线：命中盒中心 + 八个角（内缩 0.08）；**任意一条通畅即通过**，处理目标站墙角。
- 遮挡物只认 `CollisionBox.isFullBlock()`，半砖 / 楼梯 / 栅栏 / 门 / 箱子 / 蛛网 / 雪层由几何排除，不靠名字表。
- 玻璃、树叶、冰、信标、粘液块按名字排除。
- 射线跳过起点 0.6 格、终点 0.3 格，避免把自己身体方块和目标脚下方块算进去。
- 3 次 / 10 s：同时过滤"别人刚放方块、客户端还没收到"的 100–300 ms 窗口。

### 29.5 `FastPlace`

1.8 客户端每次点击后把 `rightClickDelayTimer` 置 4，也就是 200 ms 硬下限。Scaffold 每 tick 放一块（50 ms），`MultiPlace` 管不到。

- 间隔 `< 120 ms` 计一次，连续 4 个间隔才判；
- `< 10 ms` 视为同 tick 突发，交给 `MultiPlace`，不重复计；
- 间隔 `> 1.5 s` 断开连击，普通建造不会累积。

### 29.6 验证

- `sim_anticheat_borrow.py` **30/30 通过**：正面/侧向 90°/背向 180°、超距、宽限、冷却；实心墙/玻璃缺口/半砖/墙角一条通畅；50 ms 连发、200 ms 正常节奏、中断重置、同 tick 跳过。
- `./gradlew shadowJar --offline` → **BUILD SUCCESSFUL**；jar **9,227,820** 字节（md5 `333abb02bc7e3baa8a11718f914cd993`）；四个 YAML 通过 `yaml.safe_load`；三个类与 en/zh 配置确认在包内。
- `HARDENED_CHECKS` 追加三项，合计 **112**。

### 29.7 刻意没借的东西

- **Intave 的长周期 Heuristics（30–60 s）**：需要大样本才有置信度，本地实现要么无效要么误封；本轮三条都是"几何不可能"型判据，不依赖统计。
- **点击熵 / 间隔方差**：1.8 每 tick 最多一次攻击，butterfly clicking 到 20 CPS 时间隔稳定 50 ms 完全合法，方差检测会连高 CPS 玩家一起封。`AttackIntervalLock` 只抓"所有间隔是同一个整数毫秒"，边界已到极限。
- **NCP SurvivalFly 包络**：2018 年在没有 prediction 时的最优解，Grim 的逐 tick 模拟严格更强，搬过来只会得到两套互相矛盾的判定。

---

## 三十、Grim 公开漏洞总览与三条新检测

### 30.1 这一轮换了信息源

前二十九轮都是「拿客户端样本 → 找缺口」。这一轮直接读 Grim 自己的 issue 库：仓库现有 **323 条 open issue**，其中 `bypass` 31 条、`error` 38 条、`bug` 34 条、`false positive` 176 条。全量分类、逐条判定、哪些已修哪些没修，都写进了 `GrimAC-漏洞总览.md`。

一个反直觉的结论：**31 条 bypass 里，在 1.8 协议下真正成立的只有 4 条**。其余要么是 1.9+/26.x 专属（没有 idle packet、不知道插值步），要么上游已经证明不可复现（#2991、#2479），要么根本不是协议漏洞（#2843 是 GSit 插件的爬行姿态）。

### 30.2 补上的四条

| issue | 缺口 | 新检测 |
| --- | --- | --- |
| #2451 / #2802 / #1212 | 命中点可以落在目标所有可能位置之外 | `AttackHitVec` |
| #3039 | 挖掉蛛网后全速穿过 | `CobwebSpeed` |
| #945 | 容器界面打开时攻击 / 放置 | `GuiAction` |

### 30.3 `AttackHitVec`

Grim 的 `Reach` 只量「眼睛到追踪盒最近点」的距离，**从不看命中坐标**。所以把命中盒向上扩 2 格，最近点距离仍然很短，`Reach` 通过。1.8 的 `CPacketUseEntity` 恰好携带绝对命中坐标（1.9+ 改成 0..1 的相对偏移，所以只能用于 1.8）：

```java
if (!player.getClientVersion().isOlderThanOrEquals(V_1_8)) return;   // 1.9+ 是相对坐标
if (hit.x == 0 && hit.y == 0 && hit.z == 0) return;                  // 1.8 用 0,0,0 表示没有命中点
SimpleCollisionBox box = entity.getPossibleCollisionBoxes();          // 已含所有插值步与姿态
if (hit.y > box.maxY + 0.25 || hit.y < box.minY - 0.25) hits++;
```

`getPossibleCollisionBoxes()` 本身已经是「所有可能位置」的并集，越过它就是几何不可能，不是延迟。0.25 的容差吸收潜行/爬行姿态差（0.15）与浮点误差；3 次/10s 才判，单次传送不会误伤。

### 30.4 `CobwebSpeed`

#3039 的做法是「把脚下方块挖掉，让服务端先移除网，再按正常速度穿过」，同时把破坏包节奏压在 `FastBreak` 阈值以下。包节奏可以伪装，**速度不能**：1.8 蛛网每 tick 把每个水平轴乘 0.25，疾跑上限 `0.2875 × 0.25 = 0.072`。

```java
boolean inWeb = isCobweb(x, y + 0.5, z) || isCobweb(x, y + 1.2, z);   // 脚部与躯干两个采样点
if (inWeb && hypot(dx, dz) > 0.15) fastTicks++;                        // 2 倍物理上限
```

两个采样点都在包围盒内，所以「身体确实在网里」；阈值取两倍上限、连续 4 tick、并跳过受伤后 1.5 秒（击退在网内仍有 0.1/tick，爆炸更大）。

### 30.5 `GuiAction`

Grim 完全没有 GUI 相关检测（#945 的评论直接写了「这不是 bypass，是功能缺失」）。1.8 原版在容器界面打开时，鼠标按键被界面吃掉，**攻击和放置根本不会出现在线上**。所以「服务器发的 `OPEN_WINDOW` 还没被 `CLOSE_WINDOW` 关掉，却收到了攻击」是确定性矛盾。

状态取自服务端自己发的包，不信任客户端；`OPEN_WINDOW` 在事务确认后才置位（`latencyUtils.addRealTimeTask`），避免把「窗口包还在路上时发出的攻击」算进来；窗口打开后 500ms 内不判，单窗口 3 次才 flag。

### 30.6 没做的，以及为什么

- **NoSlow 交替减速（#3067）**：客户端在奇数 tick 取消减速。1.8 无法从服务端区分「这一 tick 减没减速」，只能反推速度，而速度受击退/冰面/台阶影响。写出来必然是统计阈值，正好给「制造误报逼管理员关检测」留口子。
- **KeepSprint 切槽（#2849）**：需要攻击冷却，**1.9+ 才有**，1.8 不成立。
- **合法 Scaffold（#877）**：FDPClient 把旋转限制在人手可达范围并逐条规避现有检测。要抓只能做行为统计，误报覆盖全部搭桥玩家。
- **代理告警伪造（#2868）**：BungeeCord 插件消息没有共享密钥，是部署安全问题（后端只绑内网 / 关 `alerts.proxy.receive`），不是检测层能修的。
- **权限上下文（#2417）**：`grim.exempt` 只查一次，属 LuckPerms 世界上下文用法问题，已在文档给配置方案。

### 30.7 验证

- `sim_grim_audit.py` **28/28 通过**：命中盒上方/下方、`(0,0,0)` 空目标、1.9+ 跳过、容差内、两次不判、进服宽限、旁观/载具/骑乘；网内 0.28、网外 0.28、0.07 正常、3 tick 不判、击退宽限、传送重置、创造跳过；窗口内 3 次、宽限内、关闭后、无窗口、旁观、冷却。
- `shadowJar` **BUILD SUCCESSFUL**；jar **9,237,286** 字节（md5 `34c27995d09ad552b374ac0f96775c19`）；三个类与 en/zh 配置确认在包内。
- `HARDENED_CHECKS` 追加三项，合计 **115**。

---

## 三十一、合并上游 v2.3.74（跨 1059 个提交的重构）

### 31.1 差距有多大

本地基线是 **v2.3.71**（`d5fbbbffb`，2025-04-17），上游最新 tag 是 **v2.3.74**（2026-10-21）。中间 **1059 个提交**，不是补丁级更新，是三件事同时发生：

| 维度 | 本地（v2.3.71） | 上游（v2.3.74） |
| --- | --- | --- |
| 工程结构 | 单模块 `src/main/java` | `common` / `bukkit` / `fabric` 多模块 |
| PacketEvents | 2.8.0-SNAPSHOT | 2.14.1+addb80e |
| Gradle | 8.13 | 9.8.2 |
| 上游检测 | 98 | 127 |
| 配置文件 | en / zh | 13 种语言 |

`ded5c0f32 Restructure to help upstream forks`（2025-11-08）是分界点：包路径整体搬到 `common/`，Bukkit API 从共享层剥离。

### 31.2 合并方式

直接 `git merge v2.3.74`，git 的重命名检测把 68 个自定义检测自动搬到 `common/src/main/java/...`，剩下 83 个冲突：

- **72 个 `AU`**（added-by-us）：文件已在新路径，内容原样保留
- **5 个 `UU`**：README、`build.gradle.kts`、`GrimPlayer`、punishments en/zh
- **6 个 `UD`**：`CheckManager`、`InitManager`、`PunishmentManager`、config en/zh、`PacketPlayerJoinQuit` 在上游被删除

`UD` 的处理原则是「删旧文件、把改动重放进新文件」。`CheckManager` 的 68 行注册原样插入新 `processors` 构建器（放在 `SetbackBlocker` 之前，因为注释要求它在所有检查之后）；配置段的 62 个顶层 key 从旧 `config/en.yml` 逐段提取后追加到新文件末尾。

### 31.3 API 迁移清单

上游把 `checks/type` 下的一批抽象类换成了纯接口，编译报错逐层展开后一共六类：

| 旧 | 新 | 影响文件 |
| --- | --- | --- |
| `PacketCheck`（类） | `PacketReceiveListener`（接口） | 54 |
| `PostPredictionCheck` | `PostPredictionListener` + `PacketReceiveListener` | 5 |
| `RotationCheck` | `RotationListener` | 3 |
| `BlockBreakCheck` | `BlockBreakListener` | 1 |
| `BlockPlaceCheck` 隐式监听 | 必须显式 `implements BlockPlaceListener` | 4 |
| `flagAndAlert(s)` / `flagAndAlertWithSetback(s)` | `flag(s)` / `flagWithSetback(s)` | 68 |

`@CheckData` 新增必填字段 `stableKey`（点分小写下划线，如 `grim.hardened.attack_direction`），否则 `getCheckName()` 返回 null，punishments 匹配与告警全部失效。68 个类统一补成 `grim.hardened.<snake_case>`。

其余零散改名：

- `player.xRot` / `player.yRot` → `player.pitch` / `player.yaw`
- `RotationUpdate` 变成 record：`getDeltaYRot()` → `deltaYaw()`，`getTo()` → `newYaw()/newPitch()`
- `player.transactionsSent` 元素由 `Pair<Short,Long>` → `ShortToLongPair(first, second)`
- `entity.isLivingEntity()`（方法）→ `entity.isLivingEntity`（`TypedPacketEntity` 的字段）
- `player.getInventory().getHeldItem()` → `player.inventory.getHeldItem()`
- `player.resyncPose()` → `player.resyncGlidingState()`
- `isFlying(PacketType)` 裸调用需要 `WrapperPlayClientPlayerFlying.isFlying(...)` 全限定
- `checkManager.getPostPredictionCheck(X)` → `checkManager.processors.getInstance(X)`

### 31.4 两处功能降级

**头顶标记（`SuspicionTierManager`）**：原来在玩家头顶挂一个 `ArmorStand` 显示 "疑似外挂 / 外挂 / 超级暴力" 和倒计时。`common` 模块现在没有 Bukkit 依赖，这类代码编不过。处理方式是保留全部状态机——峰值 VL、分级、倒计时、升级重置、`tempban` 派发——只把"渲染名字"换成每 5 秒一条控制台日志。封禁命令改走 `PlatformServer.dispatchCommand`，在 Bukkit / Folia / Fabric 都能用。

**蜜罐（`HoneypotManager`）**：本来就是纯 PacketEvents 发包生成的客户端假人，只借了 `Bukkit.getScheduler()`。改成 `getScheduler().getAsyncScheduler()`，逻辑一行未动。

**`InvalidPlaceFace`**：上游在 v2.3.74 里自己做了一个同名同类（`scaffolding.InvalidPlaceFace`，判 `faceId < 0 || > 5`，1.8 特判 255），和本地那份功能重复。删掉本地的，用上游的——它的 `place.resync()` 比手动取消包更干净。

### 31.5 构建

Fabric 分支的 loom 插件要求 Java 25，而工程 toolchain 是 21，配置阶段就会失败。`settings.gradle.kts` 加了开关：

```kotlin
if (System.getenv("GRIM_SKIP_FABRIC") == null) {
    include("fabric")
    ...
}
```

只出 Bukkit jar 时：

```bash
GRIM_SKIP_FABRIC=1 ./gradlew :bukkit:shadowJar
```

### 31.6 验证

| 项目 | 结果 |
| --- | --- |
| `:common:compileJava` | BUILD SUCCESSFUL |
| `:common:test` | BUILD SUCCESSFUL（上游单元测试全过） |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-9c52264.jar`，13,391,034 字节，md5 `3b524236825b06a74c1c9b69edbb01f9` |
| 检测类总数 | 194（上游 127 + 自定义 67） |
| `@CheckData` 重名 / `stableKey` 重名 | 0 / 0 |
| 注册但无监听接口的检查 | 0 |
| punishments 里的检测名与类名不一致 | 0（en / zh 双份） |

### 31.7 上游这轮带来的新检测

35 个，主要集中在包序与交互：

- **PacketOrder A–P（16 个）**：逐 tick 校验 C0F/C08/C09/C0A/C0B/C0C 的相对顺序
- **Chat A–D（4 个）**：聊天包速率与内容异常
- **Interact 系列（3 个）**：`InvalidInteractTarget`、`InvalidInteractCursor`、`SelfInteract`
- **InvalidPlaceCursor / InvalidPlaceFace**：放置光标与面 id 越界
- **BadPacketsB / J / Z**、**CrashI**、**SprintG**、**TimerLimit**、**VehicleE / F / Timer**

其中 `PacketOrder` 系列与本地 68 项里的 `AttackFlood`、`PlaceItemMismatch`、`AttackInvalidEntity` 互补：上游管"顺序"，本地管"数量与内容"。

---

## 三十二、acault / BMW / 新Lizz 三条 LiquidBounce 分支逆向（第二十二轮）

三个蓝奏云包解包后发现全部是 LiquidBounce 分支，其中 acault（26.3）与 BMW（1.21.4）带有一整套按名字直指 Grim 的绕过模块。详细逆向见 `GrimAC-客户端逆向-acault-BMW-Lizz.md`。

### 32.1 样本

| 包 | 平台 | 核心 | 自定义类 |
| --- | --- | --- | --- |
| `acault b11.1.zip` | Fabric 26.3 | `liquidbounce-0.42.1.jar` | 268 |
| `BMWClient.rar` | Fabric 1.21.4 | `BMWClient-2026.08.15.jar` | 139 |
| `新Lizz.zip` | Forge 1.8.9 | `lizz-b3.2.jar` | 标准 LB 模块表 |

三者均未混淆。`acault` 里的 `acault/viapacketfix/ModuleViaPacketFix.class` 即此前收到的 `gp.pro.ModuleViaPacketFix` 源码的原型。

### 32.2 命中的空白

acault 的 `GrimNoSlow` 有三条实现：`Drop`（`stopUsingItem()` 发 C0F，非 `DROP_ITEM`）、`Half`（每 3 tick 重入）、`NoC0F`（取消 C0F → 切手 → 全速）。前者躲开 `ItemUseDropCycle`（只认 `DROP_ITEM`），后者躲开 `UseItemHandSwap`（只认同 sequence 换手）。

acault 的 `GrimSpeed` 发真实 C08 骗 `isSlowedByUsingItem()`，再全速跑；配合 `NoC03` 冻结位置后，`NoSlow` 的预测链拿不到位移，offset 不成立。

### 32.3 新增两条检测

| 检测 | 位置 | 判据 |
| --- | --- | --- |
| `ItemUseAbortCycle` | `badpackets` | 使用后 250ms 内被 C0F/切手中断，900ms 内重启，10s 内累计 4 次 |
| `SprintWhileUsing` | `movement` | 服务端认为在使用物品 + 疾跑 + 水平速度 > 0.15，连续 3 tick |

`SprintWhileUsing` 不依赖预测，因此位置包被 `NoC03` 抽走时仍然生效。

### 32.4 明确不做

- `GrimVelocity: JumpReset`：1.8 击退 +0.4Y 与跳跃 0.42Y 同形，不可区分
- `GrimVelocity: AttackSlow`：攻击前松 W 吃击退是合法技巧
- `NoC03` 本体：静止转身本就发 look-only 包，只覆盖放行瞬间的 burst（已有 `FlyingPacketBurst`）
- `ModuleSmoothSetback`：纯渲染平滑

### 32.5 验证

| 项目 | 结果 |
| --- | --- |
| `:common:compileJava` | BUILD SUCCESSFUL |
| `:bukkit:build -x test` | BUILD SUCCESSFUL |
| 仿真 `sim_acault_bypass.py` | 12/12 通过 |
| 产物 | `grimac-bukkit-2.3.74-31e3768.jar`，13,396,536 字节 |
| SHA-256 | `6f1387477bd330ed1c58b55560027f44a98c7edc245fed66de7490a7c0411d98` |
| 检测总数 | 196 |
| `@CheckData` 重名 / `HARDENED_CHECKS` 失配 | 0 / 0 |

---

## 三十三、五个 GrimAC 改版分支的评估与两条移植（第二十三轮）

按 star 排序列出 `GrimAnticheat/Grim` 的 100 个 fork，取其中仍有实质提交的 5 个逐份比对，另用一份绕过合集做交叉验证。完整表格见 `GrimAC-魔改分支评估.md`。

### 33.1 结论：只有两条能用

| 仓库 | 分支 | ★ | 独有检测 | 实际可用 |
| --- | --- | ---: | ---: | --- |
| `Axionize/LightningGrim` | `lightning` | 135 | 10 | 0（三个"新检测"是空类体，`setback=20/30`） |
| `kaelusai/GroundedGrim` | `2.0` | 19 | 29 | 1（`FreezeDetector`） |
| `TheJvex/Grom` | `1.0.1` | 6 | 24 | 0（`KAZero.runCheck` 整段被注释） |
| `MrTeamproYT/StormGrim` | `2.0` | 2 | 124 | 0（全部依赖 1.9+ 包） |
| `Upwqrd/LegacyGrim` | `1.21.11` | 4 | 0 | 上游快照 |

### 33.2 `FrozenAttack`

静默 ≥1400ms 期间仍有 ≥3 次间隔合理的攻击，且事务回执在静默后仍有更新 → flag **并取消攻击包**。

对应 LiquidBounce `Velocity: Grim2371`：取消速度包 → 冻结出站队列 → 朝下交互买延迟 → 解冻。冻结期间攻击照发，服务端按几何拒绝，就是"打了人没伤害"。

与 `BadPacketsR`（2000ms、纯 flag）、`MovementSilenceWithActions`（任意动作、纯 flag）互补：这条是攻击专用、能即时阻断。

### 33.3 `FlyingToggleFlood`

裸 `C03` 连续出现、间隔 ≤120ms，`onGround` 翻转一组、连续三个一组，累计三组 → flag + 拉回。

对应 Rise `SpeedBhop` 的双 C03。`FlyingPacketBurst` 只数带位置的包，`BadPacketsE` 要 20 个 flying，都漏了它。

### 33.4 拒绝清单（摘要）

`InventoryA`–`G`（1.8 开背包不发包，`GuiAction` 已覆盖）、`BehaviorA`（pitch 恰为 0 就 flag，误报机器）、`AimGCD`（依赖分支私有 `AimProcessor`，与现有三条旋转检测重叠）、`AutoclickerA`–`G`（40 样本统计型）、`AirStuck`（与 `BadPacketsR` 同义）、`BlockFlyGhost`（`GhostBlockMitigation` 已覆盖）、`EntityPierce`/`WallHit`/`BadPacketsW`（空壳）、StormGrim 全部（副手/水晶/`fallDistance`/`START_FALL_FLYING`/疾跑开关包均为 1.9+）。

### 33.5 绕过合集交叉验证

14 份绕过源码：11 份已有检测命中（其中 3 份靠这一轮新增的两条），1 份依赖 1.9+ 潜影盒，2 份是别的反作弊的。

### 33.6 验证

| 项目 | 结果 |
| --- | --- |
| `:common:compileJava` / `:bukkit:build` | 均 BUILD SUCCESSFUL |
| 仿真 `sim_fork_borrow.py` | 15 / 15 |
| 检测总数 | 196 → 198 |
| `@CheckData` 重名 / `HARDENED_CHECKS` 失配 | 0 / 0 |
| 产物 | 13,402,695 字节 |
| SHA-256 | `4393c46d1a6bd04d3ba7060ba9f301dae60e0889206a396e676b7efe10f515f9` |

---

## 三十四、PojavBounceNew 0.43.0 第六轮源码（第二十四轮）

与上两次上传的源码做整树 diff：新增 `ModuleBlockHit`、`ModuleSilentAura`、`ModuleAimAssist`、`ModuleSpeedTelly`，改动 `ModuleTelly` / `ModuleSaveArmor` / `NewRender`，其余 `gp/pro` 模块未变。详细见 `GrimAC-PojavBounce第六轮分析.md`。

### 34.1 26.x 攻击包盲区（本轮最重要修复）

MC 26.x 把攻击拆成独立 `ServerboundAttackPacket` → PacketEvents `Play.Client.ATTACK`，不再走 `INTERACT_ENTITY(action=ATTACK)`。上游 `PacketPlayerAttack` 已兼容，但加固版自研检测只判旧包，共 15 条对 26.3 客户端失效：`FrozenAttack`、`AttackDirection`、`AttackThroughWall`、`AttackFlood`、`AttackInvalidEntity`、`KeepSprintB`、`CriticalsAttackSync`、`VelocityAttackAbuse`、`SprintToggleSpam`、`AimSnapTracking`、`TeleportAuraPath`、`HoneypotBot`、`GuiAction`、`MovementSilenceWithActions`、`FlyingToggleFlood`。

新增 `utils/AttackPacketUtil`（`isAttack` / `getEntityId` / `actionName`），15 个检测全部统一改为调用它。

### 34.2 新增两条检测

| 检测 | 位置 | 判据 |
| --- | --- | --- |
| `BlockHitAttackCycle` | `badpackets` | 松开使用物品 ≤120ms 内攻击 → ≤500ms 内重新使用，10s 内 4 次循环；1.9 以下跳过（1.8 剑格挡合法） |
| `FakeCritPacket` | `groundspoof` | 同 tick（≤35ms）内 P0→P1（偏移 0.02~0.6）→P2（还原 ±0.02）且 ATTACK 在 P1-P2 之间，5s 内 2 次 |

对应第六轮的 `ModuleBlockHit` / `KillAuraAutoBlock(BLOCKHIT)` 与 `ModuleArmorBreak(MultiHit)` / LB `Criticals` 包模式。

### 34.3 明确不做

`AimAssist`（legit 风格，与人类不可区分）、`SilentAura`（已由旋转检测与修复后的 `AttackFlood` 覆盖）、`SpeedTelly`（`FastPlace`/`BridgeCadence`/`TellyRotationPhase` 已覆盖）、`LegitTelly` 第六轮改动（走原版 `startUseItem` 与按键）、`GpReduceGate`、`NoGui`、`SaveArmor`。

### 34.4 验证

| 项目 | 结果 |
| --- | --- |
| `:common:compileJava` / `:bukkit:build` | 均 BUILD SUCCESSFUL |
| 仿真 `sim_pb6.py` | 22 / 22 |
| 检测总数 | 198 → 200 |
| `HARDENED_CHECKS` 失配 / 重复 | 0 / 0（共 74 项） |
| 产物 | 13,408,332 字节 |
| SHA-256 | `1c82ef5061e8bf7ca74aac27db1ffec231b803c82984ac43baf8513a7f005d82` |

---

## 三十五、OpenNilore 开源客户端分析（第二十五轮）

仓库：`github.com/Pickbowen/OpenNilore`，Minecraft **NeoForge 1.21.11** 客户端（`tech.nilore`，Java 22）。分发方式是 `OpenNiloreLoader.exe` 把 `OpenNilore.dll` 手动映射进 `javaw.exe`，DLL 再通过 JVMTI `RetransformClasses` 注入 jar 并替换 31 个原 Mixin 为自研 ASM patch（`tech.nilore.asm.patch.impl`），混淆只改类名不改方法名。客户端共 98 个模块源码文件，战斗/移动/杂项核心与反作弊相关的是 Aura、Velocity、Criticals、NoFall、Disabler、Blink、Stuck、Scaffold、FastPlace、AutoClicker、AntiBots。

### 35.1 专门针对 Grim 的 Disabler

`tech.nilore.modules.impl.misc.Disabler` 的选项名直接写 Grim，说明作者按 Grim 的检测实现逐条做了自删式规避（客户端主动不发会触发检查的包，而不是伪造数据）：

| 选项 | 行为 | Grim 侧现状 |
| --- | --- | --- |
| Grim BadPacketsA | 取消连续重复的 SetCarriedItem 包 | 上游 BadPacketsA 有效，客户端只能自删 |
| Grim BadPacketsB / W | 取消攻击自己 / 攻击客户端不存在的实体的 Interact 包 | 本地 `AttackInvalidEntity` 有效 |
| Grim BadPacketsD / F / P / Y | 取消越界 pitch / 重复 sprint 状态 / 非法点击按钮 / 越界槽位 | 上游对应检查有效 |
| Grim Inventory Sprint | 打开容器点击/关闭前发 STOP_SPRINTING，之后补发 START_SPRINTING | 上游物品栏移动检查有效 |
| Grim Duplicate Look | yaw 重复时加 `nextFloat(1e-4, 1e-3)` | 本地 `AimSubMouseStep` 覆盖（注释即点名 OpenNilore/Nucleus） |
| ACA Aim Step | 一轴静止另一轴 >1° 时，给静止轴加 `1e-4` | 同上，`AimSubMouseStep` 连续 4 次 <0.004 即 flag |
| ACA Equal Rotation | 两轴完全不变时加 `0.001 / 0.0001` | 同上 |
| ACA Perfect Rotation | 步长为 0.1/0.25 整倍数时加 `1e-4 ~ ulp` | 同上；`RotationGridNoise` 另抓 90° 网格噪声 |
| Grim Post | 出站包延迟到 tick 末尾统一 flush | 包序检测只看到正常顺序，无绕过收益 |
| Interact 窗口 | `startUseItem` 期间把玩家 yaw/pitch 临时改成 tick 目标角，并冻结运动包的旋转改写，保证 UseItem 包与移动包**完全相等** | 正是被上游 `BadPacketsJ` 逼出来的对齐（`ItemUseDispatcher` 注释明确写 `BadPacketsJ` 用 float 精确比较） |

Aura 的 `jitter()` 在原角度上叠加 yaw ±0.002、pitch ±0.001 的随机噪声，注释写明是破坏 "step-like aim / 未动轴" 家族检测——`AimSubMouseStep` 的 0.004 上限与 4 次连续要求正好覆盖这类噪声（真实鼠标最小步长 0.0096°）。

### 35.2 两条新的加固

**1）新检测 `ElytraNoFall`（`groundspoof`，stableKey `grim.hardened.elytra_no_fall`）**

OpenNilore 的 `NoFall` 只在 `fallDistance >= 3` 后触发，走的是鞘翅路线：

1. 本地落地那一刻发送 `START_FALL_FLYING`（`ENTITY_ACTION`）；
2. `setPos(y + 0.001)` 并取消之后 3 tick 内所有 `onGround=true` 的移动包；
3. 按下跳跃 1 tick 让 `ElytraB`（无跳跃输入起滑翔）保持沉默；此时服务器侧未曾在落地包上声称 onGround，所以 `ElytraF` 也不触发；随后预测引擎看到"贴地滑翔"能正常落地，不会产生 offset。

判据：开启鞘翅前连续位置包的下落速度 `dy <= -0.35`/包（快速下落中），开启后**首个位置包**记为基准高度，若在 `1200ms` 内出现 `onGround=true` 且落地高度与基准高度差 `<= 0.06`、期间从未下探超过 `0.10`，记 1 次；`12s` 内 2 次即 flag。真实滑翔要么滑走在窗口外落地，要么持续下沉超过阈值，不会被判。配置项：`min-fall-speed / max-net-y / max-drop / max-window-ms / max-move-age-ms / min-hits / hit-window-ms / flag-cooldown-ms / join-grace-ms / setbackvl / decay`（en/zh 双份）。

**2）蜜罐 Tab 项显示名加固（`HoneypotManager`）**

OpenNilore `AntiBots` 的机器人判定：

```java
entry.displayName() != null && entry.displayName().getSiblings().isEmpty()
        && entry.gameMode() == GameType.SURVIVAL
```

命中后把该 UUID 记入 `uuids`，等 `ADD_ENTITY(PLAYER)` 用同一 UUID 生成实体时把实体 id 加进 `ids`——`Aura.isValidTarget()` 与 `Blink.isPlayerNear()` 都会跳过 `isBot` 实体。通过后还能看到聊天栏 "Bot Detected!"，等于把蜜罐废掉。

原蜜罐的 Tab 项是 `Component.text(name)`，兄弟列表为空，正好命中；现改为：

```java
private static Component decoyDisplayName(UserProfile profile) {
    return Component.text("").append(Component.text(profile.getName()));
}
```

渲染文本仍是玩家名，但 `getSiblings().size() == 1`，不再被这条启发式命中；`ADD_PLAYER` 与 `REMOVE_PLAYER` 两处统一使用。之前已有的"立即发出 SWING 主手动画"继续对抗 `AntiBots` 的 BedWars 加入时间启发式。

### 35.3 其余模块为何不再新增检测

| 模块 | 机制 | 现有覆盖 |
| --- | --- | --- |
| Velocity（Delay） | 收到 `SetEntityMotion` 后用 `ServerPacketManager` 扣住全部入站包，期间每 tick 攻击并把自身水平速度乘 0.6，再逐包放行 | `KnockbackHandler` + `VelocityAttackAbuse`；`ClientboundPingPacket`（事务）也照样被扣，`Transaction*` / `PingClockMismatch` 系列可见 |
| Criticals（Switch / Stuck / Packet） | Switch 是切槽用更好的剑；Stuck 冻结 deltaMovement 与 fallDistance 维持暴击；Packet 是下落时停 sprint | `HeldSlot*Cycle`、预测 offset（空中静止）、`FakeCritPacket` / `GroundRiseCriticals`；Packet 模式等于手动松 sprint，不算绕过 |
| Blink | 取消全部出站包入队，受击/危险时每 tick 释放 10 个 | `PacketBufferFlush`（静默后突发）+ `MovementSilenceWithActions` |
| Stuck | 冻结运动并每 60 tick 发 `START_FALL_FLYING` | 预测悬停 + `FlyYSig`；无新的独立签名 |
| FastPlace / AutoClicker | `rightClickDelay=0`，CPS 最高 25，DBC/Human 抖动 | 上游 `FastPlace`、`AttackIntervalLock`、`AttackFlood` |
| 1.21.11 专用服务端事务探测 | `ServerUtils.grimTransactionCount` 统计 `ClientboundPingPacket` | 只用来显示/判断是否 Grim 服，不改变行为 |

### 35.4 验证

| 项目 | 结果 |
| --- | --- |
| `sim_onnilore.py` | **26/26 通过**（两次下落 flag、冷却、真实下沉滑翔不判、滑走窗口过期、onGround 开启忽略、慢速下落、陈旧包、传送重置、旁观/创造/载具/死亡、进服宽限、1.8.9 忽略、窗口重置、高落点不判、下探超限不判、AntiBots 启发式命中/修复对照） |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-31e3768.jar`，13,412,903 字节，SHA-256 `9a0998fe48fcd8196bb4479911c5e93397f09e1d763ad0e007d9c6d8dd0f7220`，md5 `34efaf8c6fae61d0603aa45d1661a541` |
| 检测类总数 | 201（上游 127 + 自定义 74），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 75 项，无重复、无失配 |
| YAML / jar | en/zh config 与 punishments 解析通过，`unzip -t` 通过，`ElytraNoFall.class` 与配置段在包内 |

> 沙箱没有真实 Minecraft 服务端/客户端，本轮仍是编译、字节码、配置与纯逻辑仿真验证，未在实服运行。

---

## 三十六、蓝奏云文件夹五样本分析（第二十六轮）

来源：`https://wwbcp.lanzoul.com/b01i63jsif`，提取码 `5phd`。该链接是蓝奏云**文件夹**（`/b...`）分享页，不是单文件页：需要先 `POST /filemoreajax.php?file=<fid>`（带页面里的 `uid/puid/t/k/pwd/ls`）拿到文件列表，再对每个子文件打开内嵌 `iframe`（`/fn?...`），读取 `ajaxfiles.php?file=<fid>` 的 `websignkey/ajaxdata` 与 `wp_sign`，最后 `POST /ajaxfiles.php` 换直链。五个文件全部保存在 `/root/clients/r5/`：

| 文件 | 大小 | 性质 |
| --- | --- | --- |
| `AohackClient-Pro1.2BetaPro.jar` | 1.0 MB | Fabric 客户端 `nightclient.prov16`，功能极简 |
| `EdIAS-Fabric1.21.10-ByHakuri1337.jar` | 307 KB | In-Game Account Switcher 改版，账号管理，非作弊 |
| `optimizesouthnextgen.jar` | 2.9 MB | `com.optimizesouthnextgen`，TimerBypass + 杂项 |
| `src.zip` | 28.6 MB | `today.lyasim`（Lysim）客户端全量源码，272 个 Java 文件 |
| `remix-1.21.11-master.zip` | 10.8 MB | `cn.remix` Remix 1.21.11 客户端源码，177 个 Java 文件 |

### 36.1 AohackClient / optimizesouthnextgen / EdIAS

**AohackClient**（CFR 反编译到 `dec/aohack/`）：只有 Fly、Killaura、TPaura、AutoBridge、AutoRotate 五个功能，没有任何反作弊判断。`Killaura` 4.5 格、180ms 间隔、直接 `setYaw/setPitch` 指向眼睛；`TPaura` 6 格内直接向目标坐标发 `PositionAndOnGround(onGround=true)`、`setPosition` 后攻击；`Fly` 直接改 `abilities.flying/allowFlying` 并每 tick 发 `OnGroundOnly(true)`。这些都在现有 `TeleportAuraPath`、`Reach`、`AttackThroughWall`、`FlyYSig`、`FlyStationaryPacket` 的判据内，没有新的绕过面。

**OptimizeSouthNextGen**（`dec/opt/`）：主体是 `CrkMod/CRKCore`（JNI 内存/授权，和反作弊无关）与 `TimerModule`。它的 `TimerBypass` 线程每轮发一个 `class_5911`（`OnGroundOnly`）当作所谓 "transaction"，随后在 50ms 内连发 `packetsPerTransaction=20` 个同坐标移动包，再按 `timerSpeed=5.0` 调客户端计时。服务端看到的是同坐标位置包洪流：已由 `Timer` / `TimerLimit` 与已有的 `ZeroDistancePositionSync` 覆盖，本轮在仿真里补了回归用例。

**EdIAS** 是 `ru.vidtu.ias`（In-Game Account Switcher）Fabric 移植，只有微软登录/账号切换，无战斗或移动模块，无检测需求。

**Remix 1.21.11**（`cn.remix`）：Disabler 是 Sentinel/CubeCraft 专用（收到 `PlayerPositionLookS2CPacket` 后扣住 KeepAlive/Pong、取消 `START_SPRINTING`），和 Grim 无关；`Criticals` 的 NCP 模式（`+2.7e-7`）由 `MicroYOffset` 覆盖，Packet/Strict 的 0.0625 往返由 `FakeCritPacket` 与预测 offset 覆盖；`Regen` 在血量低时每 tick 连发 5 个同坐标 `Full` 包，已被 `ZeroDistancePositionSync` 命中（仿真验证 2 flag/10 包）；`GhostHand` 穿墙交互、`ChestStealer/InventoryManager` 的 `ClickSlot` 连点分别由 `InvalidInteractCursor`/`AttackThroughWall` 与 `InventoryPacketDesync` 覆盖；`FastWeb` 的 GrimAC 0.6 横移由 `CobwebSpeed` 覆盖。没有新增检测。

### 36.2 Lyasim（`today.lyasim`）针对 Grim 的模式

Lysim 是目前这批里最完整的一个，多个模块的枚举值直接写 Grim：

- `Disabler`：`Grim BadPacketsA`（取消重复 `UpdateSelectedSlot`）、`Grim Duplicate RotPlace`（同一旋转增量连续出现时加 `0.001~0.010` 随机抖动）、`ACA Fast Switch`（跨多格切槽时逐格补发中间 `C09`）、`ACA Aim Step`（静止轴加 `gaussian*0.001`）、`ACA Perfect Rotation`（步长是 `5.625°` 倍数时加 `gaussian*0.005`）、`Grim Post`（tick 末统一 flush）、`Themis Blink`（200ms 发一次 `CommonPong`）、加 CubeCraft/Miniblox 分支。
- `NoFall` 的 `GrimAC1.9+` 模式：下落且下方有实体方块时把 `fallDistance` 清零、标记 `grimACTriggered`，之后每个 `MotionEvent` 把 Y 速度清零并把发包 Y 改成 `event.getY() - 0.098`，持续按住跳跃键，直到收到 `PlayerPositionLookS2CPacket` 才解除。净效果是服务端看到 `onGround=false`、每 tick 固定下降 `0.0784 + 0.098 = 0.1764` 格，完全没有重力加速度。
- `Velocity` 的 `GrimAC` / `Legacy GrimAC` 模式：收到自身 `EntityVelocityUpdateS2CPacket` 且 `velocityY>0` 时，`GrimAC` 在未落地时挂起**双向**队列（入站只放行白名单包，出站移动包全部扣住），落地/超时/疾跑恢复后整队 flush，接着连续 5 tick 每 tick 攻击一次、每次把自身水平速度乘 0.6 并停疾跑；`Legacy GrimAC` 用 12 tick 的 `grimServerPackets` 延迟 + 旋转 JumpReset + 攻击降速。
- `NoSlow` 的 `GrimAC1.9+`：进入 `ARMED` 后等 `CommonPingS2CPacket`（C0F）再发 `SWAP_ITEM_WITH_OFFHAND`，在 2 tick blink 内排队入站 `CommonPing`、自身 velocity、45 槽更新，切到 `EATING` 后保持使用状态；`RELEASE_USE_ITEM` 会被取消/延期，收包 `CommonPing` 与 velocity 被扣下。
- `InvManager` 的 `Spoof Mode: GrimAC`：开着物品栏时在移动包前单独补发 `CloseHandledScreen` 而不真正关界面，让客户端继续整理；`Scaffold` 的 `RotationMode: GrimAC` 在移动中维持 ±100° 侧向 yaw 的放置旋转；`Backtrack` 扣住入站实体/方块包 100~150ms；`AntiVoid` 带珍珠/脚手架状态机。

逐项对照现有 201 个检测后，`GrimAC Duplicate RotPlace`/`ACA Aim Step`/`Perfect Rotation` 有 `AimSubMouseStep`、`RotationGridNoise`、`RotationJitterPattern` 覆盖；`Grim Post`/Blink/队列 flush 有 `PacketBufferFlush`、`MovementSilenceWithActions`、`TransactionBacklogBurst`；NoSlow 的入站 C0F 饥饿由 `TransactionStarve`（800ms + 12 个移动包）覆盖，换手/中止由 `ItemUseAbortCycle`、`UseItemHandSwap` 覆盖；Velocity 新模式的攻击降速由 `VelocityAttackAbuse` 覆盖。剩下两处是现有检查的盲区，本轮补上。

### 36.3 新检测一：`HeldSlotIntermediateChain`（`badpackets`）

针对 `Disabler` 的 `ACA Fast Switch`。`sendIntermediateSlots(from, to)` 在 `|from - to| > 1`（且非 0↔8 回绕）时逐个发送 `from±1 ... to`，例如 0→5 会在同一 tick 连发 `C09(1), C09(2), C09(3), C09(4), C09(5)`。原版只有一次 `C09(5)`。

已有两条切槽检测都不覆盖这种"单调走到另一格"的形状：`HeldSlotBurstCycle` 要求最终回到起始槽、`HeldSlotRoundTripCycle` 要求 A→B→A。新检测跟踪相邻两次 `HELD_ITEM_CHANGE`：间隔 `<= 20ms` 且槽位差恰为 `±1` 时视为同一条链，链长达到 3 即记一条链，5 秒内累计 2 条链 flag。普通滚轮/数字键切换相邻槽至少隔一个客户端 tick（50ms），且不会连发 3 个包；非相邻跳变、间隔过大的链和跨重置窗口的链均不计数。

配置：`window-ms 20`、`min-changes 3`、`min-chains 2`、`reset-ms 5000`、`setbackvl 6`、`decay 0.15`（en/zh 双份）。

### 36.4 新检测二：`NoFallDescentSpoof`（`groundspoof`）

针对 `NoFall` 的 `GrimAC1.9+` 模式。客户端每 tick 清零 Y 速度并额外减 0.098，服务端收到的是连续等差的 `dy = -0.1764`、`onGround = false`。原版物理下落速度从 0.0784 开始每 tick 增加约 0.078，直到逼近终端速度 3.92，不可能连续 5 个位置包增量完全一致。

检测只看带位置变化的飞行包：前后两个包都声明 `onGround=false` 时计算 `dy`，要求 `-0.75 <= dy <= -0.05` 且与本次连续段首个 `dy` 的差 `<= 0.01`，连续 5 次且整段下降 `>= 0.4` 格即 `flagWithSetback`，3 秒冷却。以下情况重置或豁免：传送、1.17 重复包、载具、鞘翅/滑翔、创造飞行、攀爬、水/岩浆、三叉戟激流、缓降/漂浮药水、未加载区块、进服 5 秒宽限、水平碰撞（蜂蜜块下滑）、包间隔 `>250ms`。终端速度（3.92）高于 `max-speed 0.75` 不命中，蜘蛛网的下落速度低于 `min-speed` 不命中。

配置：`min-speed 0.05`、`max-speed 0.75`、`dy-tolerance 0.01`、`min-ticks 5`、`min-drop 0.4`、`max-move-age-ms 250`、`flag-cooldown-ms 3000`、`join-grace-ms 5000`、`setbackvl 8`、`decay 0.15`（en/zh 双份）。

两项检测均加入 `CheckManager`、`PunishmentManager.HARDENED_CHECKS` 以及 en/zh `punishments.yml` 的 `Hardened` 组。

### 36.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r5.py` | **40/40 通过**（Fast Switch 链×2/单链/原版直切/滚轮相邻/非相邻跳变/断链/跨重置；NoFall 0.1764 与 0.098 常量下降、原版加速下落、终端速度、缓降豁免、落地重置、水/岩浆/滑翔/攀爬/载具/激流/漂浮/飞行豁免、水平碰撞、传送、1.17 重复、进服宽限、蜘蛛网、抖动、包间隔、冷却、仅地面包重置；另含 `ZeroDistancePositionSync` 对 Remix Regen 与 OptimizeSouth TimerBurst 的回归） |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-31e3768.jar`，13,419,228 字节，SHA-256 `c1fcf465e997ce86e9ef769b968ccfe67e3c7f7ba3145824a1551e92e90a7b2d`，md5 `b454d0837cfe9cfbe662c090ae5e072b` |
| 检测类总数 | 203（上游 127 + 自定义 76），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 77 项，无重复、无失配 |
| YAML / jar | en/zh config 与 punishments 解析通过，`unzip -t` 通过，两个新类与配置段在包内 |

> 沙箱没有真实 Minecraft 服务端/客户端，本轮仍是编译、字节码、配置与纯逻辑仿真验证，未在实服运行。

---

## 三十七、PojavBounceNew Nextgen 源码分析（第二十七轮）

来源：`https://wwbcp.lanzoul.com/iGcjE4jwhe5c`，密码 `gyr9`，包名 `Pojavbouncenew-Nextgen-586ed54410e6694dda2dfbcba37ef825de4cb3eb.zip`。与上一轮第六轮源码逐文件比较：Java 文件 384 个（新增音频/DSP、渲染/ClickGUI、Android 光标等），Kotlin 文件 1504 个（502 个改动、65 个新增/删除），核心变化是把 `gp.pro` 注入包移除、新增 Hachimi 全套模块和若干 Grim 专用模块。产物保存在 `/root/clients/r6/`。

### 37.1 新增的 Grim 专用模块

| 模块 | 机制 | 处理 |
| --- | --- | --- |
| `VelocityGrim2371` | 取消击退包，冻结入站包，向脚下上方方块发 `UseItemOn` + pitch 90，等待 ping 与方块更新，最多 20 tick | 已有 `DamageFootUse` 覆盖（同一签名，第三十轮已加） |
| `VelocityGrim2344` | 取消击退后连发 1 或 4 个同坐标 `PosRot`，再对脚下位置发 `STOP_DESTROY_BLOCK`（从未 `START`），利用 Grim issue #1133 的 duplicate exempt | **本轮新增 `VelocityDigExempt`** |
| `HachimiVelocity GrimPacket` | 同上，`STOP_DESTROY_BLOCK` 目标改为玩家包围箱膨胀范围内任意实心方块（可相邻） | 同上，`VelocityDigExempt` 同时覆盖 |
| `HachimiVelocity Grim`（静态地面） | 静止/头卡/贴墙时直接取消击退，`LagPause` 传送冷却、`PearlPass` 配合相位 | 由 `KnockbackHandler` 预测击退校验覆盖；产生 resync 包时另命中 `VelocityDigExempt` |
| `NoSlowSharedGrim2371` | 持续使用物品期间每 2 tick 重发 `USE_ITEM`（新 sequence），不发送 `RELEASE_USE_ITEM`，利用 issue #2216 重置减速状态 | **本轮新增 `UseItemRestart`** |
| `NoSlowSharedGrim2360` | 主手使用期间每 tick 发 OFF_HAND `USE_ITEM`（sequence 0） | 同上，`UseItemRestart` 按跨手重启计数 |
| `NoSlowSharedGrim2364MC18` | 1.8 用 `C09` 三连（`slot%8+1, slot%7+2, slot`）重置使用状态 | 已有 `HeldSlotBurstCycle` 覆盖（链式计数最终回到首槽） |
| `SpeedGrimCollide` | 每 tick 按半径 0.5 内可碰撞实体数量给自己叠 `0.08` 前向 `push`，吃 Grim 每实体 0.08 的水平不确定度 | **本轮新增 `CollisionSpeedBoost`** |
| `DisablerGrimSpectate` | 床战观战后 `abilities.flying` 为真时扣住 `ClientboundPlayerPositionPacket` 与所有 `ClientboundPingPacket`，同时发 `ServerboundPongPacket(0)` | 已有 `TransactionBypass`（虚假 pong 5 次即标记）、`TransactionStarve`、`BadPacketsN` 覆盖 |
| `NoFallGrim2371` | 下落 >2.5 格时取消落地位置包，改发 `StatusOnly(onGround=true)`，并按住跳跃直到落地 | 已有 `NoFall`（无位置 onGround 且不贴地即 flag）与 `GroundSpoof` 覆盖 |
| `FlyGrim2373Jan15` | 滞空 3 tick 或收到 `SetEntityMotion` 后每 tick 发 `START_FALL_FLYING`，并用 Blink 扣住 ping | 已有 `FlyElytraAbuse`（每 2 tick 重复展开）、`ElytraA` 与 `TransactionBacklogBurst` 覆盖 |
| `FlyGrim2859V` | 每 tick 把客户端位置临时偏移 `(+1152, +1152)` 进入未加载区块，发包后还原，timer 0.446 | 已有 `FlyUnloadedChunk`（256 格以上跳变）覆盖 |
| `NoWebGrimBreak` | 碰到蜘蛛网即发 `START → ABORT → FINISH` 同 tick 三连并本地删方块 | 已有 `NoWebSequenceAbuse` 覆盖 |
| `ModuleTimeShift`（Regen/Zoot 合并） | 1.8 服务器上按血量差把客户端计时提高到最高 200 倍，每 tick 连发多个 `FULL` 移动包 | 已有 `Timer`/`TimerLimit`、`FlyingPacketBurst`（单 tick >3 包）、`ZeroDistancePositionSync` 覆盖 |
| `ModuleTimerRange` | 靠近敌人时把计时器调到 2.0 再以 0.9/0.95/0.99 回补，收到传送包暂停 | 已有 `Timer` 在首个 2x 突发即累计透支并标记（`limitFallBehind` 不允许跨漂移存额度） |
| `ModuleHachimiPhase` Pearl | 静默 `PosRot` + 新 sequence `USE_ITEM` 投珍珠卡墙 | 由 `PhaseTeleportPair`、`BadPacketsN`、`NoFall` 组合覆盖；未发现新的独立签名 |
| `ModuleAutoClicker` / `ModuleArmorBreak` / `ClickTp` | 普通连点、背包 `SWAP` 换武器破甲、Vulcan 专用点击传送 | 分别由 `AttackIntervalLock`/`AttackFlood`、现有物品栏检查、`TeleportAuraPath` 覆盖；`ClickTp` 明示仅 Vulcan |

### 37.2 新检测一：`VelocityDigExempt`（`badpackets`）

抓 `VelocityGrim2344`（Grim issue #1133 duplicate exempt）与 `HachimiVelocity GrimPacket`：

- 追踪完整位置包相对上一位置包的位移，`distSq <= zero-distance-sq (0.0001)` 记为一次零位移同步，记录时间戳；
- 追踪 `START_DIGGING` 的方块位置作为当前挖掘目标；
- 收到 `FINISHED_DIGGING`：
  - 若同一方块有未过期的 `START_DIGGING`，视为正常并清除；
  - 否则，若 `sync-window-ms (150ms)` 内刚出现过零位移位置包，且该方块距玩家中心 `<= max-block-distance (3.5)` 格，则标记；
  - 传送、1.17 重复包、载具清空状态；进服 5 秒宽限；500ms 冷却。
- 与现有 `KnockbackSyncSpoof` 互补：后者要求零位移 + `START_DIGGING`，本检测针对 `STOP_DESTROY_BLOCK` 且无匹配 `START`；`ZeroDistancePositionSync` 只抓 4 包以上的零位移连发，`alternativeBypass=false`（只发 1 包）时由本检测命中。

### 37.3 新检测二：`UseItemRestart`（`badpackets`）

抓 `NoSlowSharedGrim2371` 与 `NoSlowSharedGrim2360`：

- 收到 `USE_ITEM`（或 1.8 `PLAYER_BLOCK_PLACEMENT` 的 `OTHER` 面，即使用物品）时，如果此前已处于"持续使用"状态、距上次使用在 `repeat-window-ms (1000ms)` 内且间隔 `>= min-gap-ms (20ms)`，计一次重启；`min-restarts (3)` 次后 `flagWithSetback`，`flag-cooldown-ms 2000ms`；
- 只有进入持续使用状态的物品才设置 active：`ItemBehaviour.canUse` 为真，或属于弓/弩/三叉戟/盾/药水/牛奶/蜂蜜瓶/金苹果/望远镜/山羊角/可食用物品；雪球、珍珠、水桶等瞬发物品不会激活，避免正常连丢误判；
- 原版一次右键同时尝试主手与副手的两个 `USE_ITEM` 间隔接近 0，被 `min-gap-ms` 过滤；
- `RELEASE_USE_ITEM`、`SWAP_ITEM_WITH_OFFHAND`、合法槽位切换（`HELD_ITEM_CHANGE 0..8`）均重置状态；进服 5 秒宽限。

### 37.4 新检测三：`CollisionSpeedBoost`（`movement`）

抓 `SpeedGrimCollide`：

- 仅看带位置变化的飞行包，按相邻包计算水平位移；包间隔须在 `20..120ms` 内（否则重置计数）；
- 排除创造/旁观、载具、滑翔、飞行、攀爬、水中/雨中、非 onGround、`player.speed > 0.135`（速度药水等属性加成）、脚下为冰/浮冰/蓝冰/霜冰/粘液块/蜂蜜块/灵魂沙/灵魂土、进服 5 秒、受伤 1.5 秒内；
- Grim 自身 `uncertaintyHandler.collidingEntities` 三次滑动窗口内最大实体数 `>= 1` 时，连续 `required-ticks (8)` 个包水平速度 `> min-speed (0.31 b/t)`（原版地面疾跑上限 0.2873）即 `flagWithSetback`，冷却 2 秒。

三项检测均加入 `CheckManager`、`PunishmentManager.HARDENED_CHECKS` 及 en/zh `punishments.yml` 的 `Hardened` 组，配置 en/zh 双份。

### 37.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r6.py` | **42/42 通过**（Grim2344 4 包/1 包、Hachimi 相邻方块、原版 START→FINISH、无零位移、远方块、传送/载具/进服宽限、冷却、跨方块、ABORT 后 FINISH、过期同步；Grim2371 同手重启、Grim2360 副手重启、单次使用、释放后重开、同 tick 双手、瞬发物品连丢、切槽重置、进服宽限、冷却、慢速、min-gap、3 次阈值；CollisionSpeedCollide 单/多实体加速、原版疾跑、速度药水、无碰撞实体、冰面、受伤宽限、腾空、中断连跑、大间隔、创造/载具/水、进服宽限、冷却、3 tick 窗口、8 增量阈值） |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-31e3768.jar`，13,431,372 字节，SHA-256 `4ea8a58dc6a6f469fdb8b3651e92df45becdc8d9924d645da674718c13ef050f`，md5 `c7ba84ee8373bbfea554190aa9230df5` |
| 检测类总数 | 206（上游 127 + 自定义 79），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 80 项，无重复、无失配 |
| YAML / jar | en/zh config 与 punishments 解析通过，`unzip -t` 通过，三个新类与配置段在包内 |

> 沙箱没有真实 Minecraft 服务端/客户端，本轮仍是编译、字节码、配置与纯逻辑仿真验证，未在实服运行。

---

## 三十八、自动搜寻 HackClient 源码脚本与 DigActionSequence（第二十八轮）

### 38.1 `hackclient_hunter.py`

新增 `/workspace/hackclient_hunter.py`，把“搜索 → 筛选 → 下载 → 初筛 → 报告”串成一条命令：

```bash
source /root/.codebuddy/skills/github-connector/scripts/get_token.sh github
python3 hackclient_hunter.py --outdir /root/clients/hunt --max-repos 15
```

- **搜索**：GitHub Repo Search 15 组关键词，含 `topic:minecraft-client` / `topic:minecraft-hack-client` / `topic:hacked-client` / `topic:minecraft-cheat`，以及 `minecraft hacked client`、`killaura`、`grim bypass`、`grimac bypass`、`anticheat bypass minecraft`、`hacked client 1.8.9`、`liquidbounce fork` 等；支持 `--query` 自定义、`--per-query`、`--min-stars`、`--max-size-kb`、`--include-forks`。
- **相关度过滤**：排除 DeFi/区块链/pentest/MCP 等无关 "hack" 仓库，要求命中 minecraft/forge/fabric/killaura/liquidbounce/grim 等特征或社区 topic；内置跳过 `GrimAnticheat/Grim`、`CCBlueX/LiquidBounce` 等已分析项目。第一版未过滤时 12 个候选里混入 4 个无关仓库，过滤后 15 个全部为 Minecraft 客户端/插件。
- **下载**：优先 codeload zip（200 MB 上限），失败回退 `git clone --depth 1`；`state.json` 记录已见仓库，重复运行不会重复下载。
- **初筛**：统计 Java/Kotlin 文件数与 LOC；按 combat / movement / exploit / ac_names / client 五类特征正则打分，单独统计 Grim/Verus/Disabler 命中，提取含 `grim` 的代码行作为证据。
- **输出**：`report.md`、`inventory.csv`、`inventory.json`、`candidates.txt`，下载源码位于 `<outdir>/src/<owner>__<repo>/`。

### 38.2 本轮下载样本与分析结论

| 仓库 | 关键发现 | 现有覆盖 / 处理 |
| --- | --- | --- |
| `randomguy3725/MoonLight`（1.8.9，2388 Java，37 万行） | `Disabler: GrimAC`（Post 延迟、Speed Mine、BadPackets F/G）、`NoSlowdown: GrimAC`、`NoWeb/NoFluid: GrimAC`、`Velocity: GrimAC`（Reduce / 1.17） | 1.17 击退由 `VelocityDigExempt`；Post 由 `PacketBufferFlush`/事务系列；NoSlow 由 `ItemUseDropCycle`/`DropItemFlood`/`UseItemFlood`；速度降倍由 `VelocityAttackAbuse`；**NoWeb/NoFluid 与 Speed Mine 的非法挖掘序列由本轮 `DigActionSequence` 覆盖** |
| `iM4dCat/Alien`（2b2t client） | `Velocity Grim/Wall`（击退后对头顶发 STOP_DESTROY）、`FastWeb Grim`（ABORT+STOP 蜘蛛网）、`NoSlow Grim`（副手 C09 三连 / 副手 UseItem）、`AutoMine`（STOP 后对 `pos.up(500)` 发 ABORT）、`PacketMine Grim`（同 tick `START→STOP→START→ABORT`）、`MoveFix Grim` | C09 三连由 `HeldSlotBurstCycle`；副手 UseItem 由 `UseItemRestart`；其余由 `DigActionSequence` 覆盖；MoveFix 属于客户端移动预测修正，无独立服务端签名 |
| `Cocolots/Aoba-Client`（463 Java） | 模块只标注 `AntiCheat.Grim` 可检测集合，没有 Grim 专项发包 | 通用模块由现有 `Speed`/`Fly`/`NoSlow`/`FastBreak` 等检测覆盖 |
| `MeteorClientPlus/MeteorPlus`、`Nekiplay/MeteorPlus` | `NoSlowPlus: Grim_1dot8` 每 tick 发 `C09(slot%8+1), C09(slot)`；`TimerPlus: Grim` | 切槽往返由 `HeldSlotRoundTripCycle`，计时由 `Timer`/`TimerLimit` 覆盖 |
| `Aspw-w/NightX-Client` | `AntiVelocity.kt` 仅注释提到 Grim；主体为 LiquidBounce 同源 | 已有检测覆盖 |
| `realnnpg/glazed`、`cqb13/Numby-hack`、`Team-Pepsi/pepsimod`、`Zgoly/Meteorist`、`hax0r31337/ProtoHax` | 仅零星 Grim 注释/字符串，无专项绕过 | 无需新增 |

### 38.3 新检测 `DigActionSequence`（`breaking`）

覆盖 MoonLight `NoWeb/NoFluid/Disabler Speed Mine`、Alien `FastWeb/Velocity/AutoMine/PacketMine` 这类“假挖掘序列”：

- 追踪每个位置最近的 `START_DESTROY_BLOCK`（30 秒有效）；
- 收到 `ABORT` 或 `FINISH` 但该位置没有有效 START → 违规（`abort-without-start` / `finish-without-start`）；
- `START → ABORT → FINISH` 在 100ms 内 → 违规；
- `FINISH` 后 100ms 内同一位置再次 `START` → 违规（`restart-after-finish`）；
- 同一位置 `FINISH` 后紧接着 `ABORT` → 命中无 START 分支；
- 2 次违规（8 秒窗口）才标记，1.5 秒冷却；创造/旁观豁免；传送、1.17 重复包、载具清空状态；进服 5 秒宽限。
- 与已有检测互补：`NoWebSequenceAbuse` 只抓带 START 的 START→ABORT→FINISH；`VelocityDigExempt` 要求先有零位移位置包；`BadPacketsL` 只管非挖掘动作的非法 face/坐标。

配置（en/zh 双份）：`max-start-age-ms 30000`、`sequence-window-ms 100`、`min-buffer 2`、`buffer-window-ms 8000`、`flag-cooldown-ms 1500`、`join-grace-ms 5000`、`setbackvl 8`、`decay 0.15`。已注册进 `CheckManager`、`HARDENED_CHECKS` 与 `punishments` 的 `Hardened` 组。

### 38.4 验证

| 项目 | 结果 |
| --- | --- |
| `sim_hunt.py` | **19/19 通过**（MoonLight NoWeb/NoFluid、Alien FastWeb/Velocity/AutoMine/PacketMine 单双序列、Speed Mine、原版 start-finish/start-abort/再次挖掘/连续两方块、创造/旁观、进服宽限、传送、载具、START-ABORT-FINISH、冷却） |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-4be6b30.jar`，13,434,842 字节，SHA-256 `cc77b655a4f56faa06783138f1446d4c430508b464e735243129336c3f9ee14c` |
| 检测类总数 | 207（上游 127 + 自定义 80），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 81 项，无重复、无失配 |
| YAML / jar | en/zh config 与 punishments 解析通过，`unzip -t` 通过，`DigActionSequence.class` 与配置段在包内 |

> 沙箱没有真实 Minecraft 服务端/客户端，本轮仍是编译、字节码、配置与纯逻辑仿真验证，未在实服运行。

---

## 三十九、玩家编号 / `/rp` 举报系统，以及按脚本样本新增两项检测（第二十九轮）

### 39.1 回滚说明

本轮开始前按要求回滚了上一轮对 `hackclient_hunter.py` 的“PVP 定向过滤”改动（包括 `EXCLUDE_HINTS`、水晶端分类、剔除表等），脚本恢复为最初的通用 HackClient 搜寻版本；同时删除了临时目录 `/root/clients/hunt2` 与运行日志。上一轮交付的 `/workspace/hackclient_hunter.py`、`HackClient-自动搜寻报告.md`、`HackClient-自动搜寻清单.csv` 保持原样。

### 39.2 玩家编号系统与 `/rp` 举报

新增以下内容（跨平台，全部在 `common` 模块，Bukkit / Fabric 通用）：

| 文件 | 作用 |
| --- | --- |
| `manager/PlayerNumberManager.java` | 在线玩家编号管理：按玩家人数分配紧凑自然数 `1..N` |
| `command/commands/PlayerReportCommand.java` | `/rp` 命令：列出编号 / 按编号举报 |
| `checks/impl/misc/PlayerReport.java` | 举报对应的检测项，提供 VL 来源与违规记录 |
| `config/{en,zh}.yml`、`messages/{en,zh}.yml`、`punishments/{en,zh}.yml` | `report` 配置、提示文本、`Hardened` 惩罚组登记 |

**编号规则**（`PlayerNumberManager`）：

- 玩家进服自动分配编号：总是取当前最小的空闲自然数，因此 N 人在线时编号恰好是 `1..N`；
- 玩家退出释放自己的编号，后加入的玩家填补空缺，仍在线的玩家编号保持不变；
- 进服 1 秒后私聊告知自己的编号（`report.announce-number`，可关闭）；
- 监听 Grim 的 `GrimJoinEvent` / `GrimQuitEvent`；对未被 Grim 追踪的玩家（豁免、Bedrock 等），`/rp` 执行时会用平台在线列表 `syncWithOnline()` 自动补齐编号并清理已离线条目；
- 编号只代表当前在线序号，不持久化、不跨重启。

**命令用法**：

```text
/rp                  列出当前所有在线玩家及其编号
/rp <编号> [理由]     举报该编号对应的玩家，可附带最多 100 字理由
```

**举报与 VL**（`PlayerReport`，`stableKey = grim.hardened.player_report`，`decay = 0`）：

- 每次成功举报调用 `PlayerReport#flagReport`：产生 1 次该检测的违规标记（进入员工告警与 `Hardened` 惩罚组的 VL 统计），其余 `report.vl - 1` 点通过 `SuspicionTierManager#addBonusVl` 并入可疑度总 VL；
- 默认 `report.vl: 5`，即一次 `/rp` 让被举报者总 VL 增加 5（1 点检查 VL + 4 点奖励 VL）；对可疑度分级（1h / 1d / 30d 倒计时封禁）同样生效；
- 防滥用：`report.cooldown-ms: 30000`（同一举报者 30 秒冷却）、不能举报自己、编号不存在/玩家已离线会提示失败、重复举报按冷却逐次累加 VL；
- 配置项（en/zh 双份）：`report.vl`、`report.cooldown-ms`、`report.announce-number`，以及 `PlayerReport.setbackvl` / `PlayerReport.decay`；
- 消息键（en/zh 双份）：`report-number`、`report-list-header`、`report-list-entry`、`report-list-empty`、`report-not-found`、`report-self`、`report-cooldown`、`report-success`。

### 39.3 按搜寻脚本样本新增的两项检测

从搜寻脚本抓到的常规 PVP 客户端样本（已重新下载到 `/root/clients/r7/`）中发现以下两个现有检测未覆盖的发包特征：

**ExplosionTeleport**（`checks/impl/flight/ExplosionTeleport.java`，`stableKey = grim.hardened.explosion_teleport`）

覆盖 `shxp3/CrossSine`（LiquidBounce 分支）的 `Flight: GrimDamage`：监听服务端 `EXPLOSION` 包，若 300ms 内紧跟一个单包水平位移 `>= 12` 格（样本为 `+50/+50`，约 70 格）的移动包即标记。原版爆炸水平击退不超过约 2.6 格/tick，单包 12+ 格不可能；服务器传送（`lastPacketWasTeleport`）、1.17 重复包、载具、滑翔、创造/旁观、进服 5 秒宽限均跳过；首次违规即 setback，3 秒冷却。配置：`min-blocks 12.0`、`explosion-window-ms 300`、`flag-cooldown-ms 3000`、`join-grace-ms 5000`、`setbackvl 10`、`decay 0.1`。

**RotationDitherNoise**（`checks/impl/aim/RotationDitherNoise.java`，`stableKey = grim.hardened.rotation_dither_noise`）

覆盖 `realnnpg/glazed` 的 `AimAssist`（`randomize-rotation` / `random-noise 0.5` / `max-rotation-delta 2.5`，描述直写 “bypass Grim AC v3”）与 `nxghtCry0/marlowwwclient` 的 `AimAssist`（`Jitter` / `Aim Deviation`）：每 tick 对目标角度叠加零均值随机噪声。与已有检测的区别：

- `RotationJitterPattern` 只抓“等幅交替”；本检测要求幅度有随机散布（`max - min >= min-magnitude-spread 0.08`）；
- `SubPixelRotationNoise` 只抓双轴小于一个鼠标步长的微漂移；本检测覆盖 0.02..3.0 度的随机抖动量级；
- 检测窗口 20 个连续小角度旋转增量，要求方向翻转次数 `>= min-flips 12`、幅度散布达标、且 1000ms 内发生过攻击；无旋转包、大角度甩枪、传送、载具、滑翔、进服宽限都会清空窗口；标记后 2 秒冷却。

两项均注册进 `CheckManager`、`PunishmentManager.HARDENED_CHECKS` 与 en/zh `punishments.yml` 的 `Hardened` 组，配置 en/zh 双份。

### 39.4 验证

| 项目 | 结果 |
| --- | --- |
| `sim_report.py` | **34/34 通过**（1..N 编号、退出释放/填补空缺、重连取空闲号、已有编号稳定、关闭进服提示、sync 补齐未追踪玩家/清理离线、举报加 VL 5、检查 VL 1+奖励 4、冷却拦截、其他举报人可举报、冷却后累加、控制台无冷却、举报自己/不存在/已离线拒绝且 VL 不变、回退 bonus VL、理由 100 字截断） |
| `sim_r7.py` | **30/30 通过**（原版爆炸击退安全、GrimDamage +50/+50 标记、冷却、无爆炸不标记、窗口过期、12 格边界、创造/旁观/滑翔/载具/传送/进服豁免、传送重置基线；glazed 随机抖动标记、等幅锯齿不重复标记、平滑跟踪安全、低翻转率安全、无攻击安全、攻击窗口边界、大甩枪/无旋转包/传送/载具/滑翔清空窗口、进服宽限、冷却与再标记） |
| `sim_hunt.py` / `sim_r5.py` / `sim_r6.py` | 19/19、ALL PASS、42/42 回归通过 |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-4be6b30.jar`，13,452,507 字节，SHA-256 `c95b5f08405a829e2be2e0e238d1e18fa1c454b25c960d1c0a4993d264a7fef5` |
| 检测类总数 | 210（上游 127 + 自定义 83），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 84 项，无重复、无失配 |
| YAML / jar | en/zh config、messages、punishments 解析通过，`unzip -t` 通过，三个新检测类、`PlayerNumberManager`、`PlayerReportCommand` 与配置段均在包内 |

> 沙箱没有真实 Minecraft 服务端/客户端，本轮仍是编译、字节码、配置与纯逻辑仿真验证，未在实服运行。

---

## 四十、EdMoonlight-NextGen 与 Opal v2.0.1 分析轮（第三十轮）

### 40.1 样本

| 仓库 | 说明 | 规模 |
| --- | --- | --- |
| `zhupideng666/EdMoonlight-NextGen` | Fabric 26.2 客户端（Moonlight NextGen，318 个模块，1116 个 Java 文件），含 **25 个带 Grim 字样的专用模式** | 105 MB |
| `yqkut/Opal-v2.0.1-beta.1` | Fabric 1.21.10 PVP 客户端（416 个 Java 文件），主要面向 Hypixel Watchdog / Cubecraft / Bloxd，含 SpoofNoFall / Blink / UniversalNoSlow 等通用手法 | 12 MB |

源码已下载到 `/root/clients/r8/`。Moonlight 的 Grim 专用模块包括：`Disabler: Grim / Grim Checks (Alt) / Grim Inventory Move / Grim Spectate / ACA Quiet / Grim-ACA (Edge)`、`NoSlow: Grim / Grim19 / Grim30`、`NoFall: Grim 1.9 / Grim Resync (Edge)`、`Fly: Grim2 / Grim3 / Grim191181 / Edge`、`Speed: Grim / Grim2 / GrimHop / OldGrim`、`LongJump: Grim`、`Phase: Grim`、`InvMove: Grim / Grim2Bypass`、`Velocity: Grim / Grim2 / GrimReduce / GrimTest`、`ArmorBreakerGrimReach`、`PacketBreak`、`GrimRotation`、`GrimPlaceComponent` 等。

### 40.2 对照结论

大部分手法已被此前 29 轮新增或上游的检测覆盖：

| 样本手法 | 已覆盖的检测 |
| --- | --- |
| `GrimNoSlow` 每 tick `C09(B)`+`C09(A)` 双切槽 | `HeldSlotRoundTripCycle`（6 tick 内累计 3 次往返） |
| `Grim19NoSlow` 每 tick 副手 `USE_ITEM` | `UseItemRestart`（同手无释放重发 ≥3） |
| `Grim2Speed` / `GrimSpeed` / `OldGrimSpeed` 实体推挤 `moveFlying(0.07)` / 额外飞行包 / 交替 groundSpoof | `CollisionSpeedBoost`、`FlyingPacketBurst`、`GroundSpoof`、`Timer`、Simulation |
| `Grim3Flight` / `EdgeGrimFlight` / `Grim2Flight` / `GrimResyncNoFall` 无鞘翅或高频重复 `START_FALL_FLYING` | `FlyElytraAbuse`；0.24919 高度锁 → `FlyYSig` |
| `GrimServer19NoFall` 落地伪造 onGround | `GroundSpoof`、`NoFall` |
| `GrimPhase` 释放 ±5000 / desync | `PhaseTeleportPair`、`PositionSpike`、`MovementBlinkPulse` |
| `GrimLongJump` Timer×2 + 20 个 `StatusOnly` 空包 + 空中 0.42 抛升 | `Timer`、`FlyingPacketBurst`、`FlyingToggleFlood` |
| `Grim2Velocity` ±0.001 双轴角度噪声 | `SubPixelRotationNoise` |
| `GrimSpectateDisabler` 回 `Pong(0)` / 扣 S08+ping | `TransactionBypass`、`TransactionStarve`、`TeleportConfirmStarve` |
| `AcaDisabler` ACA Fast Switch（同 tick 逐格步进） | `HeldSlotIntermediateChain` |
| `PacketBreak` / `Disabler: Speed Mine` / `NoWeb` / `NoFluid` | `DigActionSequence` |
| Opal `SpoofNoFall`（落地前 `onGround=true` 或恒 `false`） | `GroundSpoof`、`NoFall` |
| Opal `Blink` / `WatchdogNoFall`（进出包同时 block） | `TransactionStarve`、`MovementBlinkPulse` |
| Opal `FastUse`（本地 use cooldown=0） | `FastPlace`、`UseItemFlood` |
| Opal Criticals / Velocity / KillAura 等常规 PVP 模块 | `FakeCritPacket`、`GroundRiseCriticals`、`CriticalsAttackSync`、`Reach`、`AttackFlood` 等 |

对照后确认两个盲区，本轮各加一个检测。

### 40.3 NoSlowAlternation（`checks/impl/movement/NoSlowAlternation.java`）

覆盖 Moonlight `NoSlow: Grim30`（Prime 系）。该模式在本地**隔一个 tick 取消一次减速**（`cancelledLast = !cancelledLast`，注释直言「永远不会连续两 tick 不减速」），并强制疾跑，企图让原版 `NoSlow` 依赖「连续两次 `bestOffset > 0.001`」的判据永远不满足；`SprintC` 也同样是两 tick 判据且默认属于 experimental。

- 实现：`PostPredictionListener`，只在 `player.packetStateData.isSlowedByUsingItem()` 时统计 `predictionComplete.getOffset() >= min-offset (0.01)` 的「高偏移 tick」；维护最近 `window-ticks (24)` 个使用 tick 的布尔窗口；
- 判据：窗口内高偏移次数 `>= min-high (5)`，**且最长连续高偏移长度 `<= 1`**（即严格交替形状；连续两次高偏移交给原版 `NoSlow` / `Simulation`，本检测不重复标记）；
- 命中后 `flagWithSetback` 并清空窗口；使用状态结束、旁观、载具、滑翔、`disableGrim`、进服 5 秒宽限都会清空状态；
- 阈值 0.01 是移动判定精度（~1e-4）的 100 倍，正常使用物品（含边跑边吃）预测偏移在 1e-4 以下，偶发网络卡顿只能产生孤立单次尖峰，无法在 24 个 tick 内凑出 5 个互不相邻的尖峰；
- 配置（en/zh）：`min-offset: 0.01`、`min-high: 5`、`window-ticks: 24`、`join-grace-ms: 5000`、`setbackvl: 8`、`decay: 0.15`；`stableKey = grim.hardened.no_slow_alternation`。

### 40.4 TeleportAcceptMissing（`checks/impl/badpackets/TeleportAcceptMissing.java`）

覆盖 Moonlight `Velocity: Grim2` 的 **Fake S08**（收到服务端传送后直接本地 `setPos` 并取消该包处理）、`Disabler: Grim Spectate` 与 `Disabler: Miniblox` 的「扣住 S08 再补发位置」形状：客户端吞掉（或伪造）服务端传送、从不按协议回复 `TELEPORT_CONFIRM`，但继续发送移动包。

- 协议依据：1.9 起客户端收到 `PLAYER_POSITION_AND_LOOK` 要回 `TELEPORT_CONFIRM(id)`，1.19.4 起无条件携带 id。TCP 有序性保证服务端既然已收到该传送之后的移动包，客户端的确认包一定已在其出站流里；缺失只能是刻意抑制——与延迟、丢包无关；
- 实现：`PacketSendListener` 记录每个 `PLAYER_POSITION_AND_LOOK` 的 teleportId（忽略负 id；15 秒过期；队列上限 `max-pending 8`，重复 id 去重）；`PacketReceiveListener` 收到 `TELEPORT_CONFIRM` 移除对应 id；每个飞行包给队首 `moves+1`，当 `moves >= min-moves (8)` 且 `age >= min-age-ms (400)` 时弹出并累加 `buffer`，连满 `min-buffer (2)` 次 `flagWithSetback`；
- 豁免：1.19.4 以下客户端（Via 转换 id、1.8 无确认包）、`disableGrim`、进服 5 秒宽限；`min-buffer 2` 避免单个异常插件传送误报；
- 覆盖到此前只检查「未确认且漂移 ≥0.5 格持续 2 秒」的 `TeleportConfirmStarve` 抓不到的原地 fake S08 场景（本地 `setPos` 到目标后漂移接近 0）；
- 配置（en/zh）：`min-moves: 8`、`min-age-ms: 400`、`min-buffer: 2`、`max-pending: 8`、`join-grace-ms: 5000`、`setbackvl: 10`、`decay: 0.15`；`stableKey = grim.hardened.teleport_accept_missing`。

两项均已注册进 `CheckManager`、`PunishmentManager.HARDENED_CHECKS` 与 en/zh `punishments.yml` 的 `Hardened` 组；配置 en/zh 双份。

### 40.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r8.py` | **27/27 通过**（交替高偏移标记、连续高偏移不重复标、正常使用安全、3 个孤立尖峰安全、使用中断清零、进服宽限、旁观/滑翔/载具豁免、插入连续高后窗口抑制、滑窗后恢复可标、阈值边界、超窗尖峰安全；原版 confirm 安全、单次漏 confirm 缓冲、两次漏 confirm 标记、阈值内迟到 confirm 安全、错误 id 不清除、旧客户端豁免、宽限、age 门限、负 id 忽略、多待确认顺序、队列上限、15s 过期、待机后迟到 confirm 安全） |
| 回归 | `sim_report.py` 34/34、`sim_r7.py` 30/30、`sim_hunt.py` 19/19、`sim_r6.py` 42/42、`sim_r5.py` ALL PASS |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-4be6b30.jar`，13,459,834 字节，SHA-256 `96eb530c608a6749494782562f3ce9dc287c16c25df075933652ba45cc1638aa` |
| 检测类总数 | 212（上游 127 + 自定义 85），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 86 项，无重复、无失配 |
| YAML / jar | en/zh config、punishments 解析通过，`unzip -t` 通过，两个新检测类与配置段均在包内 |

> 沙箱无真实 Minecraft 服务端/客户端，本轮仍为编译、配置、字节码与纯逻辑仿真验证，未在实服运行。

---

## 四十一、Meteor Client（彗星端）分析轮（第三十一轮）

### 41.1 样本

| 仓库 | 说明 | 规模 |
| --- | --- | --- |
| `MeteorDevelopment/meteor-client` | 国内社区常称「彗星端」，Fabric 无政府服务器工具端，Apache/MIT 开源，4071 ★ | 951 个 Java 文件，7.6 MB |

源码已下载到 `/root/clients/r9/meteor-client/`。它的定位是 2b2t 类无政府服工具端（KillAura、Velocity、Scaffold 等常规模块较为基础），与 Grim 直接相关的只有 4 处 `Grim` 字样，但对 Grim 有明确的绕过开关和若干发包级技巧。

### 41.2 对照结论

| 样本手法 | 已覆盖的检测 |
| --- | --- |
| `SpeedMine: Grim Bypass`（Grim issue #1296）：`STOP_DESTROY_BLOCK` 后立即对 `pos.above()` 补发 `ABORT_DESTROY_BLOCK` | `DigActionSequence`（对未 START 的位置发 ABORT，两次即标记，此前 Round 28 已加入） |
| `SpeedMine: Damage` 在进度 + 单 tick 破坏量 ≥ 0.7 时直接把客户端进度设为 1.0（提前约 30% 完成） | `FastBreak`（累计领先时间 > 1000ms 标记；慢方块首个即触发） |
| `Critical` 的 Packet/UpdatedNCP/OldNCP/Jump/MiniJump 各模式 | 见 41.4，其中「先回弹、后攻击」顺序此前是盲区 |
| `NoFall` Packet（下落时改写 `onGround=true`）/ NoGround（恒 false） | `GroundSpoof`（预测与声称不一致）、`NoFall`（Simulation） |
| `NoFall` Place / AirPlace（落地前放水桶/方块、自动对准） | 原版合法交互，不需检测；自动对准由旋转/放置类检测覆盖 |
| `Velocity` 取消击退、爆炸/液体/实体推挤、`blocks` 防挤出 | `Velocity`、`ExplosionHandler`、`KnockbackHandler`、Simulation 系列 |
| `Flight: Velocity/Abilities`，`anti-kick` 每包把 Y 压到 `lastPacketY - 0.03130` | Simulation、`HoverMotionY`（空中连续 12 tick 近零垂直位移） |
| `Blink`（缓存移动包后一次性倾倒） | `PacketBufferFlush`、`FlyingPacketBurst`、`MovementBlinkPulse` |
| `FastUse`（use cooldown=0） | `UseItemFlood`、`ReleaseUseFlood`、`UseItemRestart` |
| `AutoTotem` / `AutoArmor` / `AttributeSwap` / `MiddleClickExtra` 的快速切槽 | `HeldSlotBurstCycle`、`HeldSlotRoundTripCycle`、`HeldSlotIntermediateChain`、`ItemUseInventoryClick` |
| `InstantRebreak`（对同方块每 tick 重发 `STOP_DESTROY_BLOCK`，无 START） | `DigActionSequence`（finish-without-start） |
| `Scaffold`（BlockUtils.place 旋转 + 切槽 + 放置） | `RotationPlace`、`PositionPlace`、`FastPlace`、`BridgeCadence`、`ScaffoldPathLock` 等 |
| `Reach`（方块/实体各 +1 格） | `Reach`、`FarPlace`、`FarBreak` |
| `GhostHand`（沿视线无视墙体寻找容器并打开） | 见 41.3，**此前无检测** |
| `Nuker`（`AnchorAura` 等也用 `inside=true`） | `inside` 标志伪造部分由 41.3 同时覆盖 |

核对后确认两个盲区，本轮各补一个检测。

### 41.3 InteractThroughWall（`checks/impl/combat/InteractThroughWall.java`）

覆盖 Meteor `GhostHand`（「Opens containers through walls」）：沿玩家当前视线向前逐格扫描最多 `blockInteractionRange`（4.5 格），找到第一个带方块实体的方块（箱子、熔炉、木桶等）就构造 `new BlockHitResult(center, UP, pos, true)` 并调用 `BlockUtils.interact`，既不检查墙体遮挡，也把 `inside` 标志硬编码为 `true`。

- 协议依据一（inside 标志）：原版 `BlockGetter.clip` 只有在射线起点（眼睛）位于方块碰撞箱内部时才会返回 `inside=true`；`ServerboundUseItemOnPacket` 原样携带该布尔值。源码里 `Nuker`、`AnchorAura` 也使用 `inside=true`，Grim 此前只把 `isInside` 存进 `BlockPlace` 而从未校验；
- 协议依据二（视线遮挡）：原版客户端先做方块射线再选交互目标，射线停在第一个有碰撞箱的方块；隔着完整不透明立方体点击后方容器在正常客户端上不可能发生，与旋转如何伪造无关；
- 实现：`PacketReceiveListener` 监听 `PLAYER_BLOCK_PLACEMENT`，目标为空气/未加载方块时跳过；① 若包内 `inside` 为 true 且所有可能眼高都不在目标方块 1×1×1 包围盒（外扩 `inside-tolerance 0.25`）内，记一次「inside-flag」违规；② 否则在距离 0.8..5.0 格时检查遮挡：从每个眼高向目标方块内侧 9 个采样点（中心 + 8 角，0.1/0.9 内缩）连线，以 0.2 格步长采样，只把完整不透明立方体当作遮挡物（玻璃/染色玻璃/玻璃板/树叶/冰/信标/粘液块/屏障/水/岩浆跳过，半砖、栅栏、门、箱子等非完整方块不算），跳过距眼 0.6 格内与目标前 0.25 格内的采样，排除目标自身；所有眼高、所有连线都被挡时才记「occluded」违规；
- 缓冲：`min-hits 3`、`window-ms 10000`、`flag-cooldown-ms 3000`、`join-grace-ms 5000`，旁观者跳过；单次幽灵方块/延迟不同步不会触发；
- 配置：`max-distance 4.5`、`step 0.2`、`inside-tolerance 0.25`、`setbackvl 8`、`decay 0.15`；`stableKey = grim.hardened.interact_through_wall`。

### 41.4 CriticalsAfterRestore（`checks/impl/groundspoof/CriticalsAfterRestore.java`）

覆盖 Meteor `Criticals` 的 Packet / OldNCP 模式以及重锤「smash attack」：先在同一 tick 内发一组位置包上抬再回弹到原坐标，**之后**才发送攻击包。

```text
Packet    : Pos(y+0.0625)  -> Pos(y)                         -> ATTACK
OldNCP    : Pos(y+0.11)    -> Pos(y+0.1100013579) -> Pos(y+0.0000013579) -> ATTACK
Mace smash: Pos(y) -> Pos(y+1.501+extraHeight 最多 100) -> Pos(y) -> ATTACK
```

- 与现有检测的差别：`FakeCritPacket` 要求攻击发生在「偏移包与回弹包之间」（`lastAttackMs >= lastTime && <= now`）；Meteor 的回弹在攻击之前，攻击到来时窗口已关闭。`GroundRiseCriticals` 与 `CriticalsAttackSync` 都要求上抬包 `onGround=true`，而 Meteor 的 `ServerboundMovePlayerPacket.Pos(..., false, false)` 恒发 `onGround=false`；
- 实现：跟踪同一段静止基线（水平位移不超过 `horizontal-tolerance 0.03`、总时长不超过 `max-window-ms 200`）；记录窗口内最大上抬 `rise`，当 `rise ∈ [1e-6, 128]` 且当前 Y 回到基线 `restore-tolerance 0.002` 以内时登记一个待攻击窗口（`attack-window-ms 120`）；窗口内收到攻击包（`AttackPacketUtil.isAttack`，兼容 1.8 与 1.9+ 攻击包）计一次命中；命中前若位置再次偏离基线则清除待攻击状态；
- 阈值说明：下界 `1e-6` 覆盖 Packet(0.0625)、OldNCP(0.11) 与重锤(1.501+)，UpdatedNCP 的 `8e-7` 刻意留给 `MicroYOffset`（其一次攻击两步 8e-7，第三次即达到 required-hits 3）；上界 128 容纳重锤 `extraHeight` 滑块最大值 100；
- 防误判：水平必须静止、`max-window-ms 200` 内完成上抬与回弹（真实跳跃往返约 700ms 且带水平位移）、`min-hits 2`、`reset-ms 5000`、`flag-cooldown-ms 1500`；创造/旁观、载具、滑翔、水/岩浆、传送、进服 5 秒宽限全部清空状态；
- 配置：`min-offset 0.000001`、`max-offset 128.0`、`restore-tolerance 0.002`、`horizontal-tolerance 0.03`、`max-window-ms 200`、`attack-window-ms 120`、`min-hits 2`、`reset-ms 5000`、`flag-cooldown-ms 1500`、`join-grace-ms 5000`、`setbackvl 8`、`decay 0.15`；`stableKey = grim.hardened.criticals_after_restore`。

两项均已注册进 `CheckManager`、`PunishmentManager.HARDENED_CHECKS` 与 en/zh `punishments.yml` 的 `Hardened` 组；配置 en/zh 双份。

### 41.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r9.py` | **40/40 通过**（CriticalsAfterRestore 22 项：Packet 两次命中标记、单次仅缓冲、重锤 6.501、OldNCP 三段、UpdatedNCP 8e-7 忽略、攻击先于回弹不误判、正常行走/真实跳跃、移动清除 pending、超时攻击忽略、向下偏移忽略、水平漂移、传送/滑翔/水/载具重置、创造/旁观豁免、进服宽限、冷却与再触发、空闲重复包不重复计数；InteractThroughWall 18 项：GhostHand inside=true 三次标记、inside=false 纯遮挡标记、两次仅缓冲、可见容器安全、眼在方块内允许 inside、隔 1.3 格 inside 标记、玻璃不遮挡、半砖不遮挡、部分可见安全、超距跳过、空气跳过、旁观豁免、载具跳过遮挡、进服宽限、窗口过期、冷却、多眼高保守判定） |
| 回归 | `sim_report.py` 34/34、`sim_r8.py` 27/27、`sim_r7.py` 30/30、`sim_hunt.py` 19/19、`sim_r6.py` 42/42、`sim_r5.py` ALL PASS |
| `:common:test` | BUILD SUCCESSFUL |
| `:bukkit:shadowJar` | BUILD SUCCESSFUL |
| 产物 | `grimac-bukkit-2.3.74-4be6b30.jar`，13,469,831 字节，SHA-256 `f4dc96402ef086965b2974cab7453b44faf6f9ccd669f89c4f76d9b094b0404c` |
| 检测类总数 | 214（上游 127 + 自定义 87），`@CheckData` 重名 0，`stableKey` 重名 0 |
| `HARDENED_CHECKS` | 88 项，无重复、无失配 |
| YAML / jar | en/zh config（124 个顶层键）、punishments 解析通过，`unzip -t` 通过，两个新检测类与配置段均在包内 |

> 沙箱无真实 Minecraft 服务端/客户端，本轮仍为源码分析、编译、配置、字节码与纯逻辑仿真验证，未在实服运行。

---

## 42. 2026-12-26 七个客户端/工具批量审计 + `AimDeltaNudge`（v1.0.2）

### 42.1 本轮来源

| 来源 | 内容 | 处置 |
| --- | --- | --- |
| `AirZone-Team/Gemini` | NeoForge 26.3 客户端，308 个 Java、138 个模块类；Rot/Perlin/Bezier 人化瞄准、BackTrack、Scaffold `RotationVariation` | 新增 `AimDeltaNudge` 覆盖其 0.001° 微调 |
| `Zis30axs/Sigma-Modern` | Sigma 4.x 现代版，`Disabler` 含 `GrimDisablerState`（DuplicateRotPlace、AimModulo360、BadPacketA/F） | 增量项 `+0.0002` 由 `AimDeltaNudge` 覆盖；其余已有 `YawFullTurnOffset` / `DuplicateRotPlaceEcho` / `HeldSlotBurstCycle` / `SprintToggleSpam` |
| `Pursue525/Nattalie-1.12.2` | 1.12.2 客户端；Disabler 含重复切槽、窗口点击丢弃、取消 `SPacketWindowItems`、GrimPost 延迟入站、聊天关键字过滤 | 已由 `HeldSlotBurstCycle` / `ItemUseDropCycle` / `TransactionStarve` / `PacketBufferFlush` 覆盖，无新线特征 |
| `yxzeroo/openaugustus` | Augustus b4.23.3 1.8.9 反混淆；FastUse `Grim-1.17` 每 tick 重发同一 C06 最多 20 次，Disabler `GrimSpec` 扣留事务确认 | 已由 `FlyingPacketBurst` / `TransactionBypass` / `WindowConfirmationSpoof` 覆盖 |
| `Conla-AC/OpenVulcan` | Vulcan 2.9.7.17 反混淆（反作弊，非客户端），666 个 Java | 仅作对照，无新绕过 |
| `MUN4N/Fuliki-OpenSource` | 仅 README 占位 | 无代码 |
| `HanKzS/Minecraft-Client-SRC` | 仅两个 zip（SigmaClientNew / ClickguiNew），无源码树 | 无新增 |
| `wwbgh.lanzoum.com/iLLQb3hfy8oh` → `youknoo.zip` | 33.2MB：`proxy.exe` + `Younkoo-injector.exe`（Go 启动器 + C++/JNI `c_method` 热注入）+ `credentials.json`，对应广告中的「热注入」 | 注入器本身无服务端线特征；行为层由现有预测/包序检测覆盖 |

### 42.2 `AimDeltaNudge`

为躲开「连续旋转增量完全相同」类检测，两个客户端各自给重复增量叠加固定亚毫度微调：

```text
Sigma-Modern DisDuplicateRotPlace : 重复增量(>2°, 与上次放置相差<0.0001) -> yaw +0.0002
Gemini Scaffold RotationVariation : 重复增量(>2°) -> |delta| - 0.001，逐 tick 10.000, 9.999, 9.998 ...
```

- 判定：相邻两个带旋转的移动包（间隔 ≤ `consecutive-gap-ms 150`）增量同号、绝对值均 ≥ `min-delta 2.0`，且 `| |d1| − |d0| | ∈ [0.00005, 0.0015]` 记一次微调；`eval-window-ms 3000` 内累计 `required-events 3` 次触发，冷却 `flag-cooldown-ms 1500`，`setback = 5`、`decay = 0.15`。
- 误报边界：鼠标增量按灵敏度步进量化（0.15 × sens 度/count，常规灵敏度下 ≥0.03°，远大于 0.0015）；连续两次 >2° 同向转头若同时相差 <0.0015° 只能来自代码。传送、进服 5s 宽限、创造/旁观、载具、非有限值、间隔 >150ms 均重置基线；yaw 跨 ±180 按最短弧包裹。
- 与既有检测分工：`RotationJitterPattern` 只看异号交替；本检测只看同号近等增量中的微步；完全相同的增量（步长 0）不触发本检测。
- 配置 `AimDeltaNudge:` 位于 en/zh `config.yml` 末尾；`HARDENED_CHECKS` 98 项；`CheckManager`、en/zh `punishments.yml` 的 `Hardened` 组同步。

### 42.3 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r20.py` | **45/45 通过**（7 个来源证据 + 15 项检测逻辑：Sigma 0.0002、Gemini 0.001、量化人手、加速曲线、异号抖动、<2°、0.01° 带外、间隔/传送/四类豁免、yaw 回绕 + 注册/配置/jar 断言） |
| 回归 | `sim_r18.py` 38/38、`sim_r19.py` 55/55；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.2.jar`，13,817,883 字节，SHA-256 `689819b285c4051a7822296b6fc215762880695d0f27c7d3fc345e3324a1cee5` |
| 检测类 | `@CheckData` 227 个；`HARDENED_CHECKS` 98 项 |

> 本轮为源码审计 + 纯逻辑仿真；未在真实服务端运行。

---

## 43. 2026-12-26 全量仓库更新巡检 + 三项新检测（v1.0.3）

### 43.1 巡检结果

对此前所有已克隆的客户端仓库逐个 `git ls-remote HEAD` 对比本地提交，发现 4 个仓库有更新：

| 仓库 | 本地 → 远端 | 更新内容 | 处置 |
| --- | --- | --- | --- |
| `DanielAtiasYT/speed-telly` | `378de4e3` → `d0a73413` | 1.7.13：新增 **5BF opener**（单跳平铺 5 格）、`FinishStroke` 头部顶击转头平滑、`ServerPolicy` 屏蔽 bridger.land / sword.rip / mcplayhd.net | 新增 `BridgeFiveBlock` |
| `Matr1ze/NeoRaven` | `413125d5` → `a9b6fcc5` | b2.6：新增 **BedAura2**（包破坏床光环，START+挥臂+STOP 同 tick，每 10 tick 重发）与 **Eagle**（边缘潜行）、Lua 发包 API | 新增 `DigPairEcho`、`AutoToolSwapCycle` |
| `Skid-Technology/OpenSlinky` | `b4330c81` → `4188929b` | 仅构建/映射校验闸门与 README | 无模块变化，不处理 |
| `unleg1t/Yuri` | `faea989c` → `bdd5f7fb` | README 声明停止维护 | 不处理 |

未变化：Alien-V4、Gemini（master）、OpenVulcan、OpenOnxy、OpenAstolfo、Minecraft-Client-SRC、Skyrim、OpenZen、Fuliki、Nattalie、Myau-OpenTelly、Unfair、Leader-Lite、SilenceFix-hyt、openaugustus、openmoon、Sigma-Modern（main）。

附带检查：
- Sigma-Modern 侧分支 `codex/autotool-container-preview` 领先 main 3 个提交，新增 `AutoTool` + `ContainerPreview`（未合并）。`AutoTool` 在 `startDestroyBlock` / `continueDestroyBlock` 中选最快工具并 `syncCarriedItem()`，停挖后换回原槽；已由 `AutoToolSwapCycle` 覆盖。
- Gemini 的 `LIANGFA` 分支为 2026-07 的 UI 背景改动，早于 master，忽略。
- `GrimAnticheat/Grim` 上游与 `GrimAPI` 有新提交（`b8576995 → beb745c8`、`b6130d31 → add1592e`），属上游维护，不影响本地加固。

### 43.2 新检测

| 检测 | 来源 | 判定 |
| --- | --- | --- |
| `DigPairEcho`（breaking） | NeoRaven `BedAura2.packetTick` | 同一位置 `START_DIGGING` 后 `pair-gap-ms 40` 内收到 `FINISHED_DIGGING`，且该方块在起挖时不属瞬间破坏（`MiningStart.isInstant()` 为假）。原版对非瞬间方块至少要跨 tick，不可能同 tick 完成。`eval-window-ms 5000` 内累计 `min-pairs 2` 次即判定（同一方块 10 tick 重发，或连续拆多张床）。创造/旁观/传送/1.17 重复包/载具/进服 4s 宽限重置。 |
| `AutoToolSwapCycle`（breaking） | Sigma `AutoTool`、NeoRaven `BedAura2` auto-tool | `HELD_ITEM_CHANGE` 后 `swap-window-ms 20` 内出现 `START_DIGGING`（换槽与开挖掘同 tick），且匹配位置 `FINISHED_DIGGING` 后 `revert-window-ms 250` 内换回原槽位，记一次完整循环；`eval-window-ms 6000` 内 `min-cycles 3` 次判定。人手换槽到点击相隔数十至数百毫秒，且不会每挖完一块都立刻换回。取消挖掘清除挂起状态。 |
| `BridgeFiveBlock`（scaffolding，experimental） | Speed Telly 1.7.13 5BF opener | 单次腾空内按 `<= 400ms` 间隔连续放置 `min-blocks 5` 格：同 Y、水平曼哈顿相邻且方向一致，跨度 ≤ `1200ms`。任何 `onGround` 飞行包或在地面放置都会清零，两次合法 4 格跳不会拼接；L 形转折、下搭/立柱（Y 变化）、间隔跳跃、创造飞行/滑翔/攀爬/载具/传送/进服宽限均重置或豁免。 |

配置：`DigPairEcho`、`AutoToolSwapCycle`（en/zh `config.yml` 末尾与 `punishments.yml` 的 `Hardened` 组）、`BridgeFiveBlock`。`HARDENED_CHECKS` 101 项，`@CheckData` 230 个。

### 43.3 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r21.py` | **71/71 通过**（11 项更新源码证据 + 33 项逻辑仿真 + 27 项注册/配置/jar 断言） |
| 回归 | `sim_r18.py` 38/38、`sim_r19.py` 55/55、`sim_r20.py` 45/45；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.3.jar`，13,827,615 字节，SHA-256 `e40f00ed127061bc687ed714158f4ef0a9343dd62f37a6af3a55963e137393ca` |
| 检测类 | `@CheckData` 230 个；`HARDENED_CHECKS` 101 项 |

> 本轮为仓库更新审计 + 源码分析 + 纯逻辑仿真；未在真实服务端运行。`BridgeFiveBlock` 为启发式判断，默认 `experimental = true`，可按服务器实际桥速调整阈值。

---

## 44. 2026-12-26 LiquidBounce（水影）0.43.1 更新审计 + 两项新检测（v1.0.4）

### 44.1 巡检结果

本轮按用户点名优先核对 LiquidBounce（水影）全系列、BetterMyau、Southside（南方）：

| 仓库 | 本地快照 → 远端 | 更新内容 | 处置 |
| --- | --- | --- | --- |
| `CCBlueX/LiquidBounce` | `7be2a92c`（0.43.0，2026-11-20）→ `d7f6f06f`（2026-12-26），**90 个提交** | 新增 **InterceptElytra**（风弹拦截滑翔玩家，预测轨迹）、AutoBuff **Pot** 投掷喷溅药水（俯仰 85~90°）、AutoPearl 重写（pearlRotation + 静默切槽）、NoFall MLG 每次坠落放脚手架、CrystalAura 准星旋转模式、KillAura AutoBlock 射线优先命中、Rotation 瞄准 API 等 | 新增 `AimPitchSnapBack`、`SilentHotbarCycle` |
| `CuteEthanLeo/BetterMyau` | `33a3fbd4`（v1.18.2）→ `85db808b`（v1.18.3） | 新增 `myau/dev/FilmShoot.java`（777 行，仅 `-Dmyau.film` 触发的录屏开发工具）；`MixinBlockLadderVia` 改用 1.9+ 三像素梯子碰撞箱（避免自己被服务端 setback）；v1.18.4 jar（12-17 构建）模块类 146/146 一致，无新模块 | 无新外挂特征 |
| `SYNB666-blip/Southside-sell-source`（南方） | `80b5289f`（2025-07-18） | 无新提交 | 无变化 |
| LiquidBounce 系列/增补 | — | `LiquidBounce-Addon-Extras`（1.2.0，12-14 后仅 CI）、`Wry`、`Classy-Creepers`、`Ultralight`、`LiquidBounce-Chinese`（2026-10）、`Chinese-Patch`、`GoldBounce`、`SkidBounce`、`LiquidCat`、`LiquidBouncePlus-Reborn`、`LiquidBounce-Legacy-b100`、`MyauReborn`、`BetterMyau-Inject` | 均无模块更新 |
| 邻近南方衍生（此前未发） | — | `addosama/Northside`（2026-11-10）、`ShaoYuSouthside` / `ShaoYuNaven`（2025-10）、`ShiftRecode`（2026-12） | Northside 的 Disabler 为 AimStep/equalRotation/aimDuplicateLook（已有对应检测），BedAura/BedBreaker 为常规旋转，无新线特征 |

### 44.2 新检测

| 检测 | 来源 | 判定 |
| --- | --- | --- |
| `AimPitchSnapBack`（aim） | LiquidBounce 0.43.1 `AutoBuff.Pot` / `InterceptElytra` / `AutoPearl` | pitch 从起始值瞬间转到计算投掷角（药水 85~90° 垂直向下、风弹瞄准滑翔目标）并在同 tick 恢复：`A -> B -> A` 的 `|B-A| >= min-swing 25°`、`|A-A| <= return-tolerance 2.5°`、总跨度 `<= window-ms 150` 记一次，`eval-window-ms 5000` 内 `required-events 2` 次判定。原版每 50 ms 最多一个转向包；`RotationSnapBack` 只看 yaw 且跳过 ±90°，本检测补 pitch 分支（含 90°）。滑翔、载具、传送、创造/旁观、进服 5s 宽限清空样本。 |
| `SilentHotbarCycle`（badpackets） | LiquidBounce 0.43.1 `SilentHotbar`（被 `useHotbarSlotOrOffhand`、Scaffold、AutoTrap、PacketMine、AutoTool、BlockPlacer 共用） | `C09(A -> B)` 后 `max-gap-ms 120` 内、在 B 槽执行一次 `USE_ITEM` / `USE_ITEM_ON` / 方块挖掘，随后 `C09(B -> A)` 回到原槽位；两端间隔 `min-gap-ms 15 .. max-gap-ms 120` 计一次循环，`eval-window-ms 6000` 内 `min-cycles 3` 次判定。`HeldSlotRoundTripCycle` 只抓 `<=15ms` 同 tick 往返，`HeldSlotBurstCycle` 要求 200 ms 内三次切槽，一 tick 后静默恢复正落在两者之间。创造/旁观、传送、载具、进服宽限重置。 |

配置：两项均位于 en/zh `config.yml` 末尾，`punishments.yml` 的 `Hardened` 组同步；`HARDENED_CHECKS` 103 项，`@CheckData` 232 个。

### 44.3 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r22.py` | **62/62 通过**（11 项更新源码证据 + 24 项两项检测逻辑仿真 + 27 项注册/配置/jar 断言） |
| 回归 | `sim_r18.py` 38/38、`sim_r19.py` 55/55、`sim_r20.py` 45/45、`sim_r21.py` 71/71；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.4.jar`，13,834,877 字节，SHA-256 `d3e290f24f41f727100cb6bb869beb627ced6403e6bb17e23c9032a635e4889b` |
| 检测类 | `@CheckData` 232 个；`HARDENED_CHECKS` 103 项 |

> 本轮为仓库更新审计 + 源码分析 + 纯逻辑仿真；未在真实服务端运行。`AimPitchSnapBack` 依赖 pitch 往返容差，若服务器允许极端灵敏度的合法快速甩头，可上调 `min-swing` 或 `required-events`。

---

## 45. 2026-12-26 Wurst / WurstB+ 复检 + WurstB-Plus v1.6.0 预览分支（SuperKnockback / VehicleBoost）

### 45.1 巡检结果

| 仓库 | 上次记录 → 本次 | 变化 | 处置 |
| --- | --- | --- | --- |
| `Wurst-Imperium/Wurst7` | `7afffe94`（2026-12-10）→ `3fc9e15d`（2026-12-15），3 个提交 | 仅 CI 缓存（Mesa Vulkan）与 `gradle.properties` 依赖版本，**无 Java 源码改动**，模块清单不变 | 无新绕过 |
| `xiegeezr886/WurstBClient`（WurstB+ Plus v1.5.2） | `1155add0b`（2026-12-02） | 自第三轮（2026-12-12，已加 `ElytraYSpike` / `TeleportAuraPath` / `RotationSnapBack` / `MicroYOffset` 双向）后**无新提交**；仅原地替换 67 个 release 资产 | 无需新增 |
| `kurumi1ksllq/WurstB-Plus`（**新发现，未审计过**） | `5f7f95ce`（2026-10-06），v1.6.0 预览工作区 | 根工程 Forge 1.20.1，210 个 Hack 类（WurstBClient v1.5.2 为 439 个）。相对 v1.5.2 有 13 个独有模块：`CrashChest` / `ForceOp` / `Throw`（后两者已在 WurstBClient 11-22 被移除）、`NoMissCooldown`、`PerimeterDigger`、`ProjectilePuncher`、`RadialMenu`、`RightClicker`、`SeedOreESP`、`SeedStructureESP`、`SuperKnockback`、`VehicleBoost`、`WTap` | 新增 2 项检测 |

> 说明：`kurumi1ksllq/WurstB-Plus` 的 CHANGELOG 自称 v1.6.0（Forge 1.20.1 单工程），但其最新提交时间（2026-10-06）早于 `xiegeezr886/WurstBClient` 的 v1.5.2（2026-11-18），二者是同一项目的两条工作线：前者带 v1.6 GUI/音乐/种子预览与一批独有战斗模块，后者是 23 版本 × 3 加载器的主力发布线。

### 45.2 新检测

| 检测 | 来源 | 判定 |
| --- | --- | --- |
| `SprintFlipBurst`（badpackets） | WurstB-Plus v1.6.0 `SuperKnockback`（Packet 模式） | 攻击时若正在疾跑，同一 tick 连发 `STOP_SPRINTING → START_SPRINTING → STOP_SPRINTING → START_SPRINTING`（4 个动作包，未疾跑时 3 个）。`SprintToggleSpam` 默认 `max-toggles 6 / window-ms 150`，一次攻击只有 3~4 次翻转，攻击间隔又约 600 ms，窗口永远累计不到 6。新检测：`ATTACK` 后 `window-ms 120` 内出现 `min-actions 3` 次冲刺动作且同时含 STOP 与 START 记一次翻转，`eval-window-ms 5000` 内 `required-events 2` 次判定。也接受攻击前 120 ms 内已出现的翻转。 |
| `DismountBoost`（vehicle） | WurstB-Plus v1.6.0 `VehicleBoost` | `wasPassenger && !passenger` 那一 tick 客户端调用 `player.setDeltaMovement(水平 2.0, 垂直 1.0)`。服务端看到的第一个非载具移动包同时向侧面 ≥ `min-horizontal 1.7` 且向上 ≥ `min-vertical 0.8` 格。原版下车只继承载具速度（水平可以快，但不会额外给向上冲量；普通跳跃只有 0.42）。载具状态变为"不在车上"后 `window-ms 400` 内命中即记一次，`eval-window-ms 6000` 内 `required-events 2` 次判定；创造/旁观、滑翔、传送跳过。 |

### 45.3 已覆盖 / 不新增（附理由）

| 模块 | 处置 |
| --- | --- |
| `WTap` | 用 `IKeyBinding.setPressed(false)` 模拟松 W、50 ms 后重按，走客户端正常输入路径，产生的 STOP/START 间隔与真人 W-tap 相同（1~2 个动作包）。**刻意不检测**，避免误伤正常 PvP 操作 |
| `NoMissCooldown` | 只调客户端本地 `setMissTime(0)`，不产生服务端可见异常包；更快的攻击间隔由 `AttackIntervalLock` / `AttackFlood` 覆盖 |
| `ProjectilePuncher` / `RightClicker` | 静默旋转打火球/潜影贝、7~13 CPS 右键自动点击：复用现有 `AimSnapTracking` / `SilentRotationSpoof` 与 `UseItemFlood` / `ReleaseUseFlood` / `ItemUseRestart` 等使用类检测，无新包序特征 |
| `PerimeterDigger` / `SeedOreESP` / `SeedStructureESP` | 周界挖掘与种子矿透是纯客户端计算/寻路 + 常规挖掘（`Excavator` 家族已有 `DigActionSequence` / `FastBreak` 等覆盖）；种子预测本身不发异常包 |
| `Criticals`（Grim 模式 `-1e-6` 下移） | 已由第三轮改为双向的 `MicroYOffset` 覆盖 |
| `RadialMenu` | 纯客户端轮盘 UI |
| `ForceOp` / `CrashChest` / `Throw` | WurstBClient 11-22 已移除；本身属崩溃/提权利用，非 Grim 绕过（`Throw` 的实体弹射在 v1.5.2 审计时已归类） |

### 45.4 注册与配置

- `CheckManager` 注册 `SprintFlipBurst`（紧跟 `SilentHotbarCycle`）与 `DismountBoost`（紧跟 `VehicleB`）。
- `PunishmentManager.HARDENED_CHECKS` 追加两项；en/zh `punishments.yml` 的 `Hardened` 组同步。
- en/zh `config.yml` 末尾追加两个配置块（含 `setbackvl` / `decay` 与中文注释）。
- `@CheckData` 232 → **234**；`HARDENED_CHECKS` 103 → **105**；`baseVersion` / `config` 头 → v1.0.5。

### 45.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r23.py` | **59/59 通过**（源码证据 16 项 + `SprintFlipBurst` 仿真 13 项 + `DismountBoost` 仿真 12 项 + 注册/配置/jar 断言 18 项） |
| 回归 | `sim_r18.py` 38/38、`sim_r19.py` 55/55、`sim_r20.py` 45/45、`sim_r21.py` 71/71、`sim_r22.py` 62/62；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.5.jar`，13,841,666 字节，SHA-256 `53f4863ae8cf3d84c9753694c4beaf8dedcca5877fd120914041bcc5af589b63` |
| 检测类 | `@CheckData` 234 个；`HARDENED_CHECKS` 105 项 |

### 45.6 风险与边界

- `SprintFlipBurst` 只认 120 ms 内的 3 次以上冲刺动作；若客户端把间隔拉到 200 ms 以上（每次攻击只发 2 个包），会退回 `SprintToggleSpam` 与其共用的行为判据，`WTap` 类手法按设计不报。
- `DismountBoost` 依赖 `VehicleBoost` 默认值 2.0 / 1.0；用户把水平调到 <1.7 或垂直 <0.8 会低于阈值，需要服务器按实际手感下调 `min-horizontal` / `min-vertical`（下调后高速冰船下船可能开始误报，建议保持默认）。
- 本轮为仓库更新审计 + 源码分析 + 纯逻辑仿真，**未在真实服务端运行**。

## 46. 2026-12-28 PVPUtils 脚本桥 + 上轮仓库复检 + Solstice/Procyon 配置（SuperKnockback / FastAccel）

### 46.1 巡检结果

| 目标 | 结论 |
| --- | --- |
| `bakabaicai/PVPUtils`（Fabric 1.21.11，432 个 Java 文件） | 本身是辅助工具模组，不带现成作弊模块；但带插件脚本运行时（`PluginRuntime` + `PluginPlayerBridge` / `PluginWorldBridge`），`docs/PLUGINS.md` 说明脚本可调用 `setRotation`、`setVelocity`、`setSprinting`、`jump`、`attack`、`attackTarget`、`place`、`click`、`useItem`。脚本化 killaura/自动点击/移动辅助在服务端落到现有家族（`AttackDirection` / `AimSnapTracking` / `AttackIntervalLock` / `UseItemFlood`），没有固定包签名。`AntiCheat.java` 只做本机其他客户端（Meteor/LiquidBounce/Wurst…）的 mod 指纹。 |
| `pivosos2007/combatant-client` | `Velocity` 的 `GRIM_2371` = 取消击退 + 脚下 `useOnBlock` + 90° 俯视，已由 `DamageFootUse` 覆盖；`GRIM_2344` = 取消击退 + 零位移完整位置包 + 无 START 的 STOP_DESTROY_BLOCK，已由 `VelocityDigExempt` 覆盖。`Flight GRIM_2859_V`（本地坐标 +1152、单次 jump）、`Timer GRIM`（扣 ClientboundPing、每 tick 放一个 pong、静止充能）落到 `TransactionBacklogBurst` / `FlyStationaryPacket`；`NoStun`（web/史莱姆/吃东西不减速）落到 `CobwebSpeed` / `NoSlowAlternation`。 |
| `DistilledSlop/anomoly` | **`SuperKnockback`**：未疾跑且静止时发一次 `START_SPRINTING` 并立即攻击，骗取疾跑击退加成（新检测 1）。**`FastAccel`**：静止后第一 tick 直接 `setHorizontal(speed * 2.1585)` 到满速（新检测 2）。`PacketFly`（0.06/tick + noPhysics + delta 0）、`ClickAura`（不瞄准自动攻击最近实体）、`ElytraRecast`、`AutoDisable` 由现有飞行/朝向/鞘翅家族覆盖。 |
| `Aspw-w/Krs` | `Grim19To1181Fly`：下落时只发 `StatusOnly(onGround=true)`、取消所有移动包、收到自身 velocity 后 boost → `NoFall` / `NoFallDescentSpoof` / `FlyStationaryPacket`。`NoFall Grim 1.9+` 同属 on-ground spoof。 |
| `ZiLin466/Samsara` | `Disabler` 取消 KeepAlive / START+STOP_SPRINTING / OPEN_INVENTORY（Watchdog InvMove 清输入）；`Backtrack` 在目标附近扣 Ping+KeepAlive 2 tick 后 flush；`LagRange` 用 `PacketBlinkQueue` 扣出站包；`Stasis` 每 15 tick 才放行一次旋转；`MovementCorrection` 是 silent rotation 的 move fix。均为现有 transaction/blink/rotation 家族的弱化变体，不新增。 |
| `Itsme-64/solstice-master` | **基岩版（Bedrock，Windows UWP）** C++ 客户端：`src/SDK/Minecraft/UWP/BedrockPlatformUWP`、RakNet（`RakPeerHooks`）、Bedrock 的 `PlayerAuthInputPacket`（`InputData` 枚举 Ascend/Descend/Jumping/SprintDown/WantUp…）。`Disabler Mode=2`（Lifeboat）改 Bedrock `PlayerAuthInputPacket` 的 `inputData`（常置 JUMPING/WANT_UP/JUMP_DOWN、11 tick 周期 START_JUMPING、`mPos.y` 向 `y-1` lerp）；Flareon 延迟/取消 Bedrock 的 `NetworkStackLatency`；Custom 把 `mPosDelta.y` 写成 `-0.0784`。`BoarDisabler` 针对 Geyser 生态的 Bedrock 预测反作弊 Boar。本工程（Java 版 GrimAC）不解析 RakNet/Bedrock 包，仅当基岩玩家经 Geyser 连 Java 服务器时看到的是 Geyser 翻译后的 Java 包，这些 Disabler 签名不直接适用，不新增检测。 |
| `Zhangzy-54/Procyon` | 网易基岩版（NetEase Bedrock）Solstice 分支（`src/SDK/Minecraft/Bedrock`、`PlayerAuthInputPacket`）：`PyEditionFaker` 隐藏网易基岩 Python 层设备信息，`IQBoost` 是玩梗模块，`Disabler` 只剩 Heypixel 血量显示修复 → Java 版不适用。 |
| 三份 share-html 配置（白零私人参数 / 神参 / Blantwentl 暴力） | 均为 Solstice 20250817、138 模块；共同启用 `BoarDisabler` / `Disabler`（Mode=2 Lifeboat）/ `FakeLag`（Mode=2）/ `PyEditionFaker` 等，属于 Solstice（基岩版）客户端配置档（含 BoarDisabler / PyEditionFaker 等基岩专属模块），无新增 Java 服务端签名。 |
| `Eabusham2/Shama-Addon` | `Bypass++`（旋转平滑/噪声、宏定时抖动、翻译键保护）、`Godmode`（on-ground spoof + 取消 velocity）、`InstantMine`（raw START+STOP / ABORT / Nuker）、`NoBreakDelay`（纯客户端冷却）、`Wallbang`（隔墙攻击 + silent rotation）。 |
| 上传的 `服务器辅助模组（1）1.20.1 forge.zip` | 实际是 **GeckoLib 4.8.6** 官方 Forge 1.20.1 库 jar（`modId="geckolib"`、262 个 class 全部位于 `software/bernie/`、仅 `mclib-20.jar` jarjar、mixin 只有 LevelRenderer/TextureManager/AbstractContainerMenu/ItemStack），无任何辅助/作弊代码，已向用户说明。 |

### 46.2 新检测

**`SprintPrimeAttack`**（badpackets，`grim.hardened.sprint_prime_attack`，setback 6 / decay 0.15）

- 签名：跟踪的疾跑状态为空闲时收到 `START_SPRINTING`，此前连续 ≥3 个位置包水平位移 ≤0.0001（静止），随后 150 ms 内出现攻击，且攻击后 300 ms 内玩家累计位移仍 ≤0.05（没有真的跑起来）。
- 缓冲：60 s 内 3 次确认才 flag；`STOP_SPRINTING` 把跟踪状态复位。
- 豁免：加入 5 s、受伤 800 ms、KB 窗口、载具/滑翔/飞行/攀爬/液体、非 on-ground。

**`GroundAccelSnap`**（movement，`grim.hardened.ground_accel_snap`，setback 6 / decay 0.15）

- 签名：地面上一个位置包水平位移 ≤0.01（静止），下一个包 ≥0.24 b/t（满速），且紧接着再出现一个间隔 15–80 ms、位移 ≥0.24 的包。
- 原版从静止起步按 0.10 → 0.14 → 0.17 → 0.19 → 0.21 加速（疾跑 ×1.3），不可能连续两包满速；包合并只会产生「一大一小」，第二包即回落，不会命中。
- 豁免：创造/旁观、载具/滑翔/飞行/攀爬/液体、`player.speed > 0.135`（速度药水/属性）、冰/浮冰/蓝冰/霜冰/粘液/蜂蜜/灵魂沙/灵魂土、受伤 1500 ms、KB 窗口。
- 缓冲：30 s 内 2 次命中才 flag。

### 46.3 已覆盖 / 不新增（附理由）

| 手法 | 处理 |
| --- | --- |
| combatant `Velocity GRIM_2371` / `GRIM_2344` | 已由 `DamageFootUse`（脚下 UP 面点击 + 90° 俯视）与 `VelocityDigExempt`（零位移 + 无 START 的 FINISHED_DIGGING）覆盖 |
| combatant `Flight GRIM_2859_V` / `Timer GRIM` / `NoStun` | `FlyStationaryPacket` / `TransactionBacklogBurst` / `CobwebSpeed`、`NoSlowAlternation` |
| anomoly `PacketFly` / `ClickAura` / `ElytraRecast` | 现有飞行、`AttackDirection`、鞘翅家族 |
| Krs `Grim19To1181Fly` / `NoFall` | `NoFall` / `NoFallDescentSpoof` / `FlyStationaryPacket` |
| Samsara `Disabler` / `Backtrack` / `LagRange` / `Stasis` / `MovementCorrection` | transaction、blink、rotation 家族；2 tick 的 ping 扣压与网络抖动不可区分，按设计不报 |
| Solstice / Procyon（基岩版）`Disabler` / `BoarDisabler` / `FakeLag` | 面向 Bedrock 服务端（Boar/Sentinel/Lifeboat/Flareon）与 Geyser 桥接；本工程只处理 Java 包，不适用；经 Geyser 接入时看到的是翻译后的 Java 包，签名不同 |
| PVPUtils 脚本桥 | 脚本产生的行为无固定签名，落到既有攻击/旋转/使用物品检测 |
| Shama `Bypass++` / `Godmode` / `InstantMine` / `NoBreakDelay` / `Wallbang` | 旋转噪声/平滑 → `AimDeltaNudge` 等；on-ground spoof → `NoFall`；raw 破坏 → `DigActionSequence` / `BadPacketsH/L`；客户端冷却不可见 |
| 上传的 zip | GeckoLib 库，非作弊模组 |

### 46.4 注册与配置

- `CheckManager` 注册 `SprintPrimeAttack`（紧跟 `SprintFlipBurst`）与 `GroundAccelSnap`（紧跟 `CollisionSpeedBoost`）。
- `PunishmentManager.HARDENED_CHECKS` 追加两项；en/zh `punishments.yml` 的 `Hardened` 组同步。
- en/zh `config.yml` 末尾追加两个配置块（含 `setbackvl` / `decay` 与中文注释）。
- `@CheckData` 234 → **236**；`HARDENED_CHECKS` 105 → **107**；`baseVersion` / `config` 头 / `build.gradle.kts` 描述 → v1.0.6。

### 46.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r24.py` | **69/69 通过**（源码证据 31 项 + `SprintPrimeAttack` 仿真 8 项 + `GroundAccelSnap` 仿真 9 项 + 注册/配置/jar 断言 21 项） |
| 回归 | `sim_r18.py` 38/38、`sim_r19.py` 55/55、`sim_r20.py` 45/45、`sim_r21.py` 71/71、`sim_r22.py` 62/62、`sim_r23.py` 59/59；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.6.jar`，13,850,607 字节，SHA-256 `ea921e3edd90ae7daf813a6889c458fa1a0448570d5369a376aafca718aa43f5` |
| 检测类 | `@CheckData` 236 个；`HARDENED_CHECKS` 107 项 |

### 46.6 风险与边界

- `SprintPrimeAttack` 对「顶着墙反复松开再按疾跑键攻击」的玩家可能累积事件（顶墙时位移为 0、疾跑可保持）；`required-events` 默认 3 / 60 s，如服务器 PvP 顶墙场景多可上调到 5。
- `GroundAccelSnap` 依赖 `player.speed > 0.135` 过滤速度药水与属性加成；自定义插件给玩家直接写 `MOVEMENT_SPEED` 属性时同样会被过滤（安全侧）。冰面/灵魂沙与 soul speed 已按方块排除。
- 本轮为仓库源码审计 + 纯逻辑仿真，**未在真实服务端运行**；Solstice 为基岩版（Bedrock）客户端，其 `Disabler` / `BoarDisabler` 面向 Bedrock / Geyser 生态，Java 版反作弊不解析 RakNet 包，未纳入检测。

## 47. 2026-12-29 蓝奏云整合包 17 个文件审计（ContainerInputSpoof）

### 47.1 巡检结果

来源：蓝奏云文件夹 `wwbcp.lanzoul.com/b01i697cvg`（密码 4frc，17 个文件，约 450 MB）。逐个解包、CFR 反编译并对照现有 236 项检测。

| 文件 | 身份 | 结论 |
| --- | --- | --- |
| `Aaron-1.9-26.3.jar` | LiquidBounce 0.42.1 fork（Fabric 26.3） | 带 Grim 2.3.59/2.3.65/2.3.71/2.3.73 专用模式：`FlyGrim2373`（收到自身 motion 后 queue ClientboundPing 直到 Position，再每 tick 发 START_FALL_FLYING）已被 `FlyElytraAbuse` 覆盖（上轮注释已点名）；`SpeedGrim2373`（“GrimCollide”：周围实体数 ×0.08 沿视角 push）已被 `CollisionSpeedBoost` 覆盖；`NoWebGrim2365`（START+ABORT+STOP 挖网）→ `NoWebSequenceAbuse`；`NoSlowSharedGrim2371` → `NoSlowAlternation`；`NoFallGrim2371MC19`（StatusOnly）→ `NoFallDescentSpoof`；`VelocityGrim2371` → `DamageFootUse`；`FlyGrim2359`（本地 +1152 + 0.446 timer）→ `FlyStationaryPacket`。另 16 个 Disabler（Hypixel/CubeCraft/Verus/Vulcan/AAC/Spigot…）只面向他服，其中 `DisablerVanillaSpeed` 的拆包同坐标移动由 `ZeroDistancePositionSync` 覆盖、`DisablerSwingFirst` 为攻击前补挥臂属包序正常化、`DisablerSpectate20240316` 挂 S08 属 `TeleportConfirmStarve`，不新增 |
| `SakuraBounceb16.1.zip` | LiquidBounce 0.43.1 改名版（fabric.mod.json 仍 id `liquidbounce`、name “SakuraBounce”）+ Sodium/Lithium/Iris/ViaFabricPlus 依赖 | 与 Aaron 同源 LB 0.43.1，Grim 模式家族同上，不新增 |
| `epsilon-fabric-26.3-2026.12.1.jar` | Epsilon（Fabric 26.3） | `ElytraGrimAccelerate`：滑翔时取消真实位置包、改发 Y+2.5/5/7.5 循环的 set-back 包（或 X/Z=3.9999999E7 边界）→ 已由 `ElytraYSpike`（quantum 2.5）与 `CrashA`（>2.9999999E7 越界）覆盖；`Disabler`（ACA 重复槽/快速切槽）→ `HeldSlotIntermediateChain`；**`InputDisabler`：发容器点击/关闭包前插入空的 `ServerboundPlayerInputPacket(Input.EMPTY)`，随后恢复按键 → 新检测 1** |
| `Southside-2.0.1-dev.jar` | Southside（Fabric 1.21.4，OneConfig） | `GrimFly`：取消接收的 `CommonPingS2CPacket` 挂起直到 `PlayerPositionLook`，每 2 tick 发 START_FALL_FLYING → `TransactionStarve`/`FlyElytraAbuse`（上轮已按此手法建检）；`GrimFull`：击退后 90° 俯视 + 脚下 interactBlock → `DamageFootUse`；`Disabler`：客户端自查 BadPackets A/B/D/F/P/W/X/Y + 1e-4 级 aim 扰（→ `AimDeltaNudge`/`RotationDitherNoise` 家族）+ ACA fast switch（→ `HeldSlotIntermediateChain`）+ `GrimPost`/`ServerPacketManager` de-sync（→ `PacketBufferFlush`）；其 `inv` 模式的「STOP sprint → click → START sprint」由 `ClickActionSandwich` 覆盖。其余 `MatchingBypass/HealthBypass/FastWebCheck` 为本机反作弊检测器，非绕过 |
| `Porton-B2.4.jar` | 1.8 Forge 客户端（ViaLoadingBase，21 个 `leader.module.modules.grim.*` 模块 + Grim 基类） | 全为 1.8 老手法：`Grim2Speed`（每 2 tick 多两个 C03 flying 包 + strafe 0.085）→ `FlyingPacketBurst` 覆盖 position 包但**不计 flying-only**（见 47.3 边界）；`Grim2Flight`/`Grim3Flight`/`GrimSpeed`（取消 S12 + START_FALL_FLYING via Via）→ `FlyElytraAbuse`/`DamageFootUse`；`GrimPhase`（收包 + ±5000 坐标）→ `Phase`/`PhaseTeleportPair`；`GrimReduceVelocity`（延迟 S12 到落地）→ `AntiKB`/`KnockbackSyncSpoof`；`GrimSpectateDisabler`（挂 S08 + 伪造 C0F(0,0,true)）→ `TeleportConfirmStarve`/`TransactionBypass`；NoSlow/NoFall/Timer 家族 → `NoSlowAlternation`/`NoFall`/`TimerLimit`。`GrimWallClimb` 为空实现（自带提示后自关） |
| `GaleMod-4.0.jar` | 1.8 Forge 客户端（Gale 4.0，内置 b4port/AntiCheat 玩家检测） | `Grim117VelocityMode`：取消自身 S12 → 下一 tick 发 C03 位置包 + C07 START_DESTROY_BLOCK(UP) 豁免 → `DigActionSequence`（无匹配 STOP 的 START）/`DamageFootUse` 家族。其余为 KillAura/AutoBlock 与“检测别人作弊”的模块 |
| `EdNaven_Fabric-3.4-LATEST-noauth.jar` | Naven 3.4 的 Fabric 1.21.11 移植（RavenB4 系）；468 类 `NewZKMJNIC` 混淆 + 43 mixin，含 `MixinYggdrasilServicesKeyInfo`（noj auth）、`MixinTimer`、`MixinClientPacketListener` | 模块字符串：Velocity/Disabler/Flyx/Scaffold/KillAura/NoFall/NoSlow/Blink/FakeLag/BackTrack/AntiVoid/AutoClicker，均为 RavenB4 家族，第四轮 Unfair 已按 RavenB4 覆盖；不新增 |
| `orchard-deobf.jar` + `orchard-*-src.zip` | 25 个混淆类（CFR 反编译源码），读 `/dev/jnic/lib/layout.txt` 与 `.dat`、改写 `FabricLoaderImpl` 元数据 | 是 `jnic` 本地库加载器 / Fabric 元数据工具，无游戏行为代码，不是作弊模块 |
| `Opai.zip`、`Opai26Crk-By System-winver-严禁.zip` | Opai/Opal 1.8 整合客户端（后者为“布吉岛启动器.exe”） | 第十六轮已审（Opai = Opal 1.8 整合版），无 Grim 专用 bypass，不新增 |
| `Vape v3.29 Cracked.jar`、`vape-4.06[MOD] (1).jar` | Vape v3/v4（1.8 系） | 第十五轮已按 Vape v4.21 源码审过；字符串仍以 Matrix/Hypixel/Watchdog 为主，无 Grim 模式 |
| `raven-b4-crack.jar` | Raven B4 1.8 crack | RavenB4 家族（已由 Unfair 第四轮覆盖） |
| `Sigma4.17[中秋国庆特供].zip` | Sigma 4.17（1.8） | 第八轮已审（Sigma aim/velocity 规则已建） |
| `liquidbounce-extras-1.2.0+26.3.jar` | LiquidBounce 扩展包（234 个 PvP 辅助类：AnchorAura/CrystalMacro/MaceAssist/ShieldSwap/PearlCatch…） | 纯 PvP 辅助（不是反作弊绕过）；攻击/使用物品行为落入现有 `AttackDirection`/`UseItemFlood`/`AttackIntervalLock` 家族，不新增 |

### 47.2 新检测

**`ContainerInputSpoof`**（badpackets，`grim.hardened.container_input_spoof`，setback 6 / decay 0.15）

- 签名（1.21.2+，PreVia 读取原始 `PLAYER_INPUT`）：容器 GUI 打开时（GUI 内移动），客户端在 `CLICK_WINDOW` 前 ≤250 ms 发一个全空 `ServerboundPlayerInputPacket`（forward/backward/left/right/jump/shift/sprint 全 false），点击后 ≤300 ms 又恢复非空输入，且中间没有 `CLOSE_WINDOW`。
- 原版 1.21.2+ 只在输入变化时发 `PLAYER_INPUT`；打开 GUI 时清空、只有关闭界面（`CLOSE_WINDOW`）后才恢复。GUI 未关而 input 从空回非空，只有“临时伪造空输入掩盖 gui move”才做得到（epsilon `InputDisabler` 的 `spoofInput()`：`keyPresses = Input.EMPTY` → 发 click → `restoreInput()`，下一 tick 客户端自动补发非空）。
- 60 s 内 2 次确认才 flag；`-999`（点击界面外，会直接关 GUI）不参与；加入 5 s 宽限；1.21.2 以下不启用。

### 47.3 已覆盖 / 不新增（附理由）

| 手法 | 处理 |
| --- | --- |
| Aaron `FlyGrim2373` / Southside `GrimFly`（挂起 ClientboundPing + 连发 START_FALL_FLYING） | `FlyElytraAbuse`（无鞘翅/每 tick 重发）与 `TransactionStarve` / `TransactionBacklogBurst`（挂起 Grim PING 事务仍继续移动） |
| Aaron `SpeedGrim2373`（GrimCollide 实体推挤加速） | `CollisionSpeedBoost` |
| epsilon `ElytraGrimAccelerate`（Y+2.5/5/7.5 或 3.9999999E7 越界） | `ElytraYSpike` + `CrashA` |
| epsilon/Southside `Disabler`（ACA fast switch、重复槽位） | `HeldSlotIntermediateChain` / `HeldSlotBurstCycle` |
| Southside `GrimFull`、Porton `Grim2Velocity` | `DamageFootUse` |
| Southside `Disabler.inv`（STOP sprint → click → START sprint） | `ClickActionSandwich` |
| Southside `GrimPost` / `ServerPacketManager` 延迟收包 | `PacketBufferFlush` / `MovementBlinkPulse` |
| Porton `GrimPhase`（±5000 相位包）、`GrimSpectateDisabler`（挂 S08） | `Phase` / `PhaseTeleportPair`；`TeleportConfirmStarve` |
| GaleMod `Grim117VelocityMode`（S12 后 START_DESTROY_BLOCK） | `DigActionSequence`（无匹配 STOP 的 START）/ `DamageFootUse` |
| Aaron 其他服 Disabler（Hypixel/CubeCraft/Verus/Vulcan/AAC/Spigot） | 针对他服反作弊；其中 `VanillaSpeed` 拆包 → `ZeroDistancePositionSync` |
| EdNaven（Naven/RavenB4）、RavenB4 crack、Vape v3/v4、Sigma 4.17、Opai、LB-extras、Orchard(jnic) | 既有轮次已覆盖或无游戏行为代码 |

**已知边界（未新增）**：
- Porton `Grim2Speed` 的额外包是 1.8 `C03PacketPlayer`（flying-only，不带坐标），而 `FlyingPacketBurst` 只计 `PLAYER_POSITION/_AND_ROTATION` 包，当前不会计入；`BadPacketsE`（too many movement packets without updating position）为原生检测，是否命中取决于阈值，未在真实 1.8 服务端验证，保留为观察项。
- Aaron/CubeCraft `GuiMove` 直接取消 `ServerboundPlayerInputPacket` 与冲刺命令包（不发 input 而不是伪造）——服务端只能看到“input 包静默”，与网络抖动不可分，本轮不立检测。

### 47.4 注册与配置

- `CheckManager` 注册 `ContainerInputSpoof`（紧跟 `ClickActionSandwich`）。
- `PunishmentManager.HARDENED_CHECKS` 追加；en/zh `punishments.yml` 的 `Hardened` 组同步。
- en/zh `config.yml` 末尾追加配置块（`click-window-ms: 250`、`restore-window-ms: 300`、`min-hits: 2`、`eval-window-ms: 60000`、`join-grace-ms: 5000`、`setbackvl: 6`、`decay: 0.15`）。
- `@CheckData` 236 → **237**；`HARDENED_CHECKS` 107 → **108**；`baseVersion` / config 头 / `build.gradle.kts` 描述 → v1.0.7。

### 47.5 验证

| 项目 | 结果 |
| --- | --- |
| `sim_r25.py` | **64/64 通过**（源码证据 33 项 + `ContainerInputSpoof` 仿真 14 项 + 注册/配置/jar 17 项） |
| 回归 | r18 38/38、r19 55/55、r20 45/45、r21 71/71、r22 62/62、r23 59/59、r24 69/69；`:common:test` BUILD SUCCESSFUL |
| 产物 | `hackerkiller-AC-v1.0.7.jar`，13,853,957 字节，SHA-256 `521a648e5b5708d41685c79c880736fd1edb305ca208227ea847946f4ee176d5` |
| 检测类 | `@CheckData` 237 个；`HARDENED_CHECKS` 108 项 |

### 47.6 风险与边界

- `ContainerInputSpoof` 依赖 1.21.2+ 的 `PLAYER_INPUT`；客户端通过 Via 连旧版服务器时由 `PreVia` 读取原始包，1.21.2 以下客户端不启用。
- 仅在「GUI 未关闭」的正常流程下触发；若某服务器插件在 GUI 打开时由服务端强制关闭界面（无客户端 `CLOSE_WINDOW`）随后玩家仍按着键 → 客户端会发非空 input，可能产生一次假阳性，但需要 60 s 内连续 2 次且紧跟 `CLICK_WINDOW`，默认阈值下风险很低，可按需调 `min-hits`。
- 本轮为离线源码审计 + 纯逻辑仿真，**未在真实服务端运行**。

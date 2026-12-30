# 密林适配与战略决策：实现及实机对照（2026-12-30 晚第二轮）

本轮方向：**不回避茂密丛林，让环境反过来放大近距武器与机动战术的价值**。不把 `PEEK_FIRE` 比例当目标；关键是队长是否依据地形、编制、搜索/失联与命中进展作出可解释的决策，并在动作和战果上可验证。动作外观仍由用户手动验收，本轮未修改动画表现。

## 1. 构建与自动化验证

- 全量 `.\gradlew.bat test build --offline --console=plain`：**BUILD SUCCESSFUL，exitCode 0**。
- **41 个测试套件、333 项 JUnit 5 测试全部通过**（0 失败/错误/跳过；上轮 36/267）。主要新增：策略纯域 26 项（环境评估、编制、队长顾问）、运行时密林专项 28 项、导航加固 12 项，其余交互/旧回归保持。
- JAR：`build/libs/tacztactical-0.1.0-alpha.1.jar`，**395,957 字节**，SHA-256 `690B27C6D956E2E9639C221AB14BC65869E103AE949F236CB3FA6BAD84BCABAE`。
- 全部新代码原创；仍不打包/依赖 YesSteveModel、Baritone 或 TaCZ 内部类，动画层未改。

## 2. 策略适配落地

### 2.1 环境判别：OPEN / BROKEN / CLOSE

`core.strategy.BattleEnvironment.assess(map, deployment)` 只使用两队实际战场走廊附近的真实地形：连通干地/硬障碍/树列阻挡/平均掩体/粗糙度/水危险比例、两站点对射线遮挡与可通行长射界数。输出 `kind`、metrics、reliableLane 和可审计 summary。

- **CLOSE**：`hard>=.10`，或 `hard>=.06 && occlusion>=.60`，或高粗糙低掩体全遮挡的崎岖地形，或实机校正后的 **`blocked>=.10 && occlusion>=.50 && cover>=.20`**。最后一条使“树列/整列阻挡多、掩体密度高、相交射线被大量截断”的密林不再因 `hard` 指标低而误判 BROKEN。
- **BROKEN**：不足以判密林，但存在显著遮挡/硬掩体/粗糙度（如孤立脊线、稀疏树、混合坡地）。
- **OPEN**：其余，疏朗视野/长射界为主。
- 实测校准：极密森林 `blocked=.146, hard=.040, occlusion=.640, cover=.290` → **CLOSE**；同构建湖岸实战场 `occlusion=.120, clearLanes=22/25, cover=.148, blocked=.020, hard=.020, roughness=0` → **OPEN**。不是按生物群系或硬编码位置。

### 2.2 编制：所有流派都有指挥，密林近距枪手成为多数

`TacticalRoster.adapt(template, env)` 在真实评估之后运行，旧 `DoctrinePlanner` 保持不变以兼容旧单测/自然生成。5 人正常小队四教条都保证有 **CAPTAIN + 武器骨干**（修复 `fire_support`/`overwatch` 因武器特殊位挤掉队长的实机问题）。`CLOSE` 近距武器目标占比至少 `ceil(0.6*size)`（5 人 3 名），SNIPER 不适用于密林，无可靠射界的 MG 让位；保留 RIFLEMAN 锚点、队长与至少一名霰弹枪手，避免全员同质。

实机改编例子：

| 环境 | 流派 | 原模板 | 适配后 |
|---|---|---|---|
| CLOSE 密林 | fire_support（红） | `[RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, ASSAULTER]` | `[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER]` |
| CLOSE 密林 | overwatch（蓝） | `[RIFLEMAN, ASSAULTER, RIFLEMAN, ASSAULTER, SNIPER]` | `[RIFLEMAN, ASSAULTER, CAPTAIN, ASSAULTER, SHOTGUNNER]` |
| CLOSE 密林交换局 | overwatch（红） | `[RIFLEMAN, ASSAULTER, RIFLEMAN, RIFLEMAN, RIFLEMAN]` | `[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER]` |
| CLOSE 密林交换局 | fire_support（蓝） | `[RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, MACHINE_GUNNER]` | `[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER]` |
| OPEN 湖岸对照 | line_infantry / assault | 原模板已有队长与各自风格 | 名单保持原模板不变 |

### 2.3 队长战略：压制—机动交替、失联搜扫、停滞施压

`StrategicAdvisor.advise(env, profile, snapshot)` 的输入只来自己方可见状态：存活角色/队长、平均/最低健康、危重人数、上轮有效令、轮转号、是否搜索/多久没看到、多久没有确认命中、是否刚受击。**不读取敌方当前血量或未观察位置**。

- **CLOSE 有指挥且正常接触**：`CLOSE_BOUNDING`。`SUPPRESS`（advance=false，火力组 RIFLEMAN/CAPTAIN/MG 据守压制，ASSAULTER/SHOTGUNNER 也回掩体窗口）→ `FLANK`（advance=true，只授权机动组 ASSAULTER/SHOTGUNNER 利用安全掩体或突击手中继压近）→ `SUPPRESS`。常规节奏 36 tick（高侵略 30）。不再让全队同时离开掩体或全部缩着不动。
- **CLOSE 失联/SEARCH 或 160 tick 无新确认命中**：`PRESSURE`，在 `FLANK` 搜扫（`CONTACT_SWEEP`）与 `OVERWATCH/SUPPRESS` 短暂收拢/警戒间交替，阻止 2400 tick 静默拉锯；禁止用猜测位置作实枪许可。
- **密林面对短程武器**：`EnvironmentTactics.acceptsCloseEnemy` 让我方 CQB 不被步枪手“见短枪退到 28 格”的建议拖住；突击手/SHOTGUNNER 在近距仍按真实掩体/射线推进。RIFLEMAN/CAPTAIN 的偏好距离压缩到约 10–16 格，不再套用 22–36 格。
- **BROKEN**：保留教条特色并混入交替推进；**OPEN**：维持旧四教条节奏与已知狙击威胁优先压制。低健康/多人危重转防守；无队长时不伪造团队令，个人近距本能/旧回落接管；先撤离检查，再策略选令，撤离指令不被轮换覆盖。
- 运行时修了接敌前误累计停滞、首次命中漏记、暂停/换目标计时、独立模式清令副作用；非推进令下若火力组没有本地掩体且目标超射程，可做一次有真实目击、干地连通、≤5 格的 `SUPPORT_STEP` 支援挪位（实测出现 2/3 次，未出现整场呆在出生点的极端样本）。

### 2.4 射控、距离与寻路配套

- `FireControl.range(role, env)`：OPEN 保留旧上限；CLOSE 下步枪/队长 32、MG 36、狙击 44 格才考虑射击（近距枪保持原有效包线），配合真实视线减少无效远射。`clearShot`、Peek 位和掩体分配用同一环境范围。
- 密林 SUPPRESS 窗口只让火力组（RIFLEMAN/CAPTAIN/MG）用长弹链/压制节奏；机动组 ASSAULTER 的普通点射截到最多 3 发、奔跑不能射，避免短枪在压制窗口空耗。OPEN 连发/换弹/后坐/友伤保护不变。
- 导航针对原日志：vanilla 拒绝 37 次中 15 次为单步，`invalid_endpoint` 14 次全是整数脚高且 12 次为远坡目标原始高差 6–9 格。新 `TerrainWalker`：拒绝时只走实时碰撞/支撑/液体/危险检查通过的单格短步≤8tick；远距离原始向量只在同干地连通、实时地表 GROUND、完整干路成本≤96时解析为坡地目标，仍有限制不穿墙/不跳崖；干地停滞12tick提前有限恢复（`TERRAIN_RECOVER`，每成员≥20tick），原32/60tick硬超时、重试次数、A*预算保持。旧 `TERRAIN_PATH/REPLAN/BLOCKED/STUCK/WADE` 保留。

## 3. 同一片密林、同一构建的实机对照

所有原始事件日志归档在 `docs/live-jungle-*.log`、`docs/live-lakeside-open-control.log`；完整运行中还可见 `TERRAIN_RECOVER/SUPPORT_STEP/RELAY/CONTACT_SWEEP`。未放任何人工掩体、未填地；Dev 为旁观观察者。

| 场次 | 环境/流派 | 战果 | 真实观察 |
|---|---|---|---|
| 上一提交基线（旧） | CLOSE 密林尚未有策略层；fire_support vs overwatch | RED_WIN 2400 tick 上限；存活 4/1；开火 11/9、命中 9/5 | 两队无完整队长令（两队均无 CAPTAIN），长时拉锯；近距手枪仍强但编制/指挥未系统适配。 |
| 新策略中间基线（BROKEN） | 同一密林校正阈值前被评估为 BROKEN；fire_support vs overwatch | **BLUE_WIN 1799 tick**；存活 2/1；开火 29/24、命中 14/11、7 人死亡，红完成整队撤离 | 已补两队 CAPTAIN；64 次 ORDER，压制/搜扫/停滞施压真实运行，战斗明显比旧2400 tick上限更活跃。保留该场展示 BROKEN 分支行为。 |
| **CLOSE 密林 A** | `fire_support` 红 vs `overwatch` 蓝；同一自然场地 | **RED_WIN 381 tick**；红 5/蓝 0；生命 120/0；开火 23/2、命中 15/0；红无人阵亡 | 两队都是 1 队长+1步枪+2突击+1霰弹。全场 18 次 ORDER：红队长 11 次（7 次 CLOSE_BOUNDING `SUPPRESS/close_cover`、3 次 `FLANK/close_bound`、1 次 PRESSURE 搜扫），蓝队长 7 次。`FIRE=25` 全部来自近距/中近距枪：SMG 19 发 4.9–12.93 格均 9.14；霰弹 3 发 4.83–7.80 均 5.89；队长/步枪枪 3 发约 10–16.35 格。`SUPPORT_STEP=2`，`TERRAIN_RECOVER=18`，1 次 stuck 后恢复，涉水0。 |
| **CLOSE 密林 B（交换流派）** | `overwatch` 红 vs `fire_support` 蓝；同位置 | **BLUE_WIN 556 tick**；红 0/蓝 4；蓝剩 85.5 血；开火 4/8、命中 4/6；红全灭、蓝损1 | 双方编制再次适配为 1 队长+1步枪+3 CQB，证明不是固定红方脚本胜。蓝方火力组/近距组交替推进；`FIRE=12`：霰弹 5 发 2.97–9.44 格均 6.13，SMG/手枪 2 发约4.7–12格，步枪/队长枪5发约7.34–19.92格。全场21次 ORDER：蓝队长16次（含 CLOSE_BOUNDING `SUPPRESS` 9次与 `FLANK` 5次、PRESSURE 2次），红队长5次。`SUPPORT_STEP=3`、`RELAY=28`、`TERRAIN_RECOVER=20`；0 涉水。 |
| **湖岸 OPEN 对照** | 同新构建 `(16,48)`；line_infantry 红 vs assault 蓝；实际评估 OPEN（25 条站点射线 22 条通畅，遮挡 .12） | **BLUE_WIN 689 tick**；红 2/蓝 3；生命 48/72；开火 18/17、命中 8/8，5 人阵亡；红最后完成整队撤离 | roster 保持各自模板；全场27条 ORDER：26条 `OPEN_DOCTRINE/doctrine_rotation`（蓝15、红11）加1条红方 DEFENSIVE `WITHDRAW_TEAM/losses`；近中距多轮交火（霰弹 0.96–9.43 格、SMG 1.47–17.91 格），未错误触发密林压制推进节奏。 |

两张 CLOSE 密林局的 `PEEK_FIRE` 日志计数为 0，但真实 CQB 射击、伤害和击杀很多；这些枪主要发生在连续掩体机动/接触搜扫和获准的窗口，而非旧 `PEEK_FIRE` 事件路径。这符合本轮“不追探头开火率，追战术决策是否有价值”的验收口径；不把 0 或高数值包装成胜负原因。

## 4. 结论与仍未解决

**可以确认的改进**：

- 密林从“无令、低强度拉锯到上限”变为有组织的近距交替推进；两场在同场地、交换流派的 CLOSE 对局均在一分钟内出现大量近距真枪命中并分出胜负（381/556 tick vs 旧2400上限）。
- 原先没有 CAPTAIN 的 `fire_support`/`overwatch` 现在实机均有有效 ORDER；四教条策略核心测试均验证有队长时按环境分组，无队长时不虚发。
- CQB 数量从 5 人队 1–2 名提高到3名（60%），且胜方输出主要来自 MP5/手枪/霰弹；不是通过伤害加成或命中作弊，而是编制、距离、移动/射击授权和射程规则。
- SUPPRESS↔FLANK 交替、失联/停滞施压、机动/火力组真实出现；导航恢复和支援挪位事件真实出现，旧避水/危险/友伤/真实遮挡约束保持。

**仍需继续/不可夸大**：

1. 样本只有两场 CLOSE + 一场 OPEN；首场 5:0 一边倒不能证明平衡，交换局蓝胜说明胜负会变，但不足以得出流派/地形胜率。要判断公平性需固定种子、更多同场镜像/换边批次。
2. CLOSE 五人队会移除 SNIPER，并在无可靠压制通道时移除 MG；这符合密林近距优先，但压缩了 `fire_support`/`overwatch` 在极密林的教条辨识度。其风格现在更多体现在 BROKEN/OPEN；若希望密林保留不同流派观感，可进一步按“班组战术”而非仅编制区分。
3. 仅在两种自然场景验证（极密林与湖岸疏林）；真正的 BROKEN 均衡场景（稀疏树+中距岩坎）、夜晚/雨雾、洞穴/峡谷、跨水交战、玩家带队与 7 人以上未做本轮实机。环境阈值基于实机快照校准，存在过拟合风险。
4. CQB 有时仍在 `SUPPRESS` 状态直接开枪（真实射线/窗口允许），不是每次都等到 FLANK 才交火；这与“交替掩护”不矛盾，但如果用户期望严格沉默压制窗口需要另行约束。`SUPPORT_STEP` 只在样本中出现5次，部分火力组仍可能因无本地掩体留在原地。
5. 动画外观完全留给用户手动验收；本轮没有改动模型/动画/网络。

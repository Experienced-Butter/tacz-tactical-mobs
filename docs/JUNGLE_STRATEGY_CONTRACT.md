# 密林策略接线契约

包 `com.example.tacztactical.core.strategy`。以下签名冻结，均为纯域，无世界、实体、时间或全局 RNG 依赖。旧 `DoctrinePlanner`、`AccuracyModel`、`WithdrawalPolicy` 不变。

```java
enum EnvironmentKind { OPEN, BROKEN, CLOSE }

record BattleEnvironment(EnvironmentKind kind, BattleEnvironment.Metrics metrics, boolean reliableLane) {}
// BattleEnvironment.Metrics 内嵌记录，后七项为 0..1 的比例而非百分数
record Metrics(int cells, int ground, int rays, int clearLanes, double occlusion,
               double cover, double blocked, double hard, double roughness, double water, double hazard) {}
// 以下均为 BattleEnvironment 的静态方法，Position = BattlefieldPlanner.Position（局部坐标）
BattleEnvironment assess(TerrainMap map, BattlefieldPlanner.Deployment deployment)
BattleEnvironment assess(TerrainMap map, List<Position> red, List<Position> blue)
BattleEnvironment of(EnvironmentKind kind) // 无调查时显式选择 OPEN；另供单测
// 实例：kind(), metrics(), reliableLane(), String summary()

// TacticalRoster 静态入口；两者二选一，别重抽已经生成的模板
List<Role> adapt(TacticalDoctrine doctrine, int players, int requestedSize, BattleEnvironment env, RandomGenerator random)
List<Role> adapt(List<Role> template, BattleEnvironment env)

// EnvironmentTactics 静态入口
int preferredRange(DoctrineProfile profile, Role role, BattleEnvironment env)
int preferredRange(DoctrineProfile profile, Role role, BattleEnvironment env, TacticAdvisor.Advice advice)
double cqbWeight(BattleEnvironment env)
double roleValue(Role role, BattleEnvironment env)
boolean shouldPush(Role role, BattleEnvironment env, DoctrineProfile profile)
boolean acceptsCloseEnemy(Role role, BattleEnvironment env)

// 以下类型均嵌套于 StrategicAdvisor，调用 StrategicAdvisor.advise(env, profile, snapshot)
record Snapshot(int initialSize, List<Role> aliveRoles, boolean captainAlive,
                double meanHealth, double minHealth, int critical,
                OrderType currentOrder, int orderIndex, boolean searching,
                long ticksSinceSeen, long ticksSinceHit, boolean underFire) {}
enum Tempo { CLOSE_BOUNDING, BROKEN_FIRE_MOVEMENT, OPEN_DOCTRINE, PRESSURE, DEFENSIVE, INDEPENDENT }
record Directive(OrderType order, Tempo tempo, Set<Role> maneuverRoles, Set<Role> baseOfFireRoles,
                 String reason, int cadenceTicks, boolean advance, boolean coordinated) {}
static Directive advise(BattleEnvironment env, DoctrineProfile profile, Snapshot snapshot)
```

## 接线顺序与可见信息

1. 确定部署后、刷实体前调用 `BattleEnvironment.assess(map, deployment)` 一次。双方共享该不可变值，`TacticalRoster.adapt(oldRoles, env)` 不增减人数；只传正常小队模板，不对独立赏金猎人、手动强制专精或战损队伍补员。未调查时保留旧调用，或以 `BattleEnvironment.of(EnvironmentKind.OPEN)` 使用开阔地偏好。
2. 每次下令前以本队真实存活角色（含队长）构建 `Snapshot`。`captainAlive` 还需验证实体存活及可指挥。健康取存活者的 0..1 比例；`critical` 按既有危重线计。`currentOrder` 是上次有效命令，首轮为 null；`orderIndex` 初始 0，每次有效轮转后递增。`searching` 表示 SEARCH 或没有可信目击；两个 tick 字段都是非负间隔，不是游戏绝对时间。未命中过时从交战开始计时，不能把开局当长时间停滞。`underFire` 可用 `now < threatUntil`。禁止查询敌人当前坐标、血量或未观测的持枪信息。
3. 原有撤离检查、危险规避、残血自保优先。`coordinated=false` 不发令；队长阵亡清空遗留命令与分组。`advance && maneuverRoles.contains(role)` 才是本次受命推进者，火力组就近警戒、封锁最后目击窗口；命令送达/过期仍由 `CommandState` 控制。`shouldPush` 是个人接敌倾向，不能越过火力组留守、实际视线、射击许可、路线安全或友伤检查。仅 `SCOUT` 需要既有侦察点；失联的 `FLANK` 也只能向已知/推测安全点试探。
4. 部署 trace 记录 `env.summary()`、旧/新名单；ORDER 记录 `tempo/order/reason/cadenceTicks/advance/coordinated/maneuverRoles/baseOfFireRoles`，以及 `ticksSinceSeen/ticksSinceHit/critical/meanHealth`。角色集合是角色类别，不是实体编号，排序不影响决策。

## 环境阈值与样本校准

- 每队接受 1–16 个局部站点，第一项为部署锚点；越界或空队拒绝。战区是两锚连线两侧及端部半径 8 格（两倍阵地半径）的胶囊区域，在图边缘裁切。双方交换不会改变结果。正常部署只需评估一次，不在成员 tick 重扫。
- `cells` 为走廊总列数。`cover` 是仅对 `GROUND` 列取掩体平均值再除以 100；`blocked/hard/roughness/water/hazard` 分别是全部阻挡、实心阻挡、CLIFF、水、危险列占 `cells` 的比例。仅硬掩码为真的阻挡计入硬障碍；未加载、不可落脚等不自动当成掩体。水/危险只报告，不是视线墙；真实移动仍须遵守路由和避险。
- 对所有红蓝站点对（距离不足 2 格不采样）在水平主轴逐列插值；中间列遇硬障碍或达到两端地面高度插值 + 1.5 格的地面/陡边即遮挡。`occlusion` 为被截断的站点对比例。`clearLanes` 为未截断且至少 12 格的站点对数，至少 2 条且占全部样本至少 25% 才有 `reliableLane`。无样本时遮挡率为 0，射界不可靠；`of` 是显式策略预设，样本数均为 0，OPEN/BROKEN 预设允许武器专精，CLOSE 不允许。
- 判定从 CLOSE 优先：`hard >= .10`，或 `hard >= .06 && occlusion >= .60`，或 `blocked >= .10 && occlusion >= .50 && cover >= .20`，或 `roughness >= .15 && cover >= .20 && occlusion >= .85`。否则 `hard >= .025 || occlusion >= .35 || roughness >= .06 || cover >= .18` 为 BROKEN，其余 OPEN。软阻挡不参与射线截断；整列阻挡需要遮挡率和地面掩体同时佐证，山脊单轴遮挡或大量陡边本身不触发 CLOSE。

**实机校准优先于 ASCII 估算**：森林旧版实机 `TERRAIN_PLAN` 的 652 列中地面 549，`blocked=.146, hard=.040, occlusion=.640, cover=.290, roughness=.012, water=0`，长射界 9/25。旧阈值误归 BROKEN，新三项联合判据在该实机快照的离线回归中归 CLOSE。仍保留 `reliableLane=true`，但五人四教条均优先分配 3 名近距角色。下表只是无硬掩码的离线估算，不能用 14.6% 替代实机硬阻挡的 4%。

`BattleEnvironmentTest` 按旧 trace 中 `floor(世界坐标) - origin` 重建各队五个站点，读取已入库的两张 73×73 ASCII 地图。实测的是离线判定器；ASCII 丢失高程、硬掩码和精确掩体值，回放按平地、`#` 全硬、`./:/+` 分别 16/50/83 估算。原始实机调查结果可能不同，应优先核对下一场 TERRAIN_PLAN，不把下表当作新一局游戏内数据。

| 地图 / 局部锚点 | 战区列 / 地面 | 硬阻挡 | 地面掩体 | 陡边 | 水域 | 遮挡 | 长射界 | 估算 |
|---|---:|---:|---:|---:|---:|---:|---:|---|
| `live-forest-terrain-map-round2.txt` (14,51) → (42,44) | 652 / 549 | 14.6% | 32.7% | 1.2% | 0% | 96% | 1/25 | CLOSE，射界不可靠 |
| `live-lakeside-terrain-map.txt` (18,58) → (36,64) | 503 / 462 | 2.0% | 22.8% | 0% | 6.2% | 12% | 22/25 | BROKEN，射界可靠 |

湖岸整图水域 3703/5329（约 69.5%），但不是战区水域；在精确掩体值偏低、射线仍通畅时也可归 OPEN。森林全图总阻挡 758/5329，局部估算 14.6%，与湖岸相差明显。高程遮挡、软阻挡、战区外水域和单一山脊另由合成图独立验证。

## 编制与个体偏好

原模板先由 `DoctrinePlanner` 按玩家分层裁剪人数；`random=null` 保留旧确定性选项，非空只由旧生成器消费。传模板的重载不消费 RNG。两者返回不可变列表。原第 0/1 位步枪手/突击手不动，5–7 人都保证第 2 位一名队长，缺席时按重复步枪、突击、霰弹的顺序腾位。1–2 人维持原状；3–4 人不补队长。只适用于原始标准模板。

| 旧五人模板（R 步枪，A 突击，C 队长，S 霰弹） | OPEN / 有射界 BROKEN | CLOSE |
|---|---|---|
| FIRE_SUPPORT：R A R S MG | R A C S MG | R A C S A |
| OVERWATCH：R A R A SNIPER | R A C A SNIPER | R A C A S |

OPEN 仅补队长，原来没抽到的武器专精不补抽。BROKEN 目标至少 40% 近距，无可靠射界时长枪专精让位。CLOSE 目标至少 60% 近距（向上取整）；狙击转机动，若缺霰弹手再由一名重复突击手担任。仅 7 人且射界可靠时可留一名已抽到的 MG，此时按非队长位算近距，至少 4/6。正常 3 人以上 CLOSE 必有霰弹手，4 人以上至少两名突击手。`cqbWeight` 是倾向（OPEN/BROKEN/CLOSE 为 .25/.40/.60），OPEN 不强制配额；`roleValue` 是 0..1 适配性，不改伤害、命中率或射速。

CLOSE 下霰弹/突击偏好 5/7 格，四种标准教条 LINE/ASSAULT/FIRE_SUPPORT/OVERWATCH 的步枪与队长分别为 13/10/14/16 格；已识别敌方近距威胁时中距组下限 14 格，突击/霰弹不会套用 28 格退让。BROKEN 近距偏好 6/9 格，步枪与队长基础偏好上限 21。OPEN 三参返回教条距离，四参保留旧 `round((2 × 教条 + advice) / 3)` 及 `keepDistance` 下限；旧近距角色的独立移动逻辑仍可保留。`shouldPush` 不取代编队分工或实际武器建议。

## Directive 状态机（从上往下首个命中）

`S/F/O` 分别代表 SUPPRESS / FLANK / OVERWATCH。分组由快照当下的存活职业产生，突击与霰弹为机动组，其余为火力组。防守时机动组为空；独立时两组均为空。首轮 `currentOrder=null`，后续应保留上一轮类型供交替判断，避免每轮都重置成首轮。

| 条件 | 指令 / 行为 | 节奏或间隔（tick） |
|---|---|---|
| 无存活可指挥队长、名单缺 CAPTAIN 或不足两人 | HOLD 占位，`coordinated=false`，不发令 | INDEPENDENT，40 |
| 正处 WITHDRAW_REAR / WITHDRAW_TEAM | 返回原类型，`coordinated=false`；由原撤离逻辑继续，不续期、不重发 | DEFENSIVE，40 |
| 均血 ≤40%、危重 ≥2，或受压且最低 ≤20% 且均血 ≤60% | HOLD，不推进 | DEFENSIVE，40 |
| 存活 ≤初始一半 | O，不推进 | DEFENSIVE，50 |
| 无近距组 | 有近期目击则 S/O 交替，失联则 O | DEFENSIVE，50 |
| OPEN | 受压 S，搜索 SCOUT；其余按原三拍：LINE S/F/O，ASSAULT F/S/F，FIRE_SUPPORT S/S/O，OVERWATCH O/S/O | OPEN_DOCTRINE，激进 40、谨慎 70、其余 60 |
| 非 OPEN，SEARCH 或目击间隔 >80 | F 搜扫，下一拍 O 整队，再 F；不盲压虚构目标 | PRESSURE，沿用对应环境间隔 |
| 非 OPEN，仍有目击但命中间隔 >160 | F 压近与 S 掩护交替，受压优先 S | PRESSURE，沿用对应环境间隔 |
| CLOSE，近期接敌 | 上一拍 S 则 F，其余 S；只有 F 令机动组推进 | CLOSE_BOUNDING，激进 30、其余 36 |
| BROKEN，近期接敌 | 原三拍后加一拍 F（ASSAULT 加 S）；持续受压则 S/F 交替 | BROKEN_FIRE_MOVEMENT，激进 36、其余 48 |

激进为 `aggression >= .75`，谨慎为 `caution >= .8`。`reason` 为稳定英文 trace 标识，如 `close_cover`、`close_bound`、`sweep_contact`、`stalled_bound`、`fragile_team`、`no_captain`。同一快照确定输出，无自动指挥、自动寻路、无视遮挡或读取敌人隐藏状态。撤离与队长死亡两种 `coordinated=false` 必须区分：撤离由已有撤离状态机接管，死亡清令。

验证命令：`./gradlew.bat test --offline --console=plain --tests "com.example.tacztactical.core.strategy.*"`。本包 26 项：环境 9、编制与交战 7、指令 10；编制矩阵覆盖 4 教条 × 3 环境 × 5 人数 × 24 种子。此命令不包含全量回归或游戏内行为验收。

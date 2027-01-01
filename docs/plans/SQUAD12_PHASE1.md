# Squad12 Phase 1：纯策略容量与编成

## 用户决策与范围

- 只开放显式竞技场 12 人策略入口；普通遭遇、自然刷怪与线上 7 人 API 保持原语义。
- 12v12 是常规等员场景；12v7 等非对称只作为战术压力测试，不作为平衡指标。
- 允许双 MG、多个专家和可扩展编成组合；但每个小队始终只有一个 CAPTAIN 和一条统一指挥链。
- 本阶段不接 SquadCommands、ArenaDirector、SquadManager、EncounterCodec、部署或运行时，不改命令、存档、协议和配置。

## 现状证据

旧 `SquadPlanner.MAX_SQUAD_SIZE` 仍为 7，旧 `plan(...)` 仍按 1..4 玩家档、旧随机/角色顺序和旧边界工作。原先只增大容器不会补成员，`TacticalRoster.adaptForLargeBattle` 还会去重额外 MG、重写额外 CAPTAIN。Phase 1 通过独立容量策略拆开旧路径和大队路径，不替换旧常量。

## API 与语义

### 容量

`SquadCapacity.LEGACY(7)` 是默认兼容模式；`SquadCapacity.LARGE_BATTLE(12)` 是显式大队模式。`SquadPlanner.plan(SquadCapacity, requestedSize, terrain, preferredSpecial)` 在 `LEGACY` 委托旧实现；大队模式要求请求严格为 1..12，超界或非正值抛 `IllegalArgumentException`，不静默回退 7。

### 大队默认编成

`SquadPlanner.planLargeBattle(...)` 逐槽构造精确人数，CAPTAIN 位于首位并且恰好一次。RIFLEMAN、ASSAULTER、SHOTGUNNER 可重复；可靠射界/长视线才启用 MG/SNIPER 槽位，槽位顺序固定，因此同输入可复现。`DoctrinePlanner.plan(SquadCapacity.LARGE_BATTLE, ...)` 复用学说偏好和环境门控，保持精确请求人数；Fire Support 可产生多个 MG 槽，Overwatch 可产生多个 SNIPER 槽，普通学说保持更保守的专家数量。

### 显式 multiset

`SquadPlanner.compose(capacity, Map<Role,Integer>)` 校验总人数不超过容量、所有计数非负、恰好一个 CAPTAIN、禁止 BOUNTY_HUNTER；专家重复合法，0 短枪/0 狙击也合法。CAPTAIN 始终排在第一位，返回 `List.copyOf` 不可变快照。带 `seed` 的重载只对 CAPTAIN 之后的槽位做可复现排序，不改变角色计数。

### TacticalRoster

旧 `adapt(...)` 与旧 `adaptForLargeBattle(List, env)` 仍拒绝超过 7 的旧模板并保留既有环境转换。新增 `adapt(SquadCapacity, ...)`、`adaptForLargeBattle(SquadCapacity, ...)`；显式 `LARGE_BATTLE` 模板允许 1..12、多个 MG/SNIPER、单 CAPTAIN，并原样保留专家组合，不触发旧的“多余 MG 转步枪/额外队长转步枪”逻辑。

## 示例配比

- 12 人火力支撑：`CAPTAIN=1, RIFLEMAN=4, ASSAULTER=2, MACHINE_GUNNER=2, SNIPER=3`（0 SHOTGUNNER，精确 12 人）。
- 12 人纯中远程压力测试：`CAPTAIN=1, RIFLEMAN=5, MACHINE_GUNNER=2, SNIPER=2, ASSAULTER=2`。
- 旧模式：`SquadPlanner.plan(4, Integer.MAX_VALUE, ...)` 仍返回 7 人或按旧档位裁剪。

## 测试与证据

新增 `SquadCapacityPhase1Test` 覆盖：旧默认行为、1..12 精确人数、唯一队长、不可变快照、重复 MG/SNIPER、0 短枪/0 狙击、>12/0/双 CAPTAIN/负数/赏金猎人拒绝、seed 重放、所有 doctrine 稳定性，以及大队 TacticalRoster 不泄漏旧 7 槽转换。

已执行：

- `gradlew.bat test --offline --console=plain --rerun-tasks --tests com.example.tacztactical.core.SquadCapacityPhase1Test --tests com.example.tacztactical.core.strategy.LargeBattleRosterTest`：SUCCESS（目标测试通过）。
- 早期全量测试在旧接口仍接受大模板的中间版本出现 1 个旧断言失败；随后恢复旧 `adaptForLargeBattle(List, env)` 语义并新增容量重载，目标套件已通过。
- 主线接续最终全量 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，7任务，约41s；JUnit XML 147套件、903测试，失败/错误/跳过均0；JAR 893551字节，SHA-256 `B4A984A74DA0274C516C80F4D4A4DF30EAAC200AEA6A827368CA4BFC14B8B83E`。旧断言未改。

## 尚未接入与限制

- 尚未接入命令解析、竞技场开局、普通部署、自然刷怪、总枪手预算、Encounter/codec、网络、存档、UI 或运行时控制器。
- 本阶段未启动 Minecraft 客户端/服务器，未做真机画面、联机、地形点位、弹药轮换或性能验收；这些属于后续阶段。
- `SquadCapacity` 是纯策略 API，后续接入者必须显式选择 `LARGE_BATTLE`，不能通过修改旧常量扩大线上 7 人路径。

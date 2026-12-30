# 硬掩体与侧探接线契约

包 `com.example.tacztactical.core.cover`。入口 `CoverTactics`、`PeekCycle`，均为无状态静态函数。下文省略 `CoverTactics` 内嵌类型前缀（可 `import com.example.tacztactical.core.cover.CoverTactics.*;`），`Role` 来自 `com.example.tacztactical.core`。不依赖游戏、客户端或 TaCZ，不写日志、不保存全局预订。

## 1. 运行时提供一次一致的快照

```java
record Foot(int x, int y, int z)                // 世界格，y 是脚所在空气格，不是地板格
record Point(double x, double y, double z)     // 世界连续坐标，敌眼已含高度；不可再次加眼高
interface Field {
    boolean hard(int x, int y, int z);
    boolean walkable(Foot feet);
    default boolean known(int x, int y, int z) { return true; }
}
record Candidate(String id, Foot hide)
record Member(String id, Role role, Foot feet, Purpose purpose, boolean acceptSpread)
// 也可 new Member(id, role, feet, purpose)，仅 MACHINE_GUNNER 默认 acceptSpread=true
```

1. `Foot.at(double height)` → `Point(x+0.5, y+height, z+0.5)`；导航目标用 `at(0)`。若取自地形层的局部列，先加 origin。脚格与其上格还会独立验证无硬障碍。`walkable` 必须核实落脚支撑、两格净空、禁入地形、实体体型等；采样外返回 false。`hard` 仅代表能挡弹的实心整格，不要传入树叶、草、水、隐蔽分或仅有微小碰撞体的方块。不能确认的格覆写 `known=false`，不得用假墙或假空气填充。按需缓存同一快照的查询；不要为射线加载区块。
2. `List<Point> threats` 首项是本轮主射击目标的已知眼位，后续是所有其余可信威胁的眼位（含侧后方）；由调用方去重、剔除过期情报并选择主目标。不能仅把正面敌人传入。没有目标则无分配。分配以同一主目标为一组；分组间和重算前已有预订由运行时排除。
3. `Candidate.id` 是稳定的小掩体标识，不是角色 ID；同一树干/短墙不同隐藏格共用一个 ID，可将长墙按可独立使用的区段分组。每个隐藏格只属于一个 ID。`Member.id` 是唯一稳定标识（建议 UUID 字符串）。重复成员 ID 或同一隐藏格挂不同 ID 会抛 `IllegalArgumentException`。`Purpose.STATION` 是驻守，`ADVANCE` 是推进到下个可侧探的安全点，`RELAY` 只在突击手确实突进时使用；没有长期的 RELAY 状态。

## 2. 判定、找位、分配

```java
CoverTactics.ray(Field field, Point from, Point to) -> Sight  // CLEAR / BLOCKED / UNKNOWN
CoverTactics.assess(Field field, Foot hide, List<Point> threats) -> Assessment
CoverTactics.peeks(Field field, Foot hide, List<Point> threats, Role role) -> List<Peek>
CoverTactics.peeks(Field field, Foot hide, List<Point> threats, Role role, boolean acceptSpread) -> List<Peek>
CoverTactics.allows(Role role, Status status, Purpose purpose) -> boolean
CoverTactics.assign(Field field, List<Member> members, List<Candidate> candidates,
                    List<Point> threats, ToDoubleBiFunction<Member,Candidate> pathCost)
                    -> Map<String, Assignment>   // 键 = 成员 id；未分配者缺席
CoverTactics.plan(与 assign 相同的五个参数) -> Plan
record Plan(Map<String,Assignment> assigned, Map<String,Rejection> unassigned)

record Face(int dx, int dz)                   // 朝敌正面法向，水平单位格
record Assessment(Status status, Reason reason, Optional<Face> face, int exposedThreat)
record Peek(Foot feet, Side side, Stance stance, int exposure, Tradeoff tradeoff)
record Assignment(Member member, Candidate cover, Status status, Optional<Peek> peek, Event event)
```

- `assess` 检查站姿眼高 1.62、躯干 1.10；两者到主敌眼的射线必须首先命中近邻同一硬障碍列，且敌在其正面、隐藏格在背面。纯邻墙、只有远墙或只有矮墙都不够。其余威胁不要求同一堵墙挡住，但任一射线可见即不安全。存在真正背敌面而另一威胁看穿时为 `COMPROMISED`（`exposedThreat` 为首个看穿者下标，否则 -1；主目标看穿但有次要敌人被近墙挡住也算失守）。没有真实背敌面、主目标只被远墙遮挡、无情报、未知射线、不可站立 → `INVALID`。`Reason` 为 `PROTECTED / EXPOSED / NO_FACE / NO_THREATS / UNKNOWN / UNWALKABLE`。`SAFE` 只说明能躲，不保证能探。
- 体素 DDA 从端点所在格逐格判断，穿棱角时同时跨轴，不把仅擦角的方块当墙。法向取水平四邻格，不以对角格定面。区间采用 floor 格坐标；端点本身落入硬格或未知格、命中前遇到未知格、起终格曼哈顿距离超过 512 时为 `UNKNOWN`，不当作可射或被挡。视线检查无法替代游戏内最终枪口复核。
- `peeks` 仅为 `SAFE` 产出有序不可变列表，沿墙左右各尝试 1–2 格，必须同高、中间格与端点都能走，能原路回撤。`LEFT/RIGHT` 为面敌视角（面 +X 时左为 −Z）。姿态 `STANDING` 眼高 1.62、`PRONE` 眼高 0.45；卧姿另查藏身位低射线。每个结果到主目标眼位必须 `CLEAR`。`exposure` 为可看见该姿态关键部位的威胁数；优先低暴露、短路程，同等条件优先符合角色的姿态。卧姿意味着更低轮廓但动作/瞄准代价更高，仅容许宽容散布的角色在低位射线畅通时采用；不改变现有 `AccuracyModel`，不授予命中加成。实体不支持卧姿时仅选同位可用的站姿方案，不能假装已趴下。
- `Tradeoff.PRECISION` 对应站姿；`LOW_PROFILE_ACCEPT_SPREAD` 对应卧姿（躯干高 0.28）。`Stance.eyeHeight` / `torsoHeight` 是公开字段。`acceptSpread=true` 是明确接受较大误差且实体支持卧姿的策略输入，不等于强制卧姿；同等暴露/距离优先低轮廓。非压制任务或不支持卧姿时显式传 false。继续根据真实移动、持续瞄准时间和后坐力调用原精度模型，不因姿态伪造满瞄或叠加命中判定。
- `pathCost.applyAsDouble(member,candidate)` 为到隐藏格的路径代价（按方块量级），负数、NaN、无穷代表不可达。ADVANCE/RELAY 的推进方向、绕路上限由此回调约束。STATION/ADVANCE 要求非空 `peek`，RELAY 必为空且 `event=RELAY`，只路过，不停车、不进入侧探循环；其余选择为 `event=COVER_SELECT`。只发一次选择/变更 trace，无分配则退守或继续普通战术，不选失效墙。需要原因时用 `plan` 代替 `assign`，从 `unassigned()` 读取 `NO_THREATS / NO_COVER`（含政策不允许）`/ NO_PEEK / UNREACHABLE / CAPACITY`。
- 分配对每个掩体 ID 容量硬限 1；同一格不能挂多个 ID。先处理驻守、再处理突进；按可选数量和 ID 确定优先级，必要时通过增广重新匹配。成本含路径、射程偏好（沿用 `AccuracyModel.RANGE_BLOCKS`）、暴露、相邻扎堆惩罚。相同快照和纯成本函数下与成员/候选遍历顺序无关。不是全队全局最小成本求解；不锁定不同掩体间的探头通道，运行时仍须处理拥堵和友军挡枪。

| Role | SAFE + STATION / ADVANCE | SAFE / COMPROMISED + RELAY | 默认允许卧姿 |
|---|---|---|---|
| RIFLEMAN、CAPTAIN、SNIPER、BOUNTY_HUNTER、SHOTGUNNER | 是 | 否 | 否 |
| MACHINE_GUNNER | 是 | 否 | 是 |
| ASSAULTER | 是 | 是（仅突进中继） | 否 |

`INVALID`（没有可证明的实体掩体）对所有目的否决；`COMPROMISED + STATION/ADVANCE` 对所有角色否决，包括突击手。`allows` 只判角色政策，不代替几何、可达与本轮变更检查。

## 3. 执行循环与事件

下列类型均在 `PeekCycle` 内，唯独 `Status` 与 `Event` 在 `CoverTactics` 内。每名 STATION/ADVANCE 成员各保存一份 `State` 和其不可变分配；先导航到隐藏格，再初始化，切勿每 tick 重置。

```java
record Budget(int exposedTicks, int maxShots)
PeekCycle.Budget.forRole(Role role, boolean suppressing) -> Budget
record State(Phase phase, long sinceTick, long startTick, long permitTick, long lastShotTick, Budget budget, int shots)
record Input(boolean atHide, boolean atPeek, boolean ready, boolean targetKnown,
             boolean clearShot, boolean cancel, boolean danger, Status status)
record Step(State state, Action action, List<Event> events, Reason reason)
PeekCycle.hidden(long now) -> State
PeekCycle.hidden(long now, Budget budget) -> State
PeekCycle.tick(State state, long now, Input input) -> Step
PeekCycle.event(State state, long now, Input input, Signal signal) -> Step
PeekCycle.shot(State state, long now) -> Step
PeekCycle.shot(State state, long now, boolean burstFinished) -> Step
```

`now` 是单调递增的服务端游戏 tick。`atHide/atPeek` 要确认到达实际目标，不能仅靠正在寻路；`ready` 含上膛、瞄准、冷却与姿态完成。`targetKnown` 是仍有可信同一目标，并非此刻无遮挡（藏身时本应不可见）。`clearShot` 必须来自实际枪口到目标和友军检查。每 tick 用最新威胁和地形复核 `assess`；原探位/退路、姿态、主目标已变或不可用时置 `cancel`，紧急避险置 `danger`。重新选择目标/分配不可覆盖正在回撤的状态。

1. `HIDDEN` → `HOLD`，掩体后准备至少 8 tick，满足 `atHide && ready` 后 `PEEK_OUT` → `MOVE_OUT`，记录 `PEEK_START`。按 `peek.stance()` 准备姿态，向 `peek.feet()` 导航。未到位不能射击。
2. `atPeek` → `EXPOSED`，记录 `PEEK_EXPOSE`，先确认一 tick；仍在位且 `ready && clearShot` 才给 `FIRE`，这是**许可而非射击事实**。仅此动作允许调用既有 TaCZ 开火路径，仍须遵守警告弹、射速、弹药及原有安全规则。未成功不报 `shot`，下 tick 重评；不得在其他动作绕过许可偷射。
3. 一次许可至多执行一次射击动作。单发或最后一发成功后**同一 tick** 调 `PeekCycle.shot(step.state(), now)`，消费其新状态、`PEEK_FIRE` 和 `PEEK_RETREAT`，立即执行 `MOVE_BACK`。连发中间弹成功调 `shot(step.state(), now, false)`，未达弹数上限则仅记录 `PEEK_FIRE`，仍 EXPOSED、动作 HOLD，下一 tick 重新申请许可，不重置预算；若事后才知道点射停止，同 tick 再发送 `BURST_END`。`shot` 只接收刚返回 FIRE 的同 tick 状态，否则抛 `IllegalStateException`；不额外等待弹药冷却或动画。
4. 取消、目标丢失、危险、掩体失效优先于开火。普通撤回 `WITHDRAW` → `MOVE_BACK`，回到 `cover.hide()` 后 `HIDDEN` → `HOLD`，事件 `PEEK_CYCLE_DONE`。失效/危险或回撤达到 30 tick 则 `REPLAN`：立即停火，交给逃生/安全重选，不再向危险旧点寻路；失守转变记录 `COVER_COMPROMISED`。`REPLAN` 后丢弃旧分配与状态，不能把它当作循环完成。`events` 有序、可空；`reason` 解释等待、超时或中断原因。

### 射控预算与事件

推荐初始化 `PeekCycle.hidden(now, PeekCycle.Budget.forRole(role, suppressing))`，`suppressing` 与射控本轮压制策略一致；无预算重载默认普通步枪。预算保留至回撤完成，下一轮需要改变时在安全隐藏位重新初始化。仅探头时将射控点射长度截为 `min(原长度, state.budget().maxShots())`，不要修改普通战斗连发。到达弹数上限，即使传 false 也会在成功当 tick 撤回。每次撤回同步结束射控当前点射，别让未完成的余弹跨轮继续。警告特效不是实弹成功，消费警告后请立即发送 `BURST_END`，不得虚报 `shot`。

| 角色/任务 | 暴露 tick 上限 | 每轮成功发数上限 |
|---|---:|---:|
| SNIPER、BOUNTY_HUNTER、SHOTGUNNER | 6 | 1 |
| RIFLEMAN、CAPTAIN 普通 | 8 | 3 |
| ASSAULTER | 12 | 5 |
| RIFLEMAN、CAPTAIN 压制 | 20 | 9 |
| MACHINE_GUNNER | 24 | 10（不是常规 30） |

出掩移动上限 20 tick；从离开隐藏位到撤回决策总计不超过 `20 + exposedTicks`。预算可自定在 2–24 tick、1–10 发内，二者均为硬上限，不保证打满。暴露开始或上次成功射击后满 5 tick 仍无进展即 `STALLED` 提前撤，避免冷却/视线问题卡住。装填、拉栓、切枪、永久失败或已知无法继续的情况**立即**报 `BURST_END` 或 `CANCEL`，不要等超时。真正瞄准延迟须在掩体后 `ready` 前满足（例如狙击 24 tick）；不可探出后才清零瞄准计时。

显式事件与 tick 共用门控。`Signal.TICK` 等于 tick；`START` 在隐藏位请求出掩、`EXPOSED` 报告已暴露（途中尚未到 `atPeek` 被看见会提前撤）、`CLEAR_SHOT` 在 EXPOSED 请求开火，均不能跳过输入验证和计时。`SHOT / BURST_SHOT` 分别等价于单发/中间弹回报（推荐成功后直接调 shot）。`BURST_END / TARGET_LOST / SUPPRESSED / INJURED / COMPROMISED / CANCEL` 无需等下一个 tick，立即中止出掩/射击。若已安全处于隐藏位则留在隐藏位，若在回撤中则不重置回撤计时；`COMPROMISED` 始终触发安全重选。用最新状态依次消费事件，不能重放旧许可。`PeekCycle.Reason` 与 `CoverTactics.Reason` 不同，建议显式限定类型。

```java
// 示意：先替换 state 再消费动作；日志按 events 顺序逐条写，附 member/cover/side/stance/reason。
var step = PeekCycle.tick(state, now, input);
trace(step.events());
if (step.action() == PeekCycle.Action.FIRE && tryOneShot()) {
    step = PeekCycle.shot(step.state(), now, singleShot || burstFinished);
    trace(step.events());
}
state = step.state();
applyNavigationOrReplan(step.action());
```

## 4. 限制与复核

仅模拟已知敌眼和离散中心线，不模拟穿透、弹道下坠、半砖/精细形状、实体碰撞宽度、动态导航和连续动画。建议传入有限局部候选集和缓存的路径成本；个体每 tick 复核当前点与朝向即可，不必全队每 tick 重新分配。测试入口：`./gradlew.bat test --offline --tests "com.example.tacztactical.core.cover.*"`。纯逻辑测试不等于运行时枪械、动画或联机验收。

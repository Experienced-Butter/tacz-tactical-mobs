# TEAM1 交接：纯 Java 队长阶段计划

状态：纯策略与新增 JUnit 5 测试完成。**未接入 runtime，不会自行改变游戏内行为**。未改既有测试、Gradle、README 或运行时代码。无注册项、外部依赖、世界访问、时钟、随机数和静态可变状态。

## 公共 API

包 `com.example.tacztactical.core.team`，源码四个同名文件；测试见 `src/test/java/com/example/tacztactical/core/team/TeamPhasePlannerTest.java` 的构造示例。

1. `EngagementBand.estimate(Role, WeaponCategory, WeaponHandling, int capacity, double fireCeiling)` → `ideal()`、`outer()`（格）。也可用经标定的 `new EngagementBand(ideal, outer)`。UNKNOWN 回退到角色类别。按类别参考长度和固定瞄准时间减实例稳定延迟，二分求 `d*tan(AccuracyModel.errorDegrees)` 的精瞄与区域压制容忍半径边界；弹匣容量仅影响压制容忍度，最大包络只截顶。建议按枪、附件、容量和环境缓存，变化再算。不是 TaCZ 弹道或命中率实测。
2. `TeamSnapshot(tick, commanderAlive, posture, pinned, members, window, opposition, feint)`：同一接触的存活、可指挥成员；按稳定字符串 ID 排序，建议用 UUID 字符串。重复 ID 和非法距离/生命值拒绝；成员列表及候选表防御性复制。嵌套值类型如下：
   - `Member(id, role, health, gun, contact, hardCover, lastMoveTick, routes)`。health 为 (0,1]；hardCover 指本人目前实际躲在硬掩护后，不是附近有墙。按 lastMoveTick 再按 ID 轮换。
   - `Gun(band, rounds, capacity, ready, warningOnly, reloading, canReload)`。rounds 用 `loadedRounds()` 含膛中弹，capacity 不含膛中弹。ready 应包含 TaCZ 和 AI 当前实弹就绪条件；首发警告单列。缺枪时使用不可射、不可换弹、零容量零装弹和仅作结构占位的带，不可把角色默认枪当成真实装备。State 无实际 RPM、整次换弹时长、真实备弹、实枪散布/后坐曲线，未伪造这些输入；重量、基础瞄准时间取实例 `WeaponHandling`，类别须由上游映射。
   - `Contact(sector, distance, aimedLane, suppressionLane, sharedCover, recentlyHit, nearMissStress)`。相同 sector 表示可相互覆盖的同一威胁区；两个 lane 必须分别用新鲜真实射界和已知可安全压制区域计算，包含距离、友军和武器适用性。距离和候选剩余距离使用同一格数口径；贴身时取经高度核验后的水平距离。sharedCover 需要上游确认共用/相邻掩体或同脚格，绝非凭距离猜测。
   - `Map<Route,Destination>` 每类最多一个已验证可达、避开敌侧且未占用的终点：`FORWARD/BREACH/FLANK/REAR`；`Destination(CoverTactics.Foot feet, remainingDistance, etaTicks, hardCover)`。ETA 须保守计算，普通推进不超过 48 tick，短程强攻、侧绕与压制步行不超过 24 tick。纯层处理本拍目的格去重，不承担跨队预约、射线或寻路。
   - `Window(observed, noDamage, noProgress, noBehaviorChange, effectiveSuppression)`：三个值均为连续观察区间的 tick 数，双方伤害、到位/获得射位、敌方探头变化分别重置。失联、换目标或行为不可测时禁止沿用累积值，未知的计时填 -1。observed 表示有可靠接触供正常规划；持续压制有效时绝不判僵局。`Optional<Opposition>` 是观测推断的敌方健康人数当量与活跃枪数，未知为空，禁强攻。切勿读取隐藏敌方装备。
3. `TeamPhasePlanner.plan(snapshot)` → `Result(status, Optional<TeamPhasePlan> plan)`。`PLANNED` 才有计划；`NO_COMMANDER/NO_TEAM/WITHDRAWING/NO_ACTIVE_FIRE` 无计划，分别交给无指挥降级、单兵、原撤退或安全恢复逻辑。最后一种不能再接回旧前压旁路。全队空弹或全无有效射界时，由执行器安排安全脱离、找掩体或恢复，不能虚报火力。
4. `TeamPhasePlan(phase, issuedAt, leaseTicks, minimumFire, assignments)` 的不可变任务表按成员 ID 排列；`Assignment(duty, profile, destination, sector, minimumRounds)` 为互斥职责，最低弹量是接令起始门槛，不是发射次数或无限持续保证。`activeFire()` 只计静止的 `SUPPRESS/AIMED_FIRE/CLOSE_FIRE`；`OVERWATCH` 为观察/继续现有换弹，不发起换弹。移动压制也不重复计入留守枪数。

## 决策与接线事项

- 仅将已送达的真实撤退、失去指挥、明确防御映射到 `Posture.WITHDRAWING/INDEPENDENT/DEFENSIVE`，其余 `FREE`。不要把旧 `advance=false` 或 `no_maneuver_element` 逐字当作防御命令。`StrategicAdvisor` 不再按角色授权。`AdvanceCoordinator.tick` 在新计划控制期间不可独立补发名额，也不可用 `FireControl.range` 或互静时间再筛一次。`AdvancePolicy` 只复用配额和 160 tick 常量。
- `HOLD_FIRE` 指守位射击，不是停火。`LIMITED_ADVANCE` 只在未被压制、超个人 outer、非近战角色、能到更近硬掩体且不越过 ideal 或进入 12 格即时威胁圈时允许。每个移动扇区先锁定至少一名可用压制者（至少 6 发），再按 `MovementThreatPolicy.choose` 固定整段 `SPRINT_BOUND`（不射）或 `ASSAULT_WALK`（有有效压制、短段且本人可持续射击）。选择是确定性贪心，不保证填满名额。
- 常规推进不可行且三项计时均 ≥160、无持续压制效果时才考虑破局。`BREACH` 要求 `ForceBalancePolicy.measure` 己方力量严格占优、均血 ≥70%、过半成员就绪且至少半匣、保留枪数严格多于敌活跃枪数、同扇区持续压制、12 格内有已验证短突击点。最多两人且不超过配额，终点可不是硬掩体；缺终点不盲冲。
- `FEINT_WITHDRAW` 需 `Feint.AVAILABLE` 和硬掩护伏击者，仅一人从当前硬掩体撤到更远的硬掩体。上游默认 `DISABLED`；确认可追踪追击/失诱才打开。发令即锁为 `WAITING`，执行期持有原计划；重评等待、追击 `PURSUED` 或超时 `FAILED` 时回守，之后记 `SPENT`，不再诱敌。仅新接触可重新解锁。没有内置计时器，不会自动识别敌人追来。
- `CQB_DISLODGE` 优先于普通阶段。确认冲突且 ≤2 格时，可射健康者近射，不能直射者有安全侧出口才绕侧；重伤（≤30%）、缺实弹、缺出口、超绕侧配额者紧急撤离。`EVACUATE` 不计进攻名额；目的格空表示由执行器立即找安全出口，不能盲跑。防御姿态不派进攻性侧绕。零有效火力时仍返回不可行，需上游优先解危。
- 同一拍只新发一个 `RELOAD`，低于三分之一弹量、当前有硬掩体、可装填且不损害最低火力或锁定掩护才可入选；已有换弹未完时不开新的。任务 3/4 请在 `runtime/FireControl.java` 的 `service` 约 55–58 行对空弹与战术换弹**同时**检查计划授权、当前硬掩体和火力；`fireSuppression` 约 299 行也经 `service`，只传 `safeWindow=false` 挡不住空弹换弹。保留观察换弹、拉栓和原生射击结果检查。警告首发由执行器按现有安全规则完成，不能充当实弹压制。
- `Encounter` 应持有单一已送达计划、接触级计时和诱敌锁。到位、租期届满、队长失效、真撤退、焦点变化、CQB、射界/支援/路径失效时重评；移动前复核同扇区支援实际可用。不得每 tick 重抽名额、续租或临场改剖面。推荐 trace 记录 status、phase、各自 assignment、实射/换弹成败及失效原因。快照中的活跃火力仅保证发令时，不代表整个租期持续命中或无冷却。

## 验证与工作记录

两次执行前均检查 Java 进程，未检测到运行中的服务端或 Gradle wrapper。命令 `gradlew.bat test --offline --console=plain`；首次因规划器 lambda 捕获非 effectively-final 的 floor 编译失败，改为预先计算 spareFire，并统一强攻出发最低弹量。原测试未改动。复跑 `BUILD SUCCESSFUL in 16s`，`TEST_EXIT=0`；`build/test-results/test/TEST-com.example.tacztactical.core.team.TeamPhasePlannerTest.xml` 为 tests=12, skipped=0, failures=0, errors=0。没有执行 build、GameTest、客户端或实机测试。

实质记录：①核对子代理约束；②审阅队长评估；③定位纯策略及测试；④核对互静旁路和人数配额；⑤核对威胁与精度；⑥审阅战略偏好与掩体安全；⑦核对旧测试契约；⑧查 TaCZ 观测与换弹入口；⑨核对压制射击和旧租约；⑩提交设计评审并取得五项裁决；⑪确认 Java/JUnit 与重伤阈值；⑫实现实例优势带；⑬实现不可变快照和任务表；⑭实现阶段分工；⑮编写场景及贯穿不变量测试；⑯检查进程并首次编译；⑰修复捕获和最低弹量；⑱复测并核对 JUnit XML；⑲交接执行器边界。

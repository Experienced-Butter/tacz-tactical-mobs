# TEAM2 交接：共享占位与队长贴掩体解危

基线 `d4c39dc`。经主代理裁决后实施，仅竞技场 `TerrainMap` 小队战斗链。未修改任务 1 纯策略、已有测试、FireControl、TacticalEvents、TacticalConfig、构建或资源文件；没有新依赖、注册项或存档格式。

## 实现与审查结论的差异

1. 新增 `runtime/CoverOccupancy`，由每服 `SquadManager` 持有。按成员保存一份含队伍、cover ID、脚格、用途、到期 tick 的租约。普通掩体从授予到接近、探头及返回全程每拍续租，TTL=20，`now >= until` 失效。同队同 ID 或同脚格禁重领，跨队水平距离 ≤2 且脚格高度差 ≤1 禁配（长墙远端可有相同 segment ID）；原敌方实际位置 <4 格候选过滤保留。`CoverCoordinator` 先筛后逐人检查并认领；`PeekController` 取消、RELAY 消耗释放普通租约。CQB 出口的 ID 为 null，旧 peek 释放不会误删它。`SquadManager` 处理过期、成员离开、卸载和退役；卸载/退役清理不逐条写日志。
2. `Encounter.conflict` 是唯一瞬态 `CoverConflictDirector`。不保存实体、世界、枪或敌方坐标。两人实际水平距离 ≤2、高差 ≤1，且有同脚格、碰撞箱相交、本人成员正位于已分配 hide，或双方脚格公共一格邻域内存在同一硬体素，才触发。**不要求额外 40 tick 目击记录**，隔墙僵持不会因记忆过期而失效。隐藏身体只用于物理冲突与选择远离危险的出口，不能产生射击点。仅预约、来袭方向、无共享障碍的开放地近邻都不单独触发。每名冲突者优先近处可见威胁，稳定 UUID 破平；非冲突支援先覆盖参与冲突的主目标，否则覆盖首个冲突扇区，不承诺同时覆盖所有方向。
3. `SquadManager.tick` 在旧推进和掩体发奖前调用 `e.conflict.update(level,e,map,now)`。真撤退与可执行的撤退命令优先；仅存活在册、已加载的队长在通信内至少两人时立即签发。预检危险规避，排除正在逃生者，保留其导航；同拍后续 `HazardSensor.avoid` 使用已有缓存。已送达 DEFENSIVE 不派绕侧。有效时 `advance.reset` 且跳过两个旧发奖入口。`GunnerBrain.tick` 步态维护后调用 `execute`，已受令者不再走搜索、普通探头迟疑、站位和旧射击分支。未受令的断联者仍走原本逻辑，不获得团队 FLANK。`needsDraw` 的提前返回只对已授予 EVACUATE 让路。
4. `decide` 校验签发身份，屏蔽无同扇区火力的 FLANK 候选，再使用 `TeamPhasePlanner.plan`，不重写任务 1 配额和分工。只有 `NO_ACTIVE_FIRE` 产生单独的安全恢复表（冲突者撤离，其他观察），不会伪造零保底计划。警告未完成、重伤、缺枪、未就绪或空弹者不充当射手。非冲突支援要求同拍可射且至少 6 发。CQB 不开启新换弹任务。快照中的交战带只作未使用的结构占位，不能拿去做普通阶段估计。
5. 执行租约上限 12 tick，队长或联系变化、焦点变化、接触变化、失去武器/火力、重伤、出现直射、到位、路径受阻和危险介入时取消或重评。近射与支援都在停步后重新检查真实枪弹、冷却与健康：主目标使用 `FireControl.clearShot`；非主目标只在本人本拍 `Perception.visible` 后取眼位，再检查已加载区、方块碰撞射线及 `crossesAlly`，不改主焦点和 `e.lastSeen`。开始瞄准时 `aimSince=now`，不倒填；调用现有 `fireSuppression` 发即时短射，它继续做散布后友军检查和真实 TaCZ 结果处理，没有保证命中或散布后不击墙。没有主目标时原发射接口不可用，仅作避险。
6. 出口仅同层相邻一步，预检并在执行时复核 `CoverField.walkable`、冷热/碰撞、足迹、租约、近敌距离改善、路径确实到达且节点不绕行。移动整段 RUN 不射。侧绕受小队名额约束，且需同一计划同扇区另一人过去 3 tick 内的 `SHOT/LAST_SHOT`、仍有弹与有效射线；首次最多等 3 tick，不把 WAIT、观察和发令等同于开火。无出口停止，不盲跑。当前只选择每类一个候选，抢址失败可能要等下一次重评；不是全局最优匹配或多格包抄。近失压力保留，仅在受令期间不经过普通迟疑。

## 任务 3 / 4 接口与实机检查

- 任务 3 在 `SquadManager` 相同边界先消费 `e.conflict.update`，true 时应清除普通阶段租约并跳过普通阶段发布；成员在 `GunnerBrain` 的 `e.conflict.execute` 之后才进入普通阶段。不要并行再跑另一套 CQB 决策。通用移动目的地可复用同一占位表，但应显式区分用途，不能让遗留 peek 释放新的移动租约。任务 4 如收紧 `fireSuppression` 或 `service`，保留经真实目击、非警告、非空弹的紧急近射分支。
- 查看 `COVER_OCCUPY/COVER_RELEASE` 的队员、格、用途与期限；按 `squad + plan` 关联 `CQB_PLAN`（发令人、名额、有效枪数、原因）、`CQB_CLOSE_FIRE/CQB_SUPPRESS/CQB_FLANK/CQB_EVACUATE/CQB_OVERWATCH`。`stage=assigned` 仅为分工，`stage=attempt result=SHOT/LAST_SHOT` 与已有 `FIRE` 才是实弹证据。结合 `CQB_BLOCKED`、`CQB_END`、`MOVE_MODE` 复核实际是否移动。建议实机测试同树两侧失联 80 tick、队长阵亡、空枪拔枪重试、侧出口突然被占、队友横穿、非主焦点近敌、TNT 中断。以上场景未实机运行。

## 验证记录

两次先检查 Java 进程，未发现在线服务端或运行中 Gradle wrapper，然后在工程目录执行 `gradlew.bat test --offline --console=plain`，未并发启动服务端。

- 首轮编译成功，482 项中既有 `DoctrineRuntimeTest.resultReportsLostAndSurvivingMembersWithStableFields` 失败：`manager.lost(null,...)` 经 `CoverCoordinator.release` 重查 `SquadManager.get(level)`，空世界触发 NPE。改为在管理器直接移除自有租约，只在有世界及真实租约时写日志；未改该测试。同步加强危险规避和真实支援发弹检查。
- 最终 `git diff --check` 返回 0（Windows 有 LF/CRLF 提示），离线 `test` 显示 `BUILD SUCCESSFUL in 14s`、`TEST_EXIT=0`。`build/reports/tests/test/index.html` 汇总 482、失败 0、忽略 0；核对 `build/test-results/test/TEST-com.example.tacztactical.runtime.CoverConflictPolicyTest.xml` 新增 8 项及 `DoctrineRuntimeTest` 12 项，均 skipped/failures/errors=0。覆盖占位、TTL、替换/释放、近远和高度、队长身份、撤退、健康/弹药、名额/同一出口、异扇区、零火力。未执行 Gradle build、GameTest、客户端或真实局；世界路径、散布射线、实际时序和负载需主代理验收。

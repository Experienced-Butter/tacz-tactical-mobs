# TEAM4 交接：守位计划下的单次侧探与有限续压

基线 `54290a0`，主代理裁决 A + 旧探头信号门修复。新建运行时 `TeamExposureDirector` 与测试 `TeamExposureRuntimeTest`，修改 `TeamPhaseDirector`、`SquadManager`、`FireControl`、`PeekController`。不修改已有测试、任务 1 核心规划器、任务 2 冲突控制器、存档、注册或构建配置。无新依赖。未运行游戏。

## 签发与所有权

- 只在原有 `HOLD_FIRE` 已签出有效草案、其他固定射手通过 `covered` 后尝试一次。保留所有原始实测 lane，不把侧窗填进快照。发布前最多将一名原 `OVERWATCH` 改成 `SUPPRESS`、`sortie=true`、起始 6 发；不改变期限、最低火力和其他职责。未找到或认领失败保留原令。无火力时不伪造计划；空地原射手继续原守射。`LIMITED_ADVANCE` 不派侧探，不改固定压制手、整段 RUN 不射、起步 5 tick、同计划同扇区实弹 8 tick、独占换弹及任务 3 的未启用阶段。
- `SquadManager` 先处理 CQB 和危险规避，`GunnerBrain` 保留 `conflict.execute → phase.execute` 短路。旧 peek 在发布前取消；额外射手只由 `phase.execute` 驱动，动画读同一状态。除紧急接管外，拔枪失败也可先收回。`extra` 标识保留到原拍结束；即使已归位也不会接上普通固定压制、重复侧探或充作 `covered`。这与初审中建议归位后立即重评略有区别：实际保留其他成员的原租期，避免反复提前换拍。正常结束释放控制器、停止开火、只保留必要枪务。
- 普通拍提前结束立即切为 `WITHDRAW`；单人只做有界无火归位，期间不再领普通计划或本地探头。危险、CQB、真撤退、失去地图/成员等直接让位；只释放本人仍持有的普通藏身点，不清掉新 CQB exit，不停止紧急控制器导航。成员失去保护或回路被堵时记录失败，不声称回到掩体。

## 几何、时序和实枪

- 由成功的本人 `Perception.scan` 或 `clearShot` 保存主目标 UUID、身体样本、tick；不从队友报告生成个人样本。签发要求本人对同焦点有 ≤12 tick 的新鲜样本、真实可射且至少 6 发、角色能多发、无近失迟疑/伤退、未在换弹/拉栓/拔枪/冲刺等状态，人已停稳且居中，`SAFE` 并实际站姿头和躯干对全部报告受保护。仅站姿、同高度、横向相邻一步，主威胁 ≤6 格拒绝。检查原地和侧窗干地、危险温度、扫过的碰撞箱与活体阻挡、跨队占位、射程、加载、方块和友军线。普通租约锁原藏身点；现有一人一租约，侧窗只逐拍复查，**不具备双格原子占位**。移动用一格直接 MoveControl，非远程寻路，不传送。
- `HIDDEN → PEEK_OUT → EXPOSED → WITHDRAW`。只在掩体后等真实举枪回读（上限 3 tick），不倒填瞄准时钟；签发起 14 tick 内必须到位，个人入口样本过期会更早取消。早于合法射位暴露、威胁变化导致几何失效、受伤、近失、枪或射线失效都立撤。到位首拍即 `SUPPRESSIVE_ENTRY`，使用本人本拍真视野或本人新鲜旧点，走现有 TaCZ 大散布压制，不要求精度稳定。首发不成功立即撤，零发不站着观察。无新目击只允许在同一有效旧点补完两枪后撤。
- 自己本拍 `Perception.visible + FireControl.clearShot`、站稳且真实 `delay(..., false)` 达标后才升级 `AIMED_FIRE`；没有判断敌人是否正在瞄准的能力。机器枪在明确精瞄分支不追加横扫。失去本人真实目击后，`SUPPRESSIVE_CONTINUE` 只打本人最近可见点，复查射线，最多 2 发且样本年龄 ≤6 tick；对仍可见但被队友穿线的情形不盲射。整个侧探最多 6 发、18 tick 暴露；只在已开枪后容许有界的正常枪间冷却（距上次发弹不超过 6 tick）。原地 `HOLD_FIRE/AIMED_FIRE` 不强制先压制，实际射过的枪失去 LOS 也可按相同 2 发/6 tick 门短续压；`invalid` 同步核对，不把这些续压算成推进凭据。正常以至少两发为目标；异常、末发、原生拒绝或相位中断立撤，不强补子弹。归位上限 14 tick，必须本人实际到位且整身受保护才报成功。
- 恢复期旧 `PeekController` 只修两个门：`advance` 传入实际 signal 给 `PeekCycle.event`，不再吞掉受压、受伤、取消或枪务中断；快速许可只开放给 `EXPOSED && quickReady && blindSuppress`，额外核对旧点射线，精瞄仍需真实 ready。旧恢复控制器的角色预算、自主重试、记忆长度、预备与回撤时钟并未全部改成正式侧探的规则。

## 证据和实机待验

按 squad、plan、成员关联 `TEAM_ASSIGN sortie=true`、`TEAM_EXPOSURE stage=start/exposed/attempt/retreat/release`、`TEAM_SHOT` 与 `FIRE`。尝试含 intent/result/visible/sampleAge/shots/exposedTicks；收回和释放含 reason/zero/pair/continued/holdUntil。重点区分 `early_exposure`、`near_miss_hold`、`injured`、`trigger_WAIT/END`、`protected_return`、`return_blocked_or_timeout` 与 `cqb`。只有 `SHOT/LAST_SHOT` 递增回执，额外枪不写支援时间戳。原有压制接口散布后仍做友军保护，但不能保证每发散布后都不击墙。

实机优先观察：本人 12 tick 目击与既有硬掩体能否同时满足、侧移惯性/提前暴露和实际到位率、TaCZ 真实射速及反复切换、弹着点、近失后快速撤回、队友穿越和侧窗被占、CQB/TNT/队长阵亡时的导航与租约、动画同步和每拍复查负载。保守门可能使签发频率偏低，尤其纯躲藏超过 12 tick 时不会靠友军报告主动冒头。当前能观测己方近失迟疑和射击/撤回，无法将对方缩回、瞄准中断或换位可靠归因到某次压制；零伤害正常，不用它或 LOS 消失伪造压制效果、僵局三时钟、强攻或诱敌。

## 离线验证

两次都先检查 Java 进程，未发现在线服务端或并行 Gradle wrapper；执行 `gradlew.bat test build --offline --console=plain`。首轮 `BUILD SUCCESSFUL in 15s`，补强活体占道和日志字段后最终 `BUILD SUCCESSFUL in 13s`，两次 `GRADLE_EXIT=0`。最终 `build/test-results/test/TEST-*.xml` 按 testsuite 汇总 78 套件、501 项，failures/errors/skipped 均 0；其中 TeamExposureRuntimeTest 10、TeamPhaseRuntimeTest 9、CoverConflictPolicyTest 8、TeamPhasePlannerTest 12，均无失败/错误/跳过。`git diff --check` 退出 0（Windows 换行提示），构建生成 `build/libs/tacztactical-0.1.0-alpha.1.jar`，574751 字节。Gradle 提示部分过时 API/特性。

新增离线测试覆盖职责发布、非守位拒绝、枪弹/掩体门、一步站姿、真假回执与去重、入口/稳定精瞄、失线时限与弹量上限、旧控制器信号和快速许可。没有启动 GameTest、客户端或专服，测试不证明世界内动作、动画和实弹效果。

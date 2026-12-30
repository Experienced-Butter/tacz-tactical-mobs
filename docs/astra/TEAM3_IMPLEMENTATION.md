# TEAM3 交接：竞技场团队阶段执行器

指定并核实基线 `bd9aa9c`。按主代理裁决完成守位和有限推进切片。新增 `runtime/TeamPhaseDirector.java`、`runtime/TeamPhaseRuntimeTest.java`（测试树）；修改 `Encounter`、`SquadManager`、`GunnerBrain`、`CoverCoordinator`、`PeekController`、`FireControl`。未改核心规划器、任务 2 协调器、已有测试、构建配置、注册项或存档；没有新依赖。未运行游戏。

## 需要保持的调用顺序

1. `SquadManager.tick` 仅在竞技场清掉旧 `advance` 许可，**不再调用 `advance.tick`**。旧类及其纯策略保留兼容，不用于运行时发奖。先运行任务 2 `conflict.update`，将其结果交给 `phase.update`；CQB 占用时普通计划终止，仅释放自己持有的非出口预约。`GunnerBrain.tick` 步态维护后先 `conflict.execute`，再 `phase.execute`。两者都不消费时才是原搜索、首接触反应、真撤退等逻辑。危险规避仍先执行，不把逃生者算作支援；拔枪失败不妨碍原 CQB 紧急撤离。
2. 每个 `Encounter` 一个瞬态阶段控制器，按实际在册、加载、活着、处于通信内且未在规避危险的成员完整签发。队长必须为 `e.captain` 且角色 CAPTAIN。即时团队签发不依赖旧 `advance` 布尔、角色列表或零伤害时间。已送达撤退禁签发，防御节拍、hold、近期受伤或受压禁推进。交火期间没有普通计划不等于恢复旧前压。只有恢复态可由 `CoverCoordinator.update` 分配本人当前已居中的同一脚格 STATION；不另发 ADVANCE、RELAY、前移 STATION 或掩体失效后的独立走位。正式计划接管旧 peek 并停止旧导航。
3. `CoverCoordinator.observed` 按当前主焦点和实际目击时间取样；12 tick 内的目击可签发普通计划及区域压制，防御掩体记忆仍可到 80 tick。方向线索、仅锁定名册不构成射击点。精瞄用本人可见的身体中心预检和 `clearShot` 重新采样，压制点来自目击报告，先查距离、加载、方块与友军射线，发射仍走 `FireControl` 和 TaCZ。没有新增读取隐藏敌人位置、弹量、健康或行为的代码。任务 2 物理冲突及原掩体分配已有的实体占位否决不作为射击情报。
4. 签发时由真实主手快照、实际 gunId 分类、附件重量/基础瞄准等 `WeaponHandling`、容量和环境射程估算个人优势带。装弹数包含膛中弹，容量不含；缺枪及异常样本无射击/换弹资格。检查警告、换弹、拔枪、拉栓、冲刺、AI 冷却和可射状态；姿态采用实际 `aiming` 回读，瞄准起点不倒填，精瞄沿用原真实延迟。TaCZ 没有提供实际备弹库存、总换弹时长、完整枪械精度曲线或实测射速，未推造这些参数。

## 一拍如何执行

- 只接收 `TeamPhasePlanner.plan` 给出的 `HOLD_FIRE`、`LIMITED_ADVANCE`。`HOLD_FIRE` 是守位射击，可能是精瞄而非压制；有 mover 必须有指定同扇区 `SUPPRESS`。`AIMED_FIRE` 不受原角色压制偏好改写；`OVERWATCH` 不贡献火力、不发起换弹，保留必要拉栓和未完成的非实弹警告。`SUPPRESS` 用真实 `fireSuppression`。警告、等待、未开火、射手移动和换弹均不能给 mover 签发开跑凭据。
- `CoverField` 干路候选只取短段、同层、更近的 SAFE 硬掩体。按同队 cover ID、脚格、跨队占位及当前队友实际脚格排重；每人至多尝试 4 个过滤后的近候选，验证 vanilla `createPath`、能到达、末节点、节点可走/热区及已观测威胁距离。保守估算 `11 + ceil(路径格长 / 0.14)` tick，超 48 不派；仅估算，非实测保证。所有被选终点预占成功后才允许执行。跨队占位与任务 2 共用，20 tick TTL 在租期内续约。没有完整全局最优分配，不保证填满名额。
- 按计划标识和当前焦点记录 `SHOT/LAST_SHOT`。起步前及在途每拍都要求同计划同扇区另一名静止的 `SUPPRESS` 已在最近 8 tick 真实发弹、仍活着、同枪有弹、未装填、举枪且有有效射线。起步最多等 5 tick；失去支援撤销该拍，不能切换到旧路线。起步重验个人外沿，整段不越过 ideal 或进入即时威胁圈；`SPRINT_BOUND` 固定 RUN、整段不射，沿用已有转向起跑开销。首次真正发出导航才写 `lastAdvanceAt`。连续超过 12 tick 无足够接近、路径/预订/枪械失效、失去射界、队长/焦点/名单变化、换弹完成及期限届满均结束或重评。进入格子边缘不等于到位，需 `arrived` 与实际保护；未居中时仍要求掩护。整拍半开租期 `[issuedAt, issuedAt+48)`，不续发同一拍，零火力时每 5 tick 再评估。
- `FireControl.service` 对竞技场**空弹和战术换弹共用授权门**，包括 NO_AMMO 和压制调用；正式计划只允许 `RELOAD`，保留有效火力，允许计划中的低弹机枪。发起前检查本人静止、真实脚格 SAFE 以及实际站位头和躯干对全部已报告威胁均 BLOCKED，全队无其他在途换弹，且本 tick 尚无人获准。失去指挥/联系不足或明确零火力时仅允许硬掩体后单人空枪恢复，不能随计划正常过期私自换弹；危险、CQB、真撤退或无可靠掩体证据时不启动新换弹。既有换弹由 TaCZ 管理并继续观察，不强取消、不直接填弹。没有安全位置可能一直等待，失去接触后仍按原搜索重获情报。

## 明确未完成与后续接口

- 三时钟作为整体未接，`Window` 三项未知均填 -1；无有效压制证据，`effectiveSuppression=false`，敌方力量 `Optional.empty()`，`Feint.DISABLED`。不生成 BREACH/REAR 路线，不触发强攻和诱敌，没有运行时追击识别或一次性锁。`ASSAULT_WALK` 仅预留执行分支，当前策略输入不会授权，不能当成已实现可触发玩法。不得把实弹凭据或未受伤直接改成压制效果。后续须先补连续观察、敌方行为变化与压制效果、敌方活跃枪数/力量推断、接触级诱敌锁、经验证的破局终点。
- 正式计划期间没有主动侧探射击/回撤循环；指定支援停步开火，可能在空地守射。恢复时仅同脚格 STATION 允许原探头。任务 4 如接探头压制→精瞄→短续压，必须从 `TeamPhaseDirector.execute/shoot/covered` 接回真实结果及当前有效射界，不能再从 `GunnerBrain` 并发消费一次或让移动射手充当压制保底。`FireControl.fireSuppression` 本身仍是已有的散布后友军检测，不保证每发散布后完全不击墙。未评估重复 TaCZ 快照、路径/视线复检的服务器负载。
- 实机按小队 + plan 关联 `TEAM_PHASE` → `TEAM_ASSIGN` → `TEAM_SHOT` 和 `FIRE` → `TEAM_MOVE_START`/`MOVE_MODE` → `TEAM_PHASE_END`，核对压力枪的实际时差和终止原因；`TEAM_RELOAD_GRANT` 只是授权，必须和 `RELOAD_START`、`RELOAD_DONE/INTERRUPTED` 对读。另查 `TEAM_RECOVERY`、`CQB_PLAN` 与 `COVER_OCCUPY/RELEASE`。重点实测：支援者晚于 mover 的成员顺序、路径中途堵塞、队友穿线、空枪全队、队长死亡、CQB 抢占和 TNT 规避。

## 离线证据

两次均核对 Java 进程，未检测到在线服务端或并发 Gradle wrapper。执行 `gradlew.bat test build --offline --console=plain`。首轮 `BUILD SUCCESSFUL in 15s`，退出 0；补强起步动态交战带、到位实际保护、恢复授权边界、复用地形分段缓存并新增第九项测试后，最终 `BUILD SUCCESSFUL in 14s`，`GRADLE_EXIT=0`。`git diff --check` 退出 0，仅有 Windows 换行提示。构建产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`。

最终 `build/reports/tests/test/index.html`：491 项、失败 0、忽略 0、100%。核对 `build/test-results/test` 下 `TeamPhaseRuntimeTest` 9 项、`CoverConflictPolicyTest` 8 项、`TeamPhasePlannerTest` 12 项 XML，均 skipped=0、failures=0、errors=0。新增测试覆盖签发人、观察、CQB 互斥、无火力、完整任务、交战带、限期、射击证据、换弹条件、记忆和 ETA 边界。测试是纯策略与运行时判据，没有运行世界、客户端、专服或 GameTest，不能证明实机导航、射击或背靠掩体的实际表现。

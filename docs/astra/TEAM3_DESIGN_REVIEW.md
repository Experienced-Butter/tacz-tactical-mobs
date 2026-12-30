# TEAM3 设计审查：阶段执行器，而非第二套决策器

指定基线 `bd9aa9c`。状态：只读审查后提交的提案，尚未修改源码或测试、未运行构建。范围建议限定已有 `TerrainMap` 的竞技场敌对小队，保留非竞技场原行为。

## 事实与冲突

- `SquadManager.tick` 在 `SquadTactics.update` 之后先续普通 peek 租，再 `e.conflict.update`，否则 `advance.tick + cover.update`，随后逐成员处理危险、拔枪、`GunnerBrain.tick`，末尾才运行错峰感知。`GunnerBrain` 已在步态维护后优先 `conflict.execute`，其余逻辑包含搜索、首接触反应、近距开火、探头、按角色站位和移动。`CoverConflictDirector` 已经持有 12 tick 的 CQB 分工、单独出口租约与实射证据。不要改写其近邻判据、首攻规则和发射路线。
- `AdvanceCoordinator.tick` 的 `mayBoundForward(distance, range, quiet)` 与新策略冲突。`advance.reset` 在竞技场会清空许可，但**只清许可不够**：`CoverCoordinator.purpose` 在 OPEN 按角色和距离仍可给出 ADVANCE/RELAY；STATION 也可能向前走很远。`GunnerBrain.position` 有无许可时的防御侧移以及重定位，`move` 还会临时改步态。`PeekController.tick` 自行安排进出、射击和维护枪，RELAY 消耗后同拍返回普通站位。不能把新计划只翻译成 `advancePermit`。
- `FireControl.service` 在 empty 时不管 safeWindow 都请求换弹，战术换弹原先排除机枪；`fire` 遇 NO_AMMO 会再调用 service，`fireSuppression` 也走 service。`fireSuppression` 不验证目标新鲜度、墙、距离及首发警告；`clearShot` 会在主目标可见时调用 `Perception.scan`，有刷新焦点/接触的副作用。`Perception.hit` 可能写 seenAt 而清空 lastSeen，只有方向线索，不能用来定位。

## 单一指挥边界与接管

1. `Encounter` 一份瞬态 `TeamPhaseDirector`，只保留 UUID、采样时刻、不可变计划、脚格/掩体 ID、实射和进展记录，不留世界或实体。管理器原 CQB `update` 先执行；true 时终止普通租约且不再发奖，普通清理只释放其已认领的非出口租，不能停止已经交给危险规避的导航。`GunnerBrain` 中按 `conflict.execute` → `phase.execute` → 其余路径的顺序，已消费就返回。危害仍最高；在分工前剔除 `hazards.avoid` 已接管的人，不能把他算作掩护。拔枪失败者无火力，撤离例外仍走任务 2。
2. 竞技场不再调用旧 `advance.tick`，统一清掉旧许可。已观察的交火窗口内唯一候选发布者为阶段计划；普通掩体不得再独立发 ADVANCE/RELAY 或向前 STATION。受令者在领取新预约之前取消旧 peek、旧导航，运动直接使用验证后的 Path 和 `GunnerBrain.movement`，不经会改剖面的 `GunnerBrain.move`。无接触/过期时只保留原有搜索重获接触，首接触反应和真撤退仍交原处理；已送达撤退、队长失效、断联、无地图和 `NO_ACTIVE_FIRE` 时不放开先攻或旧互静。已接触但无计划者只作停步自卫、警告、拉栓和必要恢复；若保留掩体恢复，仅限不减距的本地安全掩体及短探头，不授予独立推进。不能把等待、防御或未送达指令解释为有权强攻。
3. 签发检查 `e.captain` 已加载、活着、在册、角色正确、通信内至少两人，按可指挥名单完整分工；已送达 DEFENSIVE、holdUntil 禁前进，只把真正可执行的撤退当作撤退。建议与任务 2 相同，在通信范围内当拍发布阶段，排队中的战略命令不等于已送达；不再依赖旧 directive.advance 或按角色选 mover。签发时先预留全部终点，失败要撤回本拍已占的格、留守重评，不能边走边发令。
4. 有效期 `[issuedAt, issuedAt+leaseTicks)`（当前 48 tick）；每 tick 核对队长、联系名单、焦点、威胁新鲜度、危险、撤退/防御、实际支援、目的格安全及占位所有权，普通占位 TTL=20 需续约。到位、重伤/压制、换弹完成或中断、失去火力、无进展/阻塞、过期及 CQB 接管结束旧拍，停止旧导航、释放占位并限频重评，不借重评给同一旧计划无限续租。开火冷却不应每两 tick 重抽整个分工；对持续火力区分不可恢复失效与有近期发射证据的短暂冷却。拒绝和日志都不能形成另一个移动授权。

## 快照逐项采样与拒绝策略

- `tick` 用服务器时间；`members` 按 UUID，实际 `SquadTactics.health`、角色、`lastAdvanceAt`（只在真正启动时记）、`hurtUntil`、`nearMissStress`，用 `peekHoldUntil`/近失阈值和近期来袭压力推断 pinned。普通阶段 `sharedCover=false` 仅因已经先交由唯一 CQB 协调器判断，不从距离复造冲突。
- 同一 `e.target` 作为 sector，主威胁只取 `e.cover.remember` 的带时间实际目击点，或有 `lastSeen` 的新鲜目击；不得用仅有 seenAt、clue、rival 名册、真实隐藏身体、敌队任务/枪量/生命/瞄准。`refreshReports` 与发奖逻辑解耦；优先使用近期亲眼记录并在 `Perception.visible` 通过后才读取主目标身体中心，精瞄开火前再次 `clearShot`；压制只取短时效的已观测区域，经现有 `lane`（改包可见）校验已加载、射程、方块与友军，射击再执行原散布后检查。成员与候选剩距用同一水平标尺，射程验证另用实际三维长度。
- `TaczGunAdapter.snapshot` 的 `loadedRounds()` 含膛中弹，capacity 不含。异常/缺枪填零容量零弹且不可射、不可换弹的结构占位。不读取不存在的真实备弹、RPM 或总换弹时间。按实际 gunId 调 `Perception.classify`、`FireControl.observeLoadout` 刷新附件重量与瞄准延迟，`EngagementBand.estimate` 截到角色/环境射程；UNKNOWN 才退角色默认。可射须 canFire、AI 冷却、非冲刺/拔枪/拉栓/换弹/警告，`aiming` 不是稳定，执行时查实际姿态并用真实 aimSince 与原 delay。可换弹只表示非满匣、非忙碌、非待拔枪等预检，最终以 TaCZ request 返回和 pollReload 为准。
- 当前硬掩体要求 `CoverTactics.assess(...).status == SAFE`、`PeekController.protectedAt` 在**真实站位**对全部已知威胁头躯干均 BLOCKED，再验落脚。候选复用 `CoverField.dryCosts/candidates/segments` 与同队 ID、跨队脚格 `CoverOccupancy`；仅取 `SAFE`、地面可走、危险/碰撞检测合格的短前沿位，不走旧 `CoverCoordinator.travel` 的射程否决。对每人仅少量近候选做 vanilla `createPath(...,0)`、`canReach`、末节点精确匹配、逐节点热区和可走复核；保守用路径长度、步态速度及转身/支援启动余量估 ETA，超租期不给。排除进敌侧、越过个人 ideal、侵入近敌圈或已有占位；状态变化时重验。无终点交空 routes，策略只能守位。预估不是实机耗时保证。
- `Window`：双方实际伤害可用 `mutualQuietTicks`，必须截到当前焦点连续观察期；进展从到位、取得新安全射位开始重新计，不能从签发或开火重置；换焦、失联、未测时钟置 -1。**当前没有可靠的敌方行为变化、压制效果或活跃枪数传感器。** 自己开了枪、目标从 LOS 消失、对方未造成伤害、`enemyInitialSize` 和估算伤害都不能单独证明压制奏效或敌枪较少。建议本轮 `noBehaviorChange=-1`、`opposition=Optional.empty()`、`Feint.DISABLED`、无 BREACH/REAR 候选，不开放任何隐藏信息捷径。后续需连续目击可比采样、已观测来火来源、露头/撤离变化、追击和超时事件，才可向同一 planner 提交三时钟和可观察敌力估计；诱敌需按接触（非每次换焦）维护 AVAILABLE→签发即 WAITING→PURSUED/FAILED→SPENT 的单次锁。不先写永远不被调用的假计时器或假锁。

## 分工落地与边界裁决

- `MOVE` 在同计划同扇区静止 `SUPPRESS` 成员真实 `SHOT/LAST_SHOT` 且此刻存活、有弹、射界仍有效后才能起步，WAIT/警告/空弹/观察/移动射击均不计；短等待超时取消。`SPRINT_BOUND` 固定 RUN、放低枪、整段禁射。`ASSAULT_WALK` 固定 WALK、举枪、实弹区域压制，无本人的有效射界或不能持续射击即停并重评，不改为边走边停或中途切换剖面。**注意纯策略还要求 Window.effectiveSuppression 为真；本轮缺可靠行为证据时必须关闭步行签发，即便已写执行入口也不得声称游戏中已能触发。** 若主代理认可经持续实射后可观察到目标退入已知掩体的有限代理指标，另行限定定义和误判边界。
- `SUPPRESS` 停步朝已观测区域 `fireSuppression`，记录实射；`AIMED_FIRE` 停步 `clearShot` 后 `fire`，防止旧 suppressing 角色表改写任务；`OVERWATCH` 不发起换弹、不计火力，保留真实警告与必要枪械维护。普通计划有效期间不让原 peek 自行射击或撤走指定压制手。缺硬掩体不得启动换弹；仅 `RELOAD` 一人且当拍复核火力、非同时换弹、现站位保护，在 `service` 同时管空弹和战术换弹，保留旧观测和拉栓。`NO_ACTIVE_FIRE` 若全队空弹会形成死锁，建议单独恢复态允许**唯一**硬掩体后空枪恢复，不假冒有保底火力的阶段，严禁伴随前压；若没有安全位置只能等待掩体恢复。重写完整探头三态与压制成效传感器留任务 4，需交代本轮守位者可能缺少主动侧探和暴露者未必有安全恢复路。
- 新增纯 JUnit 覆盖阶段签发人、租期半开、焦点与名单失效、压制实发与过期、换弹互斥/硬掩体、路径 ETA、未知证据禁破局和旧许可清空。既有测试不动。仅白名单 runtime、一个新增测试和两份交接文档；获批后先检查 Java 进程，离线 `gradlew.bat test build --offline --console=plain`，核对退出码与 XML；真实导航、压制效果、帧耗、TaCZ 触发与动态突发只留实机验收。

**请主代理裁决**：① 仅竞技场，保留搜索、首接触、撤退，真实接触后关闭旧推进与发奖旁路，是否批准；② 采纳可验证切片 HOLD + LIMITED_ADVANCE + 实射门控 + 硬掩体换弹，未知证据禁 BREACH/FEINT 及不冒称 ASSAULT_WALK 可触发，还是另有获准的观察指标；③ 全队无火力时可否单人硬掩体空枪恢复，断联或队长死亡时是否也允许串行自救；④ 对普通阶段只在无计划时保留受限本地非前移掩体恢复/探头，正式分工阶段的主动探头扩展留任务 4，是否同意。

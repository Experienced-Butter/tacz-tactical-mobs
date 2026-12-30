# TEAM2 设计审查：共享占位与队长贴掩体解危

基线 `d4c39dc`，只读审查后提交的提案，未实现、未跑测试。范围建议与现有掩体执行链一致：**竞技场敌对小队**。不改变玩家、野外巡逻和非竞技场战术；如需推广到没有 `TerrainMap` 的野外，需另定安全路径接口。

## 为什么不能直接把近敌判定塞进单兵 AI

1. `CoverCoordinator.update`（237–342）每 10 tick 从己方 peek 收集 ID/脚格，过滤对方**当前**脚格周围三维距离 <4 的候选；没有跨队在途租约，两个队可能先后认领同一空格。发奖循环又只按 ID 防重。预约不是接触，更不是射界。
2. `PeekController.tick`（312–546）只在接近/隐藏时按记忆主眼位触发 `close_quarters`，取消后把执行权还给普通逻辑；已暴露或正在退回者不处理该分支。`atHide`、无窗口、`peekHoldUntil` 和 `EXPOSED` 的 pinned 信号可以各自阻塞。`GunnerBrain.tick`（37–140）则先搜索/首接触反应，靠本人 sight 走近射分支，没人统筹出口或保证有人支援。
3. `TeamPhasePlanner.plan/dislodge`（41–86、171–193）已有直射优先、健康阈值、名额、同拍脚格互斥、保底火力和防御限制，应复用。但它不采集几何、感知、弹药或路径，不查跨队占位，不校验签发人 UUID；`NO_ACTIVE_FIRE` 时整份计划为空，`TeamPhasePlan` 也禁止 minimumFire=0。不能直接调用后把 empty 当作普通 AI 放行，或把观察谎报为掩护。另：CQB 分支只保证总体火力，非同一目标的远处枪不能作近敌绕侧的掩护。

## 两种物理事实、三种权限

- **掩体登记**：`SquadManager` 是每服主世界管理器，持瞬态 `CoverOccupancy`，不设静态全局、不写 NBT、不跨存档。记录队伍、成员、cover ID、三维 `Foot`、用途（普通掩体或短程出口）、到期 tick。普通掩体从授予起即保留，按正在执行的 peek 续租（建议 TTL 20 tick，半开区间）。同队同 ID 或同脚格互斥，敌对跨队同脚格或相近（水平平方 ≤4，脚高差 ≤1）禁配；保留原有对敌实际位置 <4 的更宽候选过滤。先筛候选，再在同一服务器线程逐人原子认领，失败不创建 peek。取消、RELAY 消耗、卸载、死亡、换位、退役和过期均释放；普通占位与 CQB 出口按用途分开释放，旧取消不能删掉新出口。到期扫表不能依赖下次有候选。
- **碰撞/近邻感知**：只取已加载、存活、相互敌对且属于本次 rival 的成员。实际双方脚高差 ≤1，实际水平距离 ≤2，同时满足同脚格/实体相交、自己实际正位于共享近邻 hide 或两者紧贴同一硬障碍等物理证据。开放地仅仅 2 格、隔楼、人在赶路而远处 hide 被占、纯报告已过期均不能当作贴掩体。除真实碰撞外，应有本人即时 `Perception.visible`，或针对同一敌人、仍在该局部附近的近期可信目击报告（建议上限 40 tick；不采用来袭方向、凭空估算或仅因 roster_refresh 锁敌）。检测同一实体时按真实目击优先、距离、UUID 稳定打破平局。隐藏的实际身体只供布尔近邻/碰撞及否决危险出口；不把其当前位置、眼睛、弹量或计划写入观察记录，不向射手发送该数据。
- **开火许可**：与物理证据分离。只在确实目击后用该目击点，队长不能用“隔墙有人”当坐标。`FireControl.clearShot`（178–185）复核可见、同拍 `Perception.scan`、当前主目标及方块/友军射线；只对 CQB 指定威胁且焦点匹配时使用。`Perception.scan` 有副作用，不能无条件重扫并在计划中切换整队焦点。若敌人不是主目标，可对已独立通过 `Perception.visible` 的本拍真实目击以等价的已加载、碰撞射线及 `FireControl.crossesAlly` 预检，使用**目击后**得到的身体中心局部样本，不回写主目标、不使用被遮挡的实体坐标。若未批准这条替代途径，则次目标仅解危撤离/等待真实换焦，不能对远处主目标执行 CLOSE_FIRE。

## 指挥、执行和失效

1. `Encounter` 持有一个 transient `CoverConflictDirector`（只保存值、ID、时限和分工，不保存世界/实体）。`SquadManager.tick` 在 `SquadTactics.update` 后、`advance.tick` 和 `cover.update` 前统一调用 `update`；仅由已加载在册的 `e.captain` 且角色 CAPTAIN 签发，至少两名可指挥成员，逐人检查 `SquadCoordinationPolicy.inCommandRange`。不把普通过期/排队指令当已送达指令。紧急命令在通信范围内当拍发布；真撤退、已送达撤退和危险物规避优先，已送达 DEFENSIVE 禁绕侧。失去队长不产生团队计划，绝不让队员自己领 FLANK 名额。
2. 有物理证据才构造 `TeamSnapshot`，扇区绑定对应敌人。枪来自 `TaczGunAdapter.snapshot` 的真实容量、含膛中弹的 rounds、可射/拔枪/拉栓/装填状态、AI 冷却和警告首发。失枪、异常弹量保守不可射。只提供已校验的同威胁支援射界；无可用压制区域就不给 `suppressionLane`，不谎称持续压制。非冲突队友可获 SUPPRESS、AIMED_FIRE 或 OVERWATCH；此阶段不另发新换弹许可。`FireControl.service` 在空弹时可自行换弹，预检要挡住空枪调用；完整换弹门由任务 4 完成。短暂射后冷却不应令现有近射命令每拍变成撤离。
3. `PLANNED` 只接受 `CQB_DISLODGE`。`NO_ACTIVE_FIRE` 仅为队长签发的安全恢复：冲突者 EVACUATE、其他 OVERWATCH，统一预约，标记 `status=NO_ACTIVE_FIRE activeFire=0`；不伪造 `TeamPhasePlan`、不侧冲。没有侧/后出口时停在原地取消常规探头和前压，限期重查，记录 `no_exit`，不向敌人或未知位置盲跑。单人、无队长、撤退等拒绝原因不能走该恢复分支。
4. 侧翼与后撤仅取本地短直段（优先同层一至两格，可达、离开敌侧），逐格核对 `CoverField.walkable`、热区、实体和已有租约；使用可到达且节点不绕入敌侧的路线，移动前复核，危险/新占位/支援失效则停并请求全队重评，不让普通路线规划器临时改目的。FLANK 要有另一名同威胁有效支援、非防御、名额不超过 `AdvancePolicy.moverQuota`；同次计划和跨队都不能争同一出口。撤离不占进攻配额，不计火力。短租到位、超时、焦点改变、有新直射机会、人员/队长失效、路线堵塞、威胁消失均释放并重评；不每 tick 重抽侧翼，避免一人一格后全队抢新名额。终止时清掉旧导航和许可。
5. 生效时 `advance.reset(e)`，跳过旧推进/掩体发奖，受令者取消旧 peek 包括 EXPOSED，停止旧移动；`GunnerBrain.tick` 保留步态维护后、搜索/常规探头/站位之前调用 `execute`，返回已处理即结束。`SquadManager` 的 `hazards.avoid` 继续最优先；`needsDraw` 的提前 continue 必须仅对已授予 EVACUATE 的成员让路，否则无枪者永远不执行撤离。`nearMissStress`/`peekHoldUntil` 不伪清零，紧急职责在租期内绕过普通迟疑和等待，结束后仍受其约束。
6. CLOSE_FIRE 停步举枪，重验枪、实弹、警告、冷却、LOS、友军；`FireControl.fire`（192–282）强制等待瞄准，不能倒填 `aimSince`。建议在真实同拍射线通过后对本拍目击点执行 `fireSuppression`（293–335）的即时实弹短射，保留其散布后友军检查和 TaCZ 真实结果；该函数本身不查墙/距离，故必须调用前查真实射界，不保证散布后不打墙。支援同样先验安全，开火与观察严格分离。移动者整段 RUN 不开枪。已经打光、警告未完成、重伤者不许以紧急为由射击。

## 接线白名单、任务 3 和验证

- 新增 `runtime/CoverOccupancy.java`（纯租约与互斥）、`runtime/CoverConflictDirector.java`（接触采样、调用原规划器、短期持有与执行）。已有文件仅 `CoverCoordinator`（查询可信报告、筛选和认领）、`Encounter`（单实例字段）、`SquadManager`（租约生命周期、计划入口、缺枪撤离）、`PeekController`（取消与 RELAY 释放）、`GunnerBrain`（单个提前分派）。不改 core/team、FireControl、TacticalEvents、TacticalConfig 或既有测试。
- 任务 3 在相同 `update`/`execute` 边界接管：先经 `e.conflict.update(...)` 判紧急占用控制权，true 即暂停/取消普通计划并停止再授权；成员只消费 `e.conflict.execute(...)` 的同一份 assignment。可以把快照采集和分工表提升到统一阶段持有者，再删除此处临时持有；绝不调用第二套 `dislodge` 或给同一个成员并发下令。临时实现不碰其他阶段或诱敌锁。
- 用实际的 `TacticalTrace.log` 写 `COVER_OCCUPY`、`COVER_RELEASE`（含用途、格、租期或原因），`CQB_PLAN`（签发人、tick/计划号、状态、人数、火力、配额），`CQB_CLOSE_FIRE`、`CQB_FLANK`、`CQB_EVACUATE` 与失效/受阻原因。区分授权、移动和 `SHOT/LAST_SHOT`，不把 WAIT 或观察记成 FIRE，实弹与已有 `FIRE` 对读。无需新增配置。
- 新增 `runtime/CoverConflictPolicyTest.java`：同格/异面、跨队近远与高度、重领/失败不覆盖、TTL/主动释放、无可信证据、非队长/无队长/撤退、健康/失枪/临界重伤、无出口、配额与同出口、零火力、错误扇区支援；纯 JUnit 不能证明真实导航或 TaCZ 发射。获批后查运行进程，单独执行离线 Gradle test 并核对 XML；游戏内证据留主代理验收。

**请主代理裁决**：① 竞技场范围、队长即时抢占与上述五处接线（含 needsDraw 只让紧急撤离通过）；② 零火力只恢复撤离、无路停步重评；③ 次目标能否使用本拍 `Perception.visible` + 等价射线预检的独立目击近射，不强改焦点；④ 允许使用预检后的 `fireSuppression` 作为即时近射，或改为等待 `fire` 的原生瞄准延迟；⑤ 是否同意局部物理证据外还要求碰撞/当前目击/同一局部近期可信目击。

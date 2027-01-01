# r43 近身突击手被远焦点阻塞：修复与边界

## 实机证据（Redstone Ready 超平坦世界）

基线 `4627520`，原始日志 `docs/astra/visible-r43-noplan-3104c6.log`。用户目测：“红队还是对脸上的蓝队突击手视而不见”；同时后方有人慢悠悠走且不开枪。

- r43 红3104c6 对蓝42bae3：BLUE_WIN，红0蓝4。红133发17中，蓝159发25中。
- 蓝突击手 `909621`、`a7808c` 从30303起 RUN 前冲；a7808c 约30497在 (8.68,56,64.49)、对红近距目标约11–12格，30572在约10.12格对红步枪fd62fa实弹；909621约30489对11.8格目标开火。
- 同期红四名长枪成功 FIRE 主要打向蓝 SHOTGUNNER `a1bcda`，不是突击手：fd62fa 30452–30486 距离38.85→29.24；8887aa 30458–30514 距离39.03→28.67；队长3668ab 30456–30498 距离38.57→28.12；MG d4b91d 前段打a1bcda，30833–30841仍以SUPPRESSIVE打43.2格的cd1195。
- fd62fa 30486、队长30498、8887aa 30514 后无新实弹；30522/30593的离散READINESS仍 fit=true、ready=true、余弹24/26/22，但 aiming=false、DIRECT_OUTOFRANGE|AREA_OUTOFRANGE。之后fd62fa30575首次受伤、30627死；队长30641伤、30729死；8887aa30514后活到30866、30717才首次伤。日志没有逐帧LOS/候选身份，不能断言所有停火只由一个原因导致，也不能把30613的唯一可见候选直接认作突击手。
- 红 formal plan 30439→30487、30488→30536、30593→30641等；30517/30522/30527连续三次 DECIDE NO_ACTIVE_FIRE（focus cd1195）。旧NoPlanWindow需要15tick且要求连续free，r43第三次拒绝只跨10tick，之后节奏中断，窗口从不允许：红方 NO_PLAN_ADVANCE=0。蓝cd1195有两次NO_PLAN_ADVANCE。
- 旧备用入口：fd62fa LIVE_FLOOR1+RECENT_HIT1；8887aa LIVE_FLOOR4。30508 fd62fa fullRange=false checked3 visible0；30613 8887aa fullRange=true checked3 visible1 inView1 detectable1 clear1 confirmed0，peripheral/side*均0。即有一个可见候选只出现一次，后又因LIVE_FLOOR无法继续确认/使用；但仍有墙/友军/真实健康等所有限制。
- 慢走：r44 `visible-r44-noplan-acc6ab.log` 也暴露 `NO_PLAN_ADVANCE` 使用 WALK，红81b7ae等在31612–31780移动约3格且无射击；该问题已由主线 `4627520` 将 `LeaderlessAdvance.walk` 改为 RUN并添加测试，本分支保留不回退。r43后方队员是否全部因该路径慢走不能单凭日志断言。

## 设计

`NearDefence`（新纯策略）只处理**无正式任务、空闲、健康、非匍匐的队长/长枪**（步枪、机枪、狙击、队长）：

- `turn` 仅在 `watch < 0` 的普通个人防卫分支生效；对真实经 `Perception.visible` 的锥外目标，≤6格（REAR²=36）允许全向、>6且≤12格只允许前半球（水平与3D点积均非负）；必须有有效水平/3D向量和有限长度，否则不扩权。普通自主远距备用/定向/团队正式备用不因此获得全向；每4tick扫描、最多4候选、每名成员每次只作有限近防观察。
- `verified` 要求候选在当前射程内、距实际眼位≤12、安全点/射线检查通过，并且已确认（早先样本新鲜且2–12tick间隔）或正是当前held；单帧、旧样本、>12格、无安全射线都不得选择。原有 `ThreatPriority.choose` 继续比较近敌与真实远焦点；选中侧向近防仅请求转头，下一tick转入正常视锥后才按原瞄准延迟/真实扳机开火；近距被确认后每tick重验当前LOS/射线。
- `NearDefence.stranded(age, reportedDistance, range, direct, liveFloor)` 只在正式HOLD已至少10tick、主报告真实超距、本枪没有direct且LIVE_FLOOR已失败时允许把已闲置的静止OVERWATCH步枪/机枪备用扫描调整为NEAR_ONLY；绝不借走当前可直射的枪，也不把个人自卫计成团队保底。`FireControl.firePersonal` 增加mayDefend(..., sight)重验：侧向/近防仅可在12格内，且仍经过原健康、姿态、弹药、冷却、安全点、真实射线和TaCZ SUCCESS处理。
- `NoPlanWindow.earlyTransfer` 在已有三次真实NO_ACTIVE_FIRE拒绝（lastDecision-since≥10）且独立真实报告超距、当前issuer/focus/order一致时，允许有限超距转移；不需等满15tick或下一次空闲间隙。只影响实际超距长枪的RUN转移，不授权伤员/空匣/无报告/已在射程/非正式计划；每次新拒绝/下一次宽限照旧，非free/身份变化仍重置。`TeamPhaseDirector.earlyTransfer` 只读取真实 `cover.observed(...FRESH)` 报告距离；`baseGunFree` 和路径保留同时认这两种窗口，正式计划/新ORDER恢复立即收回。
- 旧 `LeaderlessAdvance` 无指挥入口保持；长枪/无计划转移仍是主线 `4627520` 的 RUN，不回到WALK无火。

## 验证与限制

隔离树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：最终 exit 0，BUILD SUCCESSFUL，7 tasks，1m14s；JUnit XML 145套件、894测试，失败/错误/跳过均0；JAR 885929字节，SHA-256 `57D491517C634D951E895B7E53F39D9D3FE5182DB65A56B933673867ED984476`。新增`NearDefenceTest` 6项覆盖近距/侧向/后方边界、两样本与过期/阻挡、stranded与LIVE_FLOOR、r43三次拒绝earlyTransfer、free/瞬态重置、接线与无正式写入；旧断言不改。

构建初次失败是旧`PeripheralReasonsTest`源码锁定原句 `if (!OverwatchOpportunity.peripheral(...)) continue;`。实现改为仅在 `!NearDefence.turn(...)` 时进入该原拒绝分支，保留原句、原watch>=0诊断与拒绝计数；重跑全量通过，没有修改旧测试。未启动游戏；纯策略/源码接线测试不能代替下一次超平坦实机验证。

下一局需核对：近距突击手是否出现 `PERSONAL_RETARGET nearOnly=true/peripheral=true` 并伴随真实转头后 `FIRE result=SUCCESS`；是否只对可见近敌而非墙后/超距生效；LIVE_FLOOR/NearDefence是否造成抢保底、抖动或抢走正式职责；earlyTransfer是否只产生RUN/真实位移且正式计划回来后立即停止；不得把 `NO_PLAN_ADVANCE`/retarget 或诊断计数当实弹/命中。

## 首次实机边界（r45）

同一 Redstone Ready 超平坦世界，集成后第一次实机：`docs/astra/visible-r45-neardefence-753f9c.log`，RED_WIN620红6蓝3、蓝方撤退；红94发15中、蓝45发5中，红换弹3次。`NO_PLAN_ADVANCE=24`、`NO_PLAN_IN_RANGE=1`（蓝MG3f1ff2在49711）、`RUN_READY=84`、真实`RELOAD_DONE=3`、`OPEN_RELOAD_GRANT=1`。红7名成员最终全部有真实FIRE（长枪9e2024 5、2b4f24 6、12acc5 6、08ef74 42），`NO_PLAN_ADVANCE`后实际进入接战；`nearOnly=true/peripheral=true`近防转火事件仍为0，所以本局只说明既有/新路径能形成实弹，不证明r43的近防侧向转向已实机验证。

RUN持久性仍不达标：`9e2024`在49576 `NO_PLAN_ADVANCE`启动RUN，49581出现RUN_READY后同一tick立即`MOVE_MODE RUN→WALK`；类似`08ef74`、`2b4f24`。位置从29.72→29.16只用约5tick然后降到走速，后续24次NO_PLAN_ADVANCE期间仍反复启停RUN/WALK，慢走无火问题没有完全消除。需要查`LeaderlessAdvance`续跑→`TerrainWalker.tick/finish/stand`或`GunnerBrain.tick`行45在导航短暂done时重置WALK，保证超距转移持续真实RUN直到到达/停步/换权，不能只把首tick参数标成RUN。

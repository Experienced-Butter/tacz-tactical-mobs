# P0E：失去有效枪位后的单人恢复机动

基线 c27b7df。只做离线实现与验证；新实机由主代理验收。

## 设计边界

P0B 的准备令只恢复枪态，P0C 已证明 ready 不推出有线，P0D 接班依赖先有正式计划。蓝队唯一有效枪阵亡后，不能靠删门、改 floor 或扩大射程恢复。先走正式规划与原准备流程，只有明确 NO_ACTIVE_FIRE 且真实射界缺失才考虑独立、有限的单人移位。它不是 TeamPhasePlan，不计掩护、不签任何射击权，不与正式计划或准备并行。

只从真实受保护位置出发，经短而可达、暴露受限的路线去更近且不过冲的安全硬掩体。受伤、受压、近战、撤退、危险、枪务优先；无解留守，失败有退避。在途 RUN 禁射；抵达复核保护后只请求重评，由正常个人感知、射线和枪态决定是否接班。

## 核查与实现

核对 `live-p0d-succession-698.log` L1422–1427、L1560–1580：9a4610 的 801796 报告 age=1，5/5 linked、live，0 active。队长 NOLOS/BLOCK，机枪手 ALLY/ALLY，其余三人超距；五人 hardCover 全 false。STATION 原来只接受脚下原格；不能将 UNREACHABLE 当成周边没有路线，也不能假定五人中一定有安全起点。

设计调整：既有 SAFE 起点之外，只允许一种近硬遮蔽归位。真实眼和躯干到所有报告的前 4 格内必须各命中实心硬方块，且全程采样均受保护；此证明不改变正式 hardCover、换弹或火力判断。真正暴露者不能出发。终点一律 SAFE 且抵达时复核实际身体。优先一步侧窗；双射线保护与开阔枪线通常互斥，抵达本身不是开火条件，需重新走原 STATION/感知/正式规划。固定截止，单人单焦点两次，结束退避；全队受威胁或本人受压不派。

## 已实现

- `RecoveryManeuverPolicy` 每个 encounter 独立；`TeamPhaseDirector.update` 保留原队长、指挥半径、至少两人、地图、12 tick 目击、CQB、撤退门。上次同焦点未签、本次明确 NO_ACTIVE_FIRE、准备未接手、全员在链、没有任何已采到的直射/区域线，才尝试一次。防御、全队 threatUntil、危险规避、有人侧探/换弹、硬掩体内有空枪则拒绝。压力按出发者本人判断，不能因另一人受伤便让全队永久冻结；本人低血、受伤期、nearMissStress 到阈值、peekHold、未停步、枪不 live 都不出发。
- 所有枪种包括短射程都可评估。每名合格者最多查 4 条真实路径，复用原 leg 的干地同高、碰撞、占用、危险、不过冲和精确可达终点检查；缩短距离须 >0.5 格，不能突破个人 ideal 和近威胁门，ETA=11+ceil(路长/0.14) 不超过 48 tick。沿实际节点间每段间隔至多 1/3 格采样眼、躯干，未知拒绝。SAFE 起点最多估计 1.5 格暴露、运行时最多 8 拍；SCREENED 起点两者都须为零。一步可用侧窗优先，其次射程内、减距更多、暴露更少、耗时更短。只取一个赢家，先占位再签令。
- 无 Assignment、无正式 mover 轮换记账，不生成 TEAM_PHASE、射击令或压制回执。成员全程 RUN 降枪；同伴留位降枪做非授权枪务。首次执行复核起点，执行中核对枪种、路径、目标、名单、伤压、占位与进度；10 tick 以上无进展或状态异常即停步请求重评，不另开逃生路线。仅对仍持有的普通占位每 10 tick 维护一次，20 tick 占位 TTL 与固定机动截止分离，释放不碰 CQB exit。每个成员对每个焦点最多 2 次；失败搜索或结束后退避 15 tick，只限制恢复搜索。
- 每 3 tick 检查其他留位者是否重新具备真实 live 火力，有则结束机动、下一拍重评。本人到达须在 0.32 格中心半径且实际受保护，结束当拍不射击；下一拍正常调用 direct（Perception.visible、visiblePoint）和 pressure，再由原 planner/prepare 选择。保留 8 tick 同焦点守位优先，提前排序到规划前；失败时重开原脚下 STATION 评估，不自动侧探或开火。

## 验证

两次实际执行 `gradlew.bat test build --offline --console=plain`，均 exit 0，最终 15 s，:compileJava、:jar、:test 实际执行；读取 84 份测试套件 XML，共 530 tests，failures/errors/skipped 均 0。新增策略 6 项（含近遮挡体素和实际 planner 的无枪线拒签→重采样→新直射 HOLD），运行时 1 项（同格 CQB 接管普通占位的所有权检查）。`git diff --check` 退出 0，另有行尾及构建弃用提示。未改已有测试、正式 planner、配置、适配器、资源或存档；未提交，未启动游戏。

主代理实机：先按队伍、成员和 start 联结 TEAM_RECOVERY_MOVE_GRANT（期望 >0）、ARRIVED、END，再查同焦点 readiness、HOLD、AIMED_FIRE 和 DIRECT/SUCCESS；验证 RUN 期间零发弹、零并发正式令。若无 GRANT，看 TEAM_RECOVERY_MOVE_DENY 中 protectedStarts、origins、checks、reachable，区分起点、人员、可达性和暴露预算。移动不等于火力恢复，旧日志也不能证明存在近硬遮蔽或合格落点；全员暴露、地形不适合、持续受压时仍可能零授权。没有实机验证过路径跟随、开火转化或蓝队战果。

## 主代理P0E实机验证

真实专服开战后约818 tick状态：红6:蓝2，红135.75/168、蓝48/168；红47发17命中、蓝36发4命中；已6次阵亡；818tick时尚未自然结束。trace [live-p0e-recovery-818.log](live-p0e-recovery-818.log)：TEAM_RECOVERY_MOVE_GRANT=2、END=2、ARRIVED=0、DENY=15(如NO_SAFE_FORWARD_LEG、LANE_EXISTS)；TEAM_PREPARE_GRANT=4、HOLD_REVIEW=269；TEAM_PHASE=25；职责含 AIMED_FIRE19、SUPPRESS7、MOVE6、OVERWATCH120，另有恢复/准备无火力状态；FIRE86：真实精瞄DIRECT分别由红机枪7、红步枪7、红队长15、蓝机枪15、蓝队长9发出（共53），其余33发区域压制；DAMAGE38、DEATH6。说明两队均恢复有效交火，恢复机动能真实授权并在队友重新有射界时让位(LANE_EXISTS)，不再单侧闷死。边界：恢复机动ARRIVED0、精瞄侧探接受0、RELIEF_ARRIVED0、CQB未触发、无自然ARENA_RESULT；继续目标需完整自然局及侧探/CQB验收。

## 主代理完整自然运行：长局稳定性未通过

P0E在真实专服一直运行到墙钟170.5秒（约3386 fight tick）仍未结束，手动停止：[live-p0e-natural-3386.log](live-p0e-natural-3386.log)。最终7v7全活、红147/168血、蓝145.25/168血；红53发3中、蓝24发3中，无阵亡。全场77发、12条DAMAGE：准备GRANT6、HOLD_REVIEW408、25正式计划；AIMED/DIRECT真实由红MG15、红步枪26、蓝MG15、蓝步枪15发出，说明精瞄机制有效；但所有FIRET发生在接触后144–884 tick，最后约2500 tick再无实弹。恢复机动GRANT0/ARRIVED0/DENY366，全部因LANE_EXISTS拒签；NO_ACTIVE_FIRE决策287次、TEAM_RECOVERY1099次。说明直接原因之一：恢复机动把‘某条真实静态射界存在’误当成队伍仍有可用火力，而该持线者可能已低弹/未处于可执行姿态或仅静态存在，导致既不正式开火也不允许谨慎换位，长局仍退化为双队对峙。下一步必须统一‘可用火力/静态射界/恢复机动可申请’判据，避免LANE_EXISTS与NO_ACTIVE_FIRE互相矛盾，并继续自然结果验收。

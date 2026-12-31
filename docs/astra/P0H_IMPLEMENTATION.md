# P0H — 抵达后仍无火力时的有限掩体接力

## 证据和边界

基线 dd44299。主代理提供的 P0G 专服记录约 3178 tick 手停；11 次签发、7 次抵达，红队长两次 FORWARD 之后发生 5 次真实 DIRECT/SUCCESS，但后期仍停火。签发、抵达、拿到射界、实际出弹、自然结束需要分别计量。旧日志把多种中断合记 invalid_or_stalled，不能倒推出某次具体原因。

核对旧策略可见：remaining 仍在 ideal 以外且前进超过半格，本就可以走 FORWARD；被 ideal 下界挡住的是越过 ideal 或在其内继续前进的路线。两段额度耗尽和真实无可达路线也是独立限制。不能简单把所有 DENY 解释成同一原因。保留旧策略接口的原有语义和既有断言。新接力必须经过真实路径、硬掩体、压力、占用和射界检查，不能用预测窗口替代火力；没有路线时仍拒签。

## 运行约束

- 新入口 `eligibleStep/grantStep` 与旧入口共享 `Chain(issued, landed)`，按指挥器生命周期内的成员和焦点 UUID 计数，非跨重启存档。运行时每对至多 4 次签发；拒签不耗次数，签发消耗落点记录，只有未过期、已实际执行、抵达指定地格且当前位置站立遮蔽合格的 RESAMPLE 才恢复记录。后续必须仍在该格且为 SAFE，中断或停滞没有补发；这是比旧两次盲试更保守的取舍，尤其会减少临时被友军射界打断后的重试。旧入口仍限两次，不用于运行时接力。
- 结束均退避 15 tick，清除 noFireFocus 后先正常重采样；正式计划、准备、换弹、CQB、危险、低血、受压、无 live 枪、有效射界仍优先；只有再次连续失火且本轮 NO_ACTIVE_FIRE 才搜索，不在到达回调连发。原有 RUN 降枪及结束当 tick 禁射处理不变。没有射界凭证、支持或正式计划签发。
- FORWARD 与 RELAY 同级，优于 REPOSITION，再无解才允许 EXPOSED → SEEK_COVER。续段候选加 8 分，不能压过真实探身窗口的 100 分；首段跨过 ideal 或后续前进都标 RELAY。须严格推进超过 0.5 格、不得深入 ideal 以内超过 2 格，仍拒绝距威胁 ≤12 格的任意路径段。第 3、4 段不准侧移。所有段沿用真实导航、平地、避险、碰撞、占用、硬掩体验证，不扩大候选图。
- 原 48 tick 只允许约 5.18 格实际路径。为跨越更稀疏的掩体间隔，仅受保护起点的 FORWARD/RELAY 路径允许 ETA 49–64（约 7.42 格上限），硬条件为预测暴露 0、执行累计暴露 0；包括改道和最终归中，不延长原租期。短段 SAFE 1.5 格/8 tick、SCREENED 0/0，EXPOSED 仍 32 tick、1 格/6 tick；换位和正式推进仍最多 48 tick。长段增加了真实寻路检查量，且可能因实走偏离采样线被首个暴露 tick 终止，必须看实机表现。

## 诊断和主代理专服验收

P0G 原始事件检索：11 GRANT（7 FORWARD、4 SEEK_COVER）、7 ARRIVED、11 END（7 resample、1 stationary_lane_restored、3 invalid_or_stalled）。蓝 227a50 两次从 811727 到 811732、811763 到 811770，分别 5/7 tick，不满足 >10 tick 无进展判据；红 195ee2 从 812291 到 812308 共 17 tick，可能停滞也可能失效。三者均未到 deadline，exposedTicks=0；没有单项失效字段，不能判定占用、枪、几何或站姿。P0H 将失效和停滞拆开，不放宽原安全条件。

1. 以 `squad/member/focus/start` 配对 `TEAM_RECOVERY_MOVE_GRANT → ARRIVED → END`，按 `purpose=FORWARD|RELAY|REPOSITION|SEEK_COVER`、`step=1..4` 统计。只有 `ARRIVED + END reason=resample` 才是完成。`step>1` 需同人同焦点上次完成、间隔至少 15 tick、重采样仍无有效火力，且 origin=SAFE；`step>2` 仅 RELAY。检查 `fromRange/remaining/ideal/actualRange`，目标移动时用最新报告复核。长段 `exposureTickLimit=0`，若 `exposure_limit` 记 1 表示触发停止的采样。
2. `END` 关注 `busy_or_pinned / gun_unavailable / weapon_changed / low_health / local_hazard / reservation_lost / destination_unsafe / destination_hazard / near_threat / target_geometry / arrival_unprotected / stalled`。路径另看 `unsafe_path / path_exposure_or_unknown / navigation_refused`。仍保留 `stationary_lane_restored` 等抢占。`DENY` 看 `stepCap / noArrival / lostStart`（上限、前段未完成、上次落点不再匹配或不受保护），结合 `origins/checks/reachable`。`pathEtaReject` 是 `etaReject` 中真实路径超限子集，`longExposed` 是 `overexposed` 中长路线非零暴露子集；`badLeg` 仍汇总物理占位、导航、地面、节点和遮蔽等，不等同于超时或地图无解。
3. 对照 `TEAM_DECISION_TRACE` 的 live、DIRECT/AREA、准备/HOLD 和实际 `FIRE SUCCESS` 的时间及焦点。核对机动中无越权 FIRE；报告最后实弹 tick、抵达后重新出弹人数、最长静默、是否有自然 `ARENA_RESULT`，同时观察寻路开销。若硬掩体间隔过远、仍被墙阻隔或无法进入个人射程，应保留真实拒签和停火记录。

## 离线验证

`gradlew.bat test build --offline --console=plain` 实际退出 0，BUILD SUCCESSFUL in 42s，4 tasks executed、3 up-to-date。解析 JUnit XML：88 套件、546 项、0 失败、0 错误、0 跳过；新增 RecoveryRelayPolicyTest 5 项及 RecoveryRelayGeometryTest 2 项，原恢复策略/掩体/几何/占用 16 项未改且通过。`git diff --check` 退出 0；已核对 `build/libs/tacztactical-0.1.0-alpha.1.jar` 645239 字节，含 Chain、RecoveryManeuverPolicy 和 TeamPhaseDirector。仅见过时 API、Gradle 9 兼容性及 Git 换行提示。

只做了离线验证，未启动服务端、未提交。测试采用策略快照和模拟障碍射线，不证明原版导航、重新开火、自然结束或服务器性能已达标。P0H 实机数据待主代理验收。

## 主代理真实专服实机验证（P0H）

主代理在真实专服运行自然局至开战后约3715 tick仍未结束，手动停止，完整trace [live-p0h-relay-3715.log](live-p0h-relay-3715.log)：红6:蓝5，红130.41/168、蓝90.40/168；红99发10中、蓝64发5中，阵亡3，红真实换弹授权/完成记录1。全场FIRE163、DAMAGE28；首末发弹在接敌+143..+1337，之后仍停火。

TEAM_RECOVERY_MOVE_GRANT=8、ARRIVED=5、END=8、DENY=379；准备GRANT4/END4，正式计划36。实际含 RELAY step=2：红队长ec3709 +791 FORWARD SAFE从34.94推进至30.79，+810 arrived重采样；+946 RELAY step2 SAFE从30.71推进至27.78，+960 arrived；随后+978..+990真实7发区域压制，+1004..+1337真实23发DIRECT/SUCCESS精瞄（该员本场SUPPRESSIVE共7、DIRECT共23）。证明中间抵达仍无有效火力时可继续第二段接力，且之后由正常流程真实开火，不是日志假签。蓝霰弹枪fe4647 REPOSITION/RELAY三段全部抵达(+421/+575/+609)但始终未成为射手；红4a2eef两次未抵达(busy_or_pinned、unsafe_path)；红步枪de6631抵达前stationary_lane_restored让位。晚期蓝DENY 162次EXPOSURE_LIMIT、红158次FILTERED_CANDIDATES(样本etaReject7/7)，红GUN_OR_PEEK_BUSY17，尚无自然ARENA_RESULT。

结论：P0H加强火力持续与双方伤害/击杀，且实机证明了FORWARD→RELAY→正式精瞄/压制的接力链；但短射程成员的抵达后转化、安全候选ETA可达性、停止15 tick后的再尝试与自然终局仍未解决，目标不能标记完成。

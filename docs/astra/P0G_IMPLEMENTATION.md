# P0G — 失去有效火力时的有限掩体恢复

## 基线与验收口径

主代理提供的 P0F 自然局（`live-p0f-lane-unified-3500.log`）在约 3500 tick 停止，84 发均集中在 148–977 tick；恢复 0 grant、0 arrived、380 deny。红队典型拒因是一个受保护起点却无候选进入路线检查，蓝队则无受保护起点。这不能证明地图上必有可走路线或可用射界。

P0G 只解决连续失去有效火力后的单人机动；保留主代理的 live + 可执行射界判定，不改火力下限、武器、配表或资源。先验证受保护起点的候选发现和侧移，再验证暴露起点的有限救急；不能把暴露标成受保护，也不能用目的地替代真实到达或射击许可。正式计划、准备和 CQB 优先。无安全可达路线时仍应拒签并报告原因。

离线构建和测试仅验证代码与策略；实机由主代理复验。复验按队和 focus 配对 GRANT → ARRIVED/END，另查真实感知、正常计划与 FIRE 是否恢复，不能只统计发令次数。

## 已落盘实现

`RecoveryManeuverPolicy` 新增 `eligibleForCover / grantCover / coverDestination / purpose`。旧前进接口仍严格拒绝 EXPOSED 和回退。新旧共享 gate、成员状态检查、唯一活动租约、同 focus 与成员至多两次签发、结束与查找失败退避 15 tick。健康需 > 0.55、近失压力 < 1.5，最近受伤、忙碌、枪不可用、近战、既有射界等仍拒绝。没有修改主代理的可执行 lane 检查、正式计划和准备顺序。

`TeamPhaseDirector` 先搜索 SAFE / SCREENED：原 FORWARD 优先，其次 REPOSITION（同距离侧移或最远退 2 格，半格径向容差，已在 ideal 以内也不能借机突进）。保护起点无解才搜索 EXPOSED → SEEK_COVER，按实际路径长度选最短的合格路线，不要求窗口。起点必须仍在可行走、无危险地面，非 SAFE 且无近屏障的起点按 EXPOSED 处理，远处墙挡视线不等同于本地受保护。三个模式的 ETA / 预计暴露格数 / 实际累计暴露 tick 分别按起点 SAFE 48/1.5/8、SCREENED 48/0/0、EXPOSED 32/1/6。整段 RUN 不授予射击权。

仅恢复搜索去掉干地成本 6 与尝试 4 的截断，复用有界的 16 格干地图、最多检查 96 个相邻硬障碍地格、返回最多 32 个候选。ETA 仍为 `11 + ceil(路径长度 / 0.14)`，故 48/32 tick 分别最多约 5.18/2.94 格；扩大候选范围不代表远点自动能走。先检查直线 ETA 下界，再核真实可达、干燥平地、占用、碰撞、危险、硬掩体及实际 ETA。侧向路径不再要求首节点比终点离焦点更远；每段到所有已知威胁的最近水平距离必须 > 12 格。沿真实路径每格至少 3 次采样，眼或躯干任一端露出即计入整段样本长度，未知射线失败关闭。执行时复检剩余路径和最终格内归中；每次执行累计暴露 tick，改道不刷新租约，抵达后必须实测站立遮蔽再重采样。不是实机效果证明。

针对 SAFE 的 REPOSITION，若未验证探身窗口，则目标至少产生 0.75 格横向位移，或让到 ideal 的偏差减少超过 0.5 格，不仅凭原地向后挪动消耗次数。SCREENED 进入实际 SAFE 已是掩体升级。窗口只影响换位候选选择，不写入 Contact 或构造射击令。SEEK_COVER 不评估探身窗口，日志中 `window=false` 不代表抵达后一定无法射击。

## 日志复验

- `TEAM_RECOVERY_MOVE_GRANT`：按队、成员、focus、start 分组；检查 `origin` 和 `purpose=FORWARD|REPOSITION|SEEK_COVER`，对照 `eta/until/exposed/exposureTickLimit`、`feet/remaining/window`、`candidates/checks/reachable`。仅 EXPOSED 对应 SEEK_COVER。
- `TEAM_RECOVERY_MOVE_ARRIVED`：有 `origin/purpose/exposedTicks`。正常随后为 `TEAM_RECOVERY_MOVE_END reason=resample`。未到达的 END 关注 `origin_lost/unsafe_path/hide_lost/exposure_limit/invalid_or_stalled/stationary_lane_restored` 等；超限时记录触发停止的那次采样，不表示多跑一 tick。
- `TEAM_RECOVERY_MOVE_DENY`：先查 `LANE_EXISTS/GUN_OR_PEEK_BUSY/COMMAND_OR_DANGER` 全局门；再看 `protectedStarts/exposedStarts/unsafeStarts` 和合格人数 `origins`。无合格人 `NO_ELIGIBLE_MOVER`，无候选 `NO_COVER_CANDIDATE`。`FILTERED_CANDIDATES` 时看 `same/avoided/rangeReject/etaReject/occupied`，`NO_SAFE_LEG` 时看导航检查 `checks/badLeg/reachable`。`badLeg` 汇总硬掩体、实体冲突、真实导航、地面、危险和原路径 48 tick 上限；`etaReject` 包括直线下界及实际路径超出更短的暴露起点预算。`unknownOrNear/overexposed/noGain` 分别为未知或近威胁、暴露超限、无换位收益。最终占位或状态变化为 `RESERVATION_OR_STATE`。候选数按人累计，非唯一坐标数。
- 观察 ARRIVED 后的 `TEAM_DECISION_TRACE`、正常准备和 FIRE 的时间分布。若有 ARRIVED 仍无有效 lane，应单独排查视线、个人射程和 `NEED_AIM`，不要用移动或窗口替代真火力。若 `etaReject` 高、`reachable=0`，则地图可能缺少 2.94/5.18 格内的可达掩体；不能据此认定远处没有掩体。需留意扩展候选后的服务端 tick 成本。

## 离线结果

最终执行 `gradlew.bat test build --offline --console=plain`：`BUILD SUCCESSFUL in 19s`，退出 0，4 个任务实际执行、3 个已是最新。解析 `build/test-results/test/TEST-*.xml` 汇总 86 套件、539 项，失败 0、错误 0、跳过 0。新增 `RecoveryCoverFallbackTest` 5 项及 `RecoveryCoverGeometryTest` 4 项；原恢复策略 6 项、原占用 1 项均通过。`git diff --check` 退出 0。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar` 为 640384 字节。只有已弃用 API、Gradle 9 兼容性与 Git 换行提示。

未启动服务端、未修改已有测试、配置、TaCZ 适配器、资源或存档、未提交。单元测试验证策略、射线几何、距离及占用规则，不运行原版实体导航或真实战局；实机签发、抵达率、后续能否恢复交火及性能仍需主代理验证。

## 主代理真实专服自然局验证（P0G首次出现恢复机动抵达并转成真实精瞄实弹）

主代理在真实专服运行P0G到开战后约3178 tick仍未结束手动停止，原始trace [live-p0g-cover-recovery-3178.log](live-p0g-cover-recovery-3178.log)：最终红7:蓝6，红153/168、蓝144/168；红62发3中、蓝30发2中，1阵亡。TEAM_RECOVERY_MOVE_GRANT=11、ARRIVED=7、END=11、DENY=293；包含FORWARD/SEEK_COVER、SAFE/SCREENED/EXPOSED起点。7次实际ARRIVED中，红队长27dab2在+1016/+1050签发FORWARD，+1034/+1064抵达受保护硬掩体并重采样；随后由正常规划与HOLD在+1093、+1097、+1099、+1117、+1119真实发射5次DIRECT/SUCCESS精瞄实弹，+1121蓝方RIFLEMAN阵亡。另有多名蓝队成员从EXPOSED起点成功SEEK_COVER抵达硬掩体（exposedTicks=0），但短射程武器到达后仍OUTOFRANGE未获射界，两名SEEK_COVER因invalid_or_stalled结束。全场FIRE92，集中于接敌+140..+1119后停火；仍无自然ARENA_RESULT，侧探接受0、CQB实机0、RELIEF_ARRIVED0。证明恢复机动→抵达→真实再采样→正常正式精瞄开火→实际击杀首次闭环；不能称长局稳定性/完整目标已通过，下一步是抵达后持续接力与自然结束。

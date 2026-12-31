# P0B 实施记录（基线 cb5f555）

## 对照与约束

依据 P0_FIX_PROPOSAL §2–5 与 lead 批准的边界。540 tick 观测版 246 条 readiness 中 UNSETTLED 242、NEED_AIM 239、两种 OUTOFRANGE 各 150、NOLOS 51、EMPTY 21，拒因重叠，不以次数当作可恢复枪数。14 计划、61 恢复、138 发是改动前基准，不是本版成绩。

现有 sample 并未以 aiming/delay 拒签，不能删除不存在的门。分开测射界、签发资格、稳定和真实回执。正式计划保持原 floor；独立准备令没有 Assignment、火力或移动权限。只允许同焦点真实报告，绝不从受击线索或隐藏目标补点。CQB、危险与撤退优先。推进仍需同令同扇区另一静止枪实弹；RUN、破局、自由开火均不放开。

## 落地顺序

先核对 update/execute、枪务与侧探调用，再做有界准备、守位重评与核保、独立首发来源。离线测试不替代实机；主会话另做地形、伤害、侧探往返和 CQB 对照。

## 完成的接线

- `TeamReadinessPolicy` 每个 encounter 一份，只有 `NO_ACTIVE_FIRE` 且现有队长、通信、地图和目击门通过才尝试。枪态和两条真实射线分别测量，不改 `Gun.live()`。筛掉受压、受伤、正在换弹、拔枪、拉栓、空仓、未警告、长冷却、无真线者；仅区域线仍须 ≥6 发。冻结目击眼点与原时间，不用脚点兜底。每次最多 2 人，[start, start+8)，目击超过 12 tick 更早撤销；优先轮换，同焦点每人最多两次，退避 5 tick，成功签发或换焦后重置。此限额比“枪态变化后重试”更保守。
- `TeamPhaseDirector` 先校验指挥、压力、名单、枪、危险、焦点；准备期间逐拍重算守位，不派路线，不签空计划。授权者停步、朝报告点举枪，其余停步降枪，不走旧 peek/自卫/换弹。成功先结束 PREPARE 再接正式 HOLD；`TEAM_PREPARE_GRANT/END` 与 `TEAM_PHASE` 分开。未举枪但原本 live 的枪仍可直接领守射令，真实姿态与稳定延时在执行及核保检查。TaCZ 丢姿后按读回重发姿态请求。不可从临时准备推导实弹；支援回执仍排除侧探、续压、移动、WAIT 与 WARNING。
- `planDirectHold` 仅在 HOLD 优先直射，旧 `plan` 和推进锁枪不变。`HoldReview` 每 3 tick 复测，两次连续本人可见且真线才换完整职责表；压制枪另需稳定，备用枪可冷启动但不能立刻核保。每原租期最多一次 `TEAM_HOLD_REISSUE`，截止时间不变，清旧实弹，保留个人续压计数。换弹/在途或已用侧探时不重签。精瞄执行前重新 `clearShot`，扣扳机前再确认同拍选点与实际散布线。
- `FireControl` 默认只用中心点。独立对照可在游戏 JVM 启动时传 `-Dtacztactical.p0.upperTorso=true`，只在本人真实可见且中心被方块挡住时试 72% 高度的包围盒内点；超距、未加载、友军阻线不走回退。没有改配置或运行器。
- `TeamExposureDirector.entry` 从指挥范围内同焦点成员的原始个人视觉样本挑选，本人优先；`TEAM_AREA` 冻结报告者、原坐标和时间，仅供独立核保成立的额外侧探首发压制。到位再验真线、有效期、散布线；未亲见则首发后撤，不补盲射第二发。首发失效或 WAIT 撤退。本人精瞄/续压只走自身证据。HOLD 每 4 tick 可补一次候选检查，剩余少于 30 tick 不派；出窗从授权算，留 14 tick 回撤。执行中失去独立核保即撤。

## 验证与剩余边界

基线 `cb5f555`，Windows Temurin 21，无游戏 Java 进程。首次 `gradlew.bat --offline --no-daemon test build --console=plain` 返回 0，17 秒；JUnit XML 汇总 81 套件、516 项、0 失败/错误/跳过，新增 `TeamReadinessPolicyTest` 与 `P0ReadinessRuntimeTest` 各 4 项。未改既有测试。后续姿态缓存与回退范围收紧后的最终结果由随附交接消息记录。

不声称已在游戏中验证。新增测试覆盖有界令/轮换上限、资格边界、重签时钟与旧回执、首发来源和续压隔离，未模拟完整世界/实体、TaCZ 或占位回路。未新增无报告轮询、假设站姿射线、低弹特赦或全套动态失线重分；`invalid` 仍可因固定枪失线整拍早退，`reviewHold` 遇已派换弹或已用侧探时等下一拍。团队报告不会覆盖早已存在的固定压制证据。主会话建议按原地形和受控侧窗分别对照，核对 GRANT 至 END 间无实弹/移动、重签前后截止一致、团队盲首发后无第二发，并测额外射线 p95 开销。

## 主代理最终集成实机：P0仍未修复

主代理在 P0B 构建上启动真实专服实跑（无客户端观察者），到开战后约732 tick 仍7v7全活：红75发仅1命中、蓝29发0命中，红168/168血、蓝159.75/168血。全 trace [live-p0b-postfix-732.log](live-p0b-postfix-732.log)：8张正式计划（4 LIMITED_ADVANCE、4 HOLD_FIRE）、8名次 SUPPRESS/STATIONARY、44次 OVERWATCH、4次 SPRINT_BOUND；**TEAM_PREPARE_GRANT=0、TEAM_PREPARE_END=0、AIMED分配0、sortie=0、侧探offer accepted=0/rejected20、换弹授权0、CQB0；104发全 SUPPRESSIVE、0精确；141次TEAM_RECOVERY**。结束原因含support_lost1、pinned_or_defensive1、arrived2、lease_roster_or_focus3、gun_or_health1。说明新增有界准备/HOLD重评路径未被实际触发，P0只靠姿态层修复仍未闭环；不可宣称实机通过。下一轮应从当前诊断日志逐项排查准备令为何零授权（入口条件/调用顺序/候选live资格）以及为何全部射手仍固定压制，不要继续放宽真实射线或保底火力。

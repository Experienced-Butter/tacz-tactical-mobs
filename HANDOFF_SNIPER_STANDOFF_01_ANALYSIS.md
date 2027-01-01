# 狙击手独立与防死锁分析交接 · 2027-01-02 +08

`astra/sniper-standoff-b`，`.astra-worktrees/sniper-standoff-b`，基线 `c65f87c`；源码提交 `1cedcee`（狙击手独立）、`78fe91e`（200 tick 破局）；主代理合入主线为 `99cac26`、`815fc1e`。前序 `astra-sniper-standoff` 在 31 步中断后由全新 `b` 继承草稿；实际完成与验证以本文件及 `03_VERIFICATION`、`docs/plans/SNIPER_STANDOFF.md` 为准。

## 目标

用户需求：“让狙击手作为独立的战术单元，不随全队机动，而是寻找安全且射角尽量好的地方进行射击。同时添加一个防死锁机制，如果长时间（10s）己方队伍没反应（不开火、不受伤也不机动）则强制让远程火力前进5m，以此打破僵局。”

## 现状与约束

- 主线 `c65f87c` 已有 `FieldReload`（空匣3格内硬掩体优先/否则原地真实换弹）、逐人开火优先（有冲突任务者禁射、无冲突健康有弹个体真实射界内可停步开火、优势带只作偏好）、独存队长单兵化、`CaptainScreen` 与 `HillBound`/`SupportStation`；基线 183 套件/1143 项全绿。
- 团队计划的恢复/开放换弹/预告/屏线探测多处用 `team.keySet().equals(e.members.keySet())` 或 `team.size()==e.members.size()` 做完整性门。不能简单把 SNIPER 从 `Encounter.members` 删除（会破坏感知/force/敌我与独存判断），也不能让 roster 不一致造成新的 `COMMAND_OR_DANGER` 僵局。方案：保留全员在 `Encounter.members` 做感知/敌我/存活/force，团队机动名单改用 `Encounter.maneuverRoster()`（排除 SNIPER），`TeamPhaseDirector` 跳过 SNIPER 进入团队计划，团队完整性改用机动名单；狙击手由独立 `SniperPositioner` 接管，且 `GunnerBrain.tick` 对其走个人路径、不进入团队 `phase.execute`/短枪/普通长枪逻辑。
- 破局器要区分真实“开火/受伤/机动”与日志/计划/瞄准/ADS/原地抖动：实际成功开火以 `FireControl` 真实发射成功/`shots` 计数为准，真实伤害以掉血/受击为准，真实机动以位置水平位移超过防抖阈值（1/4 格）为准；不能用 `TEAM_PHASE`/`ATTEMPT`/`ORDER` 等替代。
- 保留真实 LOS/实际射程/枪态/伤害/掩体/占位/危险/路径，不伪造 FIRE/LOS/命中/位移/弹药；不启动游戏由主代理实机验收。

## 风险与接手

- 狙击手局部 7 格候选搜索不保证全图最优；位置评分/安全/实射需实机核对。
- 破局器 200 tick 口径、远程火力范围（不含 SNIPER/CLOSE；含 RIFLEMAN/MACHINE_GUNNER/CAPTAIN，独存队长按个人规则）与 5 格前进需验证。
- r91 实机发现强制前进后又回退/振荡（见 `HANDOFF_SNIPER_STANDOFF_02_BREAKER.md` 与 `docs/plans/SNIPER_STANDOFF.md` 的后续任务标注）；由 `astra/stalemate-followup` 继续修复。

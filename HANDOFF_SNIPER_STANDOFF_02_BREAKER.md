# 10 秒无反应强制远程前进 5m 破局 · 交接

源码提交 `78fe91e`（主 `815fc1e`）。新增 `runtime/StalemateBreaker.java`，接线 `Encounter`/`SquadManager`/`GunnerBrain`/`TeamPhaseDirector`/`SniperPositioner`；测试 `StalemateBreakerTest` 9项。

## 口径（实现）

- **每队独立时钟**：`QUIET=200` game ticks（10s@20TPS）；`StalemateBreaker` 每队一个实例，位于 `Encounter`。只在 `fighting(e)`（arena、非 withdrawn/withdrawing/paused/waiting、非 WITHDRAW_REAR/WITHDRAW_TEAM）且 `alive` 时累计；不连续 tick 或非战斗重置 idle/attempts。
- **反应事件**（任一真实事件即使 `reacted=true` 并清 idle）：
  - 开火：`FireControl` 实际成功发射时 `Member.shots` 递增（含压制成功，不含警告 shot）；不是瞄准/ADS/ATTEMPT/PLAN。
  - 受伤：每 tick 采样成员 `health` 下降（真实掉血/受击/死亡）；不是敌方受伤。
  - 机动：采样存活成员真实水平位移相对锚点≥0.25格（`0.0625`平方）；慢走也算，抖动/转向/原地ADS不算；仅 `ORDER/MOVE_MODE` 日志不重置。
- **触发**：`idle >= QUIET` 且距上次 `retryAt` 已过、无当前 owner 时发出一次 offer；若 `direction` 为空则 `reason=no_direction`；每次失败/拒绝后 `RETRY=40` tick 退避；若 `owner` 正在执行不重复触发。`idle` 计数只在成功观测到真实位移/开火/受伤或重置后清零。
- **远程火力入选**：`StalemateBreaker.available`：非 SNIPER、默认武器非 CLOSE（RIFLEMAN/MACHINE_GUNNER/CAPTAIN；SNIPER 走独立 `SniperPositioner`，不由普通强制冲 5m 覆盖）、fit、非伤员、未 draw、未 reloadStarted、未 FieldReload 移动、未 locked、有弹；`ready` 另需真实 `TeamPhaseDirector.operable`、枪 ID 匹配、非火/非水/非冲刺、非 conflict.evacuate/exposing/openReloading；执行时在 hazard/伤员/疏散之后逐成员尝试，先到者获得当 tick 的唯一 owner。
- **方向/5m 目标**：`direction` 用 `SniperPositioner.report`（真实 observed/记忆）或 `lastSeen`（≤280 tick 记忆）；`goals(from,target)` 在朝敌前向锥内取真实方块中心，水平距离≤5.5、前向投影≥0.8×距离、不超越目标（留≥2格）、不选原点；按 `|5−距离| + 距离 − 前向` 排序，再按前向降序。`CheckedWalk.find` 真实寻路逐节点安全检查（危险/占位/高度/斜走/≤9格/时限）；找不到时逐个候选；全部失败 `no_safe_route` 或 `no_eligible_gunner`。
- **抢占/清理**：选中者先 `peek.cancel`、`phase.yieldToAdvance`（非 solo）、`shortRange.release`、`OpenProne.release`、释放旧 `CoverCoordinator` 占位，再由 `CheckedWalk.begin` 真实导航；释放失败则回退。完成后 `FORCED_ADVANCE` 记录 `requested=5, planned, achieved, from, goal, at, reason`；到达后释放占位、`m.nextMove=now`、若仍 idle≥200 则 `retryAt=now+40`。中断原因 `unavailable/interrupted_or_unsafe/inactive` 等。
- **SNIPER/独存**：SNIPER 通过独立 `SniperPositioner` 每25tick 评估和换位；本身移动会重置机动反应。独存队长按 `StalemateBreaker.available` 可被选中（非 SNIPER、非 CLOSE），同时原有单人推进也保留。
- **trace**：`STALEMATE_BREAKER`（team、idleTicks、attempt、target、reason=started/no_direction/no_eligible_gunner/no_safe_route、retryAt）、`FORCED_ADVANCE`（member、role、requested=5、planned、achieved、at、from、goal、reason）。不修改 FIRE/LOS/伤害/弹药。

## 测试与实机

- `StalemateBreakerTest` 9项：两队独立200tick；失败退避但真实进展需再10s；ADS/移动意图/垂直抖动不算反应；开火/伤害/死亡/慢移各自重置；非活动/缺样本不计墙钟；只近期报告/记忆点引导走路、绝不授权开火；合格长枪含独存队长、排除专家空匣/锁定；水平投影选5格或最远可达；对角使用真实分数起点。
- 实机 r90：自然结束，无破局器误触发（正常交火中每<10s有开火/受伤/位移）。
- 实机 r91（`visible-r91-hills-long-8da041.log`，5v1 长局，主代理在+8454 `arena stop`）：`STALEMATE_BREAKER=206`，红 `FORCED_ADVANCE=26`（全为 RIFLEMAN `7a2204`，achieved 4.09–4.86，平均4.79，requested=5）；蓝 ~180 次 `no_eligible_gunner` 退避重试。**暴露出强制前进后又被团队逻辑拉回原位造成振荡、且最终未自然结束的问题**；已另开 `astra/stalemate-followup` 基于本实机证据修复（分支 `astra/stalemate-followup`），不要把 r91 当作已修复证据。
- 实机 r92：custom 多专家局自然结束，正常开火/受伤/移动，无 `STALEMATE_BREAKER`/`FORCED_ADVANCE` 误触发。

# 独立狙击手实现交接 · 2027-01-02 +08

源码提交 `1cedcee`（主 `99cac26`）。新增/修改：`runtime/SniperPositioner.java`、`runtime/CheckedWalk.java`、`runtime/Encounter.java`（`maneuverRoster`、`Member.sniper`）、`runtime/GunnerBrain.java`、`runtime/TeamPhaseDirector.java`、`runtime/FieldReload.java`、`runtime/CoverCoordinator.java`、`runtime/OpenLineDirector.java`、`runtime/CaptainScreen.java`；测试 `SniperPositionerTest`（5项）与 `SniperReadinessTest`（3项）。

## 行为

- `Encounter.maneuverRoster()` = 除 SNIPER 外的全员 id（不按 ready/health 过滤，保留加载/失联/伤员完整性语义）；`TeamPhaseDirector` 的团队计划/恢复/开放换弹/预告/屏线探测等完整性检查改用它，不把 SNIPER 放进团队 `team` 计划，也不给它分 MOVE/FLANK/站点/屏线/团队探头。
- `GunnerBrain.tick`：`m.fieldReload.tick` 之后，若 `m.role == Role.SNIPER && !e.withdrawing()`，先处理 `reactionToFirstContact`，否则目标/普通怪物检查后进入 `m.sniper.tick` 并返回，不进入团队 phase、短枪、普通长枪、团队地形走位。个人危害/伤员/紧急 CQB 等保留在团队之前；`FieldReload` 对狙击手允许独立尝试3格掩体换弹（不依赖团队 spare reload）。
- `SniperPositioner`（每名狙击手各自实例；支持多于一名 SNIPER，不共享状态）：
  - 目标/报告只用真实 `FireControl.clearShot` 或 `cover.observed`/记忆 `lastSeen`（不读隐藏敌人、不从日志/ID 造点）。
  - 候选：以自身为中心的局部半径7格；`CheckedWalk.ground` 取真实地表；`CheckedWalk.safe` 检查真实碰撞/危险/占位/队友；`shield` 要求相邻一格真实可站、站立受保护且 `CoverTactics.SAFE` 的掩体退路；无掩体时仅接受远处（≥24）且宽射界（≥3线）且未受压的位置；近威胁 <10 禁选。
  - 评分：`60×有掩体 + 10×射线数 + 3×相对高度[-3,4] + 横向角(≤6) − 0.6×与SNIPER偏好射程差 − 1.5×移动距离`（`EnvironmentTactics.preferredRange`）。射线数=中心+左右侧0.24+下方0.6共4条真实 `laneFrom`；实际射程 `FireControl.range(Role.SNIPER, env)`。
  - 实射优先：`clearShot` 成功且枪可操作/有弹/静止/冷却允许，则真实 `FireControl.fire`（`aimSince`、`stance`、`look` 按现有规则）；无射界/受压/被迫换位时搜索；每25 tick 重评估，只有分数明显更好（带清晰射角时需比当前高8分以上）才换位。
  - 路径 `CheckedWalk`：原生 `createPath`，逐节点检查相邻步长≤1、高度≤1、斜向不切角、目标终点一致、真实安全/占位/危险、长度上限（SniperPositioner 用11格）与时限；`SNIPER_REPOSITION`、`SNIPER_PERCH`、`SNIPER_HOLD` trace。

## 测试与实机

- 单测：`SniperPositionerTest` 5项（6名机动队员完整性不受失联/换弹狙击手影响；狙击手失联不误触发独存队长；无隐藏/陈旧点；掩体优先与更宽/更高射角同代价胜出；无射界/近敌/受压露天不可选）；`SniperReadinessTest` 3项（非竞技场独立射手需真实通道/空闲枪；独立观察者不共享状态/不跟队长命令；射程与横向角只在同等安全下打破平局而非硬门槛）。
- 实机 r90（`visible-r90-sniper-standoff-c90b59.log`）：平原 overwatch 对 overwatch，7v7，自然 BLUE_WIN 1120；两队均有 SNIPER；`SNIPER_PERCH=8`、`SNIPER_REPOSITION=10`、`SNIPER_HOLD=18`；实际 `role=SNIPER` 的 FIRE 8 发（蓝 `18af2c` 5发 55.67–72.67格；红 `963db1` 3发 65.20–68.90格），蓝狙击手空匣真实 `RELOAD_START`（后阵亡）；狙击手位置留在己方侧翼/高处，未随大部队推进。
- 实机 r92（`visible-r92-custom-multi-e7e9d9.log`）：显式红 `CAPTAIN,SNIPER:2,RIFLEMAN:4` vs 蓝 `CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4`；红两名狙击手 `501fb8` 6发、`738c45` 4发均真实开火，独立射位（约29.6,-56 与 16.9,-61）；`SNIPER_PERCH=5`、`SNIPER_REPOSITION=12`；红方自然 RED_WIN 914。
- 未实机验证边界：局部搜索不一定全局最优；独立狙击手被近身/逼退/换位失败、复杂遮挡、多狙击同点争用、12人性能待实机继续观察。

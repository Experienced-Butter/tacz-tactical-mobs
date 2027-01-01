# 狙击手独立择位与 10 秒无反应破局

## 1. 独立狙击手（主线 `99cac26`）

- 团队机动名单 `Encounter.maneuverRoster()` 排除 SNIPER；狙击手保留在 `Encounter.members` 做感知/敌我/存活/force/独存判断，但不进入 `TeamPhaseDirector` plan/team、不给 MOVE/FLANK/站点/屏线/团队探头，不被队长屏线拖走。`GunnerBrain.tick` 在 `FieldReload` 后对 SNIPER 走独立 `m.sniper.tick`；`FieldReload` 允许狙击手独立3格掩体/原地兜底换弹。
- `SniperPositioner` 每名狙击手独立：半径7局部候选、真实安全站姿/一步掩体退路、真实 `CheckedWalk` 逐节点路径；评分安全60 + 射线数10 + 高差3 + 横向角(≤6) − 射程偏好差0.6 − 移动代价1.5；近威胁<10或无射界拒选；露天需≥24格、≥3线且未受压；25tick 重评估、明显更优才换位；实射用真实 `clearShot`+枪态+静止+`FireControl.fire`；trace `SNIPER_REPOSITION/PERCH/HOLD`。
- 实机 r90：双 overwatch 7v7，两队狙击手 FIRE 8（55–73格）、PERCH8/REPOSITION10/HOLD18；r92：显式红双狙击均开火（6+4发）、PERCH5/REPOSITION12；都自然结束、狙击手留在己方翼侧/高处。

## 2. 10 秒无反应强制远程前进 5m（主线 `815fc1e`）

- `StalemateBreaker` 每队独立：`QUIET=200` game ticks；只认真实成功发射（`Member.shots`，FireControl 实际成功）、实际掉血（每 tick health 采样下降）、真实水平位移≥0.25格（锚点防抖）；ADS/瞄准/ATTEMPT/PLAN/ORDER/原地抖动/仅转向不算；非战斗/不连续 tick 重置；仅 arena fighting、非撤离/暂停/等待时计时。
- 达 200 tick 且目标方向存在 → 按前向锥选真实 5 格候选（`|5−d|+d−forward` 排序），`CheckedWalk.find` 真实路径逐节点查危险/占位/高度/斜走/时限，先到者取得该队当次唯一 owner；先清理旧 peek/shortRange/OpenProne/Cover 占位并让团队 `yieldToAdvance`，真实导航前进；`FORCED_ADVANCE` 记录 `requested=5/planned/achieved/at/from/goal/reason`；失败退避 `RETRY=40`；`available` 为健康有弹 RIFLEMAN/MACHINE_GUNNER/CAPTAIN（SNIPER 走独立择位；独存队长可在列）。
- 实机 r91：丘陵 5v1，`FORCED_ADVANCE=26`（红步枪手，achieved 4.09–4.86，avg4.79）；但随后被团队逻辑拉回原点，出现振荡、未自然结束——**已知缺陷，移交 `astra/stalemate-followup`**。r90/r92 正常局无破局器误触发；r90 红方两次 `no_eligible_gunner` 正确拒绝并退避。

## 3. 验证

- 新增 `SniperPositionerTest`(5)、`SniperReadinessTest`(3)、`StalemateBreakerTest`(9)；主线独立全量 `test build --offline --console=plain --rerun-tasks`：exit 0，188 套件/1169 项，0 失败/错误/跳过。
- 实机日志：`docs/astra/visible-r90-sniper-standoff-c90b59.log`、`visible-r91-hills-long-8da041.log`、`visible-r92-custom-multi-e7e9d9.log`；r91 为问题样本不计成功回归。
- 未实机边界：局部搜索非全局最优；强制前进回退振荡待 follow-up 修；12人/多专家规模性能与复杂地形待更多实机；未 push。

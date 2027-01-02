# 多狙击独立目标：在既有个人防卫窗口内分射

## 何时分配

只在已接敌、存在对手的竞技场非玩家模式、`localRecovery()`、无团队威胁、非暂停/撤退/等待时参与。至少两名有载弹可操作枪、未受压/受伤/换弹/移动的狙击手，且能形成至少两条不同敌人的合法射线。外部还有既有 `mayDefend`（如已开警告、状态合适、个人权限）及 `firePersonal` 复核。未满足、单人或单目标时，回原 `clearShot` / `fire` 与同目标错峰；不扩大授权，不为完成分配制造敌人或强制开火。

## 分配与执行

1. `SniperTargeting` 每队同 tick、同焦点、同 rival 只计算一次。`CombatTarget.candidates` 仅提供可能实体；逐射手通过 `Perception.visible`（含敌我/存活/隐形/LOS）、`inView`、能见度扫描包络、环境射程及 `FireControl.visiblePoint`。主目标匹配保守要求中心畅通；失败不改变其原枪控规则。队友仅交换匹配建议，不传敌人点位。
2. 射手按 UUID，目标先主目标，再按已验证对手角色、与本人可见主目标的三维角、距离及连续性排序，同分 UUID。先取空闲边，再增广改派以覆盖更多不同敌人。求最大覆盖数，非总权重最优。多余射手仍守原焦点；失联、死亡、移动或失能下一帧重算。状态只在成员的 SniperPositioner 内，不设静态表。
3. 建议只有 UUID，使用者重取实体、重采自己枪线，再经 `defence.closeSight/raised/owns` 维持独立目标的速度和连续瞄准。次级绝不改 `e.target`、`m.sight`、团队观察或枪械收据，不调用会重解队伍目标的普通 fire。`FireControl.firePersonal` 走既有 service、ADS、静止、冷却、目标边界、友军及偏差后枪线、TaCZ 发射。原 `FIRE` 与 shots 的 SUCCESS 才算成功，推荐不是命中。
4. 选定的身体点送入原射位/掩体/射角评分；新射位还避让独立瞄准队友的朝向射线。移动释放目标，不靠过期样本开火；冷却中只保留有效 CheckedWalk。错峰依实际目标 UUID，同目标末弹仍沿用有限等待，不能保证换弹周期完全错开。

## 实机观察

- r92 双狙、r93 12v12 四狙、r96 各两狙：分队按 member 对齐 `SNIPER_TARGET.reason=primary/split/return` 的 `victimAim`、`bearing`、`targetDist`（变化立即、持续 60 tick 采样）。核对同队是否曾分配不同目标、转向是否稳定、警告后窗口长度能否完成 ADS。
- 只有同成员 `FIRE personal=true` 的 `victimAim`、`aimPoint`、`adsReady` 和真实弹耗/伤害链可支持次级实弹结论。对照团队焦点、观察和收据，确认没有次级写入；换位/换弹时对照 SNIPER_REPOSITION/PERCH/HOLD/TURN，检查自然结束与性能。
- 若大量 split 却无个人 FIRE，先查 localRecovery、mayDefend 和连续瞄准时长。若需常态分射，须主线另授权枪控专用入口：复用私有 fire 的显式目标分支，核验本射手当帧凭证、独立计时和原安全门，不借团队 sight 或伪造个人防卫权限。当前分支未改枪控。

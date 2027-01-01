# 02 指令链 | 2027-01-02 +08

`astra/fire-gates-audit` / `.astra-worktrees/fire-gates-audit`，基线及 HEAD 33b9377。目标已核：分清命令、阶段、草案与个人通道。仅此文及 STEPLOG 新增/更新，未提交，未构建或实测。

- 查 `src/main/java/com/example/tacztactical/`，以下未标子目录的类在 runtime。`core/OrderType.java:4` 的七条不含 AIMED_FIRE；`SquadTactics.java:137,209–212,241–245` 正常 +5 投递、到 nextOrder+5，整队撤退立即 320。`core/team/TeamPhasePlan.java:11–35` 的 HOLD_FIRE 指守线开火，只有 SUPPRESS/AIMED_FIRE/CLOSE_FIRE 计 active。
- `core/team/TeamPhasePlanner.java:26,50–109`：48 tick，directHold 优先可见直射，压制需 live 与 ≥6；active 不足先返回空方案后才可能安排换弹。`TeamPhaseDirector.java:248–249,390–407,1476–86,1569,1645–51,1708–12`：常规接收 HOLD_FIRE/LIMITED_ADVANCE；无草案时 active=0、floor=1 是日志回填，不是实发计数；GATE 未跑时 active 缺失。offers=0 在发计划时是字面量。
- `TeamPhaseDirector.java:3283–3449` 证明无计划仍有独守、自卫、短枪和最终 shoot；有恢复移动租约则非移动者可被压枪。`269–271,1927,1961–62,2721–45,3333`：硬掩体、全员链路、独立范围分属不同换弹路径，不可把 NO_TEAM 当全局禁射。
- 已用 read/grep 对照 `FIRE_CADENCE_AUDIT.md:172–178`，不外推旧比例。下一步先查 FireControl、伤员与命令边界，再独立汇总 r85。可直接接手，主要风险是误把快照当实际拒射/未用枪当无弹。

# R105 02｜健康队员的无火力恢复机动

2027-01-02 上海，`astra/r105-line-infantry-red` / `.astra-worktrees/r105-line-infantry-red`，基线及当前 HEAD `50dfa46`。分析见 01，变更尚未提交，未跑构建或实机。

* `src/main/java/com/example/tacztactical/core/team/RecoveryManeuverPolicy.java` 新增不可变 Roster，冻结完整非狙击名册与健康联络队。完整名册必须原样一致；缺员逐个提供有效证明，不能用总人数抵扣。
* `runtime/TeamPhaseDirector.java` 的 tryRecovery、updateRecovery、runRecovery 按同一口径核实。只有已加载、存活、AI 正常、确实重伤、后方或无路停稳、无近伤/压制/装填/探头、脚下安全、仍在有效队长指挥半径内的非队长可作为已知伤员。签发时保留伤员脚位，记录 settledCasualties；结束清空快照。新伤导致健康集变化仍终止当前步，不能原地续租。
* 未改 Encounter.maneuverRoster、任何治疗或伤员射击、正式战术、TaCZ、掩体/路径/时限。已知伤员不补最低人数、不进候选。`src/test/java/com/example/tacztactical/core/team/RecoveryRosterTest.java` 新增 5 项，验证完整性、部分证明、失联、身份变更、到期、危险和最低人数。原测试不变。
* 风险：运行时现场判据未在世界验证；原有暴露、占位、报告过期仍可独立阻止推进。未承诺每人必开火。可直接接手，下一步先全量离线 test build，成功先提交 src 再完成 03、最终及计划。

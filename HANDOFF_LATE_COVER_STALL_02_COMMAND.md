# 指挥/个人交接（2027-01-02 00:58 +08）
- `astra/late-cover-stall`，`D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-cover-stall`，基线/当前 beead4d。未提交：CoverConflictDirector、WallSortie、前阶段几何、交接及步骤日志。未构建、未实机。
- 目标：阻止无效撤步和重置瞄准。TeamPhasePlanner.dislodge 193–211 在无可用 FLANK 时回落 EVACUATE，故隔墙不再提供 REAR，保持近身旧接口。纯墙计划只接收 CLOSE_FIRE 或同扇区有支援岗位的 FLANK；多接触时支援枪尝试其它真实枪线。只给已分配 FLANK 原配对延续遮挡转角，24 tick 待援，原三 tick 真实枪线+成功射击回执不变。CoverOccupancy.TTL=20，仍持有原租约才续。
- 无联系短枪可独立，无法组队/无有效墙计划/待援超时退给原配对 12 tick，已起步锁定对手，每步重验；禁撤退、防御和伤兵，见面交近防。不修改常规阶段、补弹规则、发射机制。风险：等待与走位仍受真实占位/射线/冷却影响。可直接接手，下一步新增行为与负例、独占全量验证。

# 开局据点 / 01 分析
2027-01-02 00:39 +08 · astra/opening-strongpoint · .astra-worktrees/opening-strongpoint · 基线/当前 e4830ff（委派基线），git status -sb 初始干净。

目标：消除两队退后墙后相互超距、既无火力计划也无法接近的问题。分析完成，尚无实现或测试；仅本文件和 STEPLOG 草稿。

- 已抽核 docs/astra/visible-r71-opening-stall-91538a.log:2200–2206：红 1c9a6c (15.92,49.12)、b80522 (13.88,49.06) 和蓝 cf94c0 (13.38,107.05) 在等对方出生区报告。红 TEAM_RECOVERY_MOVE_DENY：49 候选，34 直线 ETA 超限、12 无进展、2 原地、1 友军拒绝，随后 NO_ACTIVE_FIRE attempts=117。不是只有目标丢失或只差开火概率。整局 1905 次 WAIT、6 发零命中、7v7 满血为主代理统计，未重放。
- ShortRangeCombat:558–582 先过热区和报告安全门，再调 ForwardHold.begin；WAIT 在调用 toPost 之前，不能将其全归因于寻路。CoverSide:93–112 检查的是硬墙格中心及候选站位，墙距 >28 即无法入选。ForwardHold:243 还有续租距离上界，不能只改查询。保留旧 begin、局部保护半径、驻守刹车和 R65 旧断言。
- TeamPhaseDirector:1559–1602，正式方案 null 且准备、恢复移动均未获准才进入 localRecovery；:3257–3309 长枪转移另有驻枪/搭档门，:3356–3366 未分配短枪可用。不能凭超距强发火力计划，也不应取消 ADS、换弹、近防、伤员优先权。

下一步第一步：在 runtime/ForwardHold 增设限距侦察步态，只指向真实硬掩体，进入普通冲刺范围后再 RUN；再接 TeamPhaseDirector 与 ShortRangeCombat 的无火力恢复分配，新增独立 R71 测试。外场和旧测试不改。风险：路径接受、实际交火与自然收局须主代理实机核验。可直接接手：是，证据和接口已定位。

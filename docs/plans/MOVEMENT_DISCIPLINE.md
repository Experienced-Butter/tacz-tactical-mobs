# 短枪独立接敌：移动与停射

基线 `4fe231e` 的 ADVANCE 在冲刺前要求 `!isSprinting()` 才考虑停车，持续冲刺会错过重新开放的窗口。反过来，一条被遮挡的报告线在停步后才被拒绝，可能按 `nextShot` 的两 tick 间隔重复打断起跑；场外移动还固定传了 `run=false`。

- 有效近距视线进入 ENGAGE；近距仍是 ADVANCE 时不能因同一条已被挡的线停车。远距要求新鲜目击、真实枪态、余弹预算、两个时钟到期和报告线预检；不再把当前冲刺当成不能停步的理由。
- 停步清除 TerrainWalker 路线和冲刺，导航结束才举枪。原火控仍验证姿态、友军、报告线和散布线，TaCZ 返回成功才记 FIRE。只有 SHOT/LAST_SHOT 留在原地；24 tick 方向射击间隔不妨碍下一 tick 重新请求 RUN。
- 拒绝后立即重寻 RUN，8 tick 内不重复打断起跑；未尝试时保留原路径时钟。不是给枪补弹或伪造射击冷却。场内外均请求 RUN；无安全路径则停。原有起跑转向时间仍在，不保证每 tick 都有冲刺标志。
- TEAM、空匣原地换弹和 ENGAGE 的原有火控不在此改动内。用已有的 MOVE_MODE、RUN_WINDUP、RUN_READY、SHORT_RANGE_STEP 与 FIRE(intent=DIRECTIONAL_FIRE, walking=false) 对账；纯离线测试只能验证决策和计时，不能证明真人画面、路径执行或 TaCZ 实射。

# P0 持续目标暂停交接（2026-12-31）

持续目标 `goal-44e97069-5f0f-446d-b92d-34c56b1dbac1` 已按用户“收尾，仍差较多就暂停”指令 **paused / disarmed**，进行2轮后停止开发。仓库干净，无 Minecraft Java 进程运行。**当前版本不是通过验收的成品。**

## 当前可靠构建状态

- 代码提交：`f57bb3d`（P0E 恢复机动）。
- 文档最终提交：`1070827`（P0E 自然长局失败证据）。
- 主代理最终离线：`test build --offline --console=plain` exit 0，**84套件/530项，0失败/错误/跳过**；最近一次完整构建结果见 `run/p0e.log`/测试XML。
- JAR：`build/libs/tacztactical-0.1.0-alpha.1.jar`，**634,862字节**，SHA-256 `1C77591CE3CB30CDE014904233A120AE498CD89C1D97840C9F0D55AA77C6D59F`。

## 已形成的能力与证据

1. 队长纯阶段规划、优势带、真实最低火力、换弹授权、RUN不射、CQB优先、共享掩体租约、团队探头/有限续压均有离线策略与回归测试；Astra 执行与主代理裁决见 `TEAM1..4`、`P0A..E` 文档。
2. P0D/P0E 证明“准备举枪→重新签发HOLD→精瞄实弹”可运行。P0D单场约698 tick：准备GRANT6、AIMED分配6、18发精瞄、38条DAMAGE事件、6阵亡。[live-p0e-recovery-818.log](live-p0e-recovery-818.log) 中两队均有精瞄：红MG7/红步枪7/红队长15，蓝MG15/蓝队长9；真实伤害/阵亡。
3. 无火力恢复机动已在实机发出2次（GRANT2），并因队友重新有射界以LANE_EXISTS让位；策略与占用回归在 `RecoveryManeuverPolicyTest`、`RecoveryManeuverOccupancyTest`。
4. 上躯干真实目击第二点、有界准备与HOLD逐人重评、单枪understudy/接班、低弹换弹预算、CQB队长统筹均已实现并离线测试；并未全都在实机触发。

## 为什么必须暂停：剩余差距

完整自然长局 [live-p0e-natural-3386.log](live-p0e-natural-3386.log) 运行170.5秒/约3386 tick仍未结束，手动停止：7v7全活、红147/168、蓝145.25/168，红53发3中、蓝24发3中、0阵亡。全场77发都发生在接敌后144–884 tick，随后约2500 tick无实弹：

- 准备GRANT6、HOLD_REVIEW408、25张正式计划；真实精瞄由红MG15、红步枪26、蓝MG15、蓝步枪15发出，证明机制本身可用但未能稳定延续。
- 之后 `NO_ACTIVE_FIRE`决策287、`TEAM_RECOVERY`1099。
- `TEAM_RECOVERY_MOVE_GRANT=0`，拒签366次全部 `LANE_EXISTS`：恢复机动把“静态几何线存在”误当“当前可执行有效火力”，与正式规划的无火力判定互相矛盾，双方既不正式开火也不敢谨慎换位。
- `TEAM_RECOVERY_MOVE_ARRIVED=0`、`TEAM_RELIEF_ARRIVED=0`、侧探 `OFFER_ACCEPTED=0`、实机CQB仍0；准备令多数快速转HOLD但整局稳定性不达标。
- BREACH/FEINT/ASSAULT_WALK因无可靠行为/压制效果/敌活跃枪数证据继续禁用；不要为让长局结束而解除真实LOS/最低火力/硬掩体约束。

## 下一轮建议起点（恢复目标后）

1. 先统一 `LANE_EXISTS` 与 `NO_ACTIVE_FIRE`：区分静态线/可恢复射手/当前可执行有效火力；无真实可执行火力时不得拒绝有硬掩体保护的恢复机动，有真实可恢复者则明确准备/接班责任。
2. 用现有 `P0Diagnostics` + `TEAM_RECOVERY_MOVE_DENY` 字段还原两队长局停止开火时的逐人枪态、余弹、姿态、换弹/低弹与射界；检查是否恢复机动起点的“前4格全遮蔽/SAFE”实际过严、无人被选中。
3. 跑完整自然对局直到结果；必须同时验证恢复机动抵达→重新采样→成为正式射手、备位/换弹接班、至少一次侧探或CQB。验收应记录弹丸命中/伤害事件/实际扣血口径，不只发弹。
4. 若继续修改，仍沿用Astra先说明判断/异议→主代理裁决→实现→主代理审核轮数diff与离线重跑→实机。P0A/P0D/P0E子代理末尾常因250K上下文错而中断汇报，但代码测试已落盘；后续让Astra少读整份大文件、早分批写交接，并以主代理独立复跑为准。

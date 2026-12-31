# P0 阶段A：只读拒因观测埋点

状态：实现完成，主代理离线 `gradlew.bat test build --offline --console=plain` 退出0，**79套件/508项，0失败/错误/跳过**。本轮不改变计划签发、射线判据、阶段、租约、开火、侧探或换弹权限，仅增加诊断值/日志。

## 改动

- 新增 `runtime/P0Diagnostics.java`：只读原因值、20tick变化节流、Pose/Readiness证据，不是授权谓词。
- `TeamPhaseDirector`：保留原 planner Status与本地拒因；新 `TEAM_DECISION_TRACE`（按decisionKey/tick/focus/captain/reason/evidence变化或20tick）、`TEAM_MEMBER_READINESS`（每成员当前实枪、姿态、直射/区域lane原因、age、line等）。原 `TEAM_PHASE`/`TEAM_RECOVERY` 等不变。
- `FireControl` / `CoverCoordinator`：只读采样辅助/诊断，不更新目击时间、不触发scan刷新、不改变实际发射或掩体分配。
- `TeamExposureDirector`：逐门 `TEAM_EXPOSURE_OFFER_ACCEPTED` / `TEAM_EXPOSURE_OFFER_REJECTED`，记录真实offer尝试和拒因；本轮不改变门槛。
- 新 `P0DiagnosticsTest` 7项：原因位、未知不为通过、变化/20tick节流、姿态稳定等。

## 说明

子代理完成代码和测试后在上下文限额处中断、未写原定交接文档；主代理独立核对diff、实际运行测试并补本文档。本轮是测量层，没有借口声称P0已修复。下一阶段必须先实机采集新埋点，确认每名成员失败主因是姿态/冷却、身体点与眼点差异、余弹、还是遮挡，再据实实施准备令与HOLD重评。

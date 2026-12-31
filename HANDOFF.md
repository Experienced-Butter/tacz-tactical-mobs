# Goal and acceptance criteria
P0Y：独立核对 P0X 实机 23 个空窗口与本计划真实支援、射线、脚格，区分局部墙体与远处遮挡；不放宽任何侧探条件。

# Completed changes
基线 e359322，未提交。TeamExposureDirector、ExposureWindowEvidence 在原 TEAM_EXPOSURE_WINDOW 加 coverKey、leftBlocker、rightBlocker；新增 ExposureWindowEvidenceTest、docs/astra/P0Y_WINDOW_BLOCKERS.md。前情见 docs/astra/P0X_EXPOSURE_WINDOWS.md。

# Checks and actual results

P0Y: gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain; exit 0; XML suites=103, tests=631, failures=0, errors=0, skipped=0, ExposureWindowEvidenceTest=5. JAR 701174 bytes; classes verified. git diff --check exit 0. No live P0Y run.

P0X 日志 7576 行到 +4175。173 枪均有匹配 TEAM_SHOT，红机枪换弹 5→75，末枪 +2069，手停无 RESULT。159 次复核 31 次支持，实际拒绝 47 次，23 次 NO_PEEK 均为红方同一脚格 (9,64,78)、面 -X、两组主点，左右两侧均 PRIMARY_BLOCKED；7 项 HOLD 的候选均 30 发，支援枪龄 2…6。旧日志不能确定首阻挡坐标，无签发执行样本。

# Remaining work and first action
主代理独立串行复验，按 coverKey/hide/face/primary 去重，核对 PRIMARY_BLOCKED 对应首个阻挡坐标、其余为 -；区分近墙与远处遮挡，再评估替代掩体选择。另看实际 ACCEPTED、本人实弹和末段静默。

# Constraints and lessons learned
沿用原空列表且启用追踪时的两侧站姿采样，不增加射线，不用诊断授权。未改原测试、配置、资源、存档、计划、CQB、保底及暴露规则。未启动游戏；禁止并发构建。

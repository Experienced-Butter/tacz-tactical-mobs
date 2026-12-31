# Goal and acceptance criteria
P0X：核对 P0W 专服的 40 次火力复核及未签发侧探的原因，增加只读无窗口证据，不降低最低火力或暴露安全门。

# Completed changes
基线 7384090，未提交。TeamExposureDirector 对空列表输出 TEAM_EXPOSURE_WINDOW；新增 ExposureWindowAudit、ExposureWindowAuditTest、docs/astra/P0X_EXPOSURE_WINDOWS.md。前情见 docs/astra/P0W_EXPOSURE_RECEIPTS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：54s exit 0；XML 102 套 626 项，含新增 5 项，失败、错误、跳过均 0。JAR 698402 字节。代码阶段 git diff --check exit 0。
P0W 原日志 6703 行至 +4150，开战 898061、接敌 +26。红队长 25 压制，蓝步枪手 6 压制、17 精瞄，余弹 5/7。8 项 HOLD 均完整复核，支持 8 次；每次 1 名 NO_PEEK、5 名 SKIPPED。无侧探签发及后续执行样本。另有蓝全队登记但缺查，等 2 tick 后正常开战。P0X 未启动游戏。

# Remaining work and first action
主代理独立串行复验，实机按队、plan、tick、成员关联 REVIEW → WINDOW → OFFER_REJECTED/NO_PEEK，检查 hideStatus、face、left/right、主威胁、样本来源，另跟踪实际 ACCEPTED → 执行 → 本人 FIRE。非空列表的失败仍读原窗口复核原因。

# Constraints and lessons learned
只在空列表且追踪开启时复采左右相邻站姿，最多两条额外主眼射线，PRIMARY_CLEAR 不是签发或开火许可。未改旧测试、配置、资源、存档、暴露、CQB、预算或回执。无新执行样本不代表 P0S 失效问题已解决。不得并发构建。

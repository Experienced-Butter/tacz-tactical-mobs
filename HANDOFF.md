# Goal and acceptance criteria
P0R：独立复盘 P0Q 首局自然超时，修复正式推进后旧恢复落点阻断再次搜索。只能转移既有成功回执，不更改安全或胜负规则，主代理另行专服验收。

# Completed changes
基线 784d954，未提交。TeamPhaseDirector 记正式起跑格，只有正式 MOVE 已启动、实测到达硬掩体且持有预留格才让 RecoveryManeuverPolicy.transferLanding 搬移同人同出发格的既有成功回执；原步数、失败链、退避、每轮检查上限和重新验路不变。新增 RecoveryLandingTransferTest。完整复盘见 docs/astra/P0R_REANALYSIS.md，前情 P0Q_REANALYSIS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：1m05s exit 0，XML 98 套 606 项（新增 5），失败/错误/跳过均 0。JAR 689022 字节，含策略和运行类。代码阶段 git diff --check exit 0，仅 LF/CRLF 提示。未启动游戏。
P0Q 17102 行，红 10 精瞄/8 压制，蓝 21/9，仅两人射击；25 DAMAGE 合 13 组，红杀 2 蓝杀 1。准备 6 全转 HOLD，恢复 18 签发 15 到达。红直出 +305→315 后中继 +331→343，+385 首枪。末枪 +1085，+12000 尚有红 6 蓝 5，时间裁决 RED_WIN，静默 10915 tick。蓝步枪手空枪无硬掩体拒换 546 次。蓝队长 +289 落 (−24,62,63)，+624…641 正式转至 (−21,62,62)，+796 回旧焦点仍需旧格。尾段 720 轮蓝 lostStart=1、slot 3 超时 34/32；红 1440 次绕行图无解。

# Remaining work and first action
主代理审核未跟踪测试与报告，独立串行构建、实机验证。按人核对 TEAM_RECOVERY_LANDING_TRANSFER 前后真实 MOVE_START 与占位、回旧焦点时 lostStart/候选、获签抵达与后续实弹，另追踪无路、空枪脱困和尾段静默。

# Constraints and lessons learned
旧 DENY 无逐人 lostStart，日志与旧回执不符高度吻合但不证明新路线存在。未改旧测试、配置、适配器、资源、存档、胜负或射击。不得追认到达失败，不得放宽 ETA、暴露、LOS、射程、硬掩体换弹、最低火力、RUN 禁射、准备或 CQB 优先。禁止并发构建，不能声称已解决静默。

# Goal and acceptance criteria
P0M：独立核对两份 P0L 专服事件，隔离零 tick 异常；可复现的占位候选不得消耗长途名额，拆清固定拒因与 ETA，不改变射击或机动安全门。实机验收由主代理负责。

# Completed changes
基线 65fcc11。TeamPhaseDirector、RecoverySearchWindow.Pool：队友同脚格先过滤，再为长途候选连续编号，保留真实复查。新增 RecoveryProbeAudit、RecoveryProbePoolTest 和 docs/astra/P0M_REANALYSIS.md。未提交。

# Checks and actual results
工程 wrapper 独占串行 test --tests '*Recovery*' --offline --console=plain（exit 0，18s，XML 13 套件 52 项）、test build --offline --console=plain（exit 0，14s，XML 93 套件 573 项，含新增 5 项），均 0 失败/错误/跳过。已检查 jar 内新增生产类。P0L 首局 23 行无交火即判负；重试 7236 行，红 0 枪，蓝仅 ac8260 M4A1 22 精瞄/8 压制，2 条伤害合 1 组，0 死亡；末枪后 3900 tick 无枪，双方 545 次拒绝、0 签发/抵达/结束、0 绕行。未运行 P0M 游戏。

# Remaining work and first action
主代理先审查 diff 与新增文件并串行复验。实机看 allyReject、fixedReasons、straightEtaReject、closestPathEta、spareBoundReject 与每 tick 开销，跟踪签发→抵达/结束→本人开火。另案检查冷启动 FIGHT 前后两队实体可见性与判定快照，勿将异常局计入战绩。详见 P0M_REANALYSIS.md。

# Constraints and lessons learned
不改旧测试、配置、适配器、资源、存档，不并发构建。红 19419 次 ETA 拒绝已含 267 次实路超时，蓝 1044 次 badFixed 不能反推为队友占位；本局无长途检查，不能声称已恢复交火。蓝空枪无掩体拒绝换弹 195 次，不能放宽射界、暴露、换弹、硬掩体、保底或 CQB。Node 用 $env:DSH_NODE_EXECUTABLE。

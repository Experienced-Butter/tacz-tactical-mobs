# Goal and acceptance criteria
P0P：独立重析 P0O 冷启动首局，在不放宽安全规则的前提下区分长静默中主绕行与备用绕行的最终拒绝原因。改后需主代理专服复验。

# Completed changes
基线 b66f14f，未提交。RecoveryProbeAudit、TeamPhaseDirector 对 MOVE_GRANT/DENY 增加 detourDetails，复用已有暴露累加，记录移动者 slot、来源、目的格、ETA/上限、首段及总暴露、复合拒绝原因。新增 RecoveryDetourAuditTest、docs/astra/P0P_REANALYSIS.md（含口径）；历史见 docs/astra/P0O_REANALYSIS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：56s exit 0；XML 96 套 593 项（新增 6），0 失败/错误/跳过。jar 685876 字节；代码阶段 git diff --check exit 0，仅 LF/CRLF 提示。未启动游戏。
P0O 冷启动日志 7832 行，−30 红缺 5 蓝缺 7，+0 齐员 OPEN 与 FIGHT，+28 CONTACT。红 63 精瞄/66 压制，蓝 20/130，共 279 FIRE 同人同 tick 全匹配 TEAM_SHOT；16 DAMAGE 合 9 组，蓝死 2 红死 0。6 次恢复签发 5 次抵达，红队长及步枪手抵达后确有开火。蓝末枪 +2155，+4009 快照已静默 1854 tick，末行 +4097 已静默 1942 tick，手停无 RESULT。红两支空枪无硬掩体，蓝两远枪各余 5 发且直射 BLOCK；无换弹。末枪后双方各 130 次 EXPOSURE_LIMIT，519 次绕行全 detourRejected、零 miss，旧日志不能区分实路超时或暴露。

# Remaining work and first action
主代理独立审核、串行构建，实机运行到自然结算或明确记录截断点。按队和移动者 slot 复核 detourDetails 条数与 detourRejected 一致，对照目标格、首段与总暴露、超时，确认是否有安全替代路线；继续验证换弹、接班、精瞄实伤、CQB。P0N 直接出发尚无实机采用证据。

# Constraints and lessons learned
未改旧测试、配置、适配器、资源、存档、胜负或行动门槛。此次只补诊断，不声称解决静默。不可因扣除首段后成本合格就跳过实际出发路径复核；不允许放宽 LOS、友军、射程、暴露、硬掩体、保底火力、RUN 禁射、CQB 优先。禁止并发构建；Node 脚本由标准输入传给 $env:DSH_NODE_EXECUTABLE。

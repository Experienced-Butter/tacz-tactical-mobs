# Goal and acceptance criteria
P0Q：独立重析 P0P 冷启动首局，修复恢复候选争抢共享预算导致的长期漏查；保持每轮总检查上限 3，所有成本与战斗授权不放宽。改后需主代理专服复验。

# Completed changes
基线 1b58eca，未提交。新增 RecoveryProbeBudget 与 RecoveryProbeBudgetTest；TeamPhaseDirector.tryRecovery 对无路线且有池没获检查的情况在下一轮预留一席，主游标按实际检查推进，换焦点重置，不保存路线。证据和边界见 docs/astra/P0Q_REANALYSIS.md；前情见 docs/astra/P0P_REANALYSIS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：58s exit 0，XML 97 套 601 项（新增 8），0 失败/错误/跳过。jar 688238 字节，含策略与调用类。代码阶段 git diff --check exit 0，仅 LF/CRLF 提示。未启动游戏。
P0P 7158 行，+0 齐员 OPEN/FIGHT，+31 CONTACT；红 58 精瞄/31 压制，蓝 30/5。124 FIRE 全匹配，28 DAMAGE 合 16 组，红杀 3 蓝杀 1。准备 5 转计划 2，恢复 9 签发 7 抵达，蓝 +225 唯一直出 +228 中止。蓝末枪 +2013，+4032 快照静默 2019 tick、+4115 末行静默 2102 tick，手停无 RESULT。全局绕行 789 次，GRAPH miss 579，PRIMARY 最终拒绝 210（139 仅超时、71 仅暴露）。红尾段 138 轮连续每轮有 1 个直出候选却零复核；按相同池大小且持续无解模拟，新策略复核 92 次，不代表抵达。蓝尾段没有直出候选，步枪手 25 发 ALLY/ALLY。

# Remaining work and first action
主代理独立审核（含未跟踪新文件）、串行构建、实机运行到自然结算或明确截断点。按队与同焦点连续拒绝链看 detourChecks + departureChecks ≤ 3、备用和直出池是否轮到、departureRecheck/Unsafe、抵达与随后实弹；另查蓝方持续友军挡线与尾段静默。

# Constraints and lessons learned
未改旧测试、配置、适配器、资源、存档、胜负、火力或行动门槛。仅修漏查，不能保证候选安全、实机采用或静默解除。流式主窗口在欠查池消失时可能暂时少用一席。不得扣除真实首段或放宽 ETA、LOS、友军、低弹压制、硬掩体、最低火力、准备或 CQB 优先。禁止并发构建。

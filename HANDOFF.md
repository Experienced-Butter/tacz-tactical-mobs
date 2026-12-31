# Goal and acceptance criteria
P0K：独立复核 P0J 两轮自然局，纠正长途搜索重复和低弹压制通道误阻恢复；不放宽射击和机动安全约束。主代理集成与实机验收。

# Completed changes
基线 00696d5，保留未提交 P0J（RecoveryDetourPolicy、对应测试、实现文档和两轮日志）。P0K 改 TeamPhaseDirector、RecoveryManeuverPolicy，新增 RecoverySearchWindow、RecoverySearchWindowTest 和 docs/astra/P0K_REANALYSIS.md。先过滤跨高终点，长途每人每轮仍限两项；恢复统一有效火力否决；拆分绕行 miss 及尾项统计。未提交。

# Checks and actual results
P0K 用工程 wrapper 执行 test build --offline --console=plain，exit 0，55s，91 套件 563 项（新增 5），0 失败/错误/跳过。git diff --check 无空白错误。两轮 P0J 469 次绕行检查全 miss，0 绕行获签；B 最后一枪 +558，首次绕行 +656。详见 P0K_REANALYSIS.md。未运行游戏。

# Remaining work and first action
主代理审查未跟踪文件并独占集成复验。实机检查 heightReject、extendedTailChecks、lowSuppressStarts、detourRegion/Graph/Recheck，联合 GRANT→ARRIVED/END→实际 FIRE、晚段静默与 tick 开销。优先固定配装和首个目标做对照。

# Constraints and lessons learned
不改旧测试、配置、适配器、资源或存档；不并发构建。无路、性能、方差与回归不能单凭两轮片段定因。B 蓝空枪无掩体不能换弹，B 红 5 发不能压制；不准盲目放开射程、暴露、换弹或安全门。日志统计请用本机 PowerShell，默认 PATH 未提供 Python/Node。

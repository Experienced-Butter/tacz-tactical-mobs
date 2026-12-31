# Goal and acceptance criteria
P0N：独立核对 P0M 自然局；验证偏心起步的完整寻掩体路径能在原 32 tick 及安全门内消除回折。主代理负责实机确认。

# Completed changes
基线 d71aaa4。TeamPhaseDirector、RecoveryDeparturePolicy：仅默认路径与补搜均无解时，从真实脚位检查相邻出发边，保留原版 Path 副本、所有后继节点、实际 ETA 与逐 tick 复核。新增 RecoveryDeparturePolicyTest、docs/astra/P0N_REANALYSIS.md。未提交。

# Checks and actual results
P0M 5868 行至 +3970，无结算。红 0 枪，蓝仅 522762 M4A1 23 精瞄/5 压制，13 DAMAGE 合 7 组，两人死亡。10 次签发、9 抵达、10 结束，均非射手；末枪后 3347 tick 无枪。恢复测试首跑 exit 1，14 套 57 项中新增非法坐标用例在 Point 构造即被拒，已将该拒绝显式断言并保留越格、错层与 NaN 长度断言。未启动游戏。

独占复验（工程 wrapper，-p tacz-tactical-mobs）：test --tests '*Recovery*' --offline --console=plain，exit 0，48s，XML 14 套 58 项；test build --offline --console=plain，exit 0，33s，XML 94 套 579 项（新增 6 项），均 0 失败、错误、跳过。产物 678310 字节。git diff --check 无格式错误，仅 LF/CRLF 提示。

# Remaining work and first action
主代理先审核 diff 和新增文件、串行复验。实机检查 departurePool/Checks/Recheck/Unsafe、directDeparture 绑定路径、签发→抵达/结束→本人开火和每 tick 开销。蓝方另查等高硬掩体供给。

# Constraints and lessons learned
不改旧测试、配置、适配器、资源、存档，不并发构建。红 225 次 2:SEEK_COVER:37:32 未记录节点，不能声称合成例就是原局；蓝 218 轮每轮 10 高差、1 队友脚格拒绝。不得放宽射界、暴露、换弹、硬掩体、保底或 CQB。Node 用 $env:DSH_NODE_EXECUTABLE。

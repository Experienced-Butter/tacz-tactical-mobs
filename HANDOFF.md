# Goal and acceptance criteria
P0O：阻止未就绪的竞技场在倒计时结束时被判团灭。完整编制按时开战，临时不可见有界等待，破损或超时无战果中止。重析 P0N 异常局及同服自然局。

# Completed changes
基线 3208f50。ArenaDirector 接入每局独立的 core/arena/ArenaOpeningGate，校验名单、存活归属和实体 ticking，实际开战才计时；最多等待 200 tick，失败只 stop。新增 ArenaOpeningGateTest、docs/astra/P0O_REANALYSIS.md；未提交。P0N 历史见 docs/astra/P0N_REANALYSIS.md。

# Checks and actual results
独占 gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain：50s exit 0；XML 95 套 587 项（新增 8），0 失败/错误/跳过。jar 683498 字节且含新类。代码阶段 git diff --check 仅 LF/CRLF 提示。未启动游戏。
P0L/P0N 首局各 14 装备、同站位，30 tick 后 FIGHT 与 7:0 RESULT 同 tick，旧 strength 会把全队查不到当 0，底层原因未证。P0N 有效局 4467 行至 +3963 未结算，红 20 精瞄/18 压制，蓝 22/10；18 DAMAGE、双方各死亡 1。末枪 +855；红队长 +857 死后无指挥，蓝 200 次暴露拒绝。8 签发 6 抵达，无本人后续射击。departurePool 仅一次为 1，无检查或采用。

# Remaining work and first action
主代理审核 diff 与新增文件并独立串行复验；专服冷启动首局、同服重试对比 ARENA_OPENING 的 DEPLOYED、WAITING、OPEN 或 INVALID_ROSTER/TIMED_OUT，按队 ID 查 Missing、Invalid、NotTicking、Enrolled、Active、AnchorTicking，核对清场、无误结算、真实战斗时钟。若持续 Missing 再查实体可见性与移除原因。

# Constraints and lessons learned
未改旧测试、配置、适配器、资源、存档、ArenaRules 或射界/暴露/换弹/硬掩体/保底/准备/CQB。检查仅在开战前，未处理战中卸载。中止不覆盖最近真实结果，按队 ID 辨别。纯 Java 不证明专服生命周期。禁止并发构建；Node 脚本由标准输入传给 $env:DSH_NODE_EXECUTABLE。

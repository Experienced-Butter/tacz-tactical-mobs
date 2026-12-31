# Goal and acceptance criteria
P0L：核对 P0K 专服全量事件，修复完整默认路因中途节点或实际 ETA 不合格就永不重搜的遗漏。现有可用路线优先，不放宽射击与机动安全门；实机验收由主代理负责。

# Completed changes
基线 ca45e98。修改 TeamPhaseDirector、RecoveryDetourPolicy；新增 RecoverySpareDetourTest 和 docs/astra/P0L_REANALYSIS.md。复用原版真实绕行，仅用每队每轮 3 次中的剩余名额，轮换检查通过八向 ETA 下界的途中/超时失败；拆分 badLeg、低弹未入围与补搜来源。未提交。

# Checks and actual results
工程 wrapper test build --offline --console=plain，exit 0，27s，XML 92 套件 568 项（新增 5），0 失败/错误/跳过。git diff --check 无空白错误。P0K 7002 行，红 11 精瞄/74 压制，蓝 66/9，8 笔伤害对应蓝方 4 组受击，红步枪手死亡。绕行 216 检查、214 graph miss、2 过成本、1 签发到达；末枪 +1020 后静默 2956 tick。P0L 未运行游戏。

# Remaining work and first action
主代理先审查 diff 和新增文件、独占复验；实机核 badFixed/badIncomplete/badInterior、sparePool、retryInterior/retryEta、fallback、lowSuppressUnsafe/lowSuppressIneligible，关联 GRANT→ARRIVED/END→本人 FIRE、静默与 tick 开销。详见 P0L_REANALYSIS.md。

# Constraints and lessons learned
不改旧测试、配置、适配器、资源或存档，不并发构建。红 424 次 pathEtaReject，蓝 585 次 badLeg，不证明有替代路。红 5 发仅压制线、蓝空枪无掩体都不能开火；不能放开射程、硬掩体、暴露、换弹或安全门。Node 可通过 $env:DSH_NODE_EXECUTABLE 运行。

# P0N：静默期只剩一条默认实路，先检查出发边

## P0N 验证记录

工程 wrapper `-p tacz-tactical-mobs` 串行独占运行。恢复首跑 exit 1，14 套 57 项中仅新增的非法坐标样本失败：Point 在构造时已拒绝 NaN，并非候选策略接收非法坐标。将此构造拒绝明确断言，另加移动中离开走廊的边界验证，未改旧测试。复跑 `test --tests '*Recovery*' --offline --console=plain` exit 0，48s，XML 14 套 58 项；`test build --offline --console=plain` exit 0，33s，XML 94 套 579 项。两次均 0 失败、错误、跳过，含新增 6 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 678310 字节。未启动游戏、未提交；纯 Java 不证明导航一定接受路径或恢复交火。

## P0M 实测（不是 P0N 实机结果）

基线 d71aaa4。按 `live-p0m-integrated-3875.log` 每行的 event 与键值聚合。L20 ARENA_FIGHT，tick 841527 为 +0。主代理的 +3875 状态快照（红 5 人 120/168，蓝 7 人 168/168，仍 fighting）对应日志截至 L5735；文件实际 5868 行，尾行 +3970。以下按完整文件计，**没有 ARENA_RESULT**。截至快照红/蓝 DENY 为 223/212；不要把停服前追加的 95 tick 算进快照。

- 红 f81ba6 零 FIRE。蓝 a6c6c5 唯一射手 522762（slot 0，M4A1）：L569…599，+325…333 压制 5 发；L651…1270，+347…623 精瞄 23 发。28 个 SUCCESS 逐个按 tick、member 对上 TEAM_SHOT（SUPPRESSIVE_BURST 5，AIMED_FIRE 15 SHOT + 8 LAST_SHOT），不重复计枪。末枪至快照 3252 tick、至末行 3347 tick 无枪。无换弹事件。
- 蓝源 `tacz.bullet` 对红 13 条 DAMAGE，按受害者与 tick 合为 7 组，与快照蓝 7 hits 一致，不能把同 tick 的拆分伤害当作独立命中。红 9d9c43 在 +455/477/511 受伤，L1046 +511 DEATH；39384f 在 +563/573/603/625 受伤，L1282 +625 DEATH。amount 总和 50.30，含致死溢出，实际损失 48 HP。
- +700 后每名幸存者 164 条 TEAM_MEMBER_READINESS，全部 ready=true。红 33f456（M4A1 30）、f0e038（M249 75），蓝 522762（M4A1 余 2）、c58e48（M249 75）均为直接 NOLOS、区域 BLOCK；其他红 3 蓝 5 两项均 OUTOFRANGE。这是采样对应焦点，不代表所有敌人或每一帧。蓝并非上局的空枪，不能归因于未换弹。TEAM_RECOVERY 红 707、蓝 665 全为 NO_ACTIVE_FIRE。

## 恢复签发、抵达与拒因

十次 GRANT 全是默认路径，window=false。按 member、时间关联，9 次 ARRIVED 同 tick 以 resample END，另 1 次直接 END。**无一签发者在文件中实际开火。**

- 红 6 签发 5 抵达。9d9c43 的 SEEK +160→169、RELAY +185→204、+220→233，末目标距离 28.07 仍大于射程 21。39384f 的 SEEK +322→332、RELAY +348→367（目标 38.95 在 42 内，并不代表有射界）、+398→400 busy_or_pinned 未到。二人随后均死亡，不能由时序断言死因是恢复移动。
- 蓝 4 签发 4 抵达：d7c5ee SEEK +161→168、d71fb2 SEEK +227→237、c58e48 FORWARD +653→672、141402 SEEK +688→699。此后无签发。
- 签发行按红/蓝分别汇总：checks 17/15，reachable 10/12，pathEtaReject 7/3，spareBoundReject 5/2，sparePool 2/1，retryEta 与 retryInterior 全 0。红 extendedChecks 6、detourChecks 3（GRAPH 2、detourRejected 1），蓝这两项均 0。蓝签发轮另有 heightReject 13、allyReject 1；红均 0。不能把同轮未选候选的探路算作签发者已走绕行。
- 红 229 DENY（L715…5847）：225 NO_SAFE_LEG、2 FILTERED_CANDIDATES、2 COMMAND_OR_DANGER。11981 候选次 = 219 rangeReject + 11537 straightEtaReject + 225 checks。225 次全部是 `closestPathEta=2:SEEK_COVER:37:32`，pathEtaReject 与 spareBoundReject 各 225，已计入 etaReject 11762。219 轮稳定为 5 个暴露起点、53 候选、仅 1 实路超时。不是全部成员都差 5 tick。
- 蓝 219 DENY（L1085…5867）：1 GUN_OR_PEEK_BUSY、218 FILTERED_CANDIDATES。后者每轮 protected/exposed/unsafe=2/4/1、入围 5，46 候选次 = 2 same + 4 rangeReject + 1 noProgress + 28 straightEtaReject + 10 heightReject + 1 allyReject。合计 10028 候选次，2180 高差、218 队友脚格拒绝，0 checks。不能放开等高约束或允许穿队友。
- 都没有 badFixed（fixedReasons 全 `-`）、badIncomplete、badInterior。448 条 DENY 逐行候选、ETA 与 checks 对账无差异，均无 sparePool、detourChecks、extendedChecks、reachable、低弹压制起点。晚期不是图搜索打满或轮换饿死。没有坐标/逐节点轨迹，**不能证明 225 次都是同一终点，也不能证明某一条经优化可签发**。

## 已复现的代码缺口与修复范围

原 `checkedLeg` 从实际坐标开始，逐个累加未走节点中心的距离；若索引 0 是本站脚格，先走回格心。`worthRetrying` 的中心起步八向下界对原有补搜正确，但不能排除从实际位置直达相邻第 1 节点。合成例：脚格 (-3,64,0)，实位 (-2.08,64,0.90)，沿 +X 三步到 (0,64,0)。经起格中心长度 0.58+3=3.58，ETA=11+ceil(3.58/0.14)=37；保留全部后续节点，仅改变首段，长度 hypot(0.58,0.40)+2，ETA=31。**这是可复现机制，不是从日志反推的地图。**

P0N 仅在 EXPOSED→SEEK_COVER 的完整默认实路因 ETA 失败、原补搜下界也拒绝时提名。要求零进度、精确同层、节点 0 就是所在格、节点 1 是八邻格，余段照计。原方案（含原绕行）未选中时才轮换复核，`detourChecks + departureChecks <= 3`，不新增 PathFinder。复制实际 Path 并只前移副本游标一格，重新通过 `checkedLeg` 端点、路径、威胁、预约和 32 tick 上限；验证首边扫掠碰撞、足格可走、危险、预约、斜走双侧格。首边实际暴露 ≤1，后续严格 0，未知即拒。复用既有签发、逐 tick 暴露/ETA 和路径对象绑定；首边执行中离开已检查格也拒绝。未改硬掩体、火力、换弹、CQB、LOS 或射程。

`departurePool` 是 `spareBoundReject` 的子集，不能另加到候选数；`departureChecks` 为实际复核数，`departureRecheck` 为路径/ETA 复核失败，`departureUnsafe` 包括走廊、碰撞、危险、采样和暴露。签发 `directDeparture=true` 时为绑定路径（`detour=true fallback=ETA`），不是额外一次图搜索。`checks/reachable/closestPathEta` 仍描述默认路径，故签发时默认 reachable 可能为 0。主代理按同人同 start 追踪签发→抵达/终止→真实 FIRE，关注导航拒收、后续暴露和耗时。若池一直为零，先采实际起点偏移与前两节点；若仅蓝方不动，另查同层安全掩体供给。不要把单元测试当作实机成效。

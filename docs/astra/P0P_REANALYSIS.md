# P0P：冷启动首局开战正常，交火后双方都找不到合格的恢复路线

基线 `b66f14f`，主代理采集的 `live-p0o-coldstart-4009.log`，3,254,594 字节，7,832 行。按 event 精确分组，时间为 `tick − 850672`，红 eda0b4，蓝 93e90e。以下是 P0O 版本的实机证据，不是本次改动后的实机测试。

## 时钟与交战

L20 −30 DEPLOYED 双方各登记 7 人，红缺 5、蓝缺 7；L21 计划开战时 OPEN，均已齐员、Active、Invalid/Missing/NotTicking 全 0，两锚点 ticking。L22 唯一 FIGHT，开距 48.55，maxTicks=12000，无 WAITING 或同 tick RESULT。红 +27 首次 SIGHT，L65 +28 ARENA_CONTACT 仅红目击，蓝 +35 SIGHT。首枪蓝 +173、红 +175（接触后 145、147 tick），末枪红 +1794、蓝 +2155（接触后 1766、2127 tick）。

主代理 +4009 状态对应至 L7707，红 7 人 138.38/168、蓝 5 人 120/168，仍 fighting，已静默 **1854 tick**。L7708–7832 又记录 88 tick，至 +4097 共静默 **1942 tick**，仍有决策和恢复探测，无新枪、伤亡、换弹或 ARENA_RESULT。这是人工停止前的长静默，不是自然终局，也不能由此断言永久死锁。

按 `(squad,member,tick)` 逐一配对，279 条 FIRE 全 SUCCESS，279 个不同键与 279 条 TEAM_SHOT 对齐。83 条 `suppress=false` 对应 AIMED_FIRE，196 条 `suppress=true` 对应 SUPPRESSIVE_BURST，均 movement=WALK。精瞄不能靠 FIRE.intent 是否存在判断。267 条 NEAR_MISS_PRESSURE（红受 144、蓝受 123）不是命中数，也不保证每发压制有效。

|队、成员 (slot)|枪|精瞄 / 压制|首…末枪|末枪坐标 x,y,z|
|---|---|---:|---|---|
|红 6d285c (6)|M249|51 / 24|175…1202|13.46,64,87.11|
|红 d9f653 (2) 队长|M4A1|12 / 18|1256…1794|3.22,64,79.46|
|红 33c5d2 (0)|M4A1|0 / 24|1537…1644|1.45,64,76.75|
|蓝 74513a (0)|M4A1|20 / 10|173…561|−19.99,63,63.64|
|蓝 91d1b6 (3)|M4A1|0 / 25|1381…1494|−23.14,62,66.47|
|蓝 6438d7 (5)|M249|0 / 70|1682…2001|−20.37,62,62.92|
|蓝 b591ea (2) 队长|M4A1|0 / 25|2037…2155|−23.49,62,61.79|

红 63/66 共 129，蓝 20/130 共 150；其余各员 0。按每 500 tick 分桶从 +0 起红 24/39/37/29/0，蓝 27/3/25/69/26，之后全 0。蓝 +561 后只有压制，双方 +1794 后都无精瞄，但最后伤害在 +1842；不能把枪数当精瞄持续或伤害转化。

16 条 DAMAGE 均为敌方 `tacz.bullet`，按受害者同 tick 合并为 9 组。红源 10 条：蓝 74513a +250/1286/1321，L2962 +1321 死；91d1b6 +1550/1603/1645，L3761 +1645 死。蓝源 6 条：红 6d285c +358 剩 15 HP，d9f653 +1490 剩 13.70、L4292–4293 +1842 剩 3.38 HP。死亡 2:0（红方击杀:蓝方击杀），生者血量与快照相合。分组数红 6 蓝 3 与状态 hits 一致，但分段、溢伤、confirmedHits 和具体弹丸不同；伤害事件只有来源队，不能仅凭时间把击杀归到某射手或某一发。

## 计划、准备、射手接续

- TEAM_PHASE 红 37（LIMITED_ADVANCE 7、HOLD_FIRE 30），蓝 22（2、20），均有同量 END；TEAM_MOVE_START 红 5 蓝 2，不将计划数作为启动数。红末计划 +1795 gun_or_health，蓝末计划 +2156 suppression_reserve。TEAM_HOLD_REVIEW 红 674（无合格线 629、枪/健康 30、姿态/转移 8、未稳/冷却 7），蓝 390（无合格线 371、未稳/冷却 17、姿态/转移 2）。暴露提案拒绝红 12 蓝 36，双方合计 NO_PEEK 24、PINNED 6、NOT_SINGLE_STEP 18。PEEK_START 和 PEEK_CANCEL 各 5，取消全为 team_phase；未见 CQB 实弹证据。
- 按 PREPARE_GRANT 的 members（不是事件头队长）、start 匹配 END，再按同队同 tick 新计划和 plan ID 匹配个人 TEAM_SHOT。蓝 74513a +247→250 pressure、+368→376 deadline_roster_or_focus 未转计划；+309→314 hold_ready 后本计划 3 枪、首枪 +350 精瞄，+358 有红方受伤，不能逐弹归因。另四次 hold_ready 均在 END 当 tick 先打压制：红 d9f653 +1421→1424、33c5d2 +1631→1632；蓝 91d1b6 +1479→1482、6438d7 +1927→1928。故 7 次准备中 5 次转计划，不是 5 次精瞄。
- 蓝 L3412/4644/4984 +1495/2002/2156 以 suppression_reserve 结束计划，确有后续换射手（91d1b6 → 6438d7 → b591ea），但不等于有换弹授权或受掩护换弹。两个活着的远枪都只剩 5 发，低于压制 6 发最低线，且直射 BLOCK。`FireControl.service` 对非空枪还要求 safeWindow 且余弹不足三分之一，`TeamPhaseDirector.reloadAllowed` 在正常计划要求 RELOAD 职责、保底火力、硬掩体、无人同时换弹；局部恢复只可为空枪且无职责。未见 GRANT 或 RELOAD_START，不能断言每个未换弹者都调用了 authorizeReload 或适配器失败。
- TEAM_RELOAD_DENY 全为 `NO_HARD_COVER empty=true recovery=true`，红 6d285c 120、d9f653 115，蓝 74513a 37（+588…1308，随后死亡）；此类日志按 20 tick 抽样，不是实际尝试总数。无凭据支持放宽掩体、压制储备或保底规则。

## 恢复动作与抵达后火力

TEAM_RECOVERY 红 476 蓝 589 均 NO_ACTIVE_FIRE；只把 MOVE_GRANT 当移动签发，按队、member、start 匹配。红签发/抵达/结束 5/4/5、蓝 1/1/1。5 个抵达均同 tick resample END，下一 tick 已见该员就绪采样，不能说全队等了 15 tick 才重采样。

|队员、目的|签发→结束|抵达距离 / 射程|下一采样及后续本人实弹|
|---|---|---|---|
|蓝 8cdd73 SEEK_COVER|568→578|44.57 / 12|超距，无枪|
|红 d9f653 FORWARD|1209→1225|30.23 / 42|NOLOS/BLOCK；+1256 在 (7.55,64,75.06) 精瞄，此后共 30 枪（含首枪）|
|红 d87176 SEEK_COVER|1295→1303|37.16 / 21|超距，无枪|
|红 33c5d2 FORWARD|1437→1466|32.19 / 42|NOLOS/BLOCK；先再次签发，接力前 0 枪|
|红 33c5d2 RELAY|1482→1507|26.41 / 42|NOLOS/BLOCK；+1537 在 (1.45,64,76.74) 开始压制，共 24 枪，不重复归到前一段|
|红 5dbefb SEEK_COVER|1767→1770|未抵达 / 12|stationary_lane_restored，+1771 本人仍超距，无枪|

红队长一段 window=true，余下 false；所有签发 detour=false、directDeparture=false。红/蓝签发轮 checks 14/2、reachable 10/1、allyReject 0/5，红有 1 次绕行拒绝。全部 356 个签发或拒绝事件的 departurePool、departureChecks、departureRecheck、departureUnsafe 均 0。证明了两名抵达者后来能开火，不证明恢复是唯一原因，也没有实测 P0N 偏心出发或绕行成功。

## +2155 后的阻断证据和下一步

红蓝各 389 条 TEAM_RECOVERY。红 97 次决策均焦点 477953、7 linked/5 ready/0 active；蓝 98 次均焦点 d9f653、5 linked/0 active，97 次 5 ready，首次队长 NEXT_SHOT 时 4 ready。两队仍有指挥。就绪是枪和人员状态，不保证可对当前焦点开枪；采样也不等于全场所有目标的视线。

- 红 97 组：队长 0 发、fit=false，唯一 PASS/PASS；机枪 0 发 NOLOS/BLOCK；33c5d2 余 6 发 NOLOS/BLOCK。d87176、f7c7a8 各 17，5dbefb 6，54578f 30，均双超距。全队无硬掩体。空枪两人各 97 条换弹拒绝。COVER_UNAVAILABLE/UNREACHABLE 62 条。
- 蓝 98 组：b591ea、6438d7 各 5 发 LOW_SUPPRESS_AMMO，BLOCK/PASS，无硬掩体；477953、a8b881 各 30，8cdd73 6，均双超距，仅 8cdd73 有硬掩体。COVER_UNAVAILABLE/UNREACHABLE 58 条。末枪位置仅是历史采样，不能当 +4097 的坐标。
- 整局 MOVE_DENY 红 155（154 EXPOSURE_LIMIT、1 GUN_OR_PEEK_BUSY），蓝 195（130 EXPOSURE_LIMIT、59 FILTERED_CANDIDATES、3 NO_ELIGIBLE_MOVER、3 GUN_OR_PEEK_BUSY）。末枪后至快照各 124 次、至末行各 130 次，全 EXPOSURE_LIMIT；红 L4994…7827 +2161…4096，蓝 L5002…7831 +2162…4097。事件头是队长，不能当被拒的移动者。
- 红末段 129 轮各 61 候选次：射程类 1、直线 ETA 58、默认实路 ETA 1、可达但 SEEK 暴露 1。另 1 轮 28 次中直线 ETA 27、SEEK 暴露 1。共 259 次绕行全拒，含 129 次备用 ETA 复查；末轮 `closestPathEta=5:SEEK_COVER:36:32` 是默认路径、不是绕行实测。蓝 130 轮各 48 候选次：同格 2、射程类 3、无进展 1、直线 ETA 36、高差 2、队友脚格 2，余 2 均可达但 SEEK 暴露；每轮 lowSuppressStarts=2，只证明低弹者可入候选，不证明哪两条路属于谁。260 次绕行全拒。
- 两边合计 **519 次**末段绕行均 `detourRejected`，没有 REGION/GRAPH/RECHECK miss。过滤图只限制各边；运行时还要计入真实站位到首节点的偏移和整路耗时。旧拒绝计数混合总暴露、不可测或过近、ETA 与其余规则；相同聚合不能证明相同路径，不能据此改门槛。优先补充有界、可关联到 slot 和目标格的绕行拒绝诊断，区分主探测与备用路径，再实机决定是否存在安全替代路线。

## 本次落地与复验口径

`RecoveryProbeAudit` 与 `TeamPhaseDirector` 在现有 MOVE_GRANT / MOVE_DENY 增加 `detourDetails`，只在既有 `accepts` 拒绝时记录。每轮 `-` 表示无记录，其他按 `|` 拆分，最多与 SEARCHES 相同的 3 条，正常条数应等于 `detourRejected`，不含 detourMiss 或 departureUnsafe。条目为 `移动者slot:来源:起点类型:目的:目标格x,y,z:实际ETA/上限:到第0节点暴露:总暴露:原因`。PRIMARY 是默认路径成本不合格后的主绕行，ETA / INTERIOR 是默认路径相应失败后的备用绕行；来源不等于本次失败原因。测量值保留双精度，`-` 表示未测或不可用。原因 EXPOSURE、UNKNOWN_OR_NEAR 可与 +ETA 同时出现，另有单独 ETA 和 OTHER_RULE。UNKNOWN_OR_NEAR 不是已测得的暴露。与同队 LOADOUT_HANDLING.slot 对照，不能用 DENY 事件头代替移动者。相同 slot 和目标格仍不证明中途节点相同。

沿用旧逐段累加次序与非有限早停，不新增射线、寻路或授权。下一局优先比较 SEEK 的总暴露与到第 0 节点的暴露，核对是否同时超时；即使差值在预算内也不能当作直接出发路线安全，真实路径仍须重验。继续观察自然 RESULT、各员精瞄/压制与伤亡、实弹后接班及真实换弹。

本次独占 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`，56s、exit 0，XML 96 套 593 项，失败/错误/跳过均 0；含 RecoveryDetourAuditTest 6 项。jar 685876 字节。代码阶段 `git diff --check` exit 0，仅 LF/CRLF 提示。纯 Java 测的是成本分类与格式边界，不替代运行时路径采样或改后实机；本次未启动游戏。

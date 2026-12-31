# P0X：有固定火力支持，为什么没有侧探签发？

P0X 验证：独占 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`，54s exit 0，XML 102 套 626 项，失败/错误/跳过均 0。新增 5 项纯 Java 测试覆盖两侧方向与负坐标、隐蔽状态、站姿脚格/头格和射线。JAR 698402 字节。未启动游戏或提交，需主代理在实机核对新事件。容量 30 的 30 tick 支援预算为 HOLD 压制 14 发、精瞄 21 发。

基线 `7384090`，证据是 P0W 版本的 `live-p0w-exposure-receipts-4043.log`，不是 P0S，也不是 P0X 实机。按队、plan、tick 对齐复核和候选，按成员与 tick 对齐实弹；下文 +t 从 FIGHT 898061 起，非 CONTACT 898087（+26）。主代理 +4043 快照对应截至 L6541；完整 6703 行到 +4150，无 RESULT。另见 L20–22：蓝 7 人登记、Active=true，部署及计划开战时 Missing=7、AnchorTicking=false，等待 2 tick 后 Missing=0、AnchorTicking=true 才 OPEN。实证本局发生过短暂查不到全队；不反推其它旧局必然同因。

## 射击与伤亡

红 95df7e 仅队长 dbb917（slot 2、M4A1）+199…296 压制 25，精瞄 0，末次 +4143 余 5/30。蓝 f1add6 仅 65fe7e（slot 0、M4A1）+384…738 压制 6、精瞄 17，末次 +4145 余 7/30。48 条 FIRE SUCCESS 按人、tick 和压制标志逐一对应 TEAM_SHOT（含 LAST_SHOT，不重复计枪），均 sortie=false；无换弹。+738 后至快照 3305 tick、至末行 3412 tick 无新枪。蓝源对红 7bd7d9 的 DAMAGE 六条：+542、554 各 7.20+1.80，+740 为 4.80+1.20，最后同 tick DEATH。三组与摘要红/蓝 hits=0/3 相符，不从伤害行倒推精确 confirmedHits。快照红 6 人 144、蓝 7 人 168，手动停止，不是自然胜负。

## 所有复核点

双方各一项 LIMITED_ADVANCE（NOT_HOLD）；另 8 项 HOLD_FIRE 的初始 offers=0、offerGate=WAIT_RECEIPT 只是发令状态。每项 48 tick、保底 1，实测各有五次 REVIEW，无漏查或重复。下表按 4/8/12/16/18 顺序列出支持结果；枪龄只采用本计划已完成 tick 的 TEAM_SHOT，不拿同 tick 之后的枪支持先前复核。余弹为计划初始就绪采样扣除复核之前成功开火的推算，不是逐 tick 枪状态快照。

|队、计划|本计划开火年龄|支持|复核前余弹|
|---|---|---|---|
|红 898284|0,4,8,12,16,20,24,28,32,40,44|是是是是是|20,19,18,17,16|
|红 898333|0,6,12,18,24|否否否否否|9,8,8,7,7|
|蓝 898505|11,13,47|否否是是是|24,24,23,22,22|
|蓝 898572|29,35,41|否否否否否|21,21,21,21,21|
|蓝 898631|38,42|否否否否否|18,18,18,18,18|
|蓝 898680|13,17,31|否否否否否|16,16,16,15,14|
|蓝 898729|13,15,29|否否否否否|13,13,13,11,11|
|蓝 898778|13,15,21|否否否否否|10,10,10,8,8|

支持 8/40，按年龄分别 1/1/2/2/2。红首计划五次的前枪龄 4/4/4/4/2，蓝首 HOLD 后三次 1/3/5。32 次否中 21 次根本没有本计划已完成的枪，另 11 次虽有近期枪（红第二项 5 次、蓝末三项各 2 次）但推算余弹已不足原 30 tick 支援预算：`supportBudget(30,15)` 用于 HOLD 压制、`supportBudget(30,30)` 用于精瞄。仅为独立必要条件分析，`supported=false` 不能还原短路检查顺序或排除其他实时拒因。`recordShot` 只有真实已发、固定、非 extra 才写入；`covered` 仍检查活跃、静止、武器、姿态、射线和预算，再逐人要求本命令 1…7 tick 回执。两次 age=18 确实有支持。未发现本局时序接线的必然死锁。

## 支持之后的拒因

每个有支持的 tick 实际都有 1 次 OFFER_REJECTED 与 5 次 SKIPPED。红 7bd7d9 五次（L572/585/594/612/630）与蓝 12e9b7 三次（L1069/1097/1104）全部 `offered=true reasons=NO_PEEK`。样本年龄分别 4/2/1/4/1 与 1/1/1。旧 ownAge 是选中样本的年龄，可能来自队友，不能当作本人目击。其他 40 次跳过：32 仅 NO_HARD_COVER、5 同时 NO_HARD_COVER 和 BURST_LIMIT、3 仅 BURST_LIMIT。不能将跳过与已尝试的拒绝合并为 48 次实际 offer。

红 7bd7d9 前一项移动到达但未标注 reliefWindow。蓝 L925 的 c43318 确有一次 reliefWindow=true，L928 开始移动，L960 计划 898445 已因 no_command_or_observation 结束，无 TEAM_RELIEF_ARRIVED；其后优先排序不以抵达为必要条件。蓝队长先前普通 PEEK 记录的是两格出口，已归位并在 898505 因 team_phase 取消；不是本计划一步站姿侧探。没有任何 OFFER_ACCEPTED，因此没有执行中的 FLOOR、EARLY 或侧探者 FIRE 样本，不能断言 P0S 的撤回问题已经解决。

## P0X：只补无窗口的证据

旧 NO_PEEK 是尝试后 `failed.isEmpty()` 的兜底，常规路径符合 `CoverTactics.peeks(..., false)` 未返回候选。旧日志不能区分具体侧格、地形、主威胁遮挡或未知暴露，也未记录原始候选数。现在仅在真实列表为空且 trace 开启时追加 `TEAM_EXPOSURE_WINDOW`，保留 NO_PEEK；非空却无具体拒因单列 WINDOW_RECHECK。记录 hide、face、hideStatus、主威胁及数量、样本来源和年龄，按相同 face 方位只读检查左右相邻站姿，最多额外两条主威胁眼射线，不重跑全套搜索。

HIDE_NOT_SAFE 表示隐蔽格评估并非 SAFE；UNKNOWN_CELL、SOLID_CELL、NOT_WALKABLE 区分侧格原因；PRIMARY_BLOCKED/UNKNOWN/CLEAR 只说到第一威胁的眼射线，CLEAR 仍不保证其他威胁、躯干采样或实际枪口通过。此复采样不参与决策。不改资格、掩体、射程、LOS、暴露、预约、计划寿命、最低火力、实弹凭证、换弹或 CQB；不据此放行两格侧探。

# P0Q：主绕行耗尽预算，红方有候选却连续 138 轮没有复核直接出发

基线 `1b58eca`。只分析主代理采集的 P0P 首局 `live-p0p-detour-details-4032.log`（3,090,294 字节、7,158 行）；不是 P0Q 改后实机。时间均为 tick − 855150。红 e396d2，蓝 36dc63。按 event 精确解析，枪次按队、member、tick 连接，移动按队、member、start 连接；不能用 DENY 头部队长替代 detourDetails 的移动者。

## 开局、实弹与伤亡（确定）

唯一开战。L20 −30 DEPLOYED 各登记 7，红缺 2 蓝缺 7，蓝锚点尚未 ticking；L21 +0 OPEN 双方已齐、Active 与锚点 ticking，Invalid/NotTicking 为零；L22 同 tick FIGHT，开距 48.55。两边 +30 SIGHT，L67 +31 CONTACT 双方目击。+4032 状态（日志至 L7050）仍 fighting，红 6 人 120/168，蓝 4 人 96/168，距蓝末枪已 2019 tick；日志继续到 +4115，静默 **2102 tick**，无 RESULT。人工截断，不能断言永久死锁或胜负。

|队员（slot）|武器|精瞄 / 压制|首…末枪|末枪位置 x,y,z|
|---|---|---:|---|---|
|红 d2a0b9 (6)|M249|51 / 23|163…1946|7.44,64,81.44|
|红 b01b47 (0)|M4A1|4 / 8|200…483|10.12,64,84.15|
|红 fa82c1 (2)|M4A1|3 / 0|1378…1386|5.70,64,79.50|
|蓝 94e88e (0)|M4A1|30 / 0|417…998|−20.01,63,63.46|
|蓝 023ded (6)|M4A1|0 / 5|2005…2013|−23.53,62,62.02|

余 9 人无枪。红 58/31，蓝 30/5；124 个不同 FIRE 键全部 SUCCESS、WALK，逐条恰好配到同键 TEAM_SHOT，suppress=false 对 AIMED_FIRE，true 对 SUPPRESSIVE_BURST。166 个 NEAR_MISS_PRESSURE（红受 74 蓝受 92）不是命中。末枪位置不是终场位置。

28 条 DAMAGE 全为敌方 tacz.bullet，按受害人同 tick 合并为 16 组，对应快照 hits 红 10 蓝 6。红源 17 条：蓝 94e88e +650/796/1220/1251（L2789 死），9cb7d9 +1379/1381/1387（L3015 死），7f24e8 +1628/1871/1947（L4269 死）。蓝源 11 条：红 b01b47 +429/507/561（L1215 死），d2a0b9 +621/939 剩 9 HP，baaa6c +723 剩 15 HP。红杀 3 蓝杀 1；余血与快照相合。不能把分段伤害或来源队当作逐弹、逐射手归因。

## 计划、接班与恢复（确定）

- 正式计划红 39（HOLD_FIRE 31、LIMITED_ADVANCE 8），蓝 12（11、1），各有对应数量的 END；MOVE_START 红 6 蓝 1。红末计划 +1947 search_react_or_withdraw，蓝 +2014 lane_lost。HOLD_REVIEW 红 592（585 无线、姿态或转移 3、枪或健康 3、未稳或冷却 1），蓝 258 全无线。提案拒绝 NO_PEEK 红 3 蓝 6，另红 OFF_CENTER 5、PINNED 2、NOT_SINGLE_STEP 1。PEEK_START 15、EXPOSE 1、CYCLE_DONE 13、CANCEL 6；不能据此断言 CQB 实弹。
- 准备按 members 而非事件头、同队 start 配 END，再按 END 同 tick 新计划的 plan 配该成员实弹。5 次中 2 次 hold_ready 转 HOLD：红 b01b47 +179→182，+200 首枪精瞄、本计划 3 枪；蓝 94e88e +456→461，+475 首枪精瞄、本计划 3 枪。未转：红同人 +229→232 gun_pose_or_lane_lost；蓝同人 +515→523 deadline_roster_or_focus、+960→961 pressure。
- +1382 红机枪 24/75 有一次 TEAM_RELIEF_ROTATE，另有 1 次 HOLD_REISSUE，不代表换弹。13 次 TEAM_RELOAD_DENY 全为蓝 94e88e +1010…1250、每 20 tick 记录一次，empty=true recovery=true NO_HARD_COVER，随后死亡。没有换弹授权或开始；后段双方活人均非空枪。蓝末枪由另一人接续，距上名射手末枪 1007 tick。
- TEAM_RECOVERY 红 443 蓝 622 全 NO_ACTIVE_FIRE。MOVE_DENY 红 144（EXPOSURE_LIMIT 138、GUN_OR_PEEK_BUSY 6），蓝 205（157、34、另 FILTERED_CANDIDATES 14）。红 GRANT/ARRIVED/END 5/4/5，蓝 4/3/4。全部 window=false，抵达 7 次同 tick resample 结束，下一 tick 均有本人就绪样本。下表为签发时预计剩距/射程，不是已实测抵达距离。

|队员|目的、签发→结束|剩距/射程|抵达及后续本人实弹|
|---|---|---|---|
|蓝 7f24e8|SEEK 162→169|42.21/12|抵达，无枪|
|蓝 023ded|SEEK 185→194|43.83/42|抵达，+2005 才有压制，不能归功于这一步|
|蓝 9cb7d9|SEEK 225→228|38.33/21|唯一 detour=true 且 directDeparture=true，ETA 31，暴露 0.77，path_exposure_or_unknown 中止，未抵达|
|红 b01b47|SEEK 237→240|35.96/42|抵达，下一样本 area=BLOCK；+404 起另有 9 枪，首枪压制|
|蓝 9cb7d9|SEEK 312→321|38.18/21|抵达，无枪|
|红 31be2f|SEEK 1312→1319|34.30/21|no_command_or_observation 中止，无枪|
|红 7d4330|SEEK 1965→1972；RELAY 1988→2014、2030→2044|40.52、36.41、33.46 / 12|三段均抵达，仍超距，无枪|

## 末枪之后与逐格绕行（确定）

+2013 后红/蓝 418/421 次恢复，107/106 组决策均 NO_ACTIVE_FIRE、activeFireCount=0；红焦点蓝 79c4d7，6 linked，105 组 6 ready、2 组 5；蓝焦点红 2d7647，4 linked，105 组 4 ready、1 组 3。所有就绪样本 fit=true。红 31be2f 与 2d7647 各余 17、baaa6c 余 30、7d4330 余 6，均直射/区域双超距，仅 7d4330 有硬掩体；fa82c1 余 27、d2a0b9 仅余 1，均 NOLOS/BLOCK。蓝 e5b997 余 30、79c4d7 余 75 均 NOLOS/BLOCK，b2999d 余 30 双超距，023ded 余 25 仍 ALLY/ALLY，均无硬掩体。仅限当时焦点，不能推及所有敌人。COVER_UNAVAILABLE 红 135 蓝 64。

合计 358 条 MOVE_GRANT/DENY，按 `|` 拆 detourDetails（`-` 计 0），每行条数等于 detourRejected，零错配。全局 detourChecks **789**，其中 GRAPH miss 579、REGION/RECHECK 0、最终成本拒绝 210。全部明细为 PRIMARY、EXPOSED、SEEK_COVER；没有 ETA/INTERIOR 备用绕行实查、UNKNOWN_OR_NEAR、复合失败或 OTHER_RULE。直接出发检查不计入 detourChecks。相同成本和端点不能证明中间节点完全相同。

|移动者与格|ETA/限|到节点 0 暴露 / 总暴露（约）|原因|全局 / +2013 后|
|---|---|---|---|---:|
|红 slot 1，7,64,75|20/32|0.202449 / 1.202449|仅 EXPOSURE|1 / 0|
|红 slot 4，12,64,78|35/32|0.318274 / 0.984941|仅 ETA|139 / 138|
|蓝 slot 6，−24,62,63|28/32|0.290233 / 1.290233|仅 EXPOSURE|70 / 70|

早段红两条均在 L4328 的其他成员签发事件中；蓝早段 23 次全 GRAPH。末枪后至快照红 132 次 DENY、蓝 135 次；至末行红 138、蓝 140，全 EXPOSURE_LIMIT。蓝每轮 36 候选，5 次实路检查全可达但暴露，交替 3 个 GRAPH 与 1 个 GRAPH + 1 个暴露拒绝，各 70 轮。红每轮 73 候选，直线 ETA 拒 56，实路 4 次中 1 次 ETA、3 次可达但暴露，随后 3 次主绕行中 2 个 GRAPH、1 个 ETA 拒绝；全部 **138 轮 departurePool=1、departureChecks=0、sparePool=0**。蓝末段 departurePool 一直为 0。全局直接出发池累计红 141 蓝 7 个候选次，只实查过蓝 +225 那一次。

## 归因与决策

确定：原调度按主绕行→备用绕行→直接出发分配同一轮 3 个名额。主窗口在恰有 3 条时每轮回到 0；没有路线且主窗口满时直接出发永远拿不到复核名额，红方 138 轮是这个分支的实例。直接出发只提名完整默认路径、ETA 超限且改从真实站位出发有希望进限者；并非将 detourDetails 中超限路径改判合格。现有日志没有出发池成员或格，不能保证与同轮绕行是同一目标。

推断与边界：红方可能漏掉另一条安全路线，未查不能断言可用。蓝方总暴露中确含起点偏移，扣除后约为 1，但实际斜切不等于简单相减；没有证据表明 ETA 或采样算错。保留全部拒绝，不放宽安全成本。优先修共享名额饥饿，不声称解决蓝方友军挡线、整局静默或自然结算。

## P0Q 实现与验证

新增每队一个 `RecoveryProbeBudget`，在 `TeamPhaseDirector.tryRecovery` 中代替三个独立游标。首轮与无备用池时仍按旧窗口。若本轮找不到路线，且备用绕行或直接出发有候选却未获一次检查，下轮同焦点主绕行最多使用 2 个名额。两池均未查时先给备用绕行，若另一池仍未查则再轮到它；轮到直接出发且本轮仍有候选时，备用绕行也须留出最后一席。主窗口按实查数推进而非固定跳 3；改变焦点重置。候选来自当轮，选出合格路线后不再开启后续池。只存游标、焦点和欠查类别；不缓存路径、授权或安全结论。主候选是流式处理的，上一轮欠查的池若消失，可能暂时少用一个名额；推迟的主候选按序进入后续窗口，动态换序则不保证同一格。

每轮 `detourChecks + departureChecks ≤ 3`。未改路径/碰撞、队友、占位、危险、斜向侧格、实际 ETA、首边与后续暴露、执行中复核、动作优先级或火力门槛。`RecoveryProbeBudgetTest` 以相同焦点和固定池大小、始终未获路线模拟红方 138 轮：主检查序号 `[0,1,2] → [0,1] → [2]` 循环，直接出发复核 0→92 次；蓝方 5 个主候选、空备用池仍按 3/2 轮转。其余用例覆盖双池争抢、各队列进展、候选消失、换焦点、已有路线优先。复核数不是移动数，更不是实机改善量。

独占 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain` 58s exit 0，XML 97 套 601 项（新增 8），失败/错误/跳过均 0。JAR 688238 字节，已查包内运行时类、新策略和内部枚举，无新增测试类。代码阶段 `git diff --check` exit 0，仅 LF/CRLF 提示。未启动游戏。下一局按队与连续同焦点拒绝链检查有池无复核的持续时间、departureRecheck / departureUnsafe、签发后取消与抵达、本人后续实弹和战斗尾段静默；继续观察友军挡线与自然结算。

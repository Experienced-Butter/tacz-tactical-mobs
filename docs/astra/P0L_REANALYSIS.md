# P0L：P0K 专服取证与受限二次寻路

基线 ca45e98。**P0K 有一次真实绕行签发且抵达，不能继续按“绕行全 miss”解释。** 最后一枪后还有 2956 tick 的日志；活人并不少，但双方都缺同时有弹、能打到焦点且通道有效的人。红方持续只剩一条已超暴露的默认路；蓝方甚至没有一条默认路通过 leg。P0L 修正的是“可更换的路径失败完全没有搜索机会”，不是认定现场一定存在绕行。

## 1. 依据与口径

Node 24 按行解析同目录四份原始记录，保留行号，按空格拆 key=value，按完整 event、squad、member、相对 tick 汇总；移动用 squad/member/start/focus 关联。下表红方均为 assault，蓝方均为 fire_support。相对时间零点为各自 ARENA_CONTACT；文件名是外部观察刻度，非最后事件相对时间。均非自然终局，未见 ARENA_RESULT。

|live-… .log|行数|FIRE 红/蓝（各自 suppress=false / true）|DAMAGE / DEATH|红/蓝造成的受击组*|正式阶段 / 准备 / HOLD 复核|GRANT / ARRIVED / END / DENY|末枪→末条|
|---|---:|---|---:|---:|---:|---:|---|
|p0i-partial-4019|7005|103 (59/44) / 57 (28/29)|27 / 3|12 / 2|47 / 11 / 699|10 / 7 / 10 / 373|+1453→4038|
|p0j-detour-zero-fire-4021|6030|0 / 0|0 / 0|0 / 0|0 / 0 / 0|4 / 3 / 4 / 510|无枪，末条 +4051|
|p0j-detour-second-3795|6561|70 (0/70) / 30 (23/7)|4 / 0|2 / 0|20 / 3 / 410|5 / 3 / 5 / 430|+558→3833|
|p0k-integrated-3956|7002|85 (11/74) / 75 (66/9)|8 / 1|0 / 4|35 / 2 / 666|4 / 4 / 4 / 407|+1020→3976|

\* 受击组按 RIVAL、tacz.bullet、PROJECTILE 的 sourceSquad、受害者、tick 合并。不是把 DAMAGE 行数当命中，也不是把 FIRE 的 shots 累计值求和。TacticalEvents.traceDamage 记在受害队；confirmedHits 由 Perception.hit / HitTracker 按射手和触发 ID（发射 tick）去重，跨受害者穿透也可能只计一次。旧日志无触发 ID，不能从分组唯一重建该计数。P0I 仅 156 条 TEAM_SHOT，故历史表只按 FIRE.suppress 分列，不把历史全部非压制弹说成正式精瞄。P0K 160 条 FIRE 均 SUCCESS，逐一核对紧随的同 tick 同 member TEAM_SHOT，全部对应 AIMED_FIRE 或 SUPPRESSIVE_BURST，无错配；压制都标记 visibleTarget=false，不代表有压制效果。

## 2. P0K 双方与交火

L1–20：BROKEN 环境，间距 48.55，开火阶段 831991，maxTicks=12000。L63 首次接触 832019 为 +0，红先见。红 166607 在 −1 由 3954fe 目击、锁定蓝 6c003e，+137 转向 6f6c3e；蓝 1283ea 在 +4 锁定红 3954fe，此后两方无 TARGET 切换。以下从两队外部视角重建，非客户端录像。

|槽|红方角色、枪与事件|蓝方角色、枪与事件|
|---:|---|---|
|0|000fe9 步枪 M4A1；+142 开始正式移动，+153 目击，+185…353 共 11 精瞄、4 压制，+387 阵亡|664d56 步枪 M4A1，晚段 NOLOS/BLOCK|
|1|34642e 突击 MP5，超距|47a934 突击 Glock 17，+1036 到掩体，仍超距|
|2|830ef7 队长 M4A1，+262 正式移动，+785 恢复抵达，仍 NOLOS/BLOCK|86dcb2 队长 M4A1，+147、301 正式移动，晚段超距|
|3|59844a 霰弹 M1014，超距|867227 突击 MP5，超距|
|4|13602d 突击 MP5，超距|6c003e 霰弹 M1014，+4 目击，超距|
|5|d94d9a 霰弹 M1014，恢复两步、中途 +742 目击，仍超距|6f6c3e 机枪 M249，+136 目击，+146…310 压制 9，+173…1020 精瞄 66，弹尽|
|6|3954fe 机枪 M249，+141…687 共 70 压制，剩 5|bfb2c4 步枪 M4A1，超距|

只有上述三人实际开枪。红步枪 37.54–37.55 格、机枪 39.98–40.82 格，蓝机枪 39.97–39.99 格。77 发精瞄全为 upper=true、walking=false。红步枪瞄点 (−18.97,64.40,63.61)；蓝机枪 66 次瞄点全是 (13.41,65.40,87.04)，对应红机枪位置，而非阵亡的步枪手。蓝机枪有 21 条 center=BLOCK、upper=PASS 的直射样本；红机枪 1 次 BLOCK/PASS、159 次 BLOCK/BLOCK，步枪手 6 次 BLOCK/PASS（采样有节流）。红方 74/85 是区域压制，红机枪记录散布 3.50°–7.35°，唯一进行过精瞄的人先死，之后红方再无精瞄；蓝方 66/75 是精瞄。双方近失压力事件按承受方红 89 蓝 41，不能当命中。

全部 DAMAGE 由蓝 1283ea 子弹造成：L737–738 (+277)、952–953 (+360)、1024–1025 (+387) 均打到静止位置 (11.41,64,85.64) 的红步枪手，结余血量 15.75→7.50→0，L1026 DEATH。L1592–1593 (+595) 红机枪手剩 15.75。每组显示 5.78+2.48，有小数舍入与致死溢出，实际损失 24+8.25=32.25；L6897/6901 FORCE_ASSESS 造成伤害红 0 蓝 32.25，与快照 6 人 135.75 / 7 人 168、红 0 蓝 4 中一致。蓝只有一个射手；前 3 组是非焦点受害者，可能与站位接近、偏散有关，缺逐弹碰撞/轨迹记录，不能断言弹道机制、哪一发直接命中或红方每发落空原因。不能由一局推出阵营强弱或版本回归。

## 3. 为什么没有继续交火或结束

- 红 TRACE 198（NOT_RUN 10、PLANNED 14、NO_ACTIVE_FIRE 174），蓝 179（9、21、149），TRACE 节流，不是决策总数。红正式 2 LIMITED_ADVANCE + 12 HOLD_FIRE，蓝 3 + 18，均有 END；分配 91/147、实际正式移动开始 2/2。红准备仅 000fe9 两次：L404→420 (+154→157)、541→560 (+206→213)，均 hold_ready planned=true；蓝无准备。红 HOLD 246 次复核中 233 NO_QUALIFYING_LANE、1 POSE_OR_RELOCATE、12 NOT_SETTLED_OR_COOLING；蓝 420 次中 419 无合格通道、1 姿态/换位。红 19 次探出提议拒绝为 5 NO_PEEK、14 PINNED。AIM_READY 红 5 蓝 18。
- L1812–1814 红最后一发后 +688 以 suppression_reserve 结束；L2467–2471 蓝最后一发后 +1021 以 gun_or_health 结束。两队 TEAM_RECOVERY 分别 648/589，均为 NO_ACTIVE_FIRE。+1036 后红 147 条 TRACE 都是 6 ready/live、0 active，蓝第一帧 +1037 为 5/5/0，后 147 帧 6/6/0。每帧均指向相同敌方机枪手。L6979–6999：红 4 人双超距，队长有掩体且有弹但直射无视野、区域受阻，机枪有 5 发但 BLOCK/PASS；蓝 5 人双超距、步枪 664d56 NOLOS/BLOCK，唯一 PASS/PASS 者 6f6c3e 空枪且无硬掩体。L2517…6978 (+1041…3961) 蓝 147 次换弹拒绝全为 NO_HARD_COVER，红无拒绝；双方均无换弹开始或完成。
- 末段 NEED_AIM 是未举枪状态，不是独立开火条件。TeamReadinessPolicy.candidate 要求有弹、有效直射或至少 6 发且可压制；上述无人具备，提前举枪也不补 LOS 或弹量。末段机枪手有本人的新鲜观察，不等于有合格直射点。最后一枪至 L7002 持续 2956 tick 无射击；双方 FORCE_ASSESS 各 40 条均 HOLD，均未撤退或全灭，末条离开战仅 4004 tick，未达 12000。外部状态 ticks=3956 与日志结束时刻不同，不推算自然赢家、服务器耗时或无限死锁。

## 4. 真实恢复链和拒绝分布

|GRANT / ARRIVED / END 行号|成员、目的与起点|签发→抵达 tick|起距→实测 / 射程|ETA / 预计暴露 / 实测暴露 tick|
|---|---|---|---|---|
|1834 / 1886 / 1889|红 d94d9a FORWARD SCREENED 绕行|694→721|39.45→32.28 / 12|69 / 0 / 0|
|1925 / 1948 / 1951|红 d94d9a RELAY SAFE 第二步|737→751|31.99→29.22 / 12|40 / 1 / 3|
|1997 / 2028 / 2031|红 830ef7 FORWARD SAFE|767→785|36.16→32.42 / 42|47 / 0 / 0|
|2488 / 2501 / 2504|蓝 47a934 SEEK_COVER EXPOSED|1027→1036|45.59→44.48 / 21|30 / 0 / 0|

全部 window=false、retry=false，END 均 resample、retryPending=false，抵达成员后来均无 FIRE。红队长虽在射程内，188 条 READINESS 始终 NOLOS/BLOCK；不是站到射程内就一定能打。第一条绕行默认暴露 0.57，实际替代为 0；本次 GRANT 3 次检查、1 graph miss、0 rejected，按差额 2 条过整路成本，仅 1 签发。红第三条 GRANT 还有 1 次 graph miss，签发普通路线。所有 GRANT+DENY 合计 **216 次绕行检查，214 miss 全为 graph，region/recheck/rejected 均 0，2 过整路成本、1 签发、1 抵达**；不是 216 条不同路线。graph 包含空路径、未完成/不可达与起终点不符，不足以推论物理无路。

- 红 L2063…6989（+801…3966）212 次 EXPOSURE_LIMIT，10985 候选次，848 次默认检查 = 212 badLeg + 424 pathEtaReject + 212 reachable。后者全是 SAFE 长路超暴露且 212 次 detourGraph。拒绝中 heightReject=636、extendedChecks=424。蓝 L2539…6987（+1052…3962）195 次 NO_SAFE_LEG，8580 候选次，heightReject=2145，585 次检查全部 badLeg，reachable、绕行检查均 0。与 P0J 蓝两局的早期路径拒绝类似；不能把 585 次都归因于高度，heightReject 在 leg 之前单列。
- 连 GRANT 合计 heightReject 红 639 蓝 2154、extendedChecks 红 427 蓝 0，双方 extendedSkipped、extendedTailChecks、lowSuppressStarts 均 0；DENY 的 retryStarts、stepCap、noArrival、lostStart 也均 0。因此这次没有证据说尾项轮换生效或重试卡住。红低弹机枪仍 live，15.75/24 高于 .55；红 212 条 DENY 每次有 2 个 unsafeStarts，但没有成员归属，不能证明此枪是地形、危险、压力或其它条件被挡。

## 5. P0L 改动及复验

ca45e98 的 tryRecovery 在 leg==null 或实际 ETA 超限时直接 continue；只对有限暴露过高者调用 detour。默认路线经过不同高度、非干燥中间格、危险中间格或过分靠近焦点的中间节点，不等于另一条同端点的平地路线也经过它。P0L 仍先走原搜索与原排序；**仅无合格选项**时把已完整到达同一终点但中间节点不合格、或实测实际路径过长的候选交给剩余额度。起终点/近威胁硬拒、不可达或不完整路径不进入池；先用偏心至起脚中心 + 八向最短距离推 ETA 下界，连下界都超过原时限则不重搜。只保存轮换序号，不保存旧路；旧绕行与新搜索每队每轮合计 ≤3，每次仍最多访问 32。已有路线不会被补搜取代；原搜索耗尽名额时补搜不运行。

新搜索复用真实 WalkNodeEvaluator / PathFinder、已加载范围、精确起终点、SAFE 硬掩体、占位、碰撞、平地干燥、距离、危险、整路 ETA/暴露和 grantRoute。SAFE/SCREENED 绕行仍必须零暴露；EXPOSED 仍只许 SEEK_COVER 原起步预算。无新增租约、射击权限、假视野、假压制或阶段改动。未改 4 步上限、15 tick 退避、低弹压制线、空枪、换弹、CQB 或正式火力规则。

下一轮对 GRANT/DENY 核 `badLeg = badFixed + badIncomplete + badInterior`（固定拒绝含近威胁，未完整路径，途中节点拒绝），`sparePool` 为下界合格池，`retryInterior + retryEta ≤ detourChecks ≤ 3`，后两项不是让位重试；`detourMiss = detourRegion + detourGraph + detourRecheck`。若补搜签发，`fallback=INTERIOR|ETA`，`defaultExposed` 没采样记缺失而不是 0，`reachable` 仍只数默认路径，可能为 0。`lowSuppressUnsafe` 与 `lowSuppressIneligible` 区分已开队伍门且 live 的低弹仅压制者在起点安全筛选或后续资格被挡，另看 `lowSuppressStarts`。跟踪签发→实测抵达/结束→本人实际开火、静默与每 tick 开销。若 badFixed 或 badIncomplete 占主导，或下界筛完为空，本次不会凭空救出路线；多用剩余预算仍可能增加平均花费。

独占执行 `.\tacz-tactical-mobs\gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`，exit 0，BUILD SUCCESSFUL in 27s；4 个任务执行、3 个 up-to-date。JUnit XML 92 套件 568 项，失败/错误/跳过全 0；新增 RecoverySpareDetourTest 5 项（失败分类、ETA 边界、轮换与共享预算、已有选择及缩池、整路安全）。git diff --check 无空白错误，仅行尾提示，构建有弃用警告。未修改原测试，未启动游戏，未提交。纯策略测试不代替原版寻路和实机交火验收。

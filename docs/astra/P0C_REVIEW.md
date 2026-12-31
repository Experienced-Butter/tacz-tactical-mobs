# P0C 独立审查：准备令与 732 tick 空转

**裁决：拒绝将删除 `!g.ready()` 认定为 P0 修复。** 可以保留为纯函数语义调整，但应删除“该条件导致实机零授权”的归因。当前调用链中，这一行对准备令授权数的增量严格为零；不是部分恢复。没有依据降低火力下限、放宽射界或允许无掩护推进。基线 `174ce8f`，审查时 `git diff 174ce8f` 仅策略与其测试 2 文件 +10/-1。以下为静态审查与既有 [732 日志](live-p0b-postfix-732.log) 复算；未执行 Gradle、游戏或重跑主代理所述 517 项。

## 1. 可达性证明（确定）

行号指审查时 `src/main/java/com/example/tacztactical/` 下的类。D = `runtime/TeamPhaseDirector.java`；P = `core/team/TeamPhasePlanner.java`；R = `core/team/TeamReadinessPolicy.java`；F = `runtime/FireControl.java`。

- D:147–166 的 `ready` 包含有效枪弹数据、拔枪/换弹/拉栓状态、健康、canFire、非冲刺、枪冷却、nextShot 与 relocate。**不含距离、射界、举枪、静止或稳定延时**。`TeamSnapshot.java:58–65` 的 `live` 再要求非警告、非换弹、余弹 >0。D:714–736 的 still、raised 和 settledAim 是三件事。D:500–503 首次 needsPose 是 `!raised || !still`，不是 `!settledAim`；已静止举枪但延时没满不能单凭 UNSETTLED 入选。只有 pending 名单上的枪另有 `!canFire` 分支。
- 令 Q = `aimedLane || (suppressionLane && rounds >= 6)`。D:490–508 的准备候选与规划器使用**相同 Member 和相同 Contact**。热修新增者必有 `ready && !warningOnly && !reloading && rounds>0 && Q`，即 `live && Q`。P:79–84、101–109 将每个这样的未锁枪者配为 AIMED_FIRE 或 SUPPRESS；若已成功推进则 P:127–147 至少锁住一支真 SUPPRESS，失败的机动不抢走候选。D:96–108 排除 CQB，禁佯退且无敌力估值，运行时 floor=1。换弹分配还在 floor 检查之后，不能拿走唯一火力。故新增者存在 ⇒ 有正式计划 ⇒ D:509–520 不走 D:527 的 grant。pending 也先尝试正式计划，不能通过候选集合变化多续一拍。反向看，NO_ACTIVE_FIRE 时新增者集合必空。没有第二个 `!ready` 门值得删。
- R:35–44 仍拒绝警告、换弹、零弹、区域线单独不足 6 发、无真线、近冲突、近期受伤、危血、冷却 >400 ms 或 nextShot/relocate >8 tick。1–5 发且本人真直射可行是有意的。D:430–445、500–503 另要求队级无压制（含 threatUntil、任意链内成员 peekHoldUntil/nearMissStress/hurtUntil）、本人无 peek 和 reloadStarted、枪可操作。**没有新绕过**；独立 candidate 返回 true 既不等于授权也不是实弹凭证。
- 可达的 PREPARE 正例是无其它有效枪、Q 成立、当前非 live 但可短恢复，如 2 tick 后可射且无其它阻断。ready=false 的此类输入旧版已经允许。D:406–480 先处理 CQB、撤退/反应、队长/名单/地图/真目击、在途与 retryAt；DEFENSIVE 禁推进但仍可签 HOLD，不是拒绝准备的门。R:22–32、48–71 限 [start,start+8)、原目击年龄 ≤12、同焦点每人两次、一次 ≤2 人，失败后退避 5 tick，D:360–374、470–535 按实际名单/焦点及是否仍候选复核。**边界风险**：等待正好 8 tick 或报告年龄 12 时，D:471 可先过期，不能保证下一次计划在令内产生；不要仅凭 candidate 接受边界推断效果。D:904–930 仅停步举枪，未授权者降枪。`SquadManager.java:282` 调 update，`GunnerBrain.java:42` 调 execute；成员 goal/AI 即使没执行也不能解释队级 grant 事件为零，逐人执行情况不可从此 trace 推定。

## 2. 逐队逐 tick 复算（日志事实）

以精确 event、decisionKey 联结 DECIDE 与 readiness，不把 probe 及 TEAM_SHOT 二次计入。63 个决策事件中 44 次 DECIDE ×7 = 308 行；复算 liveCount 均吻合。全部 `direct/area` 仅 BLOCK/PASS 44、OUTOFRANGE/OUTOFRANGE 200、NOLOS/BLOCK 64；**direct PASS 为 0**。按每个键过滤 Q，8 次 PLANNED 各恰 1 人，36 次 NO_ACTIVE_FIRE 全部 0 人（连非 live 也没有 Q）。D:239–251 对重复拒签节流，`preparing` 是常数 0、无 draft 的 activeFireCount 是回填 0，不能拿它们证明拒因；独立 PREPARE_GRANT、END 和 HOLD_REISSUE 均未出现。

|队伍|有 Q 的正式计划：世界 tick / 剩弹 / readiness 行|NO_ACTIVE_FIRE 全部采样 tick（i 从 0 起）|实际 TEAM_RECOVERY 事件 tick（j 从 0 起）|
|---|---|---|---|
|蓝 ee421e，队长 3db09d，焦点 b0a198|5bad25：800212/30/L281、800218/30/L329、800231/25/L401、800243/19/L457|800292+20i，i=0…19，L604–611 至 L1164–1171；每次 linked/ready/live=7/7/7，目击 age=1|800292+5j，j=0…77，L612–1174，78 次|
|红 cda310，队长 f7b142，焦点 5bad25|b0a198：800216/75/L308、800230/68/L386、800279/44/L566、800328/20/L675|800368+20i，i=0…15，L756–763 至 L1155–1162；每次 7/6/6，age=3、5、1 循环|800368+5j，j=0…62，L764–1176，63 次|

两队 141 次恢复均为 NO_ACTIVE_FIRE，全部等间距 5 tick。未输出成员帧的 105 次不能填造具体枪态，仍由第 1 节证明排除热修新增者。带帧的 36 次全部 TEAM_VISUAL_EYE、指挥链完整、无报告过期迹象；没有 PREPARE 失败造成的 backoff。pinned/hurt/peek、具体调用顺序未逐次打点，不能从侧探拒绝逆推；即便全部放行，Q 仍为零。

|队伍|每个拒签样本唯一的区域线|其余成员（整个采样段不变）|
|---|---|---|
|蓝|5bad25 M4A1，BLOCK/PASS、1 发、ready/live、非硬掩体，L605、1165|0bca29 M249 75 发硬掩体 NOLOS/BLOCK；6e9779、3db09d、644697、0fbb73、22b087 双超距（包括队长 M4A1）|
|红|b0a198 M249，BLOCK/PASS、0 发、非 live、非硬掩体，L763、1162|942ab0、f7b142 两支 M4A1 各 30 发 NOLOS/BLOCK，前者硬掩体；bcd5af、269add、61cadc、461750 双超距|

合计 252 行 = 双超距 164 + 无视线/区域阻挡 52 + 唯一区域线低弹 20 + 空仓 16。两支射手贡献全部 FIRE（蓝 29，L347–588；红 75，L318–752），均为 SUPPRESSIVE。新测的典型反例正是 L280–281：30 发、ready=true、aiming=false、still=false、区域 PASS，**已经获正式 SUPPRESS**。无法仅由 gunId 推断射程，D:177–198 用角色与环境；BLOCK 与 NOLOS 也不同，前者在 direct 中已过个人可见性门，后续选点射线才失败。

## 3. 真正的停滞与重评（确定性分层）

1. **高：射界集中到单枪，耗弹后既不能续签，也没有合规补给入口。** 6 发是签发门槛；D:696–709 已签固定枪只要求仍有弹和对应射线，所以可在租期内打到 1 或 0。P:84–93 先要求有效火力才派 RELOAD，唯一火力不能被换掉。D:129–131、770–793 与 F:56–75 要求硬掩体、无并发换弹，恢复时还要求 empty；红空仓但不在硬掩体，蓝既非空仓又无硬掩体。D:869–881、945–960 恢复下本人无直射点就降枪，非空仓不会因此进入战术换弹；`CoverCoordinator.java:285,318` 原格侧探还需已到位。仅放开 1 发战术换弹仍救不了该样本。归档结束前局面未变，不等于所有地图永远无解。
2. **高：规划与核保并非相互等待。** 签令需要 live+Q 而不是只需 live；D:887–901、951–952 固定枪不等 covered 就可停步、举枪、按真实枪态射击。D:739–765 核保另验静止、武器、射线：普通 SUPPRESS 需 raised 与有效 aimSince，不要求精瞄全延时；AIMED 要 settledAim；冷却时只能凭同令 ≤8 tick 回执。推进更严，需同扇区静止 SUPPRESS 实弹。L289–324 蓝首令等 5 tick 后 support_lost，L320、349、419 另三令实际起步。冷启动可能浪费一次推进，但不是后续 141 次拒签的原因。
3. **高：HOLD 可触发，未证明现场连续满足。** D:458–466、602–661、685–710 先验计划有效，再看无侧探/无已用 extra/无换弹，年龄为正且 3 的倍数、同枪两次相差恰 3 tick，最早 +6，同一原租期只重签一次，可同时升多枪；不延长截止，清旧实弹。OVERWATCH 可冷启动，SUPPRESS 要稳定，两者都需本人直射、静止、枪态/有效回执。红 800230–278、800279–327、800328–367（L387–558、567–666、676–754），蓝 800243–291（L464–603），分别有 15、15、12、15 个理论采样点，不等于执行次数。没有重评逐人样本，不能声称重评从未执行或具体某门失败。20 次侧探拒绝全在四个 HOLD，不能解释后续准备拒绝。
4. **高：机枪规则符合设计。** P:81–82 的 planDirectHold 在 HOLD 双线优先精瞄，包括机枪；普通 station 保留机枪优先压制，推进已锁支援不改。D:876–899 既有 SUPPRESS 在重签前仅走区域压制，并非临场自动转精瞄。F:232–238、253、268–274 的已派 AIMED 不强制回压制。F:179–221 默认中心，竞技场可选开关只在本人可见且中心被方块挡住时尝试包围盒内 72% 高度。**中：**本场 BLOCK/PASS 是合适的对照人群，但眼点通不保证 72% 高度也通；不可把团队报告直接变成个人直射。

## 4. 最小建议与实机前断言

- **P0 先做已有开关的受控 A/B，不把热修当实验变量。** 保持相同地图、阵容、起始位置与随机条件，独立对照 `-Dtacztactical.p0.upperTorso=true`。在 F.visiblePoint、D.traceDecision / reviewHold、authorizeReload 记录中心/上躯干分开判定、Q 数、live∩Q 数、候选/拒因、真实 pending、重评资格与拒因、换弹拒因（仅状态变更或节流，复用实际检查）。看真实 AIMED 分配→出枪、独立射手数、伤害与无火长尾，不以 GRANT>0 为目标。没有真线仍拒绝。
- **P0 恢复入口：**优先在 D.update 仍有独立核保的窗口，给 `CoverCoordinator` 的备用位选择增设对真实报告点有安全射界、可达且可撤到硬掩体的筛选/排序，避免唯一压制枪耗尽才找人；仍走原签令、占用、同扇区实弹支援与到位重验。若尾段没有独立核保，只可沿已批准的安全撤离/避险路径回硬掩体重验空仓换弹；无安全解就记明确拒因，不能新增无掩护推进、盲射或低弹压制。蓝方残 1 发要靠新的本人直射或其它有效支援后才可战术换弹。若需要无支援撤回新机制，需单独设计，不是改候选一行可完成。
- **实机前测试：**`TeamReadinessPolicyTest:33–55,80–85` 局部边界有用，但新测只验证 candidate，原授权测试人工传 NO_ACTIVE_FIRE；`P0ReadinessRuntimeTest:22–64` 用预制合格集合，未接真实决策。新增同一 Member 同时喂给 D.decision 和 candidate→grant 的组合断言：① L281 30 发冷姿态直接签 SUPPRESS，grant(真实 status)=false；② L604/L756 完整七人快照均拒签且无候选，1 发本人直射改为 AIMED，区域 5/6 发边界；③ 唯一合格线非 live、短冷却 2 tick、无压制才 grant，恢复后先 END 再 HOLD，期间无射击/移动；另测 +8 过期、原目击 age=12、队友受伤、掉链/换焦、警告/换弹与无射线；④ HOLD 本人双采样、跳拍、中心 BLOCK/上躯干被挡或友军阻线、失线先 invalid、重签清旧回执；⑤ 恢复换弹空仓/残弹 × 有无硬掩体，唯一固定枪不得以战术换弹抽掉 floor。不要用手工 NO_ACTIVE_FIRE 加 ready+Q 构造实际上不可达的“成功”。

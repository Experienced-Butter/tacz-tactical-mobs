# P0O：区分未就绪的首局与已交战后的静默

分析基线 `3208f50`。以下来自主代理提供的 P0L/P0N 原始事件，不是 P0O 实机结果。按 event 精确匹配、读取键值，时间以各自 ARENA_FIGHT 为零点；射击按 FIRE SUCCESS 计，恢复按 squad、member、start 关联，不按相邻行猜测。

## P0O 落地及验证

每场独立 `ArenaOpeningGate`。计划 `fightAt` 到达后，双方同 tick 各自 `Expected=Enrolled>0` 且人数相等、Active=true、Missing/Invalid/NotTicking 全 0 才 OPEN。Missing 为 UUID 查不到，Invalid 为已查到但类型、存活、移除状态或归属异常，NotTicking 只数已查到且有效但脚格不 ticking 的实体。AnchorTicking 仅是队伍锚点采样，不等于每名队员区块状态。WAITING 逐 tick 重查但只在状态改变时输出，截止计划时间 +200 tick；截止 tick 齐员仍开战，逾期或届时仍缺员则 TIMED_OUT。编制缩减、无效实体或队伍失效为 INVALID_ROSTER。两种中止都警告并走原 stop，不产生本局 FIGHT、RESULT 或 AFTERMATH，也不覆盖上次真实结果。查询 `arena=waiting_for_roster` 时仍报告实际可见人数，战斗 ticks 为 0。

主代理实机对照 trace `ARENA_OPENING stage=DEPLOYED → [WAITING] → OPEN → ARENA_FIGHT`，或 `INVALID_ROSTER/TIMED_OUT → ARENA_STOP`，核对两队 ID、相对计划时间、重试是否存在残留及开战后首个 CONTACT 的实际时差。等级票、地形、常规战斗快照及 ArenaRules 未改；此检查不处理已开战后再卸载的问题。旧日志无法证明 P0N 若有该检查一定会恢复开战。

本次独占 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`，50s，exit 0；XML 95 套 587 项，失败/错误/跳过均 0，含新增 ArenaOpeningGateTest 8 项和原 ArenaRulesTest 7 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 683498 字节，已核对含开战门及运行时类。代码阶段 `git diff --check` 无格式错误，仅 LF/CRLF 提示。纯 Java 验证的是开战准入和计时边界，不是 Minecraft 生命周期复现；未启动游戏。

## 首局异常：能证明的是开战缺少准入校验

`live-p0l-invalid-immediate-result.log` 与 `live-p0n-invalid-immediate.log` 都只有 23 行。前者红/蓝 284989/8f6e46，L19→20 为 836358→836388；后者 a4cbce/3c4b8a，845843→845873。两份 L2–15 均为红蓝各 7 条 LOADOUT_HANDLING，各有 slot 0…6。L16 同站位、中心所在区块 (0,4)，红在 (0,5)/(1,5)，蓝在 (-2,3)/(-2,4)，开距 48.55。L20 FIGHT 与 L21 RESULT 同 tick，红 7 人 168 HP、蓝 0 人 0 HP，双方均未撤退，枪/命中/换弹全零，RED_WIN ticks=0；L22 AFTERMATH 后 60 tick STOP。无接敌、伤亡或指挥中断事件。不能纳入胜负或恢复效果统计。

- `ArenaDirector.start` 先申请区域票（地形半径 42、票半径 5），`getChunk` 用于地形，再部署两队。上述生成点没有超出票的设计半径。`SquadDeployment.deploy` 先登记新 UUID、成员及归属，再逐个 addFreshEntity；拒绝添加会回滚、不能正常到 COUNTDOWN。装备事件取自 prepared 实体，**不是**随后按 UUID 在世界查到它的证明。`SquadManager.save` 不持久化竞技场队；`TacticalEvents` 拒绝无归属的标记实体。没有旧队复用的直接证据。
- `SquadManager.tick` 先调 arena.tick；未开战时仅对 `loaded` 成员 halt 后跳过正常的 missingSince 分支。卸载可保留名单；`lost` 移除队长则应有 COMMAND_INTERRUPTED。两局均无此事件，整队经常规 lost 移除不符合现有记录。
- 旧 `ArenaDirector.tick` 到时无条件设 fighting、SEARCH 并发 FIGHT，然后直接 evaluate。`strength` 只累计能查到且活着、未移除、类型和队标正确的实体。故**只要**一边名单尚在但全体查不到，就生成与真正团灭相同的 7:0 快照，`ArenaRules` 立即按淘汰裁决。仅实体不 ticking、但仍可查且归属正确时，旧 strength 仍计活，不能单独解释 0。首局异常、同服重试正常与可见性时序相容，旧日志缺成员查询、移除、实体区块状态，不能断定底层是延迟、卸载还是其他失效。

优先修可证的状态转换：在进入 SEARCH、解冻 AI 和裁决之前，检查双方初始编制、世界内实体归属/生命以及实体 ticking；只有临时缺查或未 ticking 才有界等待并逐 tick 重取，正常局不加延迟；编制破损或超时中止并走 stop，不生成结果。计时从实际开战开始，战后仍用原裁决。记录部署、等候、恢复或中止采样，实机再区分底层原因。

## 同服重试：有效交战，不是完整对局

`live-p0n-integrated-3866.log`，L20 tick 846293，L63 +31 红先目击。主代理 +3866 状态快照对应截至 L4389，红 e67dbc、蓝 50182f 各 6 人，126/168 与 144/168 HP，仍 fighting。完整 4467 行到 +3963，额外 97 tick；无 RESULT、无换弹事件。下表按完整文件，+3866 后无新枪或伤亡。

|队/成员（slot）|枪型|精瞄 / 压制|个人开火区间|
|---|---|---:|---|
|红 163131 (6)|M249|16 / 14|+175…496|
|红 733679 (0)|M4A1|4 / 4|+513…598|
|蓝 30ecb6 (0)|M4A1|15 / 9|+170…454|
|蓝 77eb9a (6)|M4A1|7 / 1|+709…855|

红 38、蓝 32，共 70 次成功 FIRE。按同人同 tick 及 `suppress` 与意图对照，69 条 TEAM_SHOT 均匹配（精瞄 42、压制 27）。多出的 L1762 蓝 77eb9a +757 为 `order=HOLD suppress=true`，无配对 TEAM_SHOT，不能凭 HOLD 或缺 intent 当精瞄，也不能当小队计划签发。总压制 28，不由开枪推定压制生效。红末枪 L1471 +598，蓝末枪 L1965 +855；+856 起至快照 3011 tick、至末行 3108 tick 没有 FIRE。

18 条 DAMAGE 均为对方 `tacz.bullet`。蓝 30ecb6 在 +306/371/467/600 承受红方 7 条，L1483 +600 死亡；红 163131 +436、051e0e +725、队长 0b0e47 +711/759/845/857 共受蓝方 11 条，队长 L1978 +857 死亡。按受害者与 tick 合为红源 4、蓝源 6 组，和状态显示 hits 4/6 数字相符；分段伤害、致死溢出和实际命中确认不是同一口径。日志不能从这些组独立还原射手/扳机及 Perception/HitTracker 去重后的 confirmedHits。

## 计划、移动和尾段

- TEAM_PHASE 红 13（LIMITED_ADVANCE 5 / HOLD_FIRE 8），蓝 11（2 / 9），结束 13/11，末结束 +600/+857。HOLD_REVIEW 红 192（190 NO_QUALIFYING_LANE、2 POSE_OR_RELOCATE），蓝 200 全 NO_QUALIFYING_LANE。PREPARE 签发/结束红 1/1（733679 +498→501），蓝 6/6（30ecb6 +190→194、248→255、304→305、354→355；77eb9a +758→759、808→809），均 hold_ready、planned=true。TEAM_RECOVERY 红 29、蓝 633，均 NO_ACTIVE_FIRE，不等于移动次数。
- MOVE_GRANT/ARRIVED/END 红 5/4/5，蓝 3/2/3。红 e77b32 SEEK +646→650、RELAY +666→691，163131 SEEK +707→715、RELAY +731→754 因 exposure_limit 未到，3dad17 SEEK +845→855。蓝 a159db SEEK +463→473、+891→898 因 no_command_or_observation 未到，fd14ea SEEK +951→962。抵达 6 次均同 tick resample END；仅 163131 的 44.42 在 46 射程内，仍不能证明有射界。**没有任何签发者在该次签发后开火**，163131 的枪全在签发之前。
- 8 次签发均 window=false、detour=false、directDeparture=false。红/蓝签发轮 checks 23/13、reachable 14/7、pathEtaReject 9/2、detourChecks 4/1。8 签发 + 213 拒绝中只有蓝 L2023 +891 `departurePool=1`；所有 departureChecks、departureRecheck、departureUnsafe 均为 0。该轮已有默认方案，符合 TeamPhaseDirector 中仅无 best 时才用剩余预算复核的约束。**有提名，无直接出发实测**，不能把本局的枪数变化归功于 P0N。
- 红 MOVE_DENY 5 次，+770…830 均 COMMAND_OR_DANGER。L1979/1981 +857 CAPTAIN_DOWN、COMMAND_INTERRUPTED；+1000 后 148 条决策全 NOT_RUN/NO_COMMANDER、linked=0，199 次 COVER_UNAVAILABLE/UNREACHABLE，无成员就绪采样，不能推断红全队没弹或没射界。失去指挥能解释停发团队计划，不证明所有个体不开枪的唯一原因。
- 蓝 MOVE_DENY 208 次：7 FILTERED_CANDIDATES、1 NO_ELIGIBLE_MOVER、200 EXPOSURE_LIMIT（L2098…4466，+978…3963；截至 +3866 为 193 次）。后者每轮 56 候选次 = 2 同格 + 4 射程 + 1 无进展 + 35 直线 ETA + 10 高差 + 3 队友脚格 + 1 实路。该路 reachable=1、overexposed=1、seekExposed=1，detourChecks=1 且 detourRejected=1，非路径 ETA 被拒。不足以锁定同一条路径。
- 蓝 +1000 后 148 条决策均 NO_ACTIVE_FIRE，6 linked、6 ready、0 active；每人 148 条就绪均 ready=true、reload=false。3984b1 M4A1 30、c605fe M249 75、77eb9a M4A1 22 都是 NOLOS/BLOCK；两名 Glock 17（各 17 发）及 M1014（6 发）均双 OUTOFRANGE。88 次 COVER_UNAVAILABLE/UNREACHABLE。仅为各采样焦点，不是所有敌人。后续调查可区分实际暴露与绕行失败原因，不应降低射界、暴露、硬掩体、保底火力、换弹、准备或 CQB 约束。

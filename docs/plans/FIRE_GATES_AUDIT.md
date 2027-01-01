# 谁在限制队员开火？——33b9377 的指令与 r85 残局审计

**结论：没有发现一条持续万 tick 的全队停火令。** r85 的蓝队有六个活人，却没有一个人同时满足「能用枪、能加入当前火力组、常规射界通过」。唯一射界通过的步枪手打光了子弹；没有硬掩体，恢复换弹一直被拒。两个重伤员既触发防守指令，又使健康指挥组不足全员，换位恢复在开始找路前就被挡。红队不是同一种情况：剩下的是**活着的队长**，已跑进射程，却没有可确认的个人出枪记录。团队日志只能证明没有双人计划，不能证明谁按住了他的扳机。

按 r85 证据强度排序，而非普遍发生率：

1. **空匣 + 恢复换弹必须有硬掩体**：直接卡住蓝队唯一接敌射手。**有弹者常规射程不够**，不能接替。
2. **两名重伤 → `fragile_team` 防守 HOLD + 非全员编组**：两条不同的限制都压住了换位。解除一条未必有用。突击手还有独立通道，但没有取得前进据点。
3. **`NO_ACTIVE_FIRE` 是上述状态的结果**：没有合格的火力职责，整份常规计划无法签发；不是五百次有枪有线却被 floor 拒绝。`HOLD_FIRE` 意思是**守线开火**。
4. **红队 `NO_TEAM` 限制组织火力，不禁止独守自卫**。有一项值得先查的差别：判定「已经入射程」和独守「实际开枪选点」可能不走同一条射线。缺现场数据，不能定性为已证实的 bug。

以下均为只读源码及既有日志，不是修改后复现。行号按 `33b9377`。源码根 `src/main/java/com/example/tacztactical/`；未写目录的类在 `runtime/`，**D** = `runtime/TeamPhaseDirector.java`，**F** = `runtime/FireControl.java`。日志行号从 1 起，`+t` 从 `ARENA_FIGHT` 算，不从 `ARENA_START` 或观战时间算。

## 一、r85：先确定什么时候开始不响

样本 `docs/astra/visible-r85-1v6-timeout-bdc214.log`（下文 L 均指此文件）。L1、5、13732：中心 (-8.76,72.12,-111.76)，7v7，红 bdc214/fire_support，蓝 13e733/overwatch。战斗 **42125–54125**；首尾的准备、结算后 SIGHT/清场不计。分 squad 精确数 `event=FIRE` 得红 52、蓝 85，与 RESULT 相符；命中 11/27，换弹 0/0，终局 18.21/95 HP，BLUE_WIN 是到时裁决。

|时间|直接日志证据|对开火的含义|
|---|---|---|
|+157、+712|L653、2335：蓝突击 c327bf 降至 2 HP、1f834a 至 6 HP|两人活着却已低于 30% 健康线；不应把 6 人当作 6 支可调用枪。|
|+1319 至 +1532|L3812 红霰弹、3875 蓝 MG、3922 红 MG、4212 红步枪 ec359e 死亡；更早红死亡 L1047、1381、1889|**+1532 即 1v6**，两支 MG 都已不在。红末发为 L4185 +1517 ec359e → f1ac94，40.95 格，HOLD 下 AIMED_FIRE。红队长全场 0 发。|
|+1548 至 +1671|L4228 红 NO_TEAM；L4290、4345 红队长 `LAST_SURVIVOR_ADVANCE`，目标 f1ac94，距 53.51 → 47.19，RUN；L4367 +1671 `LAST_SURVIVOR_IN_RANGE`，range=42|独守推进**实际生效**；不能用「红队一直超距」解释。蓝曾 SEARCH（L4225），+1618 L4294 仍是 ready/live 4、active 0。|
|+1673 至 +1701|L4376–80：蓝计划 43798，HOLD_FIRE，原定到 43846 即 +1721，minimumFire=1，movers=0，offers=0，WAIT_RECEIPT。7e6a8e、9c1090、f4b0ce 为 OVERWATCH，**仅 f1ac94 AIMED_FIRE**。L4381 +1674 仍有匣 2 + 膛 1，OPEN_RELOAD_REQUEST=HARD_COVER_FIRST、candidates=[]。L4394 AIM_READY；L4402 起三发；L4410–12 +1699 红队长受伤及一次 REAR_CHECK；L4420 +1701 f1ac94 → c649b5，41.48 格，第 30 发、burst=3、adsReady=true。|**1v6 后还有三枪**。守位、offers=0、三人警戒均不妨碍指定枪开火。命中发生时间不必等于发射 tick。|
|+1702 至 +1723|L4422 `TEAM_PHASE_END reason=gun_or_health` 提前 19 tick；L4423–24 蓝突击独立 ADVANCE 后 WAIT。L4425–32 第一组 4/3/3/0/1；L4429 f1ac94 已 0 发、两线 PASS，另有 NEXT_SHOT、RELOCATE。L4439 +1715 首次空匣拒换弹，L4446 +1718 仅余 NEXT_SHOT 等，L4455 +1723 两个时限提示均消失，空匣仍在。|**全场末枪是 +1701**。到 +12000 相差 10,299 tick，约全局 85.8%；+1998 是已稳定静默的观察切片。短时枪后冷却不解释后面一万 tick。|
|+1998 至 +12000|末组 L13712、13715–22、13726、13728–32：新鲜目视、HOLD、防守、拒换弹、拒恢复仍在；无新 FIRE|无证据显示窄窗口中反复发出新 HOLD_FIRE 计划；反复的是**战略 ORDER、失败决策与恢复重试**。|

### 活人清单与证据边界

蓝方弹数均为末次 `TEAM_MEMBER_READINESS`（+11983，L13717–22），是已装填数，不是背包弹药。蓝三名无 DAMAGE 者的 24 为推算：本局初始伤害账可还原 24（L616、1604、4181），95−6−2−15=72；三人无扣血，与各 24 相容，并非单独的结算血条。位置是最后有坐标的战斗记录，**不是同时刻截图**。L13784–91 结算后观测仅可作四名健康蓝兵与红队长的位置旁证，不参加统计。

|队/槽/成员|角色、HP、最后已装弹|位置 x,y,z（行号）|该成员在残局的实际限制|
|---|---|---|---|
|红 2 c649b5|队长，18.21；M4A1 **30/30 是 +1494 旧读数** L4131|−19.42,69,−117.61（L4411–12）|独守；没有后续成员快照。无本人 FIRE，不能把 30 当作末帧新测。|
|蓝 0 7e6a8e|步枪，约 24；M4A1 6/30|7.32,70,−80.27（L4362）|45.94 > 42；恰有 6 发，不是压制弹数不足。全场 24 发，末 +1373 L3919。|
|蓝 1 1f834a|突击，6；Glock 17/17|17.68,70,−75.32（L3936 +1375，旧位置）|重伤、脱编；aiming/settled 真也不等于可开枪，不能由未采样推 LOS。|
|蓝 2 9c1090|队长，约 24；M4A1 28/30|0.45,70,−73.48（L4326）|48.41 > 42；全场 2 发，末 +1317 L3791。仍能发令。|
|蓝 3 f1ac94|步枪，15（L4182）；M4A1 **0/30**|−3.16,69,−79.46（L4420）|距约 41.47，direct/area 都 PASS，EMPTY、CANNOT_FIRE、无硬掩体，原唯一点射职责丢失。|
|蓝 4 c327bf|突击，2；MP5 30/30|9.66,69,−69.34（L3849 +1323，旧位置）|重伤、脱编，未采样；与另一伤员一样没有正式火力职责。|
|蓝 6 f4b0ce|突击，约 24；MP5 30/30|−8.49,68,−67.41（L4424、13726）|约 51.4 > 21，亦超过通常短枪区域上限 27；L4423 实际推进判据 outer=12，不能把它读成角色射程。|

双方 `issuer` 仍分别是 c649b5 / 9c1090（L13712、13716，另见 L13793–94 解散时 captain）。蓝 `members=6 linked=4`，红 `members=1 linked=1`。红 `FORCE_ASSESS reason=no_command`（L4460）是协同能力评估，不是队长阵亡。蓝有三名突击存活、一名健康；**不能称为无短枪编制**，只能说没有成功接近的机动枪。

### 两个统计窗：哪些是重试，哪些是实质进展

|事件/队别|末枪后 +1702..12000|指定 +1998..12000|解释与证据|
|---|---:|---:|---|
|红 GATE/NOT_RUN/NO_TEAM|515|501|焦点均 f1ac94；L4441–13729。ready/live/active 是 `-`，**不是 0**。后窗无红成员行。|
|蓝 DECIDE/NO_ACTIVE_FIRE|516|500|焦点 c649b5，linked/ready/live/active/floor 恒 4/3/3/0/1；L4425–13716。无可签发草案，`draftDuty=-`。|
|蓝 TEAM_RECOVERY / NO_ACTIVE_FIRE|2060|2001|L4432–13731；正常 5 tick 重试，决策日志抽样，不能把条数直接等同。|
|蓝 TEAM_RECOVERY_MOVE_DENY|687|667|L4436–13730，均 COMMAND_OR_DANGER；后窗 667 条均 origins=checks=0，NO_COVER_CANDIDATE=0，GRANT=0。|
|蓝 TEAM_RELOAD_DENY|515|500|L4439–13728，NO_HARD_COVER；后窗全为 f1ac94、empty=true，示例 recovery=true。不是正在换弹。|
|蓝 STRONGPOINT_WAIT|736|714|L4424–13726，后窗仅 f4b0ce。起末位置相同，不等于已证明每个候选都无路径。|
|蓝 ORDER / fragile_team|257|250|L4468–13715，后窗全为 9c1090 发 HOLD/DEFENSIVE；末条 +11979 投递 +11984，过期 +12024，advance=false。红后窗无 ORDER。|
|蓝/红 COVER_UNAVAILABLE NO_COVER|344/171|334/166|后窗蓝 9c1090、7e6a8e 各 167，红 c649b5 166；**不是** f1ac94 的换弹事件，也不是恢复移动的无候选计数。|

后窗精确事件还包括双方 FORCE_ASSESS 各 100、PROXIMITY_SCAN 各 100、结算 1、蓝成员 3000 行。除此表列与上述事件外，**无** FIRE、AIM_READY、AIM_WAIT/AIM_ADS_WAIT、TEAM_PHASE/ASSIGN、OPEN_RELOAD_REQUEST、RELOAD_START、TEAM_COMMAND_GAP、ARENA_LOCAL_LANE、COUNTER_TRANSFER、COVERING_FIRE、WALKING_FIRE、LONG_GUN_HOLD、OPEN_PRONE、WOUNDED_RETREAT/LAST_STAND、SUPPORT_STATION_RUN/END、CAPTAIN_SCREEN、ARENA_FOCUS_RECOVERY。缺事件只说明日志没再记录，不代表函数没被调用、状态一直为假。例：最后 ARENA_FOCUS_RECOVERY L3721 +1302、红站点 RUN/END L4067/4118 +1475/+1491、蓝 CAPTAIN_SCREEN L4279 +1610，早于静默期。

**蓝每人 500 次快照的交集**（L13717–22 为末组）：7e6a8e、9c1090、f4b0ce 各 500 次 `ready=true` 但 `DIRECT_OUTOFRANGE + AREA_OUTOFRANGE`；f1ac94 500 次双 PASS 却 EMPTY/CANNOT_FIRE。1f834a、c327bf 各 500 次 HEALTH + 两项 NOT_SAMPLED；后者和四个健康者均有 NEED_AIM、UNSETTLED（各 2500 人次）。四名在编者 hardCover=false。全员这些样本 sprint=false、cooldownMs=nextShot=0。**在编的 2000 人次中，ready 且常规 direct 或 area PASS 为 0**。不是把多值 reasons 加起来当「拒射次数」。这些快照不覆盖独立掩护扩展射距和伤员个人线。

### 因果链，按可信度拆开

**蓝队，已证实**：射界内的枪打空 → 常规恢复换弹要硬掩体（F:57–63；D:269–271、2721–45）且团队开放换弹/保火支援另有限制（D:1927、1956–99；`core/team/OpenReloadPolicy.java:19,211–236`）→ 仍在编的其他枪全超距 → active 不足，计划连换弹分派都走不到（`core/team/TeamPhasePlanner.java:81–93`）。空匣枪是有队长的普通步枪手，不能借独守的野外装填（`LeaderlessAdvance.java:44–55,79–83`；D:3322–38）。没有证据证明无库存、TaCZ 换弹耗费万 tick 或压制弹量下限是主因。

**蓝队，为什么不补位**：两名伤员又有双重影响。`core/strategy/StrategicAdvisor.java:55–69,87–95` 中 `critical>=2` 先于「超过 160 tick 未命中则交替推进」，所以即使 L13715 已 10280 tick 没命中，仍发 fragile_team。D:1460–74 先剔除不 fit 的人，**此处 OUT_OF_COMMAND 不能翻译为离队长超过 80 格**。D:767–78 把 `defensive || ... || !team.keySet().equals(e.members.keySet())` 等传入恢复禁入条件（`core/team/RecoveryManeuverPolicy.java:23–31`），名单 4≠6 本身就足以阻断该通道；投递生效后防守又是另一项。D:1063–66 统一输出 COMMAND_OR_DANGER，不可反推一定有危险。`NoPlanWindow.java:13,21–27,39–43,69–85` 也不能把这种 HOLD 当作主动转移令。短枪独立与长枪站点各有旁路，并非一切移动都被冻结；前者只见等待，后者无新 RUN。**这是一组无法自行恢复的稳定条件，不是同一条长租约。**

**红队，有边界的结论**：仅一人 → D:1476–87 `NO_TEAM`，清 noFireFocus、退出正式计划；仍可 localRecovery，D:1421–23 明确保留独守 RUN，D:3444–46 允许无计划自卫。L4367 出自 D:3344–49 的 `direct()` 真分支，证明该时刻射线通过；红 L13712、13729 仍有新鲜焦点，L4460 critical=0，排除「一直看不见、一直超距、一定重伤、队长死了」。但**没有尾段红个人出枪诊断**。D:3017–51 依次还会看前线暴露、枪态、`clearShot`、起瞄与计时；F:345–364 的独立可选身体点分支需要 `e.captain==null` 或正式 aimed，活着的单队长都不满足，普通路径查 m.sight 的线；D:340–350 的 direct 则可用 F:326–342 的上身备选。这是应优先比对的条件差，不是本局已经证实的中心点被挡。还要查前置接管、每 tick 的个人 sightAt、lower/aimSince 重置及 ADS。蓝向红 PASS 不能证明反向始终 PASS，末帧后 SIGHT 也不是射击许可。

## 二、有哪些指令？先区分三层权限

**第一层：队长给方向，不逐发扣扳机。** `core/OrderType.java:3–4` 仅以下七条。`core/strategy/StrategicAdvisor.java:55–105` 出建议，`SquadTactics.java:125–137,209–245` 决定实际 ORDER，可按武器建议改为压制。正常下发后 +5 投递，有效区间 `[deliveryTick, expiresTick)`，到 `nextOrder+5`；需队长存活且联系上，见 `core/CommandState.java:15–16`、`Encounter.java:192–197`。不是收到命令后无条件射完整个周期。

|方向|谁、什么时候、能改变什么|限制与例外|
|---|---|---|
|HOLD|无队长或不足 2 人建议 INDEPENDENT/40、不协同；均血≤40%、或重伤≥2、或受击且最弱≤20%且均血≤60% 则 DEFENSIVE/40|抑制推进，非禁射；不等于处于 `TEAM_PHASE HOLD_FIRE`；无队也未必真正发 ORDER。|
|SUPPRESS|基火组倾向压制，无机动组时可与 OVERWATCH 轮换；机枪和撤退另有压制偏好，F:187–195|换射击意图，不造目标、不豁免弹数或枪线。正式 AIMED_FIRE 优先，F:396。|
|OVERWATCH|人数≤初始一半可 DEFENSIVE/50；无 CLOSE 机动组亦可 50；也参与流派轮换|是战略守望，不等于所有人的个人 OVERWATCH。仍可有正式点射手。|
|FLANK / SCOUT|机动组侧移、接近或搜索；OPEN 轮换 40/60/70，近战 30/36，破碎地形 36/48；非 OPEN 失联或长期未中会尝试推进/掩护轮换|移动者可能暂不能射；`CoverCoordinator.java:160–165,207` 的 SCOUT 让位搜索、FLANK 改掩体目的，非强制全队奔跑。|
|WITHDRAW_REAR / WITHDRAW_TEAM|优先撤后或全退；已在撤退时建议不擅自续令，全退例为即时生效 320 tick，`SquadTactics.java:201–212`|D:1457–58、1476–83 正式协同终止；`ShortRangeCombat.java:176–77` 也避让，不代表所有个人防卫都关掉。|

**第二层：可签发的队伍计划。** `core/team/TeamPhasePlan.java:11–35` 每人独占职责。`core/team/TeamPhasePlanner.java:26,50–109,123–145` 与 D:248–49、1506–45、1569、1605–51、1692–1713：

|阶段/记录|发给谁，持续与效果|
|---|---|
|HOLD_FIRE / LIMITED_ADVANCE|常规导演只接受这两种；标准租约 48 tick，可因换目标、换指挥、名单、枪态/健康、受压、防守、撤退、到期提前终止或重建。前者留线射击；后者需可机动、未被钉住、有观察窗口、路线、扇区支援与余量。|
|BREACH / FEINT_WITHDRAW / CQB_DISLODGE|纯规划器也能提出突破、佯退、近战解围；突破要求优势，floor=敌方活跃枪+1，不能套到 r85 常规 HOLD。近冲突有 `CoverConflictDirector.java:293,468,526` 独立处理。枚举存在不等于常规已执行。|
|draftDuty / TEAM_ASSIGN|前者是决策草案，后者是实际分配。只有 AIMED_FIRE、SUPPRESS、CLOSE_FIRE 计 active；MOVE/FLANK/EVACUATE/DECOY 占机动位，RELOAD 占换弹位，OVERWATCH 是候补而非持续射击许可。D:3407–49 有短枪驻点、警戒自卫、空闲枪及警告例外。|
|最低火力与预算|通常 floor=1；有 live 且直射通路者可点射；压制需 live、≥6 发、压制通路。普通站位机枪偏压制，planDirectHold 可优先直射，不挪锁定支援枪。移动支援预算 `max(6,capacity/6)+ceil(ETA/2)`。不足 floor 直接拒草案；富余才可能抽活跃枪换弹。执行时另看稳定、实际射界和有效射击回执；不足会阻止**离位/探头**，并非阻止剩下枪打第一枪（D:2620–22、2682–2711、2755–60、3392–99）。|
|offers / offerGate|D:1708–09 发布计划时字面写 `offers=0`，NOT_HOLD、BUSY、WAIT_RECEIPT 是此时的探头候选状态。`core/team/ExposureOfferPolicy.java:7–23` 窗口要求 30、回执新鲜度 `<8`；与某些 floor 判断 `≤8` 不同。`TeamExposureDirector.java:131,161–65,510–11` 才会替换合适的警戒职责并执行。不是每一枪都要 offer。|
|NO_ACTIVE_FIRE / 准备 / 恢复|D:390–407 无草案时打印 active=0、floor=1，GATE 未跑则 active 缺失。`core/team/TeamReadinessPolicy.java:11,22–51,74–91` 可给至多两枪短准备（8 tick、退避 5），不是发射回执；D:3063–84、3374–77 非准备者可压枪。重复无火力尝试恢复换位，退避 15、常规 ETA 48/寻掩体 32、特例 80、同链步数有限，`core/team/RecoveryManeuverPolicy.java:16–36,85,133–54`。实际租约存在时 D:3364–73 可停下其他人并压枪；只有 DENY 时别算作已占用。|
|OPENING_CONTACT / ARENA_LOCAL_LANE|D:157–207、1644–54 仅在无计划恢复等条件下提供局部窗口或检查本地直射/压力线，前者可由 `ShortRangeCombat.java:574–627` 留 SCOUT 日志，后者是射界检查记录。都不是无期限禁火或新的全员阶段。|

**第三层：每名成员这一 tick 归谁控制。** `GunnerBrain.java:41–51` 伤员先行，竞技场阶段执行能直接 return；普通搜索或常规枪手逻辑不是必经。D:3283–3451 的优先顺序简化如下：

|通道|限制、释放与例外|
|---|---|
|SEARCH / NO_PLAN / 失联|没目标或无可靠接触时搜索，不把线索当身体；`GunnerBrain.java:158–73,263–70`。D:1446–48、1476–87 无队长/无队/报告过期等不发正式计划；可恢复、自卫或转入普通逻辑。`TEAM_COMMAND_GAP` 是诊断（D:392–416），与未编入成员行、整队断指挥不是同义词。|
|近防、侧后威胁|`RearAmbush.java:180` CLOSE_THREAT、D:3089–3212、3236–84：空闲或合格警戒岗位可临时瞄个人威胁；NEAR_ONLY 上限 12（`NearDefence.java:10,32`），周边线索可先转向，非立即开枪。不同焦点要有本人有效观察，F:380–94。不是全局解除安全门。|
|LONG_GUN_HOLD / 独守推进|`LeaderlessAdvance.java:39–83,217–56`：步枪/MG/狙击区分无指挥和有队长但无计划，另有独守队长及救援；每 8 tick 按槽错峰调查，不是 8 tick 射速。`LongGunStandoff.java:43–58` 管可走到多前，HOLD 是**限制换位**。有指挥需过 NoPlanWindow（重试 5、宽限 15）等条件；独守有例外。到射程可停跑转战斗，是否开枪另判。|
|SUPPORT_STATION|D:3298–3320；`SupportStation.java:30,145–64,397–453,465–89`：合格长枪、≥6 发、非忙、得维持其他火力或有同伴；不能借用正在承担最低火力的人。TIMEOUT 110、落位有 24 tick 稳定窗口，不能当作整段禁射。可有行进掩护。|
|短枪驻点 / 等待|`ShortRangeCombat.java:176–207,238,330–72,443–78,565–627`：按职责、队长、支援、枪态和距离决定独立、推进、驻留、定向射。找不到合规点记录 STRONGPOINT_WAIT；已占站可在部分职责前继续。`ForwardHold.java:36,151–70,320` 有支援/无支援的驻点计数门不同（例如 40/64 加槽偏移），不是一条永久停火令。|
|专占任务|D:3364–3406、3422–49：恢复、预备、开放换弹、重入、探头、额外留守、正式移动和地形恢复可优先返回，部分会 `lower`。到期、到位、撤销、目标或风险变化才重评；不能笼统说「没 TEAM_ASSIGN 一律不射」。|

## 三、从能看到到真正打出：逐层检查表

下表按数据出现与实际执行顺序排列。独立通道可跳过“正式计划”，但不能因此跳过枪态和安全检查。

|检查与代码|会怎样挡、怎样解除|
|---|---|
|发现与时效 `Perception.java:30–64,125,149–81,230–38`；`CoverCoordinator.java:52,113`；D:70,319–50,1446|实际有效目标、非隐身、已加载、距离、视线与发现时的方向/可见度分开检查。竞技场一般观察 56，特殊警告角色 80。`lastSeen/seenAt` 或线索可维持约 80 tick 的相关判断，**不授权盲射**。压力点用 ≤12 tick 的观察记忆，不读取隐藏身体；STALE、NO_REPORT 等等新观察。侧向/有限视觉不等价于可射身体点。|
|入组 `core/SquadCoordinationPolicy.java:9–15`；D:284–94,1463–80,454–63|实际加载、健康占比 >30%、未避险、可指挥且与队长距离平方 ≤80²；重伤/避险/失联均影响编组。DIRECT/AREA_NOT_SAMPLED 是未检查，不是 NOLOS；`probeDirect` 也不能覆盖真实 `direct`。恢复联系、脱险、恢复健康才可能重新入组。|
|枪态 `D:296–315`、`core/team/TeamSnapshot.java:67–74`、`P0Diagnostics.java:39–54`|容量与膛弹合法、无待拔枪/换弹/拉栓/需拉栓/拔枪冷却，外加 fit、canFire、不 sprint、shootCooldownMs≤0、nextShot 和 relocateUntil 均到期才 ready；live 另要求非 warningOnly、有弹、不在换弹。**ready 不含射程、LOS、起瞄或 ADS**。LOW_SUPPRESS_AMMO（不足 6）不等于不能单发。|
|常规射程 `F:204–243`、`D:324–350`|按 CLOSE / 其他非 OPEN（本局 BROKEN）/ OPEN：步枪、队长 **32/42/52**；MG **36/46/52**；狙击、赏金 **44/60/80**；霰弹 **12**、突击 **21**。直射先实体距离再眼到身体点，压力点要求三维距离 >0.2 且不超角色射程；超距可分别标 DIRECT/AREA_OUTOFRANGE。短枪区域开关可另加 6，不自动加给团队压力线。靠接近/换目标解除。|
|真实走廊 `F:273–342,351–64,421–26,558–79`，`PeekController.java:257–84,564`|NO_TARGET、NOLOS、UNLOADED、BLOCK、ALLY 含义不同。实体可见仍要检查通往具体点的方块与友军。中心受 BLOCK 才可能试上身，不能因友军阻挡而绕验。压制对报告点与散布终点双验；探头也要有合法通道与预算。等目标、友军、姿势或位置改变，禁止穿墙补火。|
|姿态与时序 `D:2597–2617,2749–51,3017–51`；`F:198–201,392–418`|前线暴露可直接压枪。正式射手需能射、站稳、已抬枪且非卧姿；未稳可重置 aimSince。`NEED_AIM/NEED_POSE/UNSETTLED` 是复合提示，不是最终拒因。直接路径需有效 sight、视点年龄≤10，clearShot 更要求本 tick 观察；常规延迟基值 10、谨慎 14、压制 7、警告 24，另有修正。非压制要 ADS，真实日志名 `AIM_ADS_WAIT`；AIM_READY 后还要复查目标与线。`OpenPronePolicy.java:8,30`、`OpenProne.java:97` 的 3 tick 低姿态稳定判定不是所有枪的固定开火延迟。|
|移动与辅助压制 `GunnerBrain.java:103–48`；D:2755–2800,2869–88,2923–44,2977–3059；`CoveringFire.java:16–43,60–80,103–124,141–181`|RUN/冲刺或 movement 不准射时不射。步行不是自动授权；有 ASSAULT_WALK 的正式 MOVE 也可压制，不仅是三种日志来源。WALKING_FIRE 要真实前进与锚枪，COVERING_FIRE 是支援者，COUNTER_TRANSFER 需要符合时效的转移观测，后两者不等于射手在跑。辅助压力通常看 ≤20 tick 报告、可用枪量、角色、空闲与节流；特定包线 MG +20、其他合格枪 +18，封顶 70，非全员扩射程。普通节流 +5、第三发 +16，同一枪另受 3 tick 条件；不是给任一超距者无限射击权。|
|伤员 `core/WithdrawalPolicy.java:5,9`、`core/WoundedPolicy.java:10,20–28`、`WoundedCombat.java:97–129,205–271`、`WoundedReserve.java:11–27`、`F:133–56,571–600`|≤30% 转伤员，可能 WOUNDED_RETREAT、后方或 LAST_STAND，非全禁。可见点射需当前本人视点；低姿态防卫压制另需报告/威胁、射线、枪态、ADS、弹量与支援条件，额度 spent<6；有效回执后奇数 +8、偶数 +80，弹耗不确定不能继续透支。该额度不能套到所有点射。特殊面积上限 96 也不是所有伤员实际射程。|
|装填 `F:43–67,93–123,160–66`；D:269–71,1927–99,2721–45,3331–38|空匣无条件不能开枪；service 还要获准才能开始装填。恢复常规要求空匣、无分工、硬掩体、不忙；在计划中要 RELOAD 与保留火力。低弹战术装填被拒不等于剩弹不可射。开放装填有单独命令、名单、支援、窗口（20/40）条件，另有独立野外换弹/伤员分支。REQUEST、DENY、START、完成不是同一件事。|
|实际发射与回执 `F:245–64,398–418,444–501,565–634`；D:2817–20,3052–60|进入部分尝试会先推 nextShot +2；TaCZ SUCCESS 才是成功射击，COOL_DOWN 等待、NEED_BOLT 拉栓、NO_AMMO 走维护、NOT_DRAW 重拔。点射组结束另有 18/压制 8/警告角色 48 等分支；普通步枪组上限 3、压制 9，再受传入预算约束。守线压制成功还可能设最早 +4/低弹 +6。不同分支不可机械相加；未确认耗弹不能给辅助射击记虚假回执。|

## 四、为什么同地图 r84 能打完？合并项有无反作用？

`docs/astra/visible-r84-hill-captain-e10351.log` L5、3197–98：从 40310 开打，+1301 红 3 蓝 0，90/54 发、30/15 中。实数 144 发：步枪压制/点射 60/23，MG 29/29，队长点射 3。蓝末发 MG a90a8b +1062 L2927；红步枪 800449 末发 +1145 L3004；**最后 100 tick 仍有红 MG caf4f3 四发**，+1299 L3192 瞄 6b2758，+1301 L3197 同一突击受敌弹死亡。日志支持末段有持续可用射手，不把具体子弹归属过度确定。该局仍有 CAPTAIN_SCREEN 19、TEAM_RECOVERY 166、LONG_GUN_HOLD 14、站点 RUN 12、反转移/掩护/行进 25/37/9，所以有这些事件本身不是停火的充分条件。

反看 r85：红步枪压制/点射 21/3、MG 12/16；蓝步枪 37/17、MG 17/12、队长点射 2。没有短枪实发；两支 MG 都死后仅局部步枪尚能发射。不能单凭两局断言某合并让胜负逆转。

- **CaptainScreen**（`CaptainScreen.java:53,83–96,153`、D:750–52）选择/约束队长相对屏线的位置，不发布开火许可。可能间接改变距离，r85 蓝最后见于 +1610；独守走 `LeaderlessAdvance.java:217` 的 FREE。不能据队长超距就断言屏线把他永久锁住。
- **HillBound**（`HillBound.java:16–35`、`ShortRangeCombat.java:565–609`、`ForwardHold.java:151–60`、`SupportStation.java:465–74`）：短枪恢复需当前目视、健康、有弹、不忙且无危险；长枪异高候选仍要过站点前提、前线余量、距离和实际路径时限，步程上限 12。它既不会替空枪换弹，也不会绕过编组门。r85 f4b0ce 的 ownAge=-1 是采样值，不足以判定每次坡阶尝试；没有成功站点事件也不能证明执行过坡阶搜索。
- **旧局只作分型，不混入新统计**：按既有案例说明，r76 是纯长枪超距，r83 是红4蓝5、多次恢复无候选或名单受阻（+1133 末枪），r81 是 1v1 蓝霰弹反复同点、580 tick 静默（`FIRE_CADENCE_AUDIT.md:164,172–185`）。r85 的区别在于有一支**已经入射界并打空的枪**，当前恢复拒绝更早，不能把 r83 的无候选计数或 r81 的驻点时长当成本局原因。旧案例未重新跑局或全面复算。

## 五、先改什么，如何证伪

|优先级与风险|建议做的最小实验（本次均未改）|验收点|
|---|---|---|
|P0 低风险：补齐红方证据|只在连续沉默且无计划时，按成员采样 execute 的返回分支、direct 与 clearShot 既有结果、中心/上身、本人 sightAt、front、aimSince 重置来源、ADS、实际枪态和试射结果；不额外查询隐藏身体。|重现独守、41–42 格、坡脊、中心遮而上身通及反例。若 direct 与 clearShot 长期分歧，才试统一可见取点；否则修有证据的接管/重置。不能仅凭 NO_TEAM 强行射。|
|P1 高收益、中风险：空枪恢复|复现 4 个健康成员、2 伤员、唯一 PASS 空匣。先让空枪找安全换弹位，或让健康有弹枪先补位；若另设计无硬掩体装填，限定连续无火、无近期危险、有可靠遮护/接应、单人互斥、可中止，绝不伪造弹药或支援。|计空匣双 PASS 持续时长、首次装填 START/完成、后续实发。存在安全解时建议 200 tick 内出现装填/合法移位/射击之一；无解明确分类退避，不把每 20 tick 的 DENY 当进展。|
|P2 高收益、中高风险：拆分名单与防守门|将永久伤员、失联、避险和未加载分开；只试给完整且稳定的健康小组一次受限换位。单独允许 DEFENSIVE 下改善射界的横移/后移，不等于全队 FLANK；两因素分别开关和联合对照，优先非队长。|四组对照看 gate 是否开始检查、候选质量、落位新射界、恢复首枪、队长暴露和伤员损失。不为过门而把伤员算作支援。|
|P3 条件性：短枪、站点、姿态|给 WAIT 补候选拒因与距离收益；确认同点重复后再做有路径的有限重选。只有出现稳定 `ready ∩ PASS ∩ 有弹` 却持续因姿态中断，才局部放宽起瞄重置。|同中心双方换边、多局不同随机性；记录最长静默、>200/600 tick 次数、自然结束率、空转次数与真实命中。另跑 r84 型正常局防回归，不以更高发数单独判成功。|

**不动的门**：目标有效性、真实直射视线、压制观测时效与实际走廊、友军/未加载阻挡、枪械与弹耗、换弹/拉栓/冲刺互斥、重伤保护、无合法路径不强冲。不要把 floor 降到 0、把全员射程拉到观察范围、用计时器定期强扣扳机，或把 warning/个人枪算成团队掩护。r85 没有证明 ADS 普遍太慢，也没有证据支持“持盾循环”。

### 复核口径

PowerShell 逐行 `[IO.File]::ReadLines`，用正则 `(\w+)=(\S+)` 解析本报告用的标量，保留原行号；按 `tick−42125` 取 r85 两个闭区间，遇 RESULT 即停止。按 `squad/event/member/reason`、`member/rounds/ready/direct/area/reasons` 及 `link/ownAge/hardCover/aiming/fit/canFire/sprint/cooldownMs/nextShot/draftDuty/delay` 组合分桶，保留首末行与计数；不按含 FIRE 子串匹配。r84 单独 `tick−40310`，末百 tick 取 `1201<t≤1301`。报告引用的计数是日志事件与快照，不是每 tick 测量值，更不是“如放开该门就会多打多少发”。

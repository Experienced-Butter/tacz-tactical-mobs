# Astra P1计划撤销根因与第二套真实返程/受伤撤销证据

## 1. Astra代码：精确定位P1首条返程撤销

`astra-p1-rejoin-continuity`（新隔离分支基于0ecddf3）提交`7b718f9`→main `a59fefa`，20完整响应步/上下文约195K。

- 复盘`docs/astra/live-wave5-rejoin-movement-8715.log`：两队118804签发HOLD、until=118852；红118822重发仍保留原截止；蓝换弹者118844才开始返程，因此只剩8tick。118852蓝计划age48/48、红30/30，第一失败校验均为**PLAN_EXPIRED**。这是HOLD租期正常到期导致返程立即停，不是返程60tick上限，也无须假设其他条件同时变化；不能因此自动延租/重签/继续授权。
- 新增`core/team/TeamPhaseValidity`枚举`CURRENT/PLAN_MISSING/PLAN_NOT_STARTED/PLAN_EXPIRED/ISSUER_MISSING/CAPTAIN_LOST/CAPTAIN_CHANGED/FOCUS_LOST/FOCUS_CHANGED/ISSUER_UNLINKED/ROSTER_CHANGED`，按原`current()`短路顺序拆分，只读不作授权。`TeamPhaseDirector.current`委托它；计划撤销时返程结束日志共享具体原因而非复合`lease_roster_or_focus`；`TEAM_PHASE_END`追加`until=issued+leaseTicks`。不改变到期时间、停止时机、WALK或安全门。
- 新增`TeamPhaseValidityTest`4项，未改旧测试。主线cherry-pick后强制`gradlew.bat test build --offline --console=plain --rerun-tasks`：exit0，**121套件/743项，0失败/错误/跳过**；JAR **781,106字节**，SHA-256 `5A48E2F55270895D974A5348CE375F681701714447BB2918037DFA3BD6EEEAE3`。后者尚未实机跑，下一局才可直接看到`PLAN_EXPIRED`等新原因。

## 2. 第二套真实专服：COMPLETED→返程1tick→真实枪伤UNFIT

原始日志：[live-wave5b-rejoin-unfit-9876.log](../astra/live-wave5b-rejoin-unfit-9876.log)。运行于已含P3 approach修复的`26b67d6`构建（JAR779415/7154E348…），人工岛line_infantry镜像显式`openReload=true,walk=true`。红`489785`蓝`562b3c`，约486s到开战约9876tick手动停：红4蓝6、红70.50/168蓝127/168、红57发7中蓝107发16中；FIRE164、TEAM_SHOT129、DAMAGE42、DEATH4、无自然结果。

### 换弹成功与返程

- tick127895蓝`562b3c` RIFLEMAN `625299`，M4A1低弹获真实`OPEN_RELOAD_GRANT request=1 command=cc7e668c-f43a-468b-9dd5-4ac13be15965`，coverer MG `d4dc2911`，standoff42.41 target48.41 goal`XZ[22.9396,102.5765]` deadline127935。
- 38条装填tick全部`WALK_INTENT, reloading=true, sprint=false, sameStack=true, aiming=false`；真实`END COMPLETED`（127933，progress5.02 pos23.00,101.65），窗口`shotTicks=9,suppressionShots=9,directShots=0`，均为其他coverer真实压制。
- tick127934 `OBSERVED sameStack=true before=10 after=31 gained=true elapsed=39 matched=true range=42 canFire=true sameFocus=true observedXZ=47.56`，同tick`RETURN_REQUEST/START`：startXZ23.5130,96.6039 threatXZ27.5661,54.3887 weaponRange42，pos23.00,62,101.73 range47.56。
- 唯一`RETURN_TICK`（127934）`armedCover=true travelled=0.00 remaining=5.15 range=47.56`。
- tick127935真实`DAMAGE`两次：`tacz.bullet via=PROJECTILE attacker=RIVAL sourceSquad=489785 amount=4.80 health=19.20`，随后`amount=1.20 health=18.00`，均pos23.07,62,101.77。20健康门以下，同一tick`RETURN_END reason=UNFIT pos23.07,62,101.77 travelled=0.09 elapsed=1`；`TEAM_PHASE_END plan=127894 reason=return_replan`。这是**返程移动中真实受伤撤销**，区别于trial4在早期换弹阶段受伤；未发生60tick超时或计划到期。
- 与第一套返程（move0.91/8tick因计划到期）合计，真实返程目前覆盖：健康完成增弹后启动、真实WALK移动与armedCover（0.91格）、计划到期撤销、返程中受伤撤销。尚无自然`IN_RANGE/ARRIVED`结束；所有返程后`FIRE/TEAM_SHOT/DAMAGE`复出仍0。

### P3 approach修复首次真实命中

- `TEAM_EXPOSURE_OFFER_REJECTED=5`，全为红队长`e67d48`：tick127781 `reasons=APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`；随后127785/127789/127793/127795为`PINNED`。
- 第一条证明新两点approach预检在真实候选上拒绝会提前失去头遮挡的右侧路线，且未占用/授权；无`OFFER_ACCEPTED`、`OUTBOUND`、`EARLY`、`TEAM_EXPOSURE`，所以没有侧探实弹正向，也没有另一侧成功样本。候选被安全拒绝是正确负例，不是出弹成果。

### 其他

- `TEAM_COMMAND_GAP=964`，`TEAM_RECOVERY_SCAN=1`；P4 `PROXIMITY_SCAN`存在但CQB_*仍全0。P2/P4目标未完成。
- 最新main `a59fefa`领先40提交，未推送、未部署；任务板继续保持in_progress，目标active。下一次实机可用新`TeamPhaseValidity`区分到期/焦点/名册，并寻找换弹完成时计划仍有足够剩余时间、换弹者不再中弹的真实窗口；不得放低20血、early、真实回执或延长计划来凑正向。

## 3. 最新`a59fefa`构建真实回归：新的原因码/P3预检均实际生效

原始日志：[live-wave6-validity-reasons-9862.log](../astra/live-wave6-validity-reasons-9862.log)。使用含`TeamPhaseValidity`的main a59fefa（JAR781106/SHA-5A48E2F5…）在同人工岛line_infantry镜像显式开启双开关。红`1c8dc7`蓝`4802ba`，约486s到开战约9862tick手动停：红5蓝6、红72.13/168蓝114.50/168、红51发8中蓝109发14中；`FIRE=160,TEAM_SHOT=69`（SHOT59/LAST_SHOT10）、DAMAGE43、DEATH3、无ARENA_RESULT。

- 本局`OPEN_RELOAD_REQUEST=0`，没有GRANT/RETURN新样本；P1已有两套真实成功换弹→返程移动/撤销证据仍是上一文档所述，不新增复出实弹。
- `TEAM_PHASE_END.reason`真实分布：`PLAN_EXPIRED=3`（每条带`until`，例如tick137960 until137960、138092 until138092、138141 until138141）、`ROSTER_CHANGED=1`、`captain_down=1`、`arrived=1`、`pinned_or_defensive=1`、`no_command_or_observation=1`、`gun_or_health=1`。不再全部混为`lease_roster_or_focus`，且到期仍立即停止，没有延租/越权。
- P3 `TEAM_EXPOSURE_OFFER_REJECTED=8`：2条`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`（tick137930、137983，均为红`b4935b`），6条`PINNED`。与上一局1条合计，新approach预检已在真实专服三次拒绝明确提前失去头遮挡的RIGHT路线；仍无OFFER_ACCEPTED/OUTBOUND/attempt，所以P3实弹正向仍0，拒绝不计正向。
- P2 `TEAM_RECOVERY_SCAN=80`全为红`1c8dc7 NO_ADJACENT`；`TEAM_COMMAND_GAP=588`。再次说明当前瓶颈包含真实地形无硬障碍邻接格，不能归因于96/32预算；自然终局未证。
- P4 `PROXIMITY_SCAN=200`全`OUTSIDE_ENVELOPE`（OPEN102、NO_CAPTAIN98），CQB_*全0。真实CQB正向仍0。
- 本轮仅主线验收，无新增Astra代码。最新代码提交a59fefa、文档/证据提交随后；未推送/未部署、无Java进程，目标active。

## 4. 第15轮追加两局：自然授予未出现，但原因码与approach拒绝继续复现

两局均使用最新main含`TeamPhaseValidity`与P3 approach修复的同一JAR（781106字节/SHA-5A48E2F5…），显式`openReload=true,walk=true`，人工岛line_infantry镜像真实部署后清内部墙；各运行约486s/9872tick以内后手动停，无自然终局。均为随机窗口未获合法GRANT，不构成返程或出弹失败样本。

- 第1局红`e2390b`蓝`aec44b`，开战约9841tick：红4蓝5、红42.50/168蓝108/168、红49发11中蓝114发20中；FIRE163/TEAM_SHOT113/DAMAGE58/DEATH5。日志[live-wave7-no-grant-9841.log](../astra/live-wave7-no-grant-9841.log)。`OPEN_RELOAD_REQUEST=25, GRANT=0`：蓝MG `aec44b` `UNSAFE_ROUTE cover=UNAVAILABLE safe=false`22次、`BUSY cover=UNAVAILABLE safe=false`3次。`TEAM_COMMAND_GAP=870`：红`e2390b`有弹299/UNFIT96；蓝`aec44b`有弹380/空匣95。P3 `OFFER_REJECTED=8`：`LANE_ALLY|NOT_SINGLE_STEP`5、`FIRING_POINT|NOT_SINGLE_STEP`3；无ACCEPTED/OUTBOUND/TEAM_EXPOSURE射击。P2 `TEAM_RECOVERY_SCAN=0`（本局无抽样起点）；P4 CQB全0。
- 第2局红`da7aec`蓝`a5f69b`，开战约9872tick：红4蓝3、红84.71/168蓝54/168、红62发20中蓝108发13中；FIRE170/TEAM_SHOT129/DAMAGE60/DEATH7。日志[live-wave7b-no-grant-9872.log](../astra/live-wave7b-no-grant-9872.log)。`OPEN_RELOAD_REQUEST=16, GRANT=0`：全为红CAPTAIN `da7aec` `NO_COVERAGE cover=UNAVAILABLE safe=true`。`TEAM_COMMAND_GAP=291`，`TEAM_RECOVERY_SCAN=93`：红`da7aec NO_ADJACENT=91, ENDPOINT_FILTERED=1`，蓝`a5f69b NO_ADJACENT=1`；继续说明采样中的真实掩体供给不足。P3 `OFFER_REJECTED=4`，**全为`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`**，无ACCEPTED，真实出弹仍0。P4 `PROXIMITY_SCAN=200`全`OUTSIDE_ENVELOPE`（OPEN104/NO_CAPTAIN96），`CQB_*`全0。
- 第2局`TEAM_PHASE_END.reason`真实分布：`PLAN_EXPIRED=5, ROSTER_CHANGED=1, FOCUS_CHANGED=2, arrived=2, pinned_or_defensive=1, gun_or_health=3`。新增`FOCUS_CHANGED`首次真实出现，证明复合原因已可细分。加上前两次approach拒绝，累计7次真实候选被预检拒绝，仍无另一侧合法获准或实弹；这是安全负例，不是P3正向成果。
- 最新main仍为a59fefa代码；这两个原始日志随后提交。无Java残留、未推送/未部署，目标active，等待下一轮真实健康且租期/焦点存续/候选合法窗口。

## 5. 第16轮：两局均未形成合法P1窗口，P3/P2真实瓶颈持续

仍用同一最新构建a59fefa（JAR781106/5A48E2F5…），人工岛line_infantry镜像显式双开，各约487s到开战约9875/9903tick手动停，无自然终局。两局均未改变代码或门槛。

- 第1局红`facaaa`蓝`783956`，约9875tick：红5蓝3、红97.50/168蓝43.25/168、红126发21中蓝79发12中；FIRE205/TEAM_SHOT97/DAMAGE63/DEATH6。日志[live-wave8-no-request-9875.log](../astra/live-wave8-no-request-9875.log)。`OPEN_RELOAD_REQUEST=0, GRANT=0`，旧硬掩体换弹拒绝`NO_HARD_COVER=954`，没有进入开放换弹请求；`TEAM_COMMAND_GAP=782`（红有弹300/空匣190；蓝有弹194/UNFIT98）。P3 `OFFER_REJECTED=13`：`LANE_ALLY|NOT_SINGLE_STEP=8`、`FIRING_POINT|NOT_SINGLE_STEP=5`，无ACCEPTED/TEAM_EXPOSURE射击。P2本局`TEAM_RECOVERY_SCAN=0`。CQB全0。
- 第2局红`6165ee`蓝`a3ff20`，约9903tick：红2蓝7、红42.50/168蓝133.08/168、红35发5中蓝133发21中；FIRE168/TEAM_SHOT141/DAMAGE47/DEATH5。日志[live-wave8b-no-grant-9903.log](../astra/live-wave8b-no-grant-9903.log)。`OPEN_RELOAD_REQUEST=29, GRANT=0`：蓝MG `a3ff20 NO_COVERAGE`18次、蓝RIFLEMAN `a3ff20 NO_COVERAGE`11次；`TEAM_COMMAND_GAP=200`。P3本局无offer/reject事件。P2 `TEAM_RECOVERY_SCAN=79`全为蓝`NO_ADJACENT`。P4 `PROXIMITY_SCAN=200`全`OUTSIDE_ENVELOPE`（OPEN102/NO_CAPTAIN98），CQB全0。
- 两局`TEAM_PHASE_END.reason`继续细分真实生效，包括`PLAN_EXPIRED`合计8、`ROSTER_CHANGED`4、`FOCUS_CHANGED`2、`captain_down`2、`gun_or_health`7、`pinned_or_defensive`2等；没有自动延租或越权。
- 证据说明实验命中率波动：截至本轮已有健康成功换弹→返程0.91格与0.09格两套真实样本，但之后连续多局只出现无请求/无授予；不因此放宽任何NO_COVERAGE/HARD_COVER/UNSAFE_ROUTE/健康门。真实复出开火、P3实弹出弹、CQB正向及自然终局仍待完成。

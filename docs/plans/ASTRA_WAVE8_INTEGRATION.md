# Astra P1续行可达性修订：正式直射新回执与如实未触发边界

## 1. 前版为何在真实样本上不可达

前版`a600b83`/main292be43由`astra-p1-rejoin-successor`实现：新HOLD紧邻到期后tick建立，但要求新计划在创建时已有独立正式`SUPPRESS`岗。主线用唯一真实“计划到期”样本复盘发现该门无法通过：

- `docs/astra/live-wave5-rejoin-movement-8715.log`：旧plan118804到期118852，下一tick新plan118853（minFire1）岗位是返程者10379c OVERWATCH、CAPTAIN912189 **AIMED_FIRE**、MG1ca91a **OVERWATCH**，其余OVERWATCH；**无SUPPRESS岗**。
- 既有review于118856发现MG `DIRECT center=PASS`，118859 `TEAM_HOLD_REISSUE prior=118853 plan=118859 until=118901 minimumFire1`；新plan118859把MG1ca91a提升为**AIMED_FIRE**（不是SUPPRESS）；118863/118867/118869是CAPTAIN912189以`AIMED_FIRE`真实打出SHOT/SHOT/LAST_SHOT。此路径没有产生SUPPRESS。
- 因此旧`acceptsSuccessor`要求新计划`anyMatch(SUPPRESS&&activeFire)`在真实plan118853创建当tick就必然`successor_ineligible`，纯测试通过也无法实际续行。这是可达性缺陷，不是实机证明成功或失败。

## 2. Astra修订`c7a2a38`→main `dbe7467`

`astra-p1-successor-v2`在独立worktree接手。它在第20个完整响应步骤遇`INVALID_REQUEST`，但上下文约45%且未完成；按用户最新“断联后等待再由同一代理继续、上下文未满继续真实任务”的指示，主线确认其`TeamPhaseDirector.java`有35行未提交修改后向同一Astra发继续指令，最终累计37步交卷，未另开重复代理。

设计变化（独立flag仍默认关闭、仅WALK+arena）：

- 岗位资格：新HOLD请求仍需同指挥/指挥官、同焦点、冻结roster一致、紧邻下一tick、返程者OVERWATCH；其他正式`AIMED_FIRE`或`SUPPRESS`岗在目标扇区独立满足minimumFire即可让返程者原地等待。任何成员岗位RELOAD、表不完整、无足够其他正式射手都拒绝。返程者不参与support计数。
- 真实回执：普通返程与原到期检查仍**只认正式SUPPRESS**回执；仅在successor处于跨计划等待/恢复，并且回执由新计划签发后，才额外接受其他正式`AIMED_FIRE`岗以`intent=AIMED_FIRE`打出的真实SHOT/LAST_SHOT。`SUPPRESSIVE_CONTINUE`、非正式枪声、旁队/自身/出击、旧计划、错误职责或过期回执都不行。
- 标记准确：AIMED_FIRE回执记`support=DIRECT_FIRE`，SUPPRESS回执记`SUPPRESSIVE_FIRE`；不把直射称为压制。`OPEN_RELOAD_RETURN_SUCCESSOR`增加`shooter/support/shotTick`，事件原因改`WAIT_NEW_COVER/RESUME_NEW_COVER`。
- 新计划仍需清空旧orders/shotHands/coverShots；等待中静止，最多8tick；若枪声发生在第8个等待tick，可在下一更新（expired+9）观察到并恢复，绝不再晚；恢复后仍需近8tick内真实新鲜回执。总60tick/8格不重置、最多跨一次、健康/路径/命令/同枪等门不变。
- 新增`RejoinSuccessorCoverTest`6项与更新纯策略，覆盖单独AIMED队长满足floor不制造suppressor、只有其他正式同焦点火力可计数、坏表不覆盖指挥官/名册/压力/邻接、direct只opt-in且绝不武装普通返程、过期/旁队/错职责/自身不能resume、8tick窗口边界。

## 3. 主线集成验证

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **123套件、756项，0失败/0错误/0跳过**（前122/750+6项新测试）。
- JAR：**788,104字节**。
- SHA-256：`4AC01DED9F546804BB76B89A97F0B6B9652E6EB015D007884C3CAF66FF857B42`。
- 最新代码提交`dbe7467`；未推送、未部署。

## 4. 修订版首局真实专服：仍未触发续行

原始日志：[live-successor-v2-no-grant-11056.log](../astra/live-successor-v2-no-grant-11056.log)。三开关显式开启，红`d153e3`蓝`d00263`。约546s到开战约11056tick手动停，无自然终局：红4蓝5、红67.25/168蓝93.50/168、红62发12中蓝126发18中；FIRE188/TEAM_SHOT139/DAMAGE56/DEATH5。

- `OPEN_RELOAD_REQUEST=30, GRANT=0`：蓝RIFLEMAN `NO_COVERAGE cover=UNAVAILABLE safe=true`9次、蓝MG `UNSAFE_ROUTE cover=UNAVAILABLE safe=false`21次。`OPEN_RELOAD_RETURN_*=0`及`OPEN_RELOAD_RETURN_SUCCESSOR=0`；新直射支撑逻辑尚未在真实GRANT/到期路径执行，因此只证明构建与测试通过，不能称为真机续行成功。
- `TEAM_COMMAND_GAP=977`：红有弹330/空匣106/UNFIT1；蓝有弹325/空匣215。`TEAM_RECOVERY_SCAN=1`红`ENDPOINT_FILTERED`。
- P3 `OFFER_REJECTED=8`全`FIRING_POINT|NOT_SINGLE_STEP`；无OFFER_ACCEPTED/TEAM_EXPOSURE射击，真实出弹仍0。P4 `PROXIMITY_SCAN`存在但CQB_*全0，真实CQB正向仍0。
- 仍需真实健康窗口：核对`OPEN_RELOAD_RETURN_SUCCESSOR PLAN_EXPIRED → WAIT_NEW_COVER → RESUME_NEW_COVER`、同计划独立`TEAM_SHOT`的shooter/shotTick/support=DIRECT_FIRE或SUPPRESSIVE_FIRE、等待期间无移动、恢复后位置缩短与预算不重置，以及最终IN_RANGE/ARRIVED后正常planner真实复出FIRE/TEAM_SHOT/DAMAGE。关闭开关和非arena对照仍待实机/回归确认。目标active、任务板in_progress。

## 5. 第21轮修订版追加两局：仍无合格触发窗口

同一`dbe7467`修订构建/JAR788104/4AC01DED…，三开关、同人工岛与line_infantry镜像，各约545s到开战约11042/11036tick手动停，无自然终局。两局均无GRANT，`OPEN_RELOAD_RETURN_SUCCESSOR=0`，未实际执行新直射支撑。

- 第1局红`6c157d`蓝`072357`，约11042tick：红5蓝6、红83.25/168蓝121.25/168、红48发7中蓝105发15中；FIRE153/TEAM_SHOT125/DAMAGE41/DEATH3。日志[live-successor-v2-no-grant-11042.log](../astra/live-successor-v2-no-grant-11042.log)。`OPEN_RELOAD_REQUEST=2`，均蓝MG `BUSY cover=UNAVAILABLE safe=true`；无GRANT/RETURN。`TEAM_COMMAND_GAP=1188`：红有弹540；蓝有弹541/空匣107。`TEAM_RECOVERY_SCAN=1`红`NO_ADJACENT`。P3 `OFFER_REJECTED=5`：3次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`、2次`PINNED`，无ACCEPTED/实弹。P4 `PROXIMITY_SCAN=224`，CQB全0。
- 第2局红`69bb9e`蓝`8362c7`，约11036tick：红2蓝5、红39.75/168蓝100.75/168、红95发11中蓝111发22中；FIRE206/TEAM_SHOT131/DAMAGE60/DEATH7。日志[live-successor-v2-no-request-11036.log](../astra/live-successor-v2-no-request-11036.log)。`OPEN_RELOAD_REQUEST=0`；旧硬掩体换弹请求`NO_HARD_COVER=529`，没有进入开放换弹。`TEAM_COMMAND_GAP=762`：红有弹215/UNFIT1；蓝有弹439/空匣106/UNFIT1。`TEAM_RECOVERY_SCAN=1`红`NO_ADJACENT`。P3 `OFFER_REJECTED=2`全`LANE_ALLY|NOT_SINGLE_STEP`，无接受/实弹。P4 `PROXIMITY_SCAN=224`：OPEN8/NO_CAPTAIN216，CQB全0。

截至本轮修订版累计两局正常回归均无合格GRANT；连同前版四局，共六局显式successor启用均没有得到可执行续行的真实窗口。不能据此评价可达性修复在实机上的恢复率，也不能将任何授权/移动/计划重发当作复出实弹；需继续等待健康低弹、独立压制或直射覆盖、计划租期与返程同时满足的真实局。

## 6. 第22轮修订版追加一局：仍无GRANT

原始日志：[live-successor-v2-no-grant-11063.log](../astra/live-successor-v2-no-grant-11063.log)。同一dbe7467构建/JAR788104/4AC01DED…，红`d9a98e`蓝`f0b70c`，约546s到开战约11063tick手动停，无自然终局：红6蓝3、红105.21/168蓝43.50/168、红103发21中蓝48发10中；FIRE151/TEAM_SHOT139/DAMAGE59/DEATH5。

- `OPEN_RELOAD_REQUEST=22, GRANT=0`：蓝CAPTAIN `f0b70c UNSAFE_ROUTE cover=UNAVAILABLE safe=false`4次、红CAPTAIN `d9a98e NO_COVERAGE cover=UNAVAILABLE safe=true`10次、红RIFLEMAN `d9a98e UNSAFE_ROUTE cover=UNAVAILABLE safe=false`8次。`RETURN_*`及`OPEN_RELOAD_RETURN_SUCCESSOR=0`。
- `TEAM_COMMAND_GAP=321`全蓝`f0b70c`有弹215/UNFIT106。`TEAM_RECOVERY_SCAN=104`：蓝`f0b70c NO_ADJACENT=2`、红`d9a98e NO_ADJACENT=102`。P3本局无offer接受/拒绝事件；P4 `PROXIMITY_SCAN=225`全远距（OPEN117/NO_CAPTAIN108），CQB全0。
- 修订版累计三局正常回归仍无合格GRANT；连同前版四局共七局显式successor启用均无可执行续行窗口。无新增Astra代码，JAR不变；未推送/未部署、无Java进程，目标active，继续不把未触发写成续行成功或失败。

## 7. 第23轮修订版追加两局：仍零授予，连续无窗口已跨多轮

同一dbe7467修订构建/JAR788104/4AC01DED…，三开关、同人工岛line_infantry镜像，各约546s到开战约11051/11058tick手动停，无自然终局。两局均`OPEN_RELOAD_REQUEST>0`但GRANT0，故`RETURN_*`、`OPEN_RELOAD_RETURN_SUCCESSOR`全0，修订后的正式直射支撑仍从未实机执行。

- 第1局红`5fed7d`蓝`f13a7a`，约11051tick：红5蓝4、红89.91/168蓝76/168、红87发15中蓝120发14中；FIRE207/TEAM_SHOT189/DAMAGE53/DEATH5。日志[live-successor-v2-no-grant-11051.log](../astra/live-successor-v2-no-grant-11051.log)。`OPEN_RELOAD_REQUEST=41`：蓝MG `f13a7a NO_COVERAGE cover=UNAVAILABLE safe=true`12次、红RIFLEMAN `5fed7d UNSAFE_ROUTE cover=UNAVAILABLE safe=false`29次。`TEAM_COMMAND_GAP=434`全蓝`f13a7a`：有弹325/空匣107/UNFIT2。P2 `TEAM_RECOVERY_SCAN=103`全红`NO_ADJACENT`。P3 `OFFER_REJECTED=3`全`PINNED`，无接受/出弹。P4 `PROXIMITY_SCAN=225`全远距（OPEN117/NO_CAPTAIN108），CQB全0。
- 第2局红`33a15e`蓝`c834c2`，约11058tick：红7蓝3、红121.47/168蓝46.25/168、红105发21中蓝93发8中；FIRE198/TEAM_SHOT156/DAMAGE55/DEATH4。日志[live-successor-v2-no-grant-11058.log](../astra/live-successor-v2-no-grant-11058.log)。`OPEN_RELOAD_REQUEST=38`：红`33a15e` MG36次、CAPTAIN2次，全`UNSAFE_ROUTE cover=UNAVAILABLE safe=false`。`TEAM_COMMAND_GAP=333`全蓝`c834c2`：有弹116/空匣108/UNFIT109。P2 `TEAM_RECOVERY_SCAN=102`全红`NO_ADJACENT`。P3 `OFFER_REJECTED=8`：2次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`+6次`PINNED`，无接受/出弹。P4 `PROXIMITY_SCAN=225`全远距（OPEN115/NO_CAPTAIN110），CQB全0。
- 修订版dbe7467累计六局真实回归均无合法GRANT；前版a600b83显式启用五局中仅一局GRANT但队友/队长受伤导致租约在物理装填完成前撤销，未产生RETURN_START。因此两版共十一局显式successor启用没有可执行跨计划续行样本。自然窗口在当前固定实验场景中过稀，不能靠继续放宽门槛解决；不得声称任何实机改善。仍保留全套离线构建/测试、原始日志和限制作为交付，不推送/不部署。目标active，等待最后轮次处置。

## 8. 用户重新授权继续后的新目标首局

旧目标在24轮后blocked且无法resume；用户要求继续并手动删除旧目标后，新目标`goal-74f3d774-adfb-45eb-953c-ddf3de61f2cb`已active创建，验收标准保持不变。

最新修订构建dbe7467/JAR788104/4AC01DED…，三开关显式启用，红`28ced6`蓝`7f73e7`，人工岛line_infantry镜像约546.5s到开战约11310tick手动停，无自然终局：红2蓝5、红48/168蓝69.25/168、红66发16中蓝141发19中；FIRE207/TEAM_SHOT170/DAMAGE65/DEATH7。日志[live-successor-v2-no-grant-11310.log](../astra/live-successor-v2-no-grant-11310.log)。

- `OPEN_RELOAD_REQUEST=28, GRANT=0`：蓝步枪`7f73e7 HARD_COVER_FIRST cover=REACHABLE safe=false`25次、蓝MG同类3次。旧硬掩体可达优先仍正确生效；无GRANT/RETURN_SUCCESSOR。
- `TEAM_COMMAND_GAP=763`：红`28ced6`有弹116/空匣107；蓝`7f73e7`有弹324/空匣108/UNFIT108。
- `TEAM_RECOVERY_SCAN=4`：红`28ced6 PROBES=1, ENDPOINT_FILTERED=1`；蓝`7f73e7 NO_ADJACENT=2`。至少红队一采样attempt产生探路候选，但未据此声称到达/终局改善。
- P3本局无offer接受/拒绝；P4 `PROXIMITY_SCAN=231`（OPEN12/NO_CAPTAIN219），CQB全0。无新Astra代码，修订版仍未获得可执行successor实机证据。

## 9. 新目标Round 1／256回归

原始日志：[newgoal-r1-no-grant-11265.log](../astra/newgoal-r1-no-grant-11265.log)。同一修订构建dbe7467/JAR788104/4AC01DED…，三开关、line_infantry镜像，红`4b16bc`蓝`f763c5`，约546s到开战约11265tick手动停，无自然终局：红5蓝4、红79.96/168蓝72/168、红78发17中蓝144发14中；FIRE222/TEAM_SHOT207/DAMAGE57/DEATH5。

- `OPEN_RELOAD_REQUEST=34, GRANT=0`：蓝`f763c5` MG14次、CAPTAIN3次、RIFLEMAN10次均`HARD_COVER_FIRST cover=REACHABLE safe=false`；红CAPTAIN `4b16bc NO_COVERAGE cover=UNAVAILABLE safe=true`7次。`RETURN_*`与`OPEN_RELOAD_RETURN_SUCCESSOR=0`；修订后的直射支撑仍未实机执行。
- `TEAM_COMMAND_GAP=442`全蓝`f763c5`：有弹330/空匣112。`TEAM_RECOVERY_SCAN=105`：红`4b16bc PROBES=1, NO_ADJACENT=104`；仅证明一次采样产生探路候选，未证明到达或终局改善。
- P3 `OFFER_REJECTED=3`全`PINNED`，无接受/实弹；P4 `PROXIMITY_SCAN=229`全远距（OPEN119/NO_CAPTAIN110），CQB全0。
- 无新代码提交，仅追加真实原始证据；无Java残留、未推送/未部署。新目标active，继续等待健康且无硬掩体优先、有独立新真实回执的合法窗口。

## 10. 新目标Round 2／256回归

原始日志：[newgoal-r2-no-grant-11096.log](../astra/newgoal-r2-no-grant-11096.log)。同一修订构建dbe7467/JAR788104/4AC01DED…，三开关、line_infantry镜像，红`f4c736`蓝`2aad7e`，约546s到开战约11096tick手动停，无自然终局：红4蓝5、红68.50/168蓝90.50/168、红91发14中蓝112发16中；FIRE203/TEAM_SHOT165/DAMAGE55/DEATH5。

- `OPEN_RELOAD_REQUEST=22, GRANT=0`：全为蓝MG `2aad7e NO_COVERAGE cover=UNAVAILABLE safe=true`；`RETURN_*`及`OPEN_RELOAD_RETURN_SUCCESSOR=0`，修订直射支撑仍未实机执行。
- `TEAM_COMMAND_GAP=976`：红`f4c736`有弹330/空匣106；蓝`2aad7e`有弹432/空匣108。`TEAM_RECOVERY_SCAN=2`：蓝`ENDPOINT_FILTERED=1, NO_ADJACENT=1`；未证明到达或自然终局改善。
- P3 `OFFER_REJECTED=9`：6次`PINNED`、3次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`；无OFFER_ACCEPTED/TEAM_EXPOSURE射击，真实出弹仍0。P4 `PROXIMITY_SCAN=227`全远距（OPEN10/NO_CAPTAIN217），CQB全0。
- 无新代码，仅原始证据与文档；未推送/未部署、无Java进程。新目标继续active。

## 11. 新目标Round 3／256回归

原始日志：[newgoal-r3-no-request-11145.log](../astra/newgoal-r3-no-request-11145.log)。同一修订构建dbe7467/JAR788104/4AC01DED…，三开关、line_infantry镜像，红`551dd5`蓝`07fe1d`，约545s到开战约11145tick手动停，无自然终局：红4蓝5、红79.50/168蓝97.50/168、红43发12中蓝91发15中；FIRE134/TEAM_SHOT87/DAMAGE51/DEATH5。

- `OPEN_RELOAD_REQUEST=0`，无GRANT/RETURN/SUCCESSOR；本局没有进入开放换弹请求。`TEAM_COMMAND_GAP=1000`：红`551dd5`有弹445；蓝`07fe1d`有弹334/空匣110/UNFIT111。
- `TEAM_RECOVERY_SCAN=0`；P3 `OFFER_REJECTED=11`全`FIRING_POINT|NOT_SINGLE_STEP`，无OFFER_ACCEPTED/实弹出弹。P4 `PROXIMITY_SCAN=227`全远距（OPEN5/NO_CAPTAIN222），CQB全0。
- 无新代码/强测变化；仅追加原始证据。目标active，继续真实窗口。

## 12. 新目标Round 4（外部中止，仅部分证据）与Round 5

### Round 4：监控工具调用被中止，仅抢救部分trace

原始部分日志：[newgoal-r4-interrupted.log](../astra/newgoal-r4-interrupted.log)。尝试请求8人编成被命令校验拒绝（最大7），同服务器改用7人成功开赛；轮次记法仍为7人line_infantry镜像，红`dd7e92`蓝`aa99c5`，三开关/修订构建不变。长监控调用被外部中止后`java`进程与RCON端口均已退出，因此该局没有计划中的手动停服点或自然结果。从最后ARENA_START切至最后记录约7207tick（361833→369040）：`OPEN_RELOAD_REQUEST=0, GRANT=0`；部分战斗记录FIRE157/TEAM_SHOT106/DAMAGE54/DEATH2。**这是被外部中断的不完整样本，不计入完整回归、失败率或自然终局。**

### Round 5：较短的7分钟完整手动停服局

原始日志：[newgoal-r5-no-grant-8688.log](../astra/newgoal-r5-no-grant-8688.log)。同一dbe7467/JAR788104/4AC01DED…，三开关、7人line_infantry镜像，红`828934`蓝`25bcaf`，约425s到开战约8688tick手动停，无自然终局：红3蓝7、红21/168蓝90.83/168、红63发11中蓝113发26中；FIRE176/TEAM_SHOT116/DAMAGE71/DEATH4。

- `OPEN_RELOAD_REQUEST=20, GRANT=0`：蓝`25bcaf` MG19次、RIFLEMAN1次，均`NO_COVERAGE cover=UNAVAILABLE safe=true`；无RETURN/SUCCESSOR。
- `TEAM_COMMAND_GAP=264`全红`828934`：有弹96/空匣83/UNFIT85。`TEAM_RECOVERY_SCAN=71`：红`ENDPOINT_FILTERED=1`、蓝`NO_ADJACENT=70`；未证明到达或终局改善。
- P3 `OFFER_ACCEPTED/OFFER_REJECTED=0`，无侧探实弹；P4 `PROXIMITY_SCAN=178`全远距（OPEN91/NO_CAPTAIN87），CQB全0。
- 无代码变化，仅追加原始证据；未推送/未部署、无Java残留。新目标active。

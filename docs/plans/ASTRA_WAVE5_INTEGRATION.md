# Astra P3候选修复与首次真实换弹后归队移动

## 1. P3真实轨迹后的代码修复

上一轮真实日志 [live-wave4-outbound-path-7464.log](../astra/live-wave4-outbound-path-7464.log)（红9a14d8/蓝63dec3，7464tick）首次触发新轨迹审计：3次合法OFFER_ACCEPTED、18条OUTBOUND、2条PATH_AUDIT、2次EARLY；三次`TEAM_EXPOSURE`均无attempt/SHOT。

- plan110652：6个STEP后VETO，实际从`26.64,62,59.68`向goal`25.50,62,59.50`前进到`26.00,62,59.62`；前一位置`26.12,62,59.64`仍`previousNow=COVERED`，到实际位置`HEAD_CLEAR`、`NOT_ARRIVED`、`shots=0`。`straightProtection=HEAD_CLEAR, axisProtection=HEAD_CLEAR, axisArrived=false, actualVsStartThreats=HEAD_CLEAR`，不是仅横漂或威胁更新造成。
- plan110701：5个STEP后retreat `floor_lost`，无射点VETO；为独立地板回执问题，不归因射点。
- plan110751：5个STEP后VETO到`26.05,62,59.60`，前一位置`26.17,62,59.60`COVERED，实际/直线/轴投影均HEAD_CLEAR、axisArrived=false，early age5。

`astra-p3-exposure`据此提交`3c27c07`→main `26b67d6`：原走廊预检没有验证进入出口格后直到0.32到位半径之前的保护。新增`PeekController.ARRIVAL_RADIUS`常量与`TeamExposureDirector.approachCheck`，沿起点至出口格心直线在距格心0.50、0.41处检查所有威胁站姿头/躯干射线；任一非COVERED就跳过该侧继续寻找，拒绝原因`APPROACH_RIGHT_HEAD_CLEAR`等。正式offer仅在原前置保护/单步/窗口重检全通过后调用，且只在`CoverCoordinator.reserve`之前；relief路线提示也只做拒绝。没有提高速度、提前解除early、改真实逐tick保护/到位/射程/最低火力。

- 新增`ExposureApproachTest`4项：真实两偏移的corner反例、边点覆盖但格内已暴露、另一侧仍可选且第二威胁否决、未知/空威胁fail-closed。
- 主线强制集成：`gradlew.bat test build --offline --console=plain --rerun-tasks` exit0，**120套件/739项，0失败/错误/跳过**；JAR **779,415字节**，SHA-256 `7154E348B525212F70951F9854F0F2DBFBA5B18F5A35CD6D73C9A2C876073C74`。

## 2. 最新构建真实专服：首个健康换弹后归队移动闭环片段

原始日志：[live-wave5-rejoin-movement-8715.log](../astra/live-wave5-rejoin-movement-8715.log)。人工岛恢复端部墙部署line_infantry镜像后清墙，JVM显式`openReload=true,walk=true`。红`d4163d`蓝`732add`，约426s到开战约8715tick手动停：红3蓝6、红32.66/168蓝118.14/168、红51发8中蓝153发22中；FIRE204、TEAM_SHOT193、DAMAGE55、DEATH5、无ARENA_RESULT。

### 真实成功后撤装填

- tick118805 蓝`732add` RIFLEMAN `10379c`，M4A1 mag5/30，`OPEN_RELOAD_GRANT request=1 command=d9cbf980-3b1b-45f0-af78-967cda4bb51c`，真实唯一coverer机枪手`1ca91acc`；standoff40.68 target46.68，后撤goal `XZ[20.5311,100.5144]`，deadline118845。
- 38条`OPEN_RELOAD_TICK`全部`movement=WALK_INTENT, reloading=true, sprint=false, sameStack=true, aiming=false, navActive=false`。位置从`21.44,62,94.58`退到`20.82,62,98.68`；第一条弹匣读数4（chambered），末条magazine30/phaseMs24仍在装填。
- 窗口内真实`OPEN_RELOAD_SHOT=6`，全部由其他队员`1ca91acc`打出`SUPPRESSIVE_BURST result=SHOT`，tick118810/816/822/828/834/840；换弹者没有射击。END `suppressionShots=6,directShots=0,shotTicks=6`。
- tick118843 `OPEN_RELOAD_END reason=COMPLETED`，`started=true progressAtLastMove=4.46 pos=20.81,62,98.81 reloading=false`。这是硬化后最新运行时首个健康自然COMPLETED，不再只是受伤撤销/旧代码样本。

### 首次真实同枪增弹后 RETURN_REQUEST→START→8 TICK移动→真实撤销

- tick118844 `OPEN_RELOAD_OBSERVED`：`sameStack=true before=5 after=31 gained=true elapsed=39 matched=true blocked=false range=42 duty=OVERWATCH canFire=true aiming=false sameFocus=true observedXZ=45.03`。
- 同tick `OPEN_RELOAD_RETURN_REQUEST`，command/request/member/focus与授权链相同，保存原起点`start=XZ[21.4352,94.5829]`、威胁`XZ[27.5651,54.3694]`、weaponRange42。
- 同tick `OPEN_RELOAD_RETURN_START`：`pos=20.80,62,98.89 range=45.03 weaponRange=42 travelCap=8.00`，即真实返程前已处于自身射程外。
- 连续8条`OPEN_RELOAD_RETURN_TICK`（tick118844–118851）全部`armedCover=true`，真实有正式SUPPRESS武器回执支撑；位置：
  - `118844 (20.80,98.89) range45.03 travelled0.00 remaining4.35`
  - `118845 (20.72,98.91) range45.07 travelled0.09 remaining4.39`
  - `118846 (20.72,98.84) range45.00 travelled0.16 remaining4.32`
  - `118847 (20.74,98.73) range44.88 travelled0.27 remaining4.20`
  - `118848 (20.76,98.59) range44.74 travelled0.42 remaining4.06`
  - `118849 (20.79,98.43) range44.58 travelled0.57 remaining3.90`
  - `118850 (20.81,98.27) range44.42 travelled0.74 remaining3.74`
  - `118851 (20.84,98.10) range44.25 travelled0.91 remaining3.57`
  - 全部WALK级MoveControl，实际累计位移0.91格/8tick，距离原起点从4.35缩到约3.57格；距威胁仅缩短0.78格，仍大于自身42格射程，尚未到达IN_RANGE或ARRIVED。
- tick118852 `OPEN_RELOAD_RETURN_END reason=lease_roster_or_focus pos=20.87,62,97.93 travelled=0.91 elapsed=8`。同tick红蓝两队旧计划均`TEAM_PHASE_END reason=lease_roster_or_focus`；蓝队另一成员`e6eafc`受伤至3.0但未死亡，本tick无CAPTAIN_DOWN/SQUAD_COMMAND_DISBAND。`current()`同时校验计划租期、issuer/captain、focus与linked名册，现有日志不能唯一区分哪项使旧计划失效；因此只可记为**所属计划失效触发的真实撤销**，不能说是队长阵亡、本人受伤或超时。

### 结束后正常规划接管，但没有复出实弹

- tick118853蓝新plan118853：该员`rounds=31/30, reload=false canFire=true`，`TEAM_ASSIGN duty=OVERWATCH`；`TEAM_HOLD_REVIEW reason=NO_QUALIFYING_LANE center=OUTOFRANGE upper=NOT_SAMPLED area=OUTOFRANGE`。后续plan118903/118926仍OVERWATCH，没有授予AIMED/SUPPRESS。
- 该成员整局`FIRE=25, TEAM_SHOT=24`全部发生在tick≤118795（换弹前）；返程8tick及结束后`FIRE=0, TEAM_SHOT=0`，对应`DAMAGE=0`。`afterEnd=0`。
- 结论：首次真实证明“健康同枪增弹→7项授权/回执条件→真实归队移动0.91格→有真实armedCover→所属计划失效立即撤销→新计划正常接管但不越距授权”。**仍非换弹后复出开火正向**；不能把已有旧枪声、授权或移动当复出实弹。

## 3. 其余路径

- P3 approach修复在本局没有OFFER_ACCEPTED/OFFER_REJECTED/OUTBOUND/PATH_AUDIT/EARLY，均为0；该修复尚未在真实专服触发其拒绝或另一侧成功，只通过离线测试。真实侧探出弹仍为0。
- P2 `TEAM_RECOVERY_SCAN=80`：红`NO_ADJACENT=1`、蓝`NO_ADJACENT=79`；`TEAM_COMMAND_GAP=0`。只说明本局采样恢复起点仍无硬障碍邻接格，不证明自然终局改善。
- P4 `PROXIMITY_SCAN=176`全`OUTSIDE_ENVELOPE gate=OPEN`；CQB_*全0。真实CQB正向仍0。
- 未推送、未部署；任务板task-10/11/12/13保持in_progress，目标active。下一次主线应使用最新26b67d6继续采P3候选预检，并针对“增弹健康返程但计划在8tick失效”设计不放权、不延命的安全验收；可考虑让单局HOLD/焦点保持足够长的受控真实场景，不得改写授权规则强凑开火。

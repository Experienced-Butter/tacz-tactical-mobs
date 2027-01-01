# 独存队长健康有弹时的自主接敌

## r48实机证据与限制

基线 `0f5a02f`，原始日志 `docs/astra/visible-r48-walls-contaminated-513037.log`（BLUE_WIN1991红0蓝3）。该局人工部署墙污染走位/平衡，不能用作干净场地或平衡基线；以下只作为独存者开火资格/弹药时序证据。

- 红队长0979ea最后存活：MG97bb77于96296阵亡后独存329tick到96625。整局30次成功FIRE，前15发95783–95941（M4A1 targetDist41.37）；独存后96296–96514无FIRE、无`NO_PLAN_ADVANCE`。
- 95984–96228离散READINESS：rounds15、fit=true、ready=true、aiming=false，reasons NEED_AIM|UNSETTLED|DIRECT_OUTOFRANGE|AREA_OUTOFRANGE；96442/96514受击降至重伤，96514才触发`WOUNDED_RETREAT`，96539到翼后，96556–96603以M4A1对50.55格真实压制15发，96605空匣换弹，96625阵亡。
- 根因：`LeaderlessAdvance.longGun`只含RIFLEMAN/MACHINE_GUNNER/SNIPER，不含CAPTAIN；独存CAPTAIN仍e.captain==自己，被排除在旧longGun wave/eligible之外。现有WoundedCombat只在≤30%重伤接管，因此健康有弹超距段无法自主接近。墙污染可能影响视线/位置，但不是“队长枚举被排除”的直接原因。

## 设计

- `LeaderlessAdvance.Scope`：`NONE / NO_PLAN / LEADERLESS / LONE_CAPTAIN`。长枪仍按原规则进入NO_PLAN或LEADERLESS；**竞技场内、角色CAPTAIN、正是e.captain、是加载的该Member、e.members.size()==1、未缺失、未进入WoundedCombat**时才为LONE_CAPTAIN。未加载队友仍计入成员数，不能通过加载缺失推断死亡；其他角色/多成员队伍/非CAPTAIN不获此权限。
- Scope封装个人转移资格：只按自身真实枪种非CLOSE；READY、健康/非危险/新鲜报告/有弹；`approach`要求真实距离>自身射程。NO_PLAN保持baseGunFree/NoPlanWindow原授权；LONE_CAPTAIN只用于真正独存者，不生成职务/命令/团队最低火力，也不替代WoundedCombat（重伤先由后者接管）。
- `TeamPhaseDirector.execute`在独存CAPTAIN时按8tick survey触发个人防御扫描/移动；从真实`cover.observed(...FRESH)`获取报告点，必须`CombatTarget.valid`、真实距离超自身射程、真实`FireControl.laneFrom`可通才走`LeaderlessAdvance.walk`；`walk`沿用已修复的真实RUN/短步pace/路径身份/到站停步/安全步检查。报告过期、焦点变化、伤重/空匣/换弹/冷却/无射线都拒绝。真实射程内不长途追；直接射控仍走原瞄准/冷却/真实TaCZ成功。
- `TeamPhaseDirector.update`在独存时保留自有RUN leg，避免`NO_TEAM deliberately clears noFireFocus`或NoPlan不满足每tick撤销；离开独存/有新有效计划/wounded/CQB等立即释放。旧`LeaderlessAdvance.wave(Role,...)`、`eligible`对普通CAPTAIN仍false，旧断言不变。
- 空匣时独存队长可按真实field reload服务自己（真实startReload/观察，不免费补弹）；仍要求真实枪况/装弹/非换弹/非拔枪/非冲刺/无危险等。
- 个人推进trace为`LAST_SURVIVOR_ADVANCE`/`LAST_SURVIVOR_IN_RANGE`，不是TEAM_SHOT/FIRE；测试验证没有assignment时recordShot不会产生团队回执。

## 验证与限制

隔离树运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，33s，7任务；JUnit XML 149套件、914测试，失败/错误/跳过均0；JAR908336字节，SHA-256 `600E6C609D73F9171801D7623C95DCD78EA9FE5AE77D2264BDE0BCADB266283D`。新增`LoneSurvivorTest` 6项：r48独存Captain只在自己射程外可前压且旧API false；未加载队友不算死亡/身份错误不给资格；报告/焦点/枪况/安全线拒绝；空匣独立服务与旧Leaderless语义；RUN不绕过换弹拔枪冷却；个人outcome不写团队回执。

尚未实机；测试是纯策略/合成成员与接线验证，不等于TerrainWalker真实寻路/服务器实弹时序。需在**无污染且正确掩体布置**的新局中确认：独存健康队长出现LAST_SURVIVOR_ADVANCE并用真实RUN接近、到射程停步后真实M4A1 FIRE；空匣真实装填复出；同队仍有队友/未加载/伤重时不误触发；正式PvP计划/权威/RUN/NearDefence/Wounded/12人策略不回归。

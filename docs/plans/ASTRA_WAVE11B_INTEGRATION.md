# Astra Wave 11B 集成：无队长个人射界恢复真实有效，但空匣/射程断点仍在

## 1. 来源与集成

`astra-p2-visible-stall` 第三次异常中断（`INVALID_REQUEST`、无收尾报告），但中断前在隔离分支完成 `002cc8e`。主线审查后 cherry-pick 为 **`3c5f9f0`**。前一轮部分有效证据见 [ASTRA_WAVE11_INTEGRATION.md](ASTRA_WAVE11_INTEGRATION.md)。

提交内容：

- `IndependentSight`：无队长本地自主恢复不能继承队长扇区/压制岗；非机枪、已满足警告条件、非peek、非玩家和arena才可使用个人真实身体瞄准点；只有无直接射界且没有可由无计划HOLD执行的面压制时才重试候选。报告只作邻近距离提示，最终候选仍须该观察者真实 `inView + visible + visiblePoint`。
- `Perception`：把轮换检查从“原目标已不可见”分支前移；原目标可见但非即时威胁时也允许在静默窗口后检查替代者；持续刷新的队友报告不再锁死看不到原目标的观察者。观察候选仍必须是该观察者当前真实视野、真实射程、真实可见线，不按坐标透视。
- `FireControl`：仅对无队长、本地恢复、非peek、非机枪等限定成员，使用真实身体瞄准点和真实lane校验，不再把无人执行的队长压制扇区当作个人瞄准结果；正式队长计划沿用旧逻辑。
- `TeamPhaseDirector.canSearchAlternate`：采样个人direct/area真实通道；无队长时仅direct全假且area不能由无计划HOLD执行时允许换观察目标。新增只读诊断`ARENA_LOCAL_LANE`记录direct/center/upper/area与候选结论。没有新增或放宽开火授权、伤害或武器范围。
- `IndependentSightTest` 新增5项边界；未改旧测试。

## 2. 主线独立验证

在工程目录执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：**exitCode=0，BUILD SUCCESSFUL；126套件/772项，0失败/错误/跳过**。

JAR `build/libs/tacztactical-0.1.0-alpha.1.jar`：**794,428字节**，SHA-256 `F34653DB22B582546C0C7347B653ABF36077D5195EBB52FDEEF84A959C877D2B`。

## 3. 可见真机复验：无队长后确实连续实弹，随后资源/距离卡住

先启动含新JAR专服、保持0玩家；再以`mcstudio_game launch visible=true`启动真实客户端，RCON `list`确认`Dev`已上线后才开局。恢复端部石墙→7人line_infantry镜像→把创造旁观者置于看台→进入fighting后清内部墙。红`9f2375`、蓝`5f7c1c`。用户实时观察窗口；窗口出现真实开枪火光/曳光/伤亡，用户本地截图热键保存过画面（非root注入键鼠）。原始trace运行中快照：[visible-r16-leaderless-fire-partial-9f2375.log](../astra/visible-r16-leaderless-fire-partial-9f2375.log)。取样到绝对tick478251时仍fighting、无ARENA_RESULT，不能冒充自然终局。

### 3.1 已取得的新真实正信号

- 成功`FIRE result=SUCCESS`共**189**次（tick476746–477393）；`TEAM_SHOT=153`、`DAMAGE=79`、`DEATH=8`；`ARENA_FOCUS_RECOVERY=2`、`ARENA_LOCAL_LANE=10`（运行中快照的计数，后者日志采样频率低于逐tick检查，不能当全部尝试数）。
- 蓝CAPTAIN `dfab3e` tick477138阵亡，蓝`5f7c1c SQUAD_COMMAND_DISBAND reason=captain_down`。失去正式指挥后：
  - 蓝RIFLEMAN `078d1c`：tick477161 `ARENA_FOCUS_RECOVERY visibleLock=true`，从`6e0561`重选真实可见`2d9a2b`，真实M4A1 range42；tick477173–477393本人**30次 `FIRE result=SUCCESS`**，`commandLinked=false commandDistance=-1 order=HOLD suppress=false`，真实aimPoint及逐步射击回执存在。该成员在恢复前被记录为已装弹17发、fit/ready/live真实成立，绝无伪造状态。
  - 蓝队长阵亡之后到末枪，所有成功FIRE共70次：红CAPTAIN`2d9a2b`23、红RIFLEMAN`185947`17、蓝无队长RIFLEMAN`078d1c`30。因此无指挥本地自主火力实际持续约221tick（从本人首枪到末枪），不是只有举枪。
  - 这是**P2自主射击正信号**，但`commandLinked=false`，不能冒充正式团队队长精瞄/压制授权，也不是P1 OPEN_RELOAD后复出实弹。

### 3.2 最新停点：空匣需硬掩体，持弹者在射程外

- 最后成功FIRE tick477393；到trace tick478251已**858tick**无新成功FIRE/DAMAGE。相对ARENA_START tick476653约1598tick，状态仍`fighting`，红4蓝2；红52.43/168、蓝33/168；红64发14中、蓝125发17中，末枪后数值不再变化。截图时用户可见动作与真实回执的边界仍须分开统计。
- 末枪后：`TEAM_RELOAD_DENY=86`，恰好两类各43次——红CAPTAIN`2d9a2b`与蓝无队长RIFLEMAN`078d1c`，均`reason=NO_HARD_COVER empty=true recovery=true`。稍后`TEAM_COMMAND_GAP=18`：蓝`078d1c`资源`EMPTY_MAGAZINE`9次，蓝ASSAULTER`845cbb`资源`LOADED_MAGAZINE`9次（采样显示Glock17已装17发、fit/canFire=true）；`COVER_UNAVAILABLE=28`蓝两人NO_COVER；`TEAM_RECOVERY=172`、`TEAM_RECOVERY_SCAN=9`等只是持续尝试/检测，没有新伤害。
- 红队最后决策tick478246：`stage=DECIDE status=NO_ACTIVE_FIRE attempts=250 members=4 linked=4 readyCount=2 liveCount=2 activeFireCount=0 floor=1 preparing=0`，焦点蓝`078d1c`。红方有正式指挥但无activeFire；日志多次`ORDER stalled_cover/stalled_bound`等。
- 蓝队最后决策tick478243：`stage=GATE status=NOT_RUN reason=NO_COMMANDER members=2 linked=0`；其本地诊断多次显示蓝`845cbb`个人Glock真实`range=21 direct=OUTOFRANGE area=OUTOFRANGE search=true`。即持弹者无法在现有手枪射程内形成合法射界，而能打到对方的两名步枪手已空匣，硬掩体换弹又被平地短缺拒绝。
- 全场`OPEN_RELOAD_REQUEST=9/GRANT=0`，没有成功换弹复出；P3侧探接受/实弹和P4 CQB事件仍为0。

## 4. 交给下一增量的精确问题

无队长个人射界修复已把“举枪但无真实射界”推进为**30次连续成功自主射击**，但仍不是稳定可玩成品。剩余可见断点围绕真实资源/距离：一枪手/队长打空后在没有硬掩体的实验平地无法进入合法换弹；仍有弹的队员超出手枪/步枪当前真实射程，不产生合法接替火力，最终拖在fighting而不自然结束。下一增量需在既有真实OPEN_RELOAD安全条件、真实移动/接近、硬掩体优先、真实射程与火力条款内查清为何合法路径不可达/不启动；不得以免费换弹、放宽射程/命中、假造压制或缩短超时伪装。当前专服/客户端保持可见运行；未推送/未部署，非arena默认关闭保持。

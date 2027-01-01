# Wave 12：阵线全员平移、有效远射支援修订后的可见实机

## 1. 本轮代码与前置

主线 `c453761`（前序 `233a5cf` pause handoff 只改文档），JAR 834,564字节，SHA-256 `7C7BBC1ED95BCAF9F5CAE42D673A5E4CA8FAD81E155D2711C20B946BDCBEE74C`。强制离线 `gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0，130套件/800项全绿；这是原分支/离线依据，不等于下列实机全通过。

本轮按用户要求先启专服、可见真实客户端，等用户**手动**从主菜单进服后再开局。红`20621e`蓝`c42c88`，7人line_infantry镜像、人工平地内部墙清后fighting。用户可见窗口截图为真实雨中双方低伏、红左蓝右、中央蓝队员已前压、红白曳光/弹道；CUA只读，无键鼠注入。原始trace运行中快照：[visible-r19-formation-support-20621e.log](../astra/visible-r19-formation-support-20621e.log)。

## 2. 已取得的新真实正信号

- 阵线平移真实生效：蓝`c42c88`首次 `OPEN_LINE_ASSIGN`即 **`assigned=7/7, shift=-5.00`**。7个目标约 x=7,10,14,17,21,24,28（z≈95–96），相邻3–4格，全员有安全槽；截图可见右侧蓝队疏散、中央短枪前压，不再复现r18的三人出生点团。红`20621e`首次`shift=+3,assigned=6/7`（边缘一人无安全格），后随核准名册6人、5人、4人、2人重排并达到`assigned=6/6`等；不能声称红首帧7/7全员，只能说明可用地形约束下尽量全员并随员额重排。
- 短枪6人全部有真实方向成功实弹：红4ae06f(MP5)20、26afcd(Glock)9、24ee6b(M1014)4；蓝0f102f(MP5)7、3abba4(Glock)11方向+6精确、24fc38(Glock)11方向+6精确。`FIRE`共249条**全部SUCCESS**，无失败混入；TEAM_SHOT78。方向散布/弹药/弹道均为TaCZ真实入口。
- 有效支援修订触发真实`ADVANCE captainLost=false`：红队长尚存时4ae06f、24ee6b在tick521462因全队长枪有效支援耗尽而独立推进，随后两人分别在521580/521584真实阵亡，说明并非只等队长死。
- 蓝队长66fd50在520984阵亡并解散指挥后，蓝三名突击手真实`ADVANCE`并产生`SHORT_RANGE_STEP`；0f102f由z96.51前进到92.41等。24fc38在521200 `ENGAGE distance=11.56 outer=11.65`，3abba4在521205 `ENGAGE distance=11.48 outer=11.65`，确实从约43格走到自身优势射程附近，不是仅姿态动画。
- 卧姿继续工作：`OPEN_PRONE=58`，实际尺寸累计在r18/r19均记录0.60/0.45；本轮有aim true及恢复/移动由readiness/位置可见，仍未对每次起身单独trace。

## 3. 本轮后半真实停火与剩余根因

到trace tick522128：成功FIRE最后tick521583（249次），最后DAMAGE/DEATH521584，之后约545tick无新成功FIRE；到后续RCON状态相对tick1756，红2蓝6、红34.49/168蓝90.27/168、红123发11中蓝126发20中完全冻结，`ARENA_RESULT=0`仍fighting。本轮有真实自然终局前序r17证据，但本局**未自然结束**，不能以修复事件多宣称P2完成。

逐人/资源事实（TEAM_MEMBER_READINESS最后更新有的早于死亡/后段，对存活判断以TEAM_COMMAND_GAP与真实Pos为准）：
- 红仅存CAPTAIN262747与MACHINE_GUNNER5638c6。队长21/30发、fit/ready/live仍true，但真实`direct/area OUTOFRANGE`；`DECIDE NO_ACTIVE_FIRE attempts159 readyCount1/liveCount1 activeFireCount0`。MG已0/75发，`TEAM_RELOAD_DENY reason=NO_HARD_COVER empty=true`26次；最后位置约(12.53,55.29)。
- 蓝CAPTAIN已阵亡，`GATE NOT_RUN reason=NO_COMMANDER members=6 linked=0`。`TEAM_COMMAND_GAP`后段每5tick记录：RIFLEMAN eaf708、280b98=`LOADED_MAGAZINE`；ASSAULTER0f102f=`UNFIT`；MACHINE_GUNNER5fd4d2=`UNFIT`；ASSAULTER3abba4、24fc38=`EMPTY_MAGAZINE`。3abba4/24fc38均累计`TEAM_RELOAD_DENY NO_HARD_COVER empty=true recovery=true`各27次，共80条含红MG26条。
- 存活真实坐标：红队长(19.64,62,54.50)、红MG(12.53,62,55.29)；蓝步枪约(22.06,62,97.47)、(26.33,62,97.74)，MG约(20.23,62,95.93)，三名Skirmisher约(19.50,62,76.39)、(19.95,62,64.12)、(22.42,62,65.28)。蓝两名上弹步枪距红队长约**43.0/43.8格**，超过真实M4射程42仅约1–2格；红队长同样OUTOFRANGE。蓝空匣队员实际已前压到红队附近（z约64–65，距红约10格），但硬掩体换弹被平地无cover拒绝；另一名UNFIT近线/空匣后无法开火。
- 后段事件仍有`ARENA_LOCAL_LANE search=true`40条、`TEAM_RECOVERY`红队长106条、`TEAM_RECOVERY_MOVE_DENY COMMAND_OR_DANGER`36条、`COVER_UNAVAILABLE`18、`PROXIMITY_SCAN`10等，均为尝试/拒绝而非新实弹。短枪独立前压已成功把空匣突击手送到近距离，却因无合法换弹/伤情没有转化为击杀；两名仍有弹长枪距目标仅1–2格却无 captain、无本地前压/接替实现，队伍拖在fighting。`OPEN_RELOAD_REQUEST=60/GRANT=0/END=0/OBSERVED=0`，没有换弹复出正样本；P3/P4正事件仍0。

## 4. 接续方向

保留当前可见实例供用户观察，暂不把新修订标“已解决”。下一步应处理停火的新明确断点：无队长且仍有可用弹长枪OUTOFRANGE时如何在不伪造LOS/射程/伤害前提下合法接近/接替；以及已抵近的空匣短枪在开阔平地安全硬掩体不足时合法OPEN_RELOAD/后撤再补给路径为何没有可执行窗口。可考虑既有自主移动/恢复策略适配，但必须守住真实硬掩体优先、真实射程、健康/压制、弹药和反虚构回执；不得免费换弹、缩时冒充自然结束或强配队长。

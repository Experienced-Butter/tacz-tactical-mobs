# 无指挥自主接敌与独立就地换弹：主线集成增量

## 用户根因与行为要求

用户指出：队伍指挥消失后，队员仍被统一指挥时的指令/配合条件限制；实际应解除协同契约、各自为战，不再等待不存在的队友配合。无指挥单兵只依据真实自身状态与敌情：有弹可战则合法接近到自身有效射程/射线后开火；独立前压且找不到硬掩体的空匣士兵应停下就地真实换弹，完成后继续。无免费补弹、假掩体、假团队授权/回执；真实LOS、射程、伤害、弹药、冷却、健康/压制、地形与友军物理安全保留。

## 79d7e81：Astra草稿转为待审查增量

前一个代理在工具错误前留下未提交草稿；主线真实编译后提交其分支并cherry-pick为`79d7e81`。新类`LeaderlessAdvance`只在竞技场、空闲本地恢复、已无captain、仍有真实报告/危险/冷却/fit/ready检查的RIFLEMAN/MACHINE_GUNNER中，允许按波次建立一段真实TerrainWalker前进leg；目标限定真实射程外且只向报告方向缩短距离，进入现有合法直射后释放该leg让既有FireControl接管。`TerrainWalker.owns`按目标对象身份释放，避免误停其它行为的新路径。该段只是有限竞技场长枪自主移动草稿，未实现全体角色/所有团队限制清理。

全新独立Astra `astra-leaderless-contract` 已按更新协议启动并预排两轮真实任务：第一轮审查/修策略并新增纯测试；第二轮独立对抗审查、补边界并收口。其提交与结论交付后由主线复核，不在本文预设结果。

**实测结果**：新代理正常启动并持续工作，第一轮中断前实际提交 `cba250d`（主线集成 `9fbcb30`）：补SNIPER/真实非CLOSE枪械过滤、tick40到期安全重勘而非永久失效、路径所有权丢失安全释放、避险时不误停其它路线，并新增`LeaderlessAdvanceTest` 6项边界。代理随后 `INVALID_REQUEST` 无收尾报告，预排第二轮未见交卷；已按用户要求由主对话立即报告，不声称第二轮完成。主线已审查并独立强制构建：**exit 0，131套件/807项全通过**，最终JAR **841,684字节**，SHA-256 `CC0D597A2D0043C4B6318323E6CBCFA58EA14C472E7D4CD4600BEB8E803A1E96`。以下实机运行状态使用该最终JAR。

## 独立前压无掩体就地真实换弹（主线实现）

- `ShortRangePolicy.independentFieldReload(mode, validGun, empty)`：只有已处于独立`ADVANCE/ENGAGE`的短枪、真实枪状态有效且空匣才允许；TEAM/有指挥未失去支援不绕过旧硬掩体优先。新增正负测试。
- `ShortRangeCombat.tick`：TaCZ `reloadStarted>=0`且独立模式保持时原地停步，不被通用团队换弹门重置为TEAM；空匣独立枪手调用`FireControl.startIndependentFieldReload`，无论启动请求本tick是否被TaCZ接受都保持独立等待真实流程；完成后重新按真实敌情/射程决定前压或开火。
- `FireControl.startIndependentFieldReload`：仅arena、非已在装填；要求真实枪状态有效、容量/弹匣合法、真实已装弹为0、非reloading/bolting/needsBolt/draw冷却、adapter unlocked，再调用现有同一`startReload`→`TaczGunAdapter.requestReload`。TaCZ照常负责弹仓/备弹暂存、装填时长、受击打断/完成与真实增弹；现有`pollReload/observedReload`记录`RELOAD_START/RELOAD_DONE/RELOAD_INTERRUPTED`，并额外记录`INDEPENDENT_FIELD_RELOAD`。不创建cover、不授予OpenReload/团队覆盖/压制/最低火力回执，不改伤害或弹药参数。
- 这解除的是独立单兵对队友覆盖的等待，不是个体避险：原有alive/fit/danger/wait/reaction/reload等前置仍先判；若已重伤/避险则退出独立模式。实际演示仍须可见真实验证，当前只完成离线/编译。

## 本轮真实检查

主线工程目录执行`gradlew.bat test build --offline --console=plain --rerun-tasks`：**exit 0，BUILD SUCCESSFUL 42s；130套件/801项，0失败/错误/跳过**。新增一项独立换弹正负策略测试；现有旧测试断言未改。产物`build/libs/tacztactical-0.1.0-alpha.1.jar` **840,293字节**，SHA-256 `92151E40208128DD1B135435C1F683AB4988F8662DDED371610428AC6CD0E46E`。**新JAR尚未启动客户端/专服，不能声称实机已打通停火或换弹复出；目标仍active。**

恢复可见验证时：先等待新Astra交卷集成；再启动latest专服/可见客户端等用户手动进服，开7人镜像。检查无指挥长枪`LEADER_GUN_ADVANCE/ENGAGE`及实际位置到射程、真实FIRE/AIMED/DAMAGE；独立短枪空匣应出现`INDEPENDENT_FIELD_RELOAD`、`RELOAD_START`、真实等待时长后的`RELOAD_DONE rounds>0`，随后重新出弹；验证无掩体/有指挥未独立仍不绕过旧规则。若再次工具错误，主对话立即向用户报告；子代理按用户修正可继续换合规工具。

## 实机正向闭环（r20，最终JAR）

真实专服+用户手动进服可见客户端；红`f2a37a`蓝`d7469f`，7人line_infantry镜像。原始trace：[visible-r20-leaderless-reload-f2a37a.log](../astra/visible-r20-leaderless-reload-f2a37a.log)。本局**自然结束**：`ARENA_RESULT BLUE_WIN ticks=991 redAlive=0 blueAlive=2 redHealth=0 blueHealth=48`；FIRE共325条，真实结果全部`SUCCESS`；DAMAGE73、DEATH12；OPEN_PRONE40、SHORT_RANGE_INDEPENDENT19、SHORT_RANGE_STEP15。

- **无指挥长枪自主接敌真实闭环**：蓝CAPTAIN05bdcb在527505阵亡并`SQUAD_COMMAND_DISBAND captain_down`。RIFLEMAN `96adde`：527508 `LEADER_GUN_ADVANCE distance=43.03 range=42 pos=14.75,62,96.46 goal=15.50,62,93.50`；527517 `LEADER_GUN_ENGAGE range42 pos=14.85,62,95.24`；之后527528、527578本人真实`FIRE result=SUCCESS intent=AIMED_FIRE targetDist=41.64 pos=14.96,62,95.08`。不是只加事件：实际位置从z96.46接近到95.08，距离降到真实步枪42格以内后由既有射控开实弹。
- **独立无掩体就地换弹真实闭环①**：红SHOTGUNNER `4b1ffa` M1014在527533仍真实AIMED实弹后空匣，527539 `INDEPENDENT_FIELD_RELOAD rounds=0 capacity6 pos=22.71,62,86.43` + `RELOAD_START rounds=0 empty=true`；经真实等待88tick后527627 `RELOAD_DONE rounds=6 observedAfter=88`，无中断；随后527638、527665、527688、527706本人再次真实成功`FIRE`（AIMED/DIRECTIONAL），不是免费补弹或假回执。
- **独立无掩体就地换弹真实闭环②**：蓝ASSAULTER `992d4e` Glock17在队长阵亡后独立近战，空匣527741 `INDEPENDENT_FIELD_RELOAD rounds0 capacity17 pos=23.17,62,65.39` + `RELOAD_START`；真实等待40tick后527781 `RELOAD_DONE rounds=17 observedAfter=40`；随后527791、527795、527811…持续本人成功AIMED/DIRECTIONAL实弹，并参与终局。两例均无`RELOAD_INTERRUPTED`，实测仍不足证明所有受伤/打断/超时撤销分支；需继续多局/对抗样本，不能宣称产品化全部完成。
- 该真实正向是**独立单兵就地换弹**，不冒称团队OPEN_RELOAD授权复出：本局`OPEN_RELOAD_REQUEST123/GRANT0/END0/OBSERVED0`，原P1正式覆盖式OPEN_RELOAD仍缺授权后复出实弹；P3/P4正样本仍缺。全局仍有队伍/个人资源死锁风险，一局自然终局不足以证明多局稳定。

## r21第二局可见回归与用户新负样本

同JAR同条件第二局红`b6e084`蓝`a7683b`，用户在线观察并报告“红队失去统一指挥后长枪哑火、推进短枪贴脸仍不开火”。trace：[visible-r21-multi-regression-b6e084.log](../astra/visible-r21-multi-regression-b6e084.log)。本局**再次自然结束** `BLUE_WIN ticks=1091 redAlive=0 blueAlive=5`；FIRE356条成功，DAMAGE70、DEATH9。蓝还有独立就地换弹`INDEPENDENT_FIELD_RELOAD`真实发起（MP5 `578140` tick529793空匣），但战局529852结束前未见其RELOAD_DONE，不算成功复出；另一条`RELOAD_DONE ddb595 rounds31`不属于该独立请求，不能混算。`LEADER_GUN_ADVANCE/ENGAGE=0`本局未触发。

逐人核对用户观察：红CAPTAIN `f89c6d`直到529822才阵亡，当时`alive=1`；并非队长死后仍有两名长枪。红MG`e58d31`最后一发529467（75成功实弹）、红RIFLEMAN`0a1e91`最后529484（16成功），二人在队长仍活着时已静默；红队长最后529580。红短枪各有阶段实弹（ASSAULTER11d8a1共20最后一发529315；SHOTGUNNER6860d1共5最后529710），之后先后阵亡529733/529713。蓝ASSAULTER`ddb595`在近距529851仍真实AIMED成功并在529852击杀红MG，不能据截图说所有蓝短枪全程peaceful；但用户指出的协同限制泄漏仍成立：当前`LeaderlessAdvance`仅覆盖特定竞技场空闲本地恢复窗口的长枪，不覆盖仍由团队状态/资源/射控门约束而提前停火的所有成员。短枪对动态敌人的报告/位置刷新与贴脸不射的具体截图时点还需实机帧-日志对齐诊断，现有trace不能支持“完全没监测位置”或“全程和平共处”的强断言，也不能据此宣布无问题。目标保持active，继续按用户根因全面审计各停止射击分支。

## 逐人根因后的主线增量：无指挥长枪也独立就地真实换弹

主线进一步读取r20/r21红长枪最后readiness/命令缺口：
- r20 MG `1a59cb`在527101已真实阵亡，RIFLE `b9aa32`已把30发打空并在527239阵亡；红CAPTAIN527704阵亡后仍存的RIFLE `9f6131`为`rounds=0/30, fit=true, canFire=false, EMPTY`，有18条`TEAM_RELOAD_DENY NO_HARD_COVER empty=true recovery=true`，直到527792阵亡未能装填。它缺的是无指挥后的独立真实换弹，不是新射击授权。
- r21 MG `e58d31`真实打满75发到`rounds=0/75, fit=true`，有8条`NO_HARD_COVER`；RIFLE `0a1e91`最后为`rounds14/30, fit=false, reasons=HEALTH`，是真实伤重不应当被强制开火。不能把这些全算同一根因。

主线新增：`LeaderlessAdvance.emptyReload`只接受RIFLEMAN/MACHINE_GUNNER/SNIPER、真实非CLOSE枪、已装弹0；`TeamPhaseDirector.execute`只对arena、无captain、存活fit的长枪空匣调用既有`FireControl.startIndependentFieldReload`，装填中停步由现有`pollReload`观察真实`RELOAD_START/DONE/INTERRUPTED`。伤重`fit=false`、短枪、普通召唤/非arena不误触；没有免费补弹、假cover或团队回执。新增1项正负测试。主线强制`test build --offline --rerun-tasks`：**exit0，131套件/812项，0失败/错误/跳过**；JAR **843,023字节**，SHA-256 `6D98593D58F8BA9DE32808C4DD72B5E43A1E7BC457124E9358F70031F27E7596`。**此增量尚未真机验证**；r21 MG当时有名义队长且未到最后无captain阶段，不能假定本补丁会立即覆盖它，仍需下一可见局观察。

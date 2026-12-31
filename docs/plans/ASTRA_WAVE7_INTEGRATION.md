# Astra P1跨合法新HOLD续行增量（默认关闭，实机尚未触发）

## 1. 结构性问题与Astra实现

`astra-p1-rejoin-successor`（新隔离分支基于4493632，20完整响应步/约200K上下文）提交`a600b83`→main `292be43`。

- 真实返程1：HOLD 118804签发至118852到期；38tick换弹完成于118843，tick118844开始返程时仅剩8tick移动机会。从45.03回到自身42射程安全线41.5需缩短3.53格，按实测0.10–0.13格/tick理想直行也约需28–36tick，原租期明显不足。
- 真实返程2因实际受伤UNFIT，不能用续行绕过。因此只考虑**正常自然到期**、且新旧计划均合法的严格边界。

新增独立JVM属性`-Dtacztactical.openReloadRejoinSuccessor=true`，仅在原`WALK_OPT_IN`且arena实验开启时生效，默认OFF；非arena即使属性true也不生效（`SUCCESSOR = WALK && Boolean.getBoolean(...)`，运行时还有`e.arena`门）。

具体行为：

1. 旧HOLD仅在`TeamPhaseValidity.PLAN_EXPIRED`且`now-issued==lease`精确到期、返程已开始且当时不在pinned、上一tick仍valid、当前健康/枪/路径`invalid()==null`时才可进入候选暂停；任何受伤、撤回、命令/焦点/名册变化、枪/路径问题仍立即撤销。
2. 到期tick调用返程评估但不发布移动：`stopRejoin`立即清MoveControl/GunnerBrain，记录`OPEN_RELOAD_RETURN_SUCCESSOR reason=PLAN_EXPIRED oldPlan newPlan=-1`；然后清空旧计划的orders/shotHands/coverShots等所有授权与回执，只保留原return请求对象继续持有。
3. 仅下一tick（issued==expired+1）正常新HOLD可被接受：command/captain相同、roster集合冻结一致、返程者岗位明确为非火力`OVERWATCH`；新计划自身必须已有独立`SUPPRESS`岗且活跃火力总数达到minimumFire。不得制造/强制分配压制者。
4. 新计划尚无回执时返程者原地等待，最多8tick（expired+1..expired+8）；等待不是移动，不生成moveTick。新计划必须有真实新的SUPPRESS SHOT/LAST_SHOT回执（旧coverShots已清空，不能继承）；若武装、健康、同枪、路径等任一不成立立即退出，不会等到8tick强恢复。
5. 新回执满足后记录`RESUME_NEW_SUPPRESS`并继续WALK级MoveControl；总预算仍为原返程开始起的60tick/累计8格，不因新计划重置。最多跨一次计划，不接受第二个后继。
6. 到达IN_RANGE/ARRIVED或任何失败仍走原`endRejoin`与原因日志；返程者不计正式火力、不被FireControl允许开火、不授予AIMED/SUPPRESS。`OPEN_RELOAD_RETURN_SUCCESSOR`只读记录reason/oldPlan/newPlan/travelled/deadline。

新增纯策略`core/team/OpenReloadRejoinContinuation`与7项测试：精确自然到期、禁用/受伤/换枪/等待预算等；只接受紧邻新HOLD/OVERWATCH/同指挥官同roster；等待不移动、最多8tick、恢复后不可重等；无新预算、NaN/超时/不安全路线拒绝；原时钟/行程账本及模拟IN_RANGE。

## 2. 主线集成验证

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **122套件、750项，0失败/0错误/0跳过**（前121/743+新1套件7测试）。
- JAR：**784,773字节**。
- SHA-256：`0F3313954002853A11C1D5918A35B2C02972A0FF55749504D1C8E573668E8E20`。
- 最新代码提交`292be43`；未推送、未部署。

## 3. 真实专服尝试（显式三开关）均未触发successor

运行JVM：`-Dtacztactical.openReload=true -Dtacztactical.openReload.walk=true -Dtacztactical.openReloadRejoinSuccessor=true`，人工岛line_infantry镜像。两局运行约546s后手动停服，无自然终局。`OPEN_RELOAD_RETURN_SUCCESSOR=0`；因为均无合法GRANT，不能评价跨计划续行真实成功/失败或恢复率。

### 尝试1

[live-successor-no-request-11085.log](../astra/live-successor-no-request-11085.log)：红`848796`蓝`3cf530`，开战约11085tick；红5蓝5、红78.86/168蓝96.50/168、红53发12中蓝111发15中；FIRE164/TEAM_SHOT70/DAMAGE52/DEATH4。

- `OPEN_RELOAD_REQUEST=0, GRANT=0, RETURN_*=0`；仅确认两条`OPEN_RELOAD_MODE mode=WALK_INTENT startup=WALK_OPT_IN`。successor属性没有独立启动日志，因此本局只能记“无窗口未触发”，不能从日志单独证明属性已被读取。
- P3 `OFFER_REJECTED=7`全`PINNED`；无ACCEPTED。P2 `TEAM_RECOVERY_SCAN=104`全红`NO_ADJACENT`，`TEAM_COMMAND_GAP=552`。P4 CQB_*全0。

### 尝试2

[live-successor-no-grant-11063.log](../astra/live-successor-no-grant-11063.log)：红`ca8b14`蓝`8d0d3f`，开战约11063tick；红3蓝6、红46.75/168蓝109.25/168、红56发9中蓝117发21中；FIRE173/TEAM_SHOT154/DAMAGE57/DEATH5。

- `OPEN_RELOAD_REQUEST=21, GRANT=0`：21次全为蓝MG `8d0d3f NO_COVERAGE cover=UNAVAILABLE safe=true`；`RETURN_*=0`, `OPEN_RELOAD_RETURN_SUCCESSOR=0`。
- `TEAM_COMMAND_GAP=966`（红324/蓝642）；`TEAM_RECOVERY_SCAN=1`蓝`NO_ADJACENT`。P3 `OFFER_REJECTED=4`：1次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`、3次`PINNED`；无ACCEPTED/射击。P4 `PROXIMITY_SCAN=224`但CQB全0。

两局`TEAM_PHASE_END`继续真实输出`PLAN_EXPIRED`（带until）、`arrived`等明确原因；主路径无回归。下一轮仍需真实健康窗口，验收顺序：`OPEN_RELOAD_RETURN_SUCCESSOR PLAN_EXPIRED → WAIT_NEW_SUPPRESS → RESUME_NEW_SUPPRESS`，核对oldPlan/newPlan、新计划独立真实SUPPRESS射击、等待期无位移、恢复后位置缩短与总预算，以及最终IN_RANGE/ARRIVED后的正常planner是否真实复出FIRE/TEAM_SHOT/DAMAGE。仍需验证属性关闭/非arena对照组。目标active，任务板保持in_progress，不把离线通过当实机成功。

## 4. 第18轮追加两局successor启用真实回归：仍无触发

仍显式三开关、同一最新构建a88a35d（代码292be43/JAR784773/0F331395…），人工岛line_infantry镜像各约545s到开战约11065/11055tick手动停，无自然终局。两局均无GRANT，所以`OPEN_RELOAD_RETURN_SUCCESSOR=0`，续行策略仍未得到实机执行。

- 第3局日志[live-successor-no-grant-11065.log](../astra/live-successor-no-grant-11065.log)：红`259a00`蓝`7bf67b`，约11065tick；红4蓝6、红57/168蓝126.93/168、红50发8中蓝120发18中；FIRE170/TEAM_SHOT132/DAMAGE49/DEATH4。`OPEN_RELOAD_REQUEST=18`全为蓝MG `7bf67b NO_COVERAGE cover=UNAVAILABLE safe=true`；`GRANT/END/OBSERVED/RETURN_*`全0。`TEAM_COMMAND_GAP=448`；`TEAM_RECOVERY_SCAN=104`全蓝`NO_ADJACENT`；P3无offer拒绝/接受事件；P4 `PROXIMITY_SCAN=225`全远距（OPEN114/NO_CAPTAIN111），CQB全0。
- 第4局日志[live-successor-no-grant-11055.log](../astra/live-successor-no-grant-11055.log)：红`91a0ef`蓝`f3e4a0`，约11055tick；红3蓝6、红38.88/168蓝97/168、红38发12中蓝115发22中；FIRE153/TEAM_SHOT144/DAMAGE63/DEATH5。`OPEN_RELOAD_REQUEST=17`：蓝MG `f3e4a0 NO_COVERAGE`10次、`BUSY`7次；GRANT/RETURN仍0。`TEAM_COMMAND_GAP=648`（全蓝：有弹324/空匣108/UNFIT216）；`TEAM_RECOVERY_SCAN=0`；P3 `OFFER_REJECTED=4`全`PINNED`，无接受/出弹；P4 `PROXIMITY_SCAN=224`（OPEN116/NO_CAPTAIN108），CQB全0。
- 累计四局显式successor启用全部未获合法GRANT，原因是真实`NO_COVERAGE/BUSY`等预检拒绝，并非续行逻辑拒绝。新属性尚无单独启动确认日志，也无任何真实`OPEN_RELOAD_RETURN_SUCCESSOR`事件；继续不将纯测试/构建通过称为实机成功。自然终局、P1复出实弹、P3实弹、P4 CQB正向仍待完成。

## 5. 第19轮：真实GRANT后队友（队长）受伤致计划连带撤销，物理装填仍完成

原始日志：[live-successor-gun-health-revoke-11096.log](../astra/live-successor-gun-health-revoke-11096.log)。仍是最新构建a88a35d（代码292be43/JAR784773/0F331395…）三开关显式开启。红`e4e064`蓝`fe023d`，约546s到开战约11096tick手动停：红4蓝6、红69.75/168蓝120/168、红35发9中蓝119发17中；FIRE154/TEAM_SHOT111/DAMAGE49/DEATH4、无自然结果。

- tick235074蓝RIFLEMAN `13bd66`（M4A1低弹mags?）获真实`OPEN_RELOAD_GRANT request=1 command=f2a19a78-e82b-4279-b715-85928e2939c7 plan=235073`，真实coverer MG `5940c57c`；standoff41.76 target47.76 goal`XZ[23.4597,102.5933]` deadline235114。
- 实际38tick换弹中，25条`OPEN_RELOAD_TICK`全部reloading=true/sameStack=true；窗口真实压制6发。tick235099蓝队长`8e0763`（未死）被真实`tacz.bullet`打至health7.82再6.62，下一tick readiness为`fit=false,ready=false,live=false`，其余多人仍可战。`invalid()`跳过正在换弹的`13bd66`后，发现另一名正式活跃火力成员/队长不合格，返回`gun_or_health`，于tick235099撤销整份计划租约；这是**队友/队长受伤导致的计划连带撤销**，不是换弹者本人受伤或超时。
- `OPEN_RELOAD_END tick235099 reason=gun_or_health started=true blocked=false progress3.15 pos23.45,62,99.82 ticks=25 shotTicks=6 suppressionShots=6 directShots=0 reloading=true`。TaCZ物理装填未中断，tick235112 `OBSERVED sameStack=true before=10 after=31 gained=true elapsed=38 matched=true range42 duty=OVERWATCH canFire=true sameFocus=true observedXZ45.15`。
- 同tick235112因仍是新有效command/focus且已同枪增弹，正常创建`RETURN_REQUEST`（startXZ23.5710,96.5944 threatXZ24.3459,54.8385 range42）；但旧计划在235099已结束，新计划235105尚无新的真实SUPPRESS回执，旧coverShots已清空，`armedCover=false`使策略在同一tick立即`RETURN_END reason=NO_COVER pos23.45,62,99.98 travelled=0.00 elapsed=0`。没有`RETURN_START/TICK/SUCCESSOR`，故未移动、未续行；这正确阻止了无独立真实掩护时借旧授权复出。

至此P1真实撤销样本更完整：受伤的是换弹者本身（trial4/625299）、返程所属计划自然到期（10379c）、成功装填后因计划过期之外原因无法延续、以及本次同计划队友/队长受伤连带撤销。每次均真实回执对账，仍无复出实弹；需等待换弹者、关键队友、独立压制者和合法计划同时持续足够的真实窗口。本轮P2 `TEAM_COMMAND_GAP=1091`、`TEAM_RECOVERY_SCAN=0`；P3无offer事件、P4邻距225条全远距/CQB全0。

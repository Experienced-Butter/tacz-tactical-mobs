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

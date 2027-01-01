# Astra Wave 9：首次真实 successor lifecycle、延迟 HOLD 修复与后续窗口风险

## 1. 首次真实走到 RETURN_SUCCESSOR（旧构建 dbe7467）

原始日志：[newgoal-r6-successor-plan-expired-8702.log](../astra/newgoal-r6-successor-plan-expired-8702.log)。新目标Round 6用修订版dbe7467/JAR788104/4AC01DED…，三开关、7人line_infantry镜像，红`a35dee`蓝`ef10ee`。约426.8s到开战约8702tick手动停，无自然终局：红3蓝7、红61/168蓝159/168、红12发1中蓝107发17中；FIRE119/TEAM_SHOT117/DAMAGE33/DEATH4。

蓝队真实链：

- tick377198蓝CAPTAIN `e83ee6`，M4A1低弹获`OPEN_RELOAD_GRANT request=1 command=419a9695-b4c4-4543-bf40-02d386495cd3 plan=377197`；coverer MG `68a31f`，standoff41.06 target47.06 goal`XZ[25.2006,101.6991]` deadline377238。
- 真实39tick后tick377237 `OPEN_RELOAD_END reason=COMPLETED started=true progressAtLastMove=4.71 pos=25.08,62,100.40 reloading=false ticks=39 shotTicks=9 suppressionShots=9 directShots=0`；窗口内只有其他MG真实压制，无换弹者射击。
- tick377238 `OBSERVED sameStack=true before=10 after=31 gained=true elapsed=40 matched=true blocked=false plan=377197 duty=AIMED_FIRE canFire=true aiming=false range=42 sameFocus=true observedXZ=45.85`。
- 同tick`RETURN_REQUEST`与`RETURN_START`：start`XZ[25.5067,95.7069]`、threat`XZ[27.6021,54.6985]`、weaponRange42；返回起点距45.85格，已出自身42射程。
- 7条真实`RETURN_TICK`（377238–377240、377242–377245），`armedCover=true`；实际向原起点移动累计**0.85格**，威胁距由45.85缩至约45.32，仍未到达/入程；期间有真实其他射手压制回执。
- tick377245首个真实`OPEN_RELOAD_RETURN_SUCCESSOR`：
  `reason=PLAN_EXPIRED shooter=- support=NONE shotTick=-1 oldPlan=377197 newPlan=-1 travelled=0.85 deadline=377298`。
  同tick蓝`TEAM_PHASE_END plan=377197 reason=PLAN_EXPIRED until=377245`。旧HOLD自然到期，返程立即停步、旧回执清空，符合安全契约。

## 2. 首次successor暴露1-tick延迟HOLD缺陷

- tick377246（旧计划到期+1）当前旧版successor因`plan==null`立即记录`no_successor`并`RETURN_END`，travelled0.85 elapsed8。并非受伤、退却或超总量预算。
- 同tick`TEAM_DECISION_TRACE squad=ef10ee decisionKey=ef10ee:377246 plan=- stage=DECIDE status=NO_ACTIVE_FIRE reason=NO_ACTIVE_FIRE attempts=8 members=7 linked=7 readyCount=6 liveCount=6 activeFireCount=0 floor=1`；MG `68a31f`此时canFire=true、aiming=true、settled=true、nextShot=1、aimAge49，但尚无人形成正式activeFire；返程者CAPTAIN未参与准备，队友正常准备枪械。
- tick377247（到期+2）正常规划器生成**plan377247**：`TEAM_PHASE phase=HOLD_FIRE until=377295 minimumFire=1`；`TEAM_ASSIGN`为返程CAPTAIN `e83ee6` OVERWATCH、MG `68a31f` AIMED_FIRE、其余OVERWATCH。该表满足Astra前版`acceptsPlan`的岗位/最低火力条件，却因`issued-expired==2`不满足旧代码硬编码“必须紧邻+1”而被拒。实际只迟到一个tick。
- 但同一R6样本中，新plan首枪实际在**tick377260**（到期+15），而原共享等待预算expired+8=377253。因此即使计划在+2被接受，该具体样本也会先等计划再等真实新回执，最终因无及时回执超窗停止。**不能把这个样本算成恢复移动成功，更不能放宽等待回执门。**

## 3. Astra修复`728e872`→main `e51002a`

续派同一`astra-p1-successor-v2`，累计53完整响应步，提交`728e872`。

- 旧HOLD自然到期后允许在`expired+1..expired+8`等待**首份**正常生成的HOLD；若无计划，每tick在静止/禁射状态下记录`WAIT_NEW_PLAN`，由纯策略`afterEmpty(now)`推进已观察空档，不允许跳过任何一个可能签发tick。
- 允许其他队友正常准备枪械，但返程者不得参与准备；返程者不参与正式火力/不开火/不计cover。等待计划期间不调用recovery或制造plan。
- 首份HOLD出现即冻结其签发时间，必须是最后连续无计划tick的下一tick、`HOLD_FIRE`、返程者OVERWATCH、其他正式AIMED_FIRE/SUPPRESS满足minimumFire、同指挥同焦点同冻结roster；不接受重签/第二份HOLD，不跳过无效第一份。
- 等待计划与等待新真实回执共享**同一**`expired+8`预算：计划晚到，剩余回执窗口相应缩短，不新增/重置时间。新计划仍需真实SHOT/LAST_SHOT且不继承旧回执；若计划到+8才有回执可在+9观察消费，之后再无。总60tick/8格预算不变。
- 健康、受伤、pinned、路径、同枪、指挥/焦点/名册等门保持；默认关闭、仅WALK+arena+successor开关。
- 新增`RejoinDelayedHoldTest`4项：首份HOLD可在+1..+8出现但+9不允许；R6“1个空tick→MG AIMED→首枪377260过晚”必须拒绝；晚到计划只剩剩余窗口与预算；不得桥接缺失检查/丢指挥/换名册。

主线强制：

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，7 tasks executed。
- **124套件、760项，0失败/0错误/0跳过**。
- JAR：**789,033字节**。
- SHA-256：`A519D5AE926964D2AC1AC6D7E0C9D67358172AC4B6B5C223385DFBAA14698C4A`。
- 最新代码提交`e51002a`。

## 4. 新构建Round7真实回归：未获窗口，尚未实机执行WAIT_NEW_PLAN

原始日志：[newgoal-r7-delayedhold-no-grant-8701.log](../astra/newgoal-r7-delayedhold-no-grant-8701.log)。用含`728e872`的e51002a/JAR789033构建、同三开关，红`5b605c`蓝`a14c03`，约426s到开战约8701tick手动停，无自然终局：红3蓝4、红49/168蓝68.50/168、红82发16中蓝144发21中；FIRE226/TEAM_SHOT174/DAMAGE68/DEATH7。

- `OPEN_RELOAD_REQUEST=39, GRANT=0`：蓝`a14c03` RIFLEMAN `NO_COVERAGE`1、CAPTAIN `UNSAFE_ROUTE`4、MG `UNSAFE_ROUTE`20、MG `BUSY`14。`RETURN_*`及`OPEN_RELOAD_RETURN_SUCCESSOR`均0；新延迟HOLD逻辑尚无真实执行样本。
- `TEAM_COMMAND_GAP=590`：红`5b605c`有弹89/空匣83/UNFIT86；蓝`a14c03`有弹332。`TEAM_RECOVERY_SCAN=3`全`NO_ADJACENT`（红1/蓝2）。
- P3 `OFFER_REJECTED=19`：9次`LANE_ALLY|NOT_SINGLE_STEP`、10次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`；无接受/实弹出弹。P4 `PROXIMITY_SCAN=179`全远距（OPEN11/NO_CAPTAIN168），CQB全0。

## 5. 仍需主线实机

1. 用e51002a新构建取得真实`OPEN_RELOAD_GRANT`，最好验证到期后新HOLD正常出现并至少进入`WAIT_NEW_PLAN→WAIT_NEW_COVER`。
2. R6同类新计划首枪在到期+15，而当前共享窗口到期+8，**真实瞄准/收回执节奏可能使8tick过短**；只有出现新计划首枪≤expired+8且下一更新可消费，才会`RESUME_NEW_COVER`。若实机持续证明计划已合法但真实新回执总在+8之后，应将该证据交回Astra重新设计有界且不越权的回执等待策略；不得简单永久延长或复用旧回执。
3. 复出仍只由正常planner在到达IN_RANGE/ARRIVED后决定，不自动授权开火；需看到实际移动、减少射程差、最终FIRE/TEAM_SHOT/DAMAGE。
4. 默认关闭/非arena/WALK-only与伤情/指挥撤销等对照仍待真实/回归核验。

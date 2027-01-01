# Astra Wave 10：绑定新HOLD后的真实回执等待修订

## 1. 真实证据驱动的追加修订

R6真实链（[ASTRA_WAVE9_INTEGRATION.md](ASTRA_WAVE9_INTEGRATION.md)）：旧plan377197到期377245；返程started377238，原总寿命`started+60=377298`；到期+1旧版因尚无plan立即no_successor；到期+2正常生成plan377247，返程者CAPTAIN OVERWATCH，MG68a31f AIMED_FIRE满足minimumFire1。新计划真实首枪是tick377260 `FIRE SUCCESS`+`TEAM_SHOT SHOT AIMED_FIRE`，到377261才可消费。前版只允许等待到expired+8=377253，虽已能接受延迟HOLD，却仍会在真实首枪前错误耗完回执等待。首枪距返程开始仅22tick，距原60tick截止仍有37tick，原总预算足够；固定8tick截断是过严的实现选择。

续派同一`astra-p1-successor-v2`（累计61步，自报上下文低于85%）提交`73d8460`→main `f1d1468`：

- **WAIT_NEW_PLAN**阶段不变：仅允许旧计划自然到期后expired+1..expired+8内出现首份正常HOLD；逐tick静止观察，不能跳过任何可能签发tick。
- **绑定**：首份合法HOLD必须HOLD_FIRE、同指挥/焦点/冻结roster、返程者OVERWATCH、其他正式AIMED_FIRE/SUPPRESS满足floor、枪/健康/plan均有效；bind后冻结该plan对象，禁止重签、换计划或第二份HOLD。
- **WAIT_NEW_COVER**：只对已绑定HOLD等待，截止为`min(原返程started+60, 绑定HOLD到期)`；计划等待晚到只减少剩余时间，绝不重置60tick或8格累计预算。等待全程停步、禁射、不计返程者火力；伤情、pinned、指挥/焦点/名册、同枪、路径等仍逐tick校验；计划失效立即结束。
- **新回执**：只认绑定计划内其他正式AIMED_FIRE/SUPPRESS岗真实SHOT/LAST_SHOT且TTL8tick；直射标`DIRECT_FIRE`、压制标`SUPPRESSIVE_FIRE`。旧计划/旧回执、旁队、自身、OVERWATCH枪声、错sector/plan、过期均不可武装。
- **RESUME_NEW_COVER**：武装后继续WALK非火力移动，仍用原started/60tick、累计8格和原起点目标；恢复后若失去支撑，不再进入第二次等待，立即按NO_COVER/相应门结束。
- 诊断等待日志改为首tick及每8tick输出，检查频率不降。未改变普通OPEN_RELOAD/普通返程或默认关闭/arena/WALK边界。

`RejoinDelayedHoldTest`增至覆盖R6真实timeline：377245到期→377246等计划→377247绑定→377260新计划MG真实直射→在其余安全条件成立且计划/原deadline未过时377261可恢复；并覆盖等待到原deadline/计划到期、超60tick不得等待、旧回执/自身/旁队/换计划无效、等待中伤/失权取消等。

## 2. 主线集成强制验证

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **124套件、762项，0失败/0错误/0跳过**。
- JAR：**789,666字节**。
- SHA-256：`E7AB992EE137C55F3A224C97302664DDA1D40A03102DAD0E22A33C71D00D0A64`。
- 最新代码提交`f1d1468`。未推送、未部署；此前阶段交付报告记录的是旧构建，以本文件为最新代码/测试状态。

## 3. 最新构建真实试跑：仍无GRANT，修订等待逻辑未实机执行

原始日志：[newgoal-r8-finalwait-no-request-8685.log](../astra/newgoal-r8-finalwait-no-request-8685.log)。用含`73d8460`的f1d1468/JAR789666构建、三开关，红`af1ffc`蓝`a76da3`，约425s到开战约8685tick手动停，无自然终局：红4蓝4、红70/168蓝58.25/168、红53发17中蓝111发16中；FIRE164/TEAM_SHOT57/DAMAGE63/DEATH6。

- `OPEN_RELOAD_REQUEST=0`，无GRANT/RETURN/SUCCESSOR；新回执等待修订尚未有真实执行样本。不能声称跨计划恢复已在实机成功。
- `TEAM_COMMAND_GAP=702`：红`af1ffc`有弹260/空匣84；蓝`a76da3`有弹185/空匣172/UNFIT1。`TEAM_RECOVERY_SCAN=1`红`NO_ADJACENT`。
- P3 `OFFER_REJECTED=4`：2次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`、2次`PINNED`；无接受/实弹出弹。P4 `PROXIMITY_SCAN=179`（OPEN5/NO_CAPTAIN174），CQB全0。

## 4. 后续实机验收

1. 用f1d1468最新构建取得真实GRANT/健康COMPLETED/OBSERVED。
2. 核对`PLAN_EXPIRED→WAIT_NEW_PLAN`（静止禁射、无位移）、绑定新HOLD后的`WAIT_NEW_COVER`、新计划其他射手真实SHOT/LAST_SHOT的shooter/shotTick/support，再到`RESUME_NEW_COVER`。
3. 恢复时确认累计travelled延续、deadline仍为原started+60、没有新开预算；实际位置继续向原起点缩短、威胁距减少。到IN_RANGE/ARRIVED后交回正常planner；只有真实FIRE SUCCESS/TEAM_SHOT/DAMAGE才算复出实弹。
4. 负例：等待中受伤/失去指挥/pinned/换枪/新计划换签/旧回执/旁队枪声/到期或总超时立即停；关闭开关、非arena、非WALK对照。
5. 本修订仅提高有界策略可达性，未证明恢复率/复出实弹改善；目标保持active。

## 5. 最新f1d1468构建新目标Round8真实试跑：仍无合法窗口

原始日志：[newgoal-r9-finalwait-no-grant-8696.log](../astra/newgoal-r9-finalwait-no-grant-8696.log)。三开关、7人line_infantry镜像、同人工岛，约426s到开战约8696tick手动停，无自然终局：红`3f16a8`蓝`3fae67`；红4蓝6、红30.25/168蓝126.35/168、红37发6中蓝121发23中；FIRE158/TEAM_SHOT135/DAMAGE55/DEATH4。

- `OPEN_RELOAD_REQUEST=28, GRANT=0`：蓝CAPTAIN `3fae67 NO_COVERAGE`6次、蓝MG22次。`RETURN_*`及`SUCCESSOR=0`；新等待窗口修订仍无实机执行样本。
- `TEAM_COMMAND_GAP=345`全红`3f16a8`：有弹91/UNFIT254。`TEAM_RECOVERY_SCAN=81`：红`ENDPOINT_FILTERED=1`、蓝`NO_ADJACENT=80`。未证明到达或终局改善。
- P3本局无offer事件，真实侧探出弹0；P4 `PROXIMITY_SCAN=178`全远距（OPEN92/NO_CAPTAIN86），CQB全0。
- 无新代码，JAR789666/E7AB992E…不变；未推送/未部署、无Java残留。目标active继续等待真实窗口。

## 6. 新目标Round9／256回归：仍无GRANT

原始日志：[newgoal-r10-finalwait-no-grant-8715.log](../astra/newgoal-r10-finalwait-no-grant-8715.log)。同一f1d1468/JAR789666/E7AB992E…，三开关、line_infantry镜像，红`084f32`蓝`504f10`，约426s到开战约8715tick手动停，无自然终局：红6蓝4、红99.72/168蓝43.50/168、红114发21中蓝111发11中；FIRE225/TEAM_SHOT154/DAMAGE61/DEATH4。

- `OPEN_RELOAD_REQUEST=8, GRANT=0`：全红CAPTAIN `084f32 UNSAFE_ROUTE cover=UNAVAILABLE safe=false`；无GRANT/RETURN/SUCCESSOR，新等待修订仍未实机执行。
- `TEAM_COMMAND_GAP=348`全蓝`504f10`：有弹97/空匣85/UNFIT166。`TEAM_RECOVERY_SCAN=79`全红`NO_ADJACENT`，未证明到达或终局改善。
- P3 `OFFER_REJECTED=14`：7次`APPROACH_RIGHT_HEAD_CLEAR|NOT_SINGLE_STEP`、7次`PINNED`；无接受/实弹出弹。P4 `PROXIMITY_SCAN=177`全远距（OPEN91/NO_CAPTAIN86），CQB全0。
- 无新代码，仅追加证据；未推送/未部署、无Java残留。新目标active，继续等待真实合法窗口。

## 7. 新目标Round10／256回归：仍无GRANT

原始日志：[newgoal-r11-finalwait-no-grant-8613.log](../astra/newgoal-r11-finalwait-no-grant-8613.log)。同一f1d1468/JAR789666/E7AB992E…，三开关、line_infantry镜像，红`e4c8b1`蓝`407733`，约425s到开战约8613tick手动停，无自然终局：红3蓝4、红54.75/168蓝96/168、红91发14中蓝90发19中；FIRE181/TEAM_SHOT104/DAMAGE59/DEATH7。

- `OPEN_RELOAD_REQUEST=10, GRANT=0`：全蓝CAPTAIN `407733 NO_COVERAGE cover=UNAVAILABLE safe=true`；无GRANT/RETURN/SUCCESSOR，原寿命回执等待仍无实机执行样本。
- `TEAM_COMMAND_GAP=588`：红`e4c8b1`有弹88/空匣83/UNFIT85；蓝`407733`有弹332。`TEAM_RECOVERY_SCAN=4`：红`ENDPOINT_FILTERED=2`、蓝`NO_ADJACENT=2`，仅诊断未证终局改善。
- P3本局无offer事件，真实出弹0；P4 `PROXIMITY_SCAN=176`全远距（OPEN8/NO_CAPTAIN168），CQB全0。
- 无新代码，仅追加原始证据；未推送/未部署、无Java残留。新目标active继续等待真实窗口。

## 8. 新目标Round11／256回归：无OPEN_RELOAD请求

原始日志：[newgoal-r12-finalwait-no-request-8620.log](../astra/newgoal-r12-finalwait-no-request-8620.log)。同一f1d1468/JAR789666/E7AB992E…，三开关、line_infantry镜像，红`fd50e8`蓝`7d9130`，约425s到开战约8620tick手动停，无自然终局：红4蓝6、红84.50/168蓝132/168、红19发6中蓝83发14中；FIRE102/TEAM_SHOT57/DAMAGE38/DEATH4。

- `OPEN_RELOAD_REQUEST=0`，无GRANT/RETURN/SUCCESSOR。`TEAM_COMMAND_GAP=863`：红`fd50e8`有弹346/UNFIT1；蓝`7d9130`有弹516。`TEAM_RECOVERY_SCAN=0`。
- P3 `OFFER_REJECTED=8`：6次`LANE_ALLY|NOT_SINGLE_STEP`、2次`FIRING_POINT|NOT_SINGLE_STEP`；无接受/实弹出弹。P4 `PROXIMITY_SCAN=176`全远距（OPEN4/NO_CAPTAIN172），CQB全0。
- 无新代码；未推送/未部署、无Java残留。新目标active继续真实窗口尝试。

## 9. 新目标Round12／256回归：无OPEN_RELOAD请求

原始日志：[newgoal-r13-finalwait-no-request-8627.log](../astra/newgoal-r13-finalwait-no-request-8627.log)。同一f1d1468/JAR789666/E7AB992E…，三开关、line_infantry镜像，红`f288cf`蓝`049278`，约425s到开战约8627tick手动停，无自然终局：红6蓝5、红100.25/168蓝69.75/168、红96发18中蓝70发10中；FIRE166/TEAM_SHOT79/DAMAGE53/DEATH3。

- `OPEN_RELOAD_REQUEST=0`，无GRANT/RETURN/SUCCESSOR。`TEAM_COMMAND_GAP=936`：红`f288cf`有弹349/空匣83/UNFIT84；蓝`049278`有弹336/UNFIT84。`TEAM_RECOVERY_SCAN=1`蓝`NO_ADJACENT`。
- P3 `OFFER_REJECTED=1`：`LANE_ALLY|NOT_SINGLE_STEP`；无接受/实弹出弹。P4 `PROXIMITY_SCAN=176`全远距（OPEN6/NO_CAPTAIN170），CQB全0。
- 无新代码；仅原始证据/文档。未推送/未部署、无Java残留。新目标active继续真实窗口尝试。

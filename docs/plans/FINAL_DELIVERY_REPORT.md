# tacz-tactical-mobs 最终交付与限制报告（第24轮）

## 1. 交付结论

本目标在24轮预算内**未完全达成**，不得标记完成。可交付的是一个通过完整离线回归、默认关闭实验能力、带真实服务端正负证据与明确限制的模组构建；不能声称OPEN_RELOAD复出实弹、P3侧探实弹、P4真实CQB正向或长局自然终局已解决。

最终代码状态：

- 分支main，本地领先origin 52个提交；**未push、未部署**。
- 最新代码提交`dbe7467`，最终报告/证据提交在`75cd902`之后一个文档提交；工作树干净，无Java服务端残留。
- 强制离线全量构建：`gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，7 tasks executed。
- **123测试套件、756项，0失败、0错误、0跳过。**
- 可安装构建产物：`build/libs/tacztactical-0.1.0-alpha.1.jar`，**788,104字节**。
- SHA-256：`4AC01DED9F546804BB76B89A97F0B6B9652E6EB015D007884C3CAF66FF857B42`。

## 2. 产品化配置边界

OPEN_RELOAD默认关闭，只有arena遭遇且显式JVM开关才启用；错误/不可读/矛盾属性fail-closed，不记录原始属性值：

- `-Dtacztactical.openReload=true`：静止控制模式实验；
- 再加`-Dtacztactical.openReload.walk=true`：WALK_INTENT实验，才有后撤与归队移动；
- 再加`-Dtacztactical.openReloadRejoinSuccessor=true`：可选跨一次紧邻新HOLD的非火力返程续行；
- 非arena任何组合均OFF；`startup`原因码随`OPEN_RELOAD_MODE`输出；不接受Unicode假布尔误入实验。

联合构建证明默认OFF/非arena隔离/非法输入；多局实机真实输出`mode=WALK_INTENT startup=WALK_OPT_IN`。没有打开sprint：WALK后撤实测`WALK_INTENT,sprinting=false`约0.135格/tick，速度与装填连续性有证据，但更快步态没有安全实机证据。

## 3. 真实服务端已取得的证据

### 3.1 队伍指挥

- `SquadManager/TeamPhaseDirector/SquadCommand`真实红蓝独立command；红队长阵亡同tick撤销command，红之后0团队事件，蓝继续新计划直至遭遇结束。证据`docs/astra/live-m1-squad-command-full.log`。
- `TeamPhaseValidity`已将复合撤销原因真实拆为`PLAN_EXPIRED/CAPTAIN_*/FOCUS_*/ROSTER_CHANGED`等，计划结束带`until`；没有自动延租或重新授权。

### 3.2 OPEN_RELOAD：真实成功、撤销、归队移动

- 旧实验真实成功后撤装填：蓝M4A1 mag9→31，38tick真实reloading，WALK后撤约5.15格到自身射程42外；真实MG压制回执。证据`docs/astra/live-m4-open-reload-success.log`。这只证明后撤装填，不证明复出。
- trial4真实授权后9tick因`tacz.bullet`伤至19.2→18.0，低于20健康门，策略`UNFIT`撤销；TaCZ物理装填继续，同枪10→31，仍越距未开火。证据`docs/astra/live-p1-unfit-revoke-and-gain-5324.log`。
- 首条健康成功+真实返程移动：蓝RIFLEMAN `10379c`，M4A1真实`OPEN_RELOAD_GRANT→38tick全部WALK_INTENT/reloading=true/sprint=false/sameStack=true→END COMPLETED→OBSERVED sameStack=true before5 after31 gained=true`；真实6次其他MG SUPPRESS射击。`RETURN_REQUEST/START`后8tick全部`armedCover=true`，实际从`(20.80,98.89)`移动到`(20.84,98.10)`累计0.91格，距威胁45.03→44.25仍大于42。随后因HOLD租期正常到期（plan118804+48=118852）立即撤销。新计划给返程者OVERWATCH、OUTOFRANGE，复出0。证据`docs/astra/live-wave5-rejoin-movement-8715.log`。
- 第二套健康完成：蓝`625299`真实38tick完成、同枪10→31、`RETURN_START`及1条`armedCover=true`，下一tick被真实tacz.bullet打至19.2→18.0，`RETURN_END UNFIT elapsed1 travelled0.09`。这是返程中真实受伤撤销。证据`docs/astra/live-wave5b-rejoin-unfit-9876.log`。
- 同计划队友/队长受伤连带撤销：`13bd66`健康完成物理装填10→31，但同计划蓝队长被真实枪伤至7.82→6.62、`fit=false`，`invalid()`返回`gun_or_health`撤销整份HOLD；新计划没有新的真实SUPPRESS回执，返程立即`NO_COVER`、无START/TICK，正确不越权。证据`docs/astra/live-successor-gun-health-revoke-11096.log`。
- 后续真实回归另多次获得`OPEN_RELOAD_GRANT/COMPLETED`候选窗口、`PLAN_EXPIRED`、团队伤情等撤销，全部如实记录于`docs/astra/`与`ASTRA_WAVE*.md`。

### 3.3 跨计划续行代码（默认关闭）

- 新HOLD若紧邻原HOLD自然到期下一tick建立、同指挥同焦点同roster、返程者OVERWATCH，且其他正式AIMED_FIRE/SUPPRESS岗满足最低火力，可先原地等待；不改旧计划、不继承旧回执。
- 等待最多8tick；只认**新计划**其他正式固定射手真实SHOT/LAST_SHOT：SUPPRESS标`SUPPRESSIVE_FIRE`，AIMED_FIRE标`DIRECT_FIRE`，不把直射称压制。恢复后仍须8tick内新鲜回执。
- 总60tick/8格预算不重置、最多跨一次；返程者仍不计正式火力、不能开火；健康/路径/同枪/命令/受伤等任一失败立即停。
- 限制：`OPEN_RELOAD_RETURN_SUCCESSOR`真实事件仍为**0**。前版5局显式启用仅1局GRANT，但队长受伤提前撤销租约无RETURN_START；修订版6局显式启用全部零GRANT。纯测试与构建通过不等于实机续行成功。

### 3.4 P2长局静默/自然终局

- 真实三局统计：末枪后静默约6997/5717/7582tick，双方或多队陷入NO_COMMANDER/NO_ACTIVE_FIRE；并非都弹尽。证据`live-p1-rejoin-fixed-no-grant-{7512,6281,8098}.log`。
- `TEAM_COMMAND_GAP`真实输出，区分有弹/空匣/UNFIT/缺失；多局数据见wave3–8。
- `TEAM_RECOVERY_SCAN`真实输出，70条恒等式违规0；大量`NO_ADJACENT`/`ENDPOINT_FILTERED`，说明实验平原大量恢复失败在真实掩体候选供给，不能归因于96/32预算。恢复候选优先级与阶段审计有回归，但**未证明自然终局或静默比例改善**。

### 3.5 P3侧探

- 3次真实`TEAM_EXPOSURE_OFFER_ACCEPTED`均红队长，随后`TEAM_EXPOSURE_EARLY`：`NOT_ARRIVED/HEAD_CLEAR`，实际位置距出口格心约0.514/0.538/0.555>0.32；9条事件全部start→retreat→release，shots0。证据`live-wave3-diagnostics-and-exposure-7474.log`、`live-wave4-outbound-path-7464.log`。
- 轨迹对照证明即使同前进量直线/轴投影到位前也HEAD_CLEAR；Astra新增`approachCheck`在真实候选预检阶段累计多次拒绝`APPROACH_RIGHT_HEAD_CLEAR`，最新修订与对照见wave5b/wave6–8。
- **真实侧探出弹仍为0**：没有`stage=attempt SHOT/LAST_SHOT→TEAM_SHOT→DAMAGE`正向。

### 3.6 P4 CQB

- `CQB_CONTACT/CQB_PLAN/CQB_PAIR_END/CQB_END/CQB_CLOSE_FIRE`真实正向仍为0。
- `PROXIMITY_SCAN`多局为`OUTSIDE_ENVELOPE`或`NO_CAPTAIN`，最近可比较跨队实际位置36.94/33.05格，远超2格门槛；未发生共同硬掩体冲突，不能称安全门错误拒绝。
- 已交付更精确接触/分离/拒绝证据与离线固定夹具说明，但未执行真实硬柱正向，**不把远距交火冒充CQB**。

## 4. 关键Astra交付（真实代码，默认关闭）

- M1/M4前序Astra：队伍指挥、OpenReloadPolicy/Mode、返程策略与运行时。
- `f250934→bffbd65` P1返程硬化；`900028b→e90be6c`命令缺口诊断；`4bdcca4→a152d7a`配置ASCII fail-closed；`b618706→79388c3`启动原因/异常读取安全。
- `14b910b→5cc0fdb`恢复候选优先级；`87f6eaa→c8b40ee`恢复阶段审计；`21c677b→5b508cb`、`f19487f→76d689c`、`3c27c07→26b67d6` P3重检/轨迹/approach修复；`6e61902→d295962`、`db54c46→27f427f` P4接触/邻距审计；`7b718f9→a59fefa`计划有效性原因；`a600b83→292be43`与`c7a2a38→dbe7467`默认关闭successor及可达性修订。
- 全部在隔离worktree由Astra完成，主线审核diff、cherry-pick、强制离线构建和真实专服验收；无旧测试断言被修改。

## 5. 持续阻塞与未完成验收

以下条件在最后多个goal round持续存在，不能用更多同类随机试跑或降门解决：

1. P1：最终集成版多次真实局无合格GRANT；已有两次健康成功换弹→返程运动，但一次HOLD到期只走8tick、一次1tick即严重枪伤；没有自然IN_RANGE/ARRIVED或换弹后复出FIRE/TEAM_SHOT/DAMAGE。successor默认关闭且真实事件0，不能产品默认开启。
2. P2：长局末枪后仍可长期静默/只剩自主行为，自然胜负比例未改善；真实实验地图掩体供给不足导致大量NO_ADJACENT，需在有多样掩体的代表地图做多局至明确终局，并证明合法接班/恢复持续转化为火力与伤害。本轮交付仅诊断/候选策略与回归，不是成品闭环。
3. P3：缺少合法一侧实际到位并真实出弹的样本；approach修复只证明危险候选被拒，尚未证明替代合法路线出弹率提升。
4. P4：缺少真实共享/相邻硬掩体冲突下队长CQB令→合规近距实射或实测解除样本；固定夹具需主线继续在真实游戏执行。
5. 最终报告虽给出可安装JAR、哈希、原始日志和限制，但目标整体不应标完成；默认生产方式仍保持实验开关显式启用，未经用户再次明确授权不合并到远端/不部署。

## 6. 原始证据索引

- 总览与多轮集成：`docs/plans/ASTRA_WAVE2_INTEGRATION.md`至`ASTRA_WAVE8_INTEGRATION.md`。
- P1专题：`P1_OPEN_RELOAD_HARDENING.md`、`P1_REJOIN_TODO.md`、`P1_REJOIN_PLAN_EXPIRY.md`、`P1_REJOIN_SUCCESSOR.md`、`P1_PRODUCTIZATION.md`。
- P2专题：`P2_LONGGAME_CONTINUITY.md`、`P2_RECOVERY_SCAN.md`。
- P3专题：`P3_EXPOSURE_RECHECK.md`；P4：`P4_CQB_CONTACT_EVIDENCE.md`、`P4_PROXIMITY_AUDIT.md`。
- 原始日志：`docs/astra/live-*.log`（各局均标注构建/红蓝ID/终止方式；未记录ARENA_RESULT的手动停服局不冒充自然终局）。

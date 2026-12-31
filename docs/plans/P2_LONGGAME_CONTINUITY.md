# P2：末枪后的指挥门与资源观测

基线 1c0d77e。首个增量只修复诊断盲区，不改变战斗或胜负规则。以下是旧局，不是改动后的回归。

## 可复核的归档数据

来源：`docs/astra/live-p1-rejoin-fixed-no-grant-{7512,6281,8098}.log`。按文件逐行提取 `tick`、`event`、`squad` 和 `result/reason`。末枪取全局最后一条 `FIRE result=SUCCESS`；静默区间取严格晚于末枪、截至最后带 squad 的记录。计数是事件条数，不将 TEAM_SHOT 与 FIRE 相加，也不把每条恢复请求当一次移动或一次换弹。

|局|末枪→末记录（静默 tick）|FIRE 成功|TEAM_SHOT SHOT/LAST_SHOT|DAMAGE/DEATH 全局|HOLD 无合格射界/全部|准备授权/接班到达|
|---|---|---:|---:|---:|---:|---:|
|7512|46693→53690（6997）|178|136/25|67/4|152/194|4/1|
|6281|54628→60345（5717）|200|101/20|56/5|100/124|4/1|
|8098|61147→68729（7582）|183|119/21|64/5|126/177|3/1|

三局均未记录 ARENA 终局事件，不能仅从这些片段判定手动停服还是超时。末枪后均无 TEAM_SHOT、DEATH、HOLD 复核、准备授权、接班到达或 OPEN_RELOAD_REQUEST；6281 仍有两条 DAMAGE，另两局为零。不能把早期 HOLD 拒绝条数当作后期静默的直接原因。

|局|静默期 TEAM_DECISION_TRACE，按队（成员数/linked，帧数）|TEAM_RECOVERY NO_ACTIVE_FIRE / 移动拒绝 NO_COVER_CANDIDATE / 换弹拒绝 NO_HARD_COVER|
|---|---|---:|
|7512|464908 NO_COMMANDER（5/0，350）；c88eb2 NO_ACTIVE_FIRE（5/5，350）|1400 / 467 / 350|
|6281|4b8e07 NO_COMMANDER（5/0，286）；b2735b NO_COMMANDER（4/0，286）|0 / 0 / 286|
|8098|51a987 NO_COMMANDER（5/0，379）；abf886 NO_ACTIVE_FIRE（4/4，380）|1517 / 506 / 1137|

7512 的 c88eb2 在 53673 报 ownAlive/enemyAlive=5/5，meanHealth=0.55，critical=1；8098 的 abf886 在 68716 报 4/5、0.56、1。两队最后的逐人 rounds（slot:rounds）分别为 0:24、1:17、2:0、4:6、6:45 和 0:29、2:0、4:6、6:47；均 reload=false、hardCover=false、settled=false，非空者 canFire=true。7512 的 6 号在 53675 同时 direct/area=OUTOFRANGE。这些数值不能证明已具备安全射界。6281 两队最后 FORCE_ASSESS 早于末枪，不能当局末血量；仅有成员名册与拒绝事件，4b8e07 的 3 号贡献 286 次换弹拒绝，不能推定双方弹尽。

## 诊断修复和边界

`TeamPhaseDirector.traceDecision` 的 GATE 帧从前在逐人观测之前返回，所以 NO_COMMANDER 队伍没有对应的 TEAM_MEMBER_READINESS。仅在 TacticalTrace 已启用、arena=true、实际已输出 GATE/NO_COMMANDER 时，以同一 decisionKey 追加 TEAM_COMMAND_GAP。按 director 首帧采样，持续同一门时每隔至少 100 tick；其它已输出决策帧或时钟回退重新起算。只读已加载实体、既有 fit 规则与枪械快照；不额外探测掩体或射界，direct/area 明示 NOT_SAMPLED，不改原 GATE 的 NOT_RUN、无授权和无计划语义。

resource 为诊断优先级：实体不可用、健康不合格、枪械数据未知、换弹中、空弹匣、有弹匣余量。原始 health/maxHealth、fit、rounds、reload、canFire 分开保留；空弹匣不等于没有备弹，有弹不等于可以开火。未将资源归类反馈给任何作战策略。纯 Java 测试覆盖作用域、采样间隔、各队独立、重入、未知数据和健康优先。

## 仍待主线实机验收

同设置跑多局至明确终局，记录结束原因、末枪间隔、双方实际存活及逐人资源，按 decisionKey 对照指挥丢失前后，验证非 arena、追踪关闭以及其它门均不新增采样。区分有弹但失联、空匣无硬掩体、仍有指挥但无安全路线；分别追查既有自主行为或撤退规则、合法换弹点与换位候选。不得以诊断代替授权。比较有效精瞄/压制、伤害、阵亡及非超时终局比例；此次不声称已改善这些指标。

## 恢复换位：避免无效端点挤占掩体检查预算

`tryRecovery` 原来先按行走成本取最多 96 个格子复核掩体，找到 32 个即停，然后才判断端点能否用于本次恢复。若前 96 格均无掩体面，或前 32 个掩体都不可能满足恢复条件，静态场景下每次重试都漏掉其后的可用点。`RecoveryCoverScanTest` 用合成序列分别复现两种截断；旧局的 NO_COVER_CANDIDATE 没有格子总数，不能证明命中了此缺陷。

仅在 NO_ACTIVE_FIRE 已通过既有恢复门、待评估格子超过 32 个时，按原地、同高、既有 routePurpose/useful 和直线 ETA 下界预判优先级。两组内均保持原成本顺序，余量仍检查低优先组；不扩大图或 96/32 上限，不复用上帧结果。原掩体面、占位、路线、暴露与开火门继续生效。普通掩体搜索、失去指挥和无真实硬掩体的情形不因此获得授权。代价是密集场景每个候选格多一次廉价端点判断。

主线实机对照应包括密集多高度掩体、平坦无掩体两组；核对 TEAM_RECOVERY_MOVE_DENY 的 candidates/checks、实际派遣及到达，再看是否恢复真实出弹与非超时终局。若可达格不足或同一优先组仍超过预算，此改动不能保证找到有效路线。

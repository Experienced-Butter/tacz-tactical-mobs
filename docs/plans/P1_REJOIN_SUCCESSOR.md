# P1 — 一次相邻 HOLD 返程实验（默认关）

仅在原有 arena WALK_OPT_IN 上追加 JVM `-Dtacztactical.openReloadRejoinSuccessor=true`，进程启动时读取。不开新开关、非 arena、OFF 或非 WALK 均不续行。没有实机改善结论。

## 时间窗（据主线提供的实测时间戳）

- 118804 签发，118805 开始装填，118843 完成，118844 观察并开始回走。48 tick 的排他上界是 118852；完成时余 9 tick，实际能派发 8 次。38 + 26 = 64 > 48 只是粗估；45.03 到 42−0.5 需径向缩短 3.53 格，0.10–0.13 格/tick 理想直行也需 28–36 tick，8 tick 最多 1.04 格。实测 0.91 格位移仅缩短 0.78 格。距原位 ≤0.5 也可结束，故不推论所有地形必失败。
- 127934 开始回走后 127935 受伤 UNFIT，是独立否决，不属于可恢复的自然到期。更长路线、侧移、受伤、掩护间隔仍可能耗尽预算。

## 授权与验收

1. 仅已开始的返程在精确自然到期边界重验旧队列、当前伤情/枪/路径与旧掩护，合格也只能停步、清空旧计划和全部射击回执。检查 `OPEN_RELOAD_RETURN_SUCCESSOR` 的 command/request、oldPlan、newPlan（-1 表示无）、reason、travelled、deadline；`PLAN_EXPIRED` 当 tick 不得有 RETURN_TICK。
2. 只观察到期后第 1–8 tick 的首份正常计划，不改变岗位或提高火力。逐 tick 核查指挥、焦点、名单、健康、路径及原预算；确实无计划才记 `WAIT_NEW_PLAN` 并静止。允许其他队员按原流程准备枪械，不能让返程者参与准备或执行恢复移动。无计划直至第 9 tick 则 `no_successor`；首份不合格立即 `successor_ineligible`，不再寻找下一份。必须合法 HOLD，返程者仍为 OVERWATCH。仅其他队员对同目标的正式 AIMED_FIRE 或 SUPPRESS 岗位计入本次续行的 minimumFire，达标只允许等待。
3. 8 tick 只限制首份计划出现。验证并绑定该 HOLD 后，`WAIT_NEW_COVER` 静止等待至原返程 deadline 或该 HOLD 失效，以先到者为准（均不含截止 tick）；每 tick 停步、禁射和安全复检，首 tick 及每 8 tick 记录一次。总时限到达为 `TIMED_OUT`，计划到期按 `PLAN_EXPIRED` 终止，不能二次续行。
   核对 `RESUME_NEW_COVER` 的 newPlan、shooter、shotTick 与 `TEAM_SHOT`：必须同计划、非本人、固定射手、非出击、结果 SHOT/LAST_SHOT；岗位与意图必须为 AIMED_FIRE + AIMED_FIRE（`support=DIRECT_FIRE`，不计压制）或 SUPPRESS + SUPPRESSIVE_BURST（`support=SUPPRESSIVE_FIRE`）。延续射击、旁队、旧回执均不算。射手仍须同枪、健康、有余弹且未装填；LAST_SHOT 本身不能让空枪合格。原计划及到期检查仍只接受压制。首次及恢复后回执年龄均须 ≤8 tick；恢复后丢掩护立即 `NO_COVER`，不重新等待。
4. 全程同一 request，原始 60 tick 和累计 8 格不重置（含暂停漂移），不得二次接力。核查返程者不作为 cover、extra、aimed 或保底，不开火；到位或入射程后走正常重规划，另行核实首次合法复出射击，不保证发生。对照组关闭新开关复验原到期立即结束。

主线提供的 118853 样本中队长独立直射、minimumFire=1，足以通过岗位检查，但 118859 重签后的 118863 首枪跨计划，不能倒推恢复。等待期间不会主动进行 HOLD review 重签。验证成功必须另取同一新计划窗口内真实射击、随后恢复且位置变化的样本。

R6 时间线：377238 开始返程，377245 到期，377246 等计划，377247 绑定首份 HOLD，377260 机枪手正式直射，若其余条件仍成立则可在 377261 消费；原累计 0.85 格不清零，仍受 377295 计划到期及 377298 总截止限制。此为策略回放预期，不代表完成真机恢复。

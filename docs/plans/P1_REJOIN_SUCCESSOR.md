# P1 — 一次相邻 HOLD 返程实验（默认关）

仅在原有 arena WALK_OPT_IN 上追加 JVM `-Dtacztactical.openReloadRejoinSuccessor=true`，进程启动时读取。不开新开关、非 arena、OFF 或非 WALK 均不续行。没有实机改善结论。

## 时间窗（据主线提供的实测时间戳）

- 118804 签发，118805 开始装填，118843 完成，118844 观察并开始回走。48 tick 的排他上界是 118852；完成时余 9 tick，实际能派发 8 次。38 + 26 = 64 > 48 只是粗估；45.03 到 42−0.5 需径向缩短 3.53 格，0.10–0.13 格/tick 理想直行也需 28–36 tick，8 tick 最多 1.04 格。实测 0.91 格位移仅缩短 0.78 格。距原位 ≤0.5 也可结束，故不推论所有地形必失败。
- 127934 开始回走后 127935 受伤 UNFIT，是独立否决，不属于可恢复的自然到期。更长路线、侧移、受伤、掩护间隔仍可能耗尽预算。

## 授权与验收

1. 仅已开始的返程在精确自然到期边界重验旧队列、当前伤情/枪/路径与旧掩护，合格也只能停步、清空旧计划和全部射击回执。检查 `OPEN_RELOAD_RETURN_SUCCESSOR` 的 command/request、oldPlan、newPlan（-1 表示无）、reason、travelled、deadline；`PLAN_EXPIRED` 当 tick 不得有 RETURN_TICK。
2. 只观察下一 tick 正常规划结果，不改变任何岗位、强造压制或提高火力。必须原指挥/焦点/全员、合法 HOLD、无并发动作，返程者非火力 OVERWATCH，其他人独立满足 floor 且已有 SUPPRESS 岗。纯瞄准的新 HOLD 将拒绝，旧样本未证明会出现合格新压制；应统计 `no_successor`、`successor_ineligible`，不可把拒绝当成功。
3. `WAIT_NEW_SUPPRESS` 最多静止 8 tick，严核新 plan 签发以来的同枪、仍可用、非本人的真实压制 SHOT/LAST_SHOT（≤8 tick）；只有 `RESUME_NEW_SUPPRESS` 后允许单 tick 步行。逐 tick 核查未被压制、未受伤、安全走廊、报告、射线及新枪况。检查丢掩护后立即 END、不再等待；检验中断/撤回/失联/变员/换枪/CQB 负例。
4. 全程同一 request，原始 60 tick 和累计 8 格不重置（含暂停漂移），不得二次接力。核查返程者不作为 cover、extra、aimed 或保底，不开火；到位或入射程后走正常重规划，另行核实首次合法复出射击，不保证发生。对照组关闭新开关复验原到期立即结束。

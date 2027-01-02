# R103 / 01 证据与根因

2027-01-02 12:53 +08:00 · `astra/r103-fire-support-red` · `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\r103-fire-support-red` · 基线及当前 `bc6e5ea`，初始 `git status --porcelain=v2 --branch` 干净。

目标：复核第二局红方早期静止、少数开火是否为故障。分析完成，**部分成立**。PowerShell 按首个同名字段解析 [7169 行原始记录](docs/astra/visible-r103-12v12-fire-support-mirror-e586e4.log)，L5 ARENA_FIGHT=765995 为零点，比 L1 晚 30t；L7138 自然 RED_WIN t2028，6:0，86:97 发，49:26 中，0:0 换弹。L331/L530 首发 t69/115。

- [0,300) 红仅两机枪手 14 发，蓝 4 人 19 发；[0,600) 红 6 人 31 发、蓝 7 人 42 发；[0,900) 红 8 人 52 发、蓝 9 人 71 发。L1347→2464 之间 [206,437) **红 0 发、蓝 23 发**；红步枪手 100/102 次 readiness 为 still，蓝 160/174。采样不等于连续静止时长。
- 开头双方 12 人均接触退避。红队 9 名非机枪手实测首点至最远点 6.1–19 格，但队长和 6 名步枪手前向投影最多仅 0.2 格。`GunnerBrain.java:451–488` 全线侧移、`ContactReactionPolicy.java:9–14` 限时；`TeamPhaseDirector.java:334–349,2519–2531,3460–3499` 射线复核与静止兜底，`FireControl.java:349` 距离门。红零发 2d024a/3e8d5f/47f096，蓝 85662d/8df748；两突击手均阵亡。红队长后续位置稀疏，不能认定每刻原地不动。
- 前 600t 双方各 48 条 STATION UNREACHABLE。`CoverCoordinator.java:322–355,369–376` 只许当前脚下、附带避让/射程/探头约束；`CoverAllocation.java:52–70` 为候选代价被过滤，并非 48 次原版寻路失败。`TerrainWalker.java:320` 实际 vanilla_rejected 红 1 蓝 8。`TeamPhaseDirector.java:1078` 以队长名义输出团队拒绝，不能算队长本人失败。红有 8 次恢复移动授权、6 次到达；双方无早期指挥中断，日志无 FORWARD_BRAKE 或 PEEK_HESITATE。

未发现红侧独有或可复现的失效分支；无证据证明被拒路径安全、存在可用射线或队员错误忽略合法命令。保留真实视野、移动、射击、伤员与协同安全门。当前草稿仅本页、步骤记录；不改源码/测试。尚未构建、未实机；下一步将逐员表落盘并跑离线全量。可由新接手者依原日志与代码复核，局限是单场且非逐刻轨迹。

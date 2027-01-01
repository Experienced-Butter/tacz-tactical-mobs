# r91 破局器收口交接

2027-01-02（UTC+8） · `.astra-worktrees/stalemate-followup-b` / `astra/stalemate-followup-b` · `4fdbea5` → `c6872ba`（源码及测试）。离线验收完成，尚未启动客户端或服务器、未推送。主代理可直接接手，不需要旧工作树或未提交代码。

## 目标与证据

保持狙击手独立；竞技场己方 200 tick 无开火、受伤或有效机动时，派一名合格远程火力向合法报告方向尝试前进 5 格。依据 [原始日志分析](HANDOFF_STALEMATE_FOLLOWUP_01_ANALYSIS.md)，r91 丘陵 7v7 后期 5v1，206 条 STALEMATE_BREAKER 中红 26 次启动、蓝 180 次无合格枪手。红 26 次 FORCED_ADVANCE 均由 7a2204 执行，实际水平 4.09–4.86 格，平均约 4.79；25 次下一 tick 同人被普通掩体恢复拉回。+8454 手动停局，无 ARENA_RESULT。

旧逻辑按成员插入顺序，第一名取得安全路径就消耗本轮机会；另外三名远程即使就绪也可能没机会，另一人是近战霰弹。就绪采样不证明每人当刻有安全路径。蓝仅余 MP5A5 突击手，属 CLOSE，资格拒绝正确，问题是反复记录。

## 实现与验证

- `StalemateBreaker` 保留按人、固定半径、最长 1200t 的前进记录；`CoverFront` 只过滤普通 refuge，紧急动作不依赖该过滤。首轮按上次行走者轮转，重试不锁人；同因拒绝限频，不抑制开始与结束。`CheckedWalk` 共享 0.6 到达容差；足量落点优先，按实测位移标明短步。新增 `StalemateFollowupTest` 九项，含无候选时解除过时限制的补强断言。详见 [实现](HANDOFF_STALEMATE_FOLLOWUP_02_FIX.md)。
- 编译、两轮定向及 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均 exit 0；全量 189 套件 / 1178 项，失败、错误、跳过均 0。[验证记录](HANDOFF_STALEMATE_FOLLOWUP_03_VERIFICATION.md) 含完整命令和 JAR 指纹。无未提交实现草稿，构建物不提交。

## 剩余工作与第一步

主代理先审查并合入 `c6872ba` 及随后文档提交；不要再叠加旧 `61d0366`。集成全量复测后按 [同局核对表](docs/plans/STALEMATE_FOLLOWUP.md) 实测。普通回撤以外的明确战术机动、避险、交战、过期均可改变站位；远程全部失格或无安全路径时仍允许等待。离线测试未证明实机不振荡、轮换成功或自然完赛。

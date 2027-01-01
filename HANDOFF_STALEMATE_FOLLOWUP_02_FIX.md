# r91｜实现交接

> 最终状态（2027-01-02 UTC+8）：`.astra-worktrees/stalemate-followup-b` / `astra/stalemate-followup-b`，基线 `4fdbea5`，源码及九项新测试 `c6872ba`，无待补源码。收口时修正仅在选掩体时解除限制的漏洞：`update` 逐 tick 调用 `expireFront`，即使换弹或威胁绕过普通恢复，结束后旧限制也不会恢复；无新报告本身不误删。补强对应测试，旧测试未改。定向五套及全量 189 套件 / 1178 项通过，未实机。可直接交主代理合并复测；下文仅为早期实现快照，无需重复合并 `61d0366`。

2027-01-02（UTC+8） `.astra-worktrees/stalemate-followup` / `astra/stalemate-followup`，基线 `706f387`，运行时代码 `61d0366`。`gradlew.bat compileJava --offline --console=plain` exit 0，54s，只有弃用提示。未跑测试、未开游戏。源码已提交，文档为同目录未提交草稿。可接手，下一步第一步：以 r91 的真实坐标构造独立回归测试并全量构建。

- StalemateBreaker 在真实到达且终点再验安全、水平接近报告点至少 0.25 后，按成员记固定半径；CoverFront 仅在普通 refuge 候选中剔除比该半径远超过 0.2 的点，最多 1200t（可覆盖四人轮转）。不续占位、不改指令、强点、锚点、射击许可或静默计时。自身开火、受伤、危害/冲突/伤员中断或重置解除；显式机动、避险与换弹独立。过期、威胁变化或报告移开超过 8 格不拦。风险：不保证显式命令不会回撤，不改变终局规则。
- 首次 offer 优先上次行走者之后的可用者，末尾回绕；本 tick 其后成员可补位，40t 重试全员再选。不改 SquadManager 循环或单人所有权。相同拒因每 400t 一次，变因或新一轮即时记录，未将失败当反应。
- CheckedWalk 共享原本 0.6 到达半径，逐点校验提成可注入的 validSteps。破局实际落点优先 5.6–6.5 格以消化停止容差，不增最大路径 9；否则按距离递减尝试短步。真实不足 5 单记 short_safe_endpoint，无前进 no_forward_gain，危险 unsafe_arrival，均非 arrived。路径、占位和枪态门未放宽。

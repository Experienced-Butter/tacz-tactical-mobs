# 丘陵 r91｜防止破局后退回原掩体

2027-01-02（UTC+8） · `astra/stalemate-followup-b` · `4fdbea5` → `c6872ba`。离线通过，待主代理集成实测。

## 对照样本

`docs/astra/visible-r91-hills-long-8da041.log`：L10782 的红 7a2204 从 z=-116.60 出发，L10824–25 到 z=-111.91 并释放占位，L10827–29 下一 tick 向 z=-116.50 发出普通掩体返回路径，L10902 又到 z=-116.52。红 26 次都由同人走、25 次下一 tick 返回。旧首个成功者清空机会，后排就绪远程没有公平尝试；蓝独存的近战 MP5 不该改为远程，180 次同因日志则可减少。详见 [分析](../../HANDOFF_STALEMATE_FOLLOWUP_01_ANALYSIS.md)。

## 实现约束

1. `SquadManager.update` 所在循环调用 `e.breaker.update`；`GunnerBrain` 执行单人步行。`GunnerBrain` 和 `TeamPhaseDirector` 的普通恢复共用 `CoverFront.recover` → `CoverSide.refuge`，在 `CoverFront:116` 过滤候选，不替代可行性或射界检查，不改变团队锚点、狙击、避险、换弹或胜负规则。
2. 实际到达同格、着地、距格底中心至多 0.6，复核终点安全且对原报告水平接近至少 0.25 格才记录该人的半径。普通候选不得超出该半径 0.2 格以上；不随小步回退放宽，最多 1200t，不占用路径或格子。自身射击、掉血、危害/冲突中断、伤员、换弹、需拔枪、威胁期、报告水平移开超过 8 格、退出战斗、过期等解除。无候选也逐 tick 检查；友军射击会重置团队钟，不等于本人射击。
3. 目标中心优先 5.6–6.5 格，项目原路径预算仍为 9，足量路线不可用才按距离降序尝试较短路线。`arrived` 要求实测水平位移至少 5 格且有前向收益；`short_safe_endpoint`、`no_forward_gain`、`unsafe_arrival` 不混作成功。
4. 每轮首次优先上次执行者之后的合格长枪，无后继则按原顺序回绕；首选实际尝试失败后后续成员可接手，40t 后重试不限制人选。没有可行路线就不硬派。连续相同拒因每 400t 一次，原因变化、新一轮、真实启动和 FORCED_ADVANCE 仍可记录。

## 主代理实机核对表

先合并复测，再重跑 r91 同条件丘陵 7v7，红 `fire_support`、蓝 `overwatch`。保留从 ARENA_START 到终局或人工中止的完整追踪。

- 按队、成员、时间关联 `started` 的 from/goal/target 与 `FORCED_ADVANCE` 的 at/achieved/reason；对照下一 tick `COVER_FRONT_HOLD return`、后续路径、下次出发点。报告稳定且无解除事件时，观察是否连续缩短水平距离，不能仅数到达次数。
- 同时核对长枪资格、枪态、路径及占位；多名合格可达时应轮换，不应强派近战或 SNIPER。遇险、受伤、换弹和撤退仍须能及时退避。
- 对照 40t 重试和 400t 同因日志节流，检查是否仍有循环回位、无效短步或拒因刷屏。记录自然 `ARENA_RESULT` 和耗时；若中止，标明实际 tick、存活、最后有效反应和阻塞原因，不能算自然完赛。

[离线证据](../../HANDOFF_STALEMATE_FOLLOWUP_03_VERIFICATION.md)：189 套件 / 1178 项，失败、错误、跳过均 0。此结果不等同于通过上述实机验收。

# P4：自然局距离样本与签令前观测

对主线归档逐行流式统计，按 tick、squad、member 去重（同 tick 同成员留最后一个 pos）。只用 FIRE、DAMAGE、DEATH、MOVE_MODE、RUN_WINDUP、RUN_READY 的成员 pos；不用 SIGHT.pos、aimPoint、指挥距离、目的地或不同 tick 的位置拼接。不同队两两组合，算水平距离及高差。位置四舍五入到 0.01 格。

| 局 | FIRE/DAMAGE/DEATH | 有位置 tick / 双队同刻 tick / 跨队对次 | 最近水平样本 | 最小 FIRE.targetDist | CQB_* |
|---|---|---|---|---|---|
| line_infantry 8659 | 178/50/4 | 186 / 35 / 48 | 36.94，tick 76892，行 124/126 | 37.53 | 0 |
| assault 8671 | 166/56/7 | 185 / 27 / 38 | 33.05，tick 85815，行 104/107 | 36.42 | 0 |

可比样本全部在 2 格外，不能推定未采样时段也没有接近，更不能推定已有硬掩体却被哪一门拒绝。没有证据支持降低门槛。旧归档不含下述新事件。

## 复跑时读 PROXIMITY_SCAN（不是 CQB 令）

只在 arena 启用战术跟踪时记录；首次、状态或 gate 改变立即报，其余每 100 tick 至多一次。按队查看累计 updates（调用次数）和 hardUpdates（出现至少一对共用硬物的更新次数），其余数字是报出当次的瞬时值。仅涵盖实际执行的更新和已加载双方，不能从缺报、关日志、未加载或日志末尾的未报区间推断整局没有接近。

- UNOBSERVED：没有可比位置，查 NO_MAP、NO_RIVAL 或缺少已加载成员。OUTSIDE_ENVELOPE：当次有可比对，但没有同时满足水平 ≤2、|dy|≤1 的对。minHorizontal 是水平最小值，未必满足高差。
- NO_COMMON_HARD：有近距对，但共同邻格内未查到硬物；身体接触、既有藏点仍可能独立触发原 CQB。hardPairs 按双方脚格水平一格邻域交集、较高脚格及上一格的现有 hard 判定独立统计，不因身体/藏点优先而漏报。
- COMMAND_BLOCKED：已查出共同硬物但队长不可用或撤退，查 gate。OUT_OF_COMMAND_RANGE：队长门开但硬物对均不在指挥范围。LINKED_HARD：至少一对过通信门；此时才关联同 tick 同队 CQB_REJECT（危险、人数或规划器）或 CQB_PLAN、已有令续用和 CQB_CONTACT。见证对优先记录通过通信门的一对，不保证为评分后选中的对。仅见证不计实弹、解除或近战。
- 记录是只读旁路，不发布目击、目标、枪线或命令。继续沿用 P4 共享硬柱、穿柱阻射和空地对照，按真实同令成员及对手核对闭环。

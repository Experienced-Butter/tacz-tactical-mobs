# 同墙几何（2027-01-02 00:54 +08）
- `astra/late-cover-stall`，`D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-cover-stall`，基线/当前 beead4d；未提交 SameCover.java、TeamSnapshot.java、交接和步骤日志。
- 目标：识别 r72 四个斜距组合。已改真实几何和快照：4.5 仅粗筛，双方到相应面各小于 2，跨过硬格中面且高差 ≤1。没有改变普通两格 shared/evidence/pairEnd。以同一半径筛转角；退后一格时 BFS 最多五步，逐步重新验证，未产生 LOS。
- 证据：旧 SameCoverCqbTest 38 的反例距远侧墙面恰好 2，不能只提欧氏半径。未构建未实机；待加 r72 回归。风险为动态路径、转角目标切换。可直接接手，下一步先改指挥与本地交接；不改开局与火控。

# 01｜数据与分母

2027-01-02（上海）；`astra/fire-cadence-audit`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\fire-cadence-audit`，基线/当前 `140a2f9`。`git status --porcelain=v2 -b` 返回 0、初始干净。目标：仅靠既有事件流验证三轮低开火体感，判别时长、减员、职责与协同。已完成数据盘点，尚未做全量统计。

- `docs/astra/visible-r{73,74,75,78,79,80,81}-*.log` 各一份；前四轮对照，后三轮目标。r81 L1–7 含非本场 `arena=false` 与 30 tick 倒计时；只取 ARENA_FIGHT 后、RESULT 前，按红蓝 squad 和 arena 过滤；相对时间 `t=tick−fightTick`，全局 1…T，另查 t=0 是否有开火。r81 515674→518488，差值与 L4571 的 2814 对应；实战高度 56 不是指令中心 74。结算 67+55 发，9 条场内死亡待脚本复核；结算后尚有 162 行，不纳入。
- r81 L4562–69 表明 FIRE 的 `result=SUCCESS`、burst、shots、walking、wounded、adsReady 与 DAMAGE 行不是同一计量单位。以结算 Shots/Hits/Reloads 交叉核验；`shots` 不累加，不按伤害行算命中。先判明确接触与 ENGAGED 采样，再按首枪…末枪闭区间统计成功/全部开火 tick、阵营、逐人及存活暴露；用 10/20/40 tick 滑窗敏感性检验“不到一半”，不推断声音实际时长。相邻发 Δ（同 tick 可为零）与无人开火 Δ−1 分列。readiness 只作事件样本，不填整段。
- 待证假设：人数、兵种、残局、火控/协同等待；尚未排除任何机制。禁止使用全文件简单计数代替本场或将无 FIRE 等同拒绝。未跑构建、测试或游戏；未改源码、配置、资源、测试。仅本文件与步骤日志未提交。无阻塞；下一步先解析各事件键和样本缺失，再计算七局。可直接接手，入口为上述归档和统计口径。

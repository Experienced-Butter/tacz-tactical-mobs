# 运行时接线 · 2027-01-02 02:06 +08
astra/captain-safety · D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/captain-safety · 基线及当前 140a2f9。目标：在原有控制器内约束队长前出。未提交草稿为 runtime/GunnerBrain、TeamPhaseDirector 与 core/team/TeamPhasePlanner；还未测试或实机。

GunnerBrain.search 在原搜索腿计时之后、permitSearch 之前选后位，保持超时轮换及真实眼位守卫；支援、扫荡、步枪侧击与回锚点也检查。正式 FORWARD 在探测预算前过滤，checkedLeg 校验目标和沿途节点（不拦 SEEK_COVER）；Planner 队长后排跟进、同扇区不得超过健康可战者。保留伤员、撤退、近防、独存、无指挥、占位、ADS、最低压制和换弹的所有原始门槛。未更改主动开火、反应防御或探头所有者；故不能防止敌人接近导致的被动首死。

可直接接手：下一步新增行为测试、验证编译和旧守卫，注意恢复时不应卡死。

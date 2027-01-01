# 屏线策略 · 2027-01-02 02:04 +08
astra/captain-safety · D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/captain-safety · 基线/HEAD 140a2f9。未提交草稿 src/main/java/com/example/tacztactical/runtime/CaptainScreen.java。目标：把队长的拟议目标转换为真实队形后的站位，策略完成待接线；尚未构建、未实机。

仅统计活着、有弹、非伤员/换弹的在链屏护者；全部已加载存活队员参与 80 格指挥检查。轴向用既有搜索朝向或已知报告，孤立侧击者最多拉开第二人 4 格。偏好距离 assault/line/fire_support/overwatch 为 2/3/4/5；检查真实地表、热区、碰撞、占位、CoverSide 与路由，最多四次寻路。无可选后位返回原申请；不授权移动或开火。无实报不评射窗、不写入感知。风险：动态障碍或后续转向可能改变路线，不能承诺不首死。

可独立接手：先接 GunnerBrain 搜索与常规前出，再接 TeamPhaseDirector 路径、Planner 先后顺序；保存原控制权，补回归。

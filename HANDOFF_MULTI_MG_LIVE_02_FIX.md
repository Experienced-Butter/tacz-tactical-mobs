# 多 MG 实机缺口：实现

2027-01-02，`astra/multi-mg-live`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-mg-live`；基线/当前 60147bd。四个 runtime 文件为未提交草稿；此时只做源级检查，尚未运行测试或游戏。可直接接手，下一步新增 MultiMgLiveTest 并强制离线全量。

- `FireControl.service` 对明确的低弹、无任务安全窗口在 FieldReload 停枪/走位之前判断。`MachineGunCoordinator.availableForService` 仅让本枪有效 OPEN 启动预约参与否决，非授予开火。末端 startReload 仍兜底，空匣原路线。12 tick 上限仅限 MG，不能抢过其他安全门；OPEN 本身会取消失败预约，未来若要区分取消原因需主代理在 TeamPhaseDirector.updateOpen 的 START_FAILED 处分流。
- `PersonalThreat` 只把本人通过原视觉、射线和优先器实际选中的正面个人目标写入单独意向表；同伴当前/上 tick 选择弥补未开枪窗口，真实射击仍独立。不得用意向当开火、火力底线、射界或让拍凭证。新枪在安全范围内用原策略重选；原小队焦点与贴身、旧瞄准、保护岗位仍不可被换走。
- `SupportStation` 复核续租终点或实际抵达点，不新增敌情扫描。保留单租约、路径与安全预算；`Turns` 每 tick 清理一次，整轮被占用的排队者保留到下个槽，有到期请求却缺席的队首仍让位。候选、排队、启动和释放分开记录。
- 诊断按枪/事件限流；换弹周期与变更后的目标不被上一条吞没。注意不等于游戏验证，显式安全窗口之外 FieldReload.tick 的直接清晰射界 veto 仍属原策略。

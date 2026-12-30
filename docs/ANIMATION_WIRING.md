# 战术枪手动画接线

## AI 只提供最终状态

`SquadManager.tick` 对每个参与当次 AI 处理的已加载成员调用一次七参数 `GunnerAnimationServer.tick(level, e.id, member.id, p, now, phase, side)`。正常路径在 `GunnerBrain.tick` 返回后读取 `member.peek`，不发布循环中间步骤。竞技场未开战、守卫/暂停、超出 AI 预算、危险接管、拔枪等待或失败都传 `null, null`；危险与拔枪分支在原有取消掩体后、`continue` 前同步。未加载成员不调用，离场事件及 Hub 过期检查负责清理。

`PeekController.animationPhase()` 仅返回真实阶段；未到隐蔽点、RELAY、无有效控制器及非竞技场均不提供阶段。`animationSide()` 仅在 PEEK_OUT、EXPOSED 返回实际左右侧。HIDDEN 为掩后预瞄，WITHDRAW 保留上一侧收回。探出中丢失掩体时 Hub 先撤回；无掩体时依据 TaCZ 真实瞄准状态显示持枪或瞄准。动画不写战术状态，不控制射击、姿态或寻路。

## 击发与撤回顺序

`Tacztactical` 将 Hub 注册到 NeoForge 游戏事件总线。`firePost` 仅处理 TaCZ `GunFirePostEvent` 的 SERVER 副本和服务端掠夺者。`onShot` 还要求已有匹配的追踪记录、存活未移除、队伍标记匹配、主手为 TaCZ 枪。首次建档之前的事件被忽略。标准枪由 TaCZ 在一发的弹丸循环后发布该事件，霰弹不按弹丸数重复计数。事件不提供每颗弹丸的入世结果，也不证明命中；不发该事件的枪包没有推测性后坐。

AI 和后置事件均使用 `level.getGameTime()`。Hub 仅拒绝比最新快照更早的时刻，时间线接受相同 tick 的 `shot`。事件先到，随后 AI 更新保留 `shotTick/shots`；AI 先到，随后击发只更新脉冲，不重启隐藏或撤回。每次序号变化即触发发布判断，不等 10 tick 心跳；同 tick 的多发共用最后一次视觉脉冲。没有客户端或 `FireControl` 补记路径。

## 验证边界

`AnimationWiringTest` 覆盖阶段、侧向、独立 NeoForge 总线上的模拟事件分侧和同 tick 隐藏后坐；`GunnerAnimationTest` 覆盖末发与撤回顺序。未启动游戏：仍需验证真枪事件、联网追踪、站卧左右探头、末发回收、换弹、普通掠夺者回退与第三方渲染器兼容性。

本次仅使用项目自有动画层及已安装依赖的公开 API，未复制或打包 YSM、Baritone 代码或资产，未内嵌 TaCZ。

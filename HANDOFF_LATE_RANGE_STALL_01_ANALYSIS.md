# 01 · r76 诊断

时间 2027-01-02 01:16 +08:00；分支 astra/late-range-stall，工作树 D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-range-stall，基线/当前 97549b0。目标：纯 AI 2–3 名长枪失去射程后有且仅有一个安全推进名额。静态定位完成，尚未实现、构建、实机；未提交仅本交接和步骤日志。

证据：docs/astra/visible-r76-range-stall-d677e0.log:5284–5305 两队 GATE NOT_RUN/NO_COMMANDER，TEAM_VISUAL_EYE 年龄 1–4，红队长 0.55/24，MG 健康 13 发；双方 STATION UNREACHABLE，FLANK 仍刷新、searching=false，最近水平距离 47.34。蓝队终段同样没有有效下令者，不能仅解释为瞄准未就绪；不推断每一帧队长血量。不是无目击、弹尽、近距同墙或开局问题。

TeamPhaseDirector.updatePlan:1444–1467 按健康和指挥距离组成 team，NO_COMMANDER/NO_TEAM 提前返回并清 noFireFocus；tryRecovery:752 与调用点 1622 需正式拒绝 NO_ACTIVE_FIRE，末段连规划都没执行。update:1370–1405 因 free=false 无法累计常规 NoPlanWindow，regroup 也依赖最近拒绝。execute:3282–3341 先站位再个人转移；LeaderlessAdvance.scope:78 依据实体 ID 是否为空，并不因 unfit 进入独立模式；孤队长要求真实单人。SupportStation:364–416 仍需健康队长、6 发，重接触还需伙伴，RELAY/ForwardHold 依赖屏线/支点；LongGunStandoff.reliefLimits 也要求实际屏线。接敌时没有退回 SEARCH 的理由。

下一步第一步：新建 LateRangeRecovery，使用沉默时钟、队内目击与 CoverSide.nextStrongpoint；接入 SupportStation 唯一租约及 TeamPhaseDirector 空闲门，复用 Survey 干地、碰撞、占位、路径和 LongGunStandoff。绝不扩展旧单人作用域、改变开火/近防或修改旧测试。风险：实图无射界/路径时须拒绝；不能将模拟断言当成实际战果。可直接接手：是，现场、边界和改动范围已列明。

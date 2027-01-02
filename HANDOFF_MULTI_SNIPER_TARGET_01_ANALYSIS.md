# 多狙击独立目标 · 分析

2027-01-02 11:53 +08｜astra/multi-sniper-target｜.astra-worktrees/multi-sniper-target｜基线/当前 60147bd（任务指定）

目标：不改枪控、不写团队目标，给有多条合法枪线的同队狙击手分配不同敌人。分析完成，尚未改代码或运行构建/游戏。只读核对源代码，r92/93/96 为主代理提供的背景，未另作实机结论。

- `runtime/SniperPositioner.java:158–209` 始终取 e.target；`SniperCoordinator.java:80–96` 同样固定按队伍目标错峰。基线没有按射手分配目标。
- `CombatTarget.java:35–74` 仅给名单，需逐射手验证。`PersonalThreat.java:117–136` 示例要求真实可见、视野、能见度距离和安全身体点。不得把名单、旧报告、同伴视野当授权。
- `FireControl.java:350–363,376–428,468–500`：普通 fire 会再次 resolve 团队目标，clearShot 会 remember/observe，不能替换 m.sight；firePersonal 用独立 Sight、defence.owns 和 mayDefend，重验目标/枪线/ADS/扳机，成功才计数，跳过团队 shortRange 回执。`PersonalThreat.java:25–78` 可用 closeSight/raised 从真实本帧身体点生成连续个人瞄准。`TeamPhaseDirector.java:3162–3187` 限竞技场、已警告、无压力及防卫窗口；不能伪造窗口。此路径若实机过窄，应由主线添加狙击专用入口。
- 只动 SniperPositioner、SniperCoordinator、新 SniperTargeting 与新增测试；旧断言、团队调度、枪控、PersonalThreat 不动。当前草稿仅本文和步骤日志。可独立接手：第一步实现按当帧可见边匹配，失效回原行为；再编译、补测、全量验证并提交。

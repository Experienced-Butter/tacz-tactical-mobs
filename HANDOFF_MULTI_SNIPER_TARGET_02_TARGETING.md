# 多狙击独立目标 · 实现

2027-01-02 +08｜astra/multi-sniper-target｜.astra-worktrees/multi-sniper-target｜基线/当前 60147bd

目标：合法多目标分配并保留旧门。已在 `src/main/java/com/example/tacztactical/runtime/` 完成未提交草稿：SniperTargeting 按 UUID 增广匹配，射手逐个验证真实可见、能见度/视野/射程、安全身体点，次级另过 mayDefend；每帧只向同场成员存 UUID 建议，执行者重新验证。SniperPositioner 用独立 closeSight/raised → firePersonal，次级不走 clearShot，瞄准与射位用同一身体点；切回时重置瞄准。SniperCoordinator 同实际目标才错峰，增加同伴独立朝向避让。未改旧测试、枪控或任何团队代码。

证据：`FireControl.java:313–347,376–428,469–500`、`PersonalThreat.java:25–78`，`P0Diagnostics.Lane` 物理阻挡才允许上身重采。已静态复核移动释放射界引起的立即停步，保留冷却期有效安全路线。风险：现有个人许可窗口有限，警告前、压力、团队计划中仍走旧行为；未编译、未测试、未实机。可直接接手；第一步跑离线 compileJava，新增独立测试后全量构建。

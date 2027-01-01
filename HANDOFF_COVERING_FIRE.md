# 交割：推进掩护压制
- 目标：未到有效射程前，有真实推进者+新鲜敌情+安全线时由空闲静止长枪作有界区域压制；不假瞄准/不抢保底。
- 已完成：CoveringFire.java、FireControl.fireCovering/log、TeamPhaseDirector.coverAdvance/advancingAlly、CoveringFireTest3项；保留原ADS/aim日志兼容。草稿被INVALID_REQUEST中断后主线修兼容/测试；commit与main强制构建由主线完成。
- 未完成/风险：未实机；关键接线需验证`shoot`何时调用`coverAdvance`（只在normal point==null且非suppress/walking/aimedHold），`plan!=null`排除可能让大多数推进被正式计划挡掉，真实触发率待r59日志。压制从m.aimSince=now直接区域射，无额外ADS延时，依赖真实枪cool/ready；若显得瞬发需再调。
- 下一步：提交/cherry-pick/主线强制构建；r59观察推进阶段压制弹/ADS比例、蓝队友压制、弹药消耗。

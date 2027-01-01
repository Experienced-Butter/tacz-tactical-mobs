# 异高射位接力
2027-01-02 +08，astra/hill-stall-b，.astra-worktrees/hill-stall-b，基线/HEAD 68cfb48。实现草稿未提交，待测试。
复核 r83 L5065–5073：不是缺弹或全服冻结。TeamPhaseDirector 1374–1402 允许近期拒绝且空闲时向 SupportStation 提供局部恢复，不必删除整队 roster 门；284 的 fit 以生命比例判定，不等于 wounded.active()。LongGunStandoff 31–71 排除重伤的虚假前沿，只有健康屏线实际前移或无健康短枪且其余限制允许时才有空间。
SupportStation 与 HillBound：旧搜索失败、真实新鲜目视、无计划、无来火、非队长、既有 RECONTACT 或符合恢复的 RELAY 才补候选。复用 Survey.ground/valid/lane、同一 MAX_PATHS、步态速度与实路 ETA、STATION 占位和唯一租约，续约复核局部遮身及前沿。无路径或无前沿不动。短枪 ForwardHold/ShortRangeCombat 添健康同伴、队长距离、ready；实高候选与实机执行分开。未改队长专策、火力下限、整队拒绝和旧测试。
仅继承草稿 compileJava 成功；本部分尚未编译、未实机。风险：无真实可用坡阶仍等。可直接接手，第一步添加体素场行为测试并跑全量。

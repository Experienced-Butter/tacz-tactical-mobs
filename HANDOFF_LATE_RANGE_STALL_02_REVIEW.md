# r76 续作复核 · 2027-01-02 +08:00
分支 astra/late-range-stall-b，工作树 .astra-worktrees/late-range-stall-b，基线及当前 97549b0。原 01、02_POLICY、02_STATION 是来源树阶段记录，续作以本目录为准。

目标：仅在没有可用团队指挥/编制时给一名超距长枪安全移动机会。审查 TeamPhaseDirector.updatePlan 1458–1468、execute 3278–3311，SupportStation.update/tryRun，CoverSide.nextStrongpoint 与 FireControl.laneFrom：草稿把普通规划失败也当缺口，且到达判断可能在租约创建前引用目的格。现以本 tick 指挥/编制退出置位，正常规划不设；将队内超距否决及目击拆为纯判定，先筛候选再查全队；LATE_RANGE 只在已预订保护格交回。不动开火、旧单兵权限与现有测试。

未提交：src/main/java/com/example/tacztactical/runtime 下 LateRangeRecovery、SupportStation、TeamPhaseDirector 与本目录同名前缀文档。静态复核完成，未编译、未实机。风险：无安全射位/新鲜目击则保守不动。可直接接手，第一步加体素/资格/租约行为测试，再独占离线构建。

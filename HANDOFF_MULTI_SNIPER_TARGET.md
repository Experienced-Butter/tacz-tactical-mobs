# 多狙击独立目标 · 最终交接

2027-01-02 +08｜astra/multi-sniper-target｜.astra-worktrees/multi-sniper-target｜基线 60147bd，源码/测试提交 0379450，本文随其后独立文档提交。

**目标与验收**：在不扩大开火权限条件下分配不同合法可见敌人。已接入真实个人开火路径，局限于竞技场 localRecovery + mayDefend；单人/单目标退回原行为。已通过离线自动化，未实机，不承诺每局产生次级实弹。

**改动**：runtime/SniperTargeting.java 逐人可见枪线、确定性最大覆盖及同帧复验；SniperPositioner.java 接独立 sight/aim、射位、SNIPER_TARGET；SniperCoordinator.java 按真实目标错峰并避开队友独立朝向；新增 MultiSniperTargetingTest.java 14 项含 512 种三对三图。未改旧测试、FireControl、PersonalThreat、TeamPhaseDirector、GunnerBrain、编成或其它受限文件，无未提交源码草稿。未启动游戏、未 push。

**检查**：`gradlew.bat compileJava --offline --console=plain` 和 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均 exit 0。192 套件/1218 项全绿、零跳过；`build/libs/tacztactical-0.1.0-alpha.1.jar` 1,168,013 B，SHA-256 `2FECF67E235CCA1B46CCDF333BAA0B74A6F42FD50C233C623D1D954DAA301570`。详见 `HANDOFF_MULTI_SNIPER_TARGET_03_VERIFICATION.md` 与 `build/test-results/test/`。

**剩余和风险**：自动化验证策略、门控样本与状态，不是实体战。可直接交主代理；第一步复核同期多 MG 改动是否保持 `FireControl.firePersonal` 的显式目标、`defence.owns` 和跳过团队回执语义，集成后重跑全量。按 `docs/plans/MULTI_SNIPER_TARGET.md` 在 r92/93/96 对照 split 与真实 FIRE、伤害、焦点及自然结束。若警告/压力/团队计划使窗口太短，应由主线提供独立狙击枪控入口，不能绕过授权。

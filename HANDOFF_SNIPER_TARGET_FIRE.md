# 狙击副目标实射交割

2027-01-02 上海｜`astra/sniper-target-fire-b`｜`.astra-worktrees/sniper-target-fire-b`｜基线 `b4a68a3`，源码及测试 `893fc16`，本文随其后的独立文档提交交付。01 保留原分析的旧树标识；本树信息以 02/03 和本文为准。

**目标和状态**：已实现不依赖普通防务 watch 的合法副线授权，离线通过。未做实机验收。`SniperTargeting` 每 tick 复验本人副线、保留有界续瞄；`SniperPositioner` 切换和本人断帧重瞄；`FireControl` 检查当前分配、独立瞄龄、枪态、实体及搭档后复用原实射事务。`owns` 由本人 `closeSight/raised` 产生，非普通防务许可。未修改旧测试、普通防务、MG、伤害或弹药逻辑。

**验证**：编译、定向及 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均最终退出 0；195 套件 / 1244 项，0 失败、0 错误、0 跳过。新增 8 项含 27 tick 时序、伙伴中断与返回、权限失效和隔离。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1,182,195 字节，SHA-256 `5E206CEEAEE460607C5167A932688C1CA47ABC4FE68475D9B1BC4F50797307F9`。详见 `HANDOFF_SNIPER_TARGET_FIRE_03_VERIFICATION.md`。

**边界与下一步**：没有未提交实现草稿，无需继任补代码。可直接接手：先审 `893fc16` 并集成至主线，重跑全量，再按 `docs/plans/SNIPER_TARGET_FIRE.md` 做多局 12v12。测试仅证明真实 dispatch 可达；真实个人 FIRE 频次、目标一致、耗弹、伤害、团队状态隔离及自然结束需实测，尚不能声称比历史局提升。未启动游戏，未 push。

# 多狙击协同交付

2027-01-02 +08:00，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-sniper`，分支 `astra/multi-sniper`。基线 `4fdbea5` → 源码/测试 `a07e3d8`，本文与节点记录、计划、步骤日志随后的独立文档提交一起交付。无未提交代码草稿，无 push。

## 目标与状态

完成分支内多狙击射位去重、双向挡线预判、三维射角互补、换位留守、真实成功后跟枪及末弹错峰。只修改 runtime/SniperPositioner.java，新增同包 SniperCoordinator.java 与测试 MultiSniperTest.java；未改旧测试、编成、命令或其它角色、团队、路径和枪械类。服务器单对局内协作，单人不加分不延迟。

## 已验事实

旧日志 r92 红狙成功 6/4，r93 红 5/3、蓝 2/6；有自然分离与同目标近时开火，r93 两次同队同 tick 换位，无同时抢格或互挡的直接证据。详见 `HANDOFF_MULTI_SNIPER_01_ANALYSIS.md`，实现和测试见两份 02 记录。

`gradlew.bat compileJava --offline --console=plain` 与 `gradlew.bat test build --offline --console=plain --rerun-tasks` 均 exit 0。189 套件 / 1181 项，失败、错误、跳过均 0，含新增 12 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1,141,511 字节，SHA-256 `18B9B65667E3E9EE633FF0B5385F794D17159F15D1CB9E4681883CA06E38856D`，详见 `HANDOFF_MULTI_SNIPER_03_VERIFICATION.md`。

## 边界及下一步

未启动游戏。仍针对合法队伍目标，不分配隐藏或独立敌人；错峰末弹而不拦强制换弹。候选与终点避让不等于全过程互斥，窄地形可能减少候选，短暂射窗可能错失。无需外部 hook 即可合入当前策略；更深的多目标或强制换弹调度需主线额外接口。无分支阻塞，可直接接手：先审 `a07e3d8` 并与其它分支集成，全量复验后按 `docs/plans/MULTI_SNIPER.md` 重放 r92/r93 编成，核对 SNIPER_TURN、射位、真实 FIRE 与自然结算。

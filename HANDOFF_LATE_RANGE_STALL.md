# r76 长枪残局交割 · 2027-01-02 +08:00

## 目标与验收
纯 AI 长枪残局无指挥且超距时，允许一名健康有弹成员前往受保护的射程内射位；不扩大开火和孤兵权限。代码和离线验证完成，实机未验。工作树 `D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/late-range-stall-b`，分支 `astra/late-range-stall-b`，基线 `97549b0`，当前实现及测试 `da194dd`；交接文档另提交，无待补源码草稿，未 push。

## 已完成
来源树 01_ANALYSIS / 02_POLICY / 02_STATION 记录原诊断与草稿。本树 02_REVIEW 和 02_TESTS 为后续审查与测试。`TeamPhaseDirector` 将资格缩到当前指挥/编制缺口；`SupportStation` 共用可撤销的唯一移动租约，取消健康队长和第二射手对本模式的硬依赖，消除创建租约前对目的格的隐含依赖；`LateRangeRecovery` 需要新鲜目击、己方全部有效枪超距、真实掩体射线和路径。24 格、最多 3 次路径、110 tick 上限。`LateRangeRecoveryTest` 新增 12 项，不动既有测试。

## 验证证据
独占 `gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，58 秒，180 套件/1110 项，失败及忽略均 0。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1,065,851 字节，SHA-256 `FC8174FEAF9F72FFEF93F1977DBD22F3652830379C36A8C202AC41765FCFB8FC`，证据路径见 03_VERIFICATION。

## 风险、剩余与第一步
未启动游戏，不声称实机停火已消失。目标报告持续性、地图是否存在合规射位、导航动态撤销和实际枪械恢复仍需观察；无路径/掩体/射界就拒绝。未改 LeaderlessAdvance、CQB、火控或玩家模式。适合接手：是，代码与测试独立提交。主代理第一步复核并集成 da194dd，按 `docs/plans/LATE_RANGE_STALL.md` 串行复验，再看同类残局是否单人进入射程、实际 ADS/FIRE 消耗弹药、无持续停火并自然结束。

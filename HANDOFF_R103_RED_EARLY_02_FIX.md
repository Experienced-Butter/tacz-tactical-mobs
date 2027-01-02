# R103 / 02 处置决定

2027-01-02 12:55 +08:00 · `astra/r103-fire-support-red` · `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\r103-fire-support-red` · 基线/当前 `bc6e5ea`。

决策完成：只交付证据，不改生产代码，不改旧测试，不增加无行为变化的测试。详见 [复核表与源码定位](docs/plans/R103_RED_EARLY.md) 和 [分析节点](HANDOFF_R103_RED_EARLY_01_ANALYSIS.md)。静止和少数射手阶段真实存在，但两侧相同的原地掩体拒绝不能证明移动故障，红方仍有前出、恢复到达、后续开火。没有已知合法移动/射击被错误拒绝的证据，保留全部真实门槛。

已对原始日志全量归组、复核源码；未运行构建、未启动游戏、未改主树。未提交仅本页、分析页、步骤记录、逐员报告，无代码草稿。风险为单局和姿态采样稀疏。可直接接手：第一步在此树跑 `gradlew.bat test build --offline --console=plain --rerun-tasks`，核对 XML 与 JAR，提交文档。

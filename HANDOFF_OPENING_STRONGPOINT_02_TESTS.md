# 开局据点 / 02 测试
2027-01-02 +08 · astra/opening-strongpoint · .astra-worktrees/opening-strongpoint · 基线/当前 e4830ff。

新增未提交 runtime/R71OpeningStrongpointTest.java，6 项：六个后墙坐标的旧查询、分段步态和真实支点；50 格开局与旧 49.5 边界；无墙/不可走/占用/暴露侧；视觉及武器安全门；交叉视线和受伤刹车；队长拒绝窗口。未动旧断言。未运行；模拟 Field 不替代真实 TerrainWalker。可直接接手，下一步第一步：独占 gradlew.bat test build --offline --console=plain --rerun-tasks，再汇总 XML 和 JAR。

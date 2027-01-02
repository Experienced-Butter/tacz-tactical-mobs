# 多狙击独立目标 · 测试草稿

2027-01-02 +08｜astra/multi-sniper-target｜.astra-worktrees/multi-sniper-target｜基线/当前 60147bd

目标：独立补测不改旧断言。`gradlew.bat compileJava --offline --console=plain` exit 0，BUILD SUCCESSFUL in 50s，仅弃用 API 提示。新增未提交 `src/test/java/com/example/tacztactical/runtime/MultiSniperTargetingTest.java`，覆盖 512 种三对三可见边、四人、稀缺枪线、单目标退回、角色/角度/距离、阻挡和射程、移动/伤害/空匣、按实际目标错峰、私有瞄准连续性和跨局隔离。旧测试未改。

全量尚未运行，未启动游戏；单测输入为感知/物理判定样本，不代表真实世界命中或许可频率。无其它源码草稿。适合直接接手；下一步先暂存白名单源文件和新增测试，跑全量 `gradlew.bat test build --offline --console=plain --rerun-tasks`，绿后立即提交。

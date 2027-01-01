# 行为测试草稿
2027-01-02 +08，astra/hill-stall-b，.astra-worktrees/hill-stall-b，基线/HEAD 68cfb48，尚未提交。
新增 src/test/java/com/example/tacztactical/runtime/HillBoundTest.java 七项：模拟 48.65 水平间隔、前排实际到位前后、腹部射线与 3D 入射程、占位与射界/不可达拒绝、路程和 ETA、健康/武器门、Gap 安静窗口与租约时限、探测上限。未改旧断言。真实射击、完整世界导航及全队计划重组不由回调测试证明。
仅前排初始草稿编译成功，本测试尚未运行。可直接接手：第一步独占全量 gradlew.bat test build --offline --console=plain --rerun-tasks。

# 独占离线验证

2027-01-02 04:19 +08，`astra/roster-composition` / `.astra-worktrees/roster-composition`，基线 `c65f87c`，源码 `3b9242e`、`6519378`；当前仅交接、契约和日志待提交。

1. `gradlew.bat compileJava --offline --console=plain`：exit 0，56 秒，3 项执行。
2. `gradlew.bat test build --offline --console=plain --rerun-tasks`：首次在 compileJava 弃用提示后退出 4294967295，无测试结论或明确编译错误；未改源码或断言，移除 PowerShell 的 stderr 合流后独占重跑相同 Gradle 参数，exit 0，BUILD SUCCESSFUL in 1m 58s，7 项执行。存在 Gradle 9 弃用提醒。
3. `build/test-results/test/TEST-*.xml` 按 testsuite 汇总 185 套、1152 项，失败 / 错误 / 跳过均 0；含 SquadCapacityPhase1Test 4、LargeBattleRosterTest 12、ArenaCapacityTest 3、ArenaCompositionTest 6。比委派基线增加 2 套 9 项。
4. `build/libs/tacztactical-0.1.0-alpha.1.jar` 1110820 字节；SHA-256 `25E7F500B892DD74AD40191A6B883AAD2A4F2F11828EB117FF527DFA94B16ED4`，未提交构建产物。

验收仅覆盖离线编译、注册/解析、策略、地表、UUID 组装和 NBT，不包括服务端加入回调、真实 TaCZ 装备、画面和联机。无代码阻塞，可直接接手；下一步在集成分支重跑上述命令并验收 12 对 12。

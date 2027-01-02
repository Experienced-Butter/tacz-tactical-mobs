# R105 03｜离线验证

2027-01-02 上海，`astra/r105-line-infantry-red` / `.astra-worktrees/r105-line-infantry-red`，`50dfa46` → `3243e3d`（已先提交源码两处及全新测试一类，无旧测试改动）。

* 本树执行 `.\gradlew.bat test build --offline --console=plain --rerun-tasks`：exitCode=0，BUILD SUCCESSFUL in 55s，7 actionable tasks: 7 executed。仅弃用 API/Gradle 9 兼容性警告，无构建失败或失败修复。
* 对 `build/test-results/test/TEST-*.xml` 汇总 testsuite：196 套件、1249 项、failures=0、errors=0、skipped=0；RecoveryRosterTest 5 项。相对任务基线 195/1244 增量 +1/+5。
* `build/libs/tacztactical-0.1.0-alpha.1.jar` 实际 1184442 bytes，Get-FileHash SHA256 `D8C99196389FEED9B8C4418468E28B7C620AA07B999A24979866D483FABB6E22`。
* 仅验证 Java 编译、策略测试和打包；未启动世界、游戏或服务端。未提交部分仅本轮交接与复测说明。可接手，下一步主线集成后重跑并复现 12v12 镜像，验证新签发字段和实际移动。

# 多狙击协同 03 | 离线验证

2027-01-02 +08:00，`.astra-worktrees/multi-sniper`，分支 `astra/multi-sniper`，基线 `4fdbea5`，源码及新增测试 `a07e3d8`。全量构建成功后立即提交这三个 Java 文件；无未提交源码草稿，文档另交。

1. `gradlew.bat compileJava --offline --console=plain`：exit 0，BUILD SUCCESSFUL in 1m 5s，3 executed。
2. `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL in 1m 44s，7 executed，含最终 compileJava、compileTestJava、test、jar、check、build。无失败修复轮次；有 Java API 与 Gradle 9 兼容性弃用提示。
3. 解析 `build/test-results/test/TEST-*.xml` 的 testsuite 属性：189 套件、1181 测试，failures/errors/skipped 全 0。原 SniperPositionerTest 5、SniperReadinessTest 3；新增 MultiSniperTest 12。与 188/1169 基线之差正是 1 套/12 项，未修改旧断言。
4. `build/libs/tacztactical-0.1.0-alpha.1.jar`：1,141,511 字节，Get-FileHash SHA-256 `18B9B65667E3E9EE633FF0B5385F794D17159F15D1CB9E4681883CA06E38856D`。此为隔离树构建，非主线集成包。

无阻塞，未启动游戏、未推送；旧日志不能证明改后实机效果。适合直接接手：先审查 `a07e3d8`，合并后在主线独占重跑并按 `docs/plans/MULTI_SNIPER.md` 实机复核。

## 主代理集成与实机（2027-01-02 04:5x +08）

- 主代理 cherry-pick `a07e3d8` → 主线 `8c4f1dc`，文档 `299fdff` → `50a6018`；与 stalemate-followup 合并后主线独立强制全量 exit 0：**190 套件 / 1190 项**，0 失败/错误/跳过（JAR 1,145,082 字节，SHA-256 `67889DD51AF7F9AFE13432B6A2464896643C30B8310BD731F5CF281399E5B3AB`）。
- 实机 **r96** `docs/astra/visible-r96-multisniper-34118e.log`：平原 `(0.5,72,-43.5)`，`arena start overwatch overwatch custom CAPTAIN,SNIPER:2,RIFLEMAN:4 CAPTAIN,SNIPER:2,RIFLEMAN:4`；红 `34118e`/蓝 `42be6b`，双方 2 SNIPER；自然 **BLUE_WIN 1007，红0/蓝6，红9发/蓝16发、红6中/蓝11中**，蓝 reload1；`FIRE=25`；`SNIPER_PERCH=10`、`SNIPER_REPOSITION=18`、`SNIPER_HOLD=25`、**`SNIPER_TURN=4`**（蓝 `020401` reason=follow_up、`0effb0` reason=cover；红 `6806e0` reason=space、蓝 `0effb0` reason=space）；真实狙击 FIRE：蓝 `020401` 10发、`0effb0` 1发；红 `10d0d8` 3发（另一红狙击 `6806e0` 0发/早亡）；`FIELD_RELOAD_WALK=1`、`RELOAD_START/DONE=1/1`。
- 该局证明多狙击协同事件/射位分工已在实机出现且自然结束；仍使用合法队伍目标、不做多目标独立分配；多目标扇区分配/更多实机样本待后续观察与增强。

# 独占离线验证

2027-01-02 04:19 +08，`astra/roster-composition` / `.astra-worktrees/roster-composition`，基线 `c65f87c`，源码 `3b9242e`、`6519378`；当前仅交接、契约和日志待提交。

1. `gradlew.bat compileJava --offline --console=plain`：exit 0，56 秒，3 项执行。
2. `gradlew.bat test build --offline --console=plain --rerun-tasks`：首次在 compileJava 弃用提示后退出 4294967295，无测试结论或明确编译错误；未改源码或断言，移除 PowerShell 的 stderr 合流后独占重跑相同 Gradle 参数，exit 0，BUILD SUCCESSFUL in 1m 58s，7 项执行。存在 Gradle 9 弃用提醒。
3. `build/test-results/test/TEST-*.xml` 按 testsuite 汇总 185 套、1152 项，失败 / 错误 / 跳过均 0；含 SquadCapacityPhase1Test 4、LargeBattleRosterTest 12、ArenaCapacityTest 3、ArenaCompositionTest 6。比委派基线增加 2 套 9 项。
4. `build/libs/tacztactical-0.1.0-alpha.1.jar` 1110820 字节；SHA-256 `25E7F500B892DD74AD40191A6B883AAD2A4F2F11828EB117FF527DFA94B16ED4`，未提交构建产物。

验收仅覆盖离线编译、注册/解析、策略、地表、UUID 组装和 NBT，不包括服务端加入回调、真实 TaCZ 装备、画面和联机。无代码阻塞，可直接接手；下一步在集成分支重跑上述命令并验收 12 对 12。

## 主代理合入后的独立验证与实机（2027-01-02 04:2x–04:3x +08）

- 主线合并 sniper/standoff + roster 后独立强制 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL 1m16s，**188 套件 / 1169 项**，0 失败/错误/跳过；JAR 1,134,483 字节，SHA-256 `4F694A7065EFCE81C97468D505337D32A3F8AF576F4A8D0768C9FF200FEADD2F`。
- 实机 r92（`docs/astra/visible-r92-custom-multi-e7e9d9.log`）：`execute positioned 0 72 -44 run tacztactical arena start overwatch fire_support custom CAPTAIN,SNIPER:2,RIFLEMAN:4 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4`。成功部署，状态回执 `composition=CUSTOM teamSize=7 redRoster=RIFLEMAN:4,SNIPER:2,CAPTAIN:1 blueRoster=RIFLEMAN:4,MACHINE_GUNNER:2,CAPTAIN:1`；`STRATEGY_ROSTER/ARENA_START` 与名单一致（红 2 狙击、蓝 2 机枪）；自然结束 `RED_WIN 914`，红6/蓝0，红34发/蓝24发；两名红狙击手与蓝两名机枪均真实开火。环境 OPEN，无警告。
- 实机 r93（`docs/astra/visible-r93-12v12-custom-97c8fe.log`）：`execute positioned 0 72 -44 run tacztactical arena start overwatch fire_support custom CAPTAIN,SNIPER:2,RIFLEMAN:4,MACHINE_GUNNER:2,ASSAULTER:3 CAPTAIN,MACHINE_GUNNER:2,RIFLEMAN:4,SNIPER:2,ASSAULTER:3`。成功部署红蓝各 **12 人**，回执 `teamSize=12`、`redRoster/blueRoster=RIFLEMAN:4,ASSAULTER:3,SNIPER:2,MACHINE_GUNNER:2,CAPTAIN:1`，双方 288 满血；环境 `BROKEN` 给出保留指定名单警告但不替换。自然结束 `RED_WIN 1724`，红4/蓝0，红52发/蓝81发、红33中/蓝28中；4 名狙击手全部真实开火（红5+3、蓝2+6），两名蓝 MG（18+23发）与红 MG（11发）真实开火；`SNIPER_PERCH=20/REPOSITION=46/HOLD=31`、`RELOAD_START/DONE=2/2`、`FIELD_RELOAD_WALK=1`、`FIRE=136`；无 `STALEMATE_BREAKER/FORCED_ADVANCE` 误触发。
- 实机确认：自定义多专家与 12 人部署、状态/trace 名册、环境警告、真实作战/NBT 路径均可运行；`large` 自动入口仅离线测试，未见实机；跨重启续战仍不在范围。

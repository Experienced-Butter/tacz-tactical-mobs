# 狙击手独立与防死锁 · 步骤日志

## astra/sniper-standoff（前序，31步/1 turn 平台中断）
- 01–09：读协议/基线 c65f87c；分析团队完整性门与 roster 语义；写 `Encounter.maneuverRoster()`、团队计划/恢复/换弹/屏线去 SNIPER，新增 `CheckedWalk`、`SniperPositioner`、`SniperPositionerTest`（5项）、01/02 交接；未编译转 B。

## astra/sniper-standoff-b（继任，32步/1 turn 完成并提交）
- 审查/编译 A 草稿、修复非竞技场/准备度边界，新增 `SniperReadinessTest`（3项）；提交 `1cedcee`。
- 实现 B：`StalemateBreaker`（200 tick 每队独立，真实开火/掉血/位移采样、前向锥 5 格目标、CheckedWalk 真路、单 owner、退避、trace），接线 Encounter/SquadManager/GunnerBrain/TeamPhaseDirector；新增 `StalemateBreakerTest`（9项）；提交 `78fe91e`。
- 全量 `gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0；183/1143→186/1160 套件/测试全绿；JAR 1,123,243 字节。交接/计划未及提交即平台中断。

## 主代理集成与实机
- `99cac26`、`815fc1e` cherry-pick 入主线；独立强制全量 exit 0（186/1160）。
- 合入 roster 分支 `fecb39f/d8cbdbe/01778cf` 后独立强制全量 exit 0：188 套件/1169 项，0 失败/错误/跳过；JAR 1,134,483 字节 SHA-256 `4F694A7065EFCE81C97468D505337D32A3F8AF576F4A8D0768C9FF200FEADD2F`。
- 实机 r90：平原 overwatch 双狙击自然 BLUE_WIN 1120；SNIPER_FIRE=8（55–73格）、PERCH=8、REPOSITION=10、HOLD=18；无破局器误触发。
- 实机 r91：丘陵 5v1 长局；FORCED_ADVANCE=26（achieved avg4.79）但回退原点振荡、蓝 no_eligible 重试；主代理 +8454 `arena stop`，归档并另开 `astra/stalemate-followup` 修复。
- 实机 r92：显式 `custom` 红 CAPTAIN+SNIPER×2+RIFLEMAN×4 vs 蓝 CAPTAIN+MACHINE_GUNNER×2+RIFLEMAN×4；自然 RED_WIN 914；两狙击均开火（6+4发）；蓝双 MG 均开火（15+2发）；无破局器误触发。
- 主代理补齐 `HANDOFF_SNIPER_STANDOFF*` 与 `docs/plans/SNIPER_STANDOFF.md` 并归档日志；后续待 `stalemate-followup` 与多专家专项。

# 多 MG 实机缺口：验证

2027-01-02，`astra/multi-mg-live`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-mg-live`；基线 60147bd，源码与测试提交 2e9ec83。目标：基线 191 套件/1204 项不退化，新增正反例，强制离线构建。已完成。

实际执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，PowerShell 透传 `$LASTEXITCODE`，exit 0，BUILD SUCCESSFUL in 57s，7 actionable tasks: 7 executed。仅有弃用 API 和 Gradle 9 兼容性提示，无失败修复轮。全绿后立即提交 4 个 runtime 文件 + 1 个新增测试类。

用 Select-Xml 统计 `build/test-results/test/TEST-*.xml` 的 `/testsuite`：192 套件、1215 项、0 failures、0 errors、0 skipped；MachineGunCoordinatorTest 原 14 项、MultiMgLiveTest 新 11 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1161094 bytes，Get-FileHash SHA256 `2D430D75D5CACB026621DEC035F95DF9C25FB2B5B28BAD3A43100C8EF2AF1DE2`。

不启动游戏，未覆盖服务端世界、真实射线与 TaCZ 回调、真实 OPEN 取消/重试和长局出现频率。未提交草稿仅本轮交接、步骤与验收说明，随下一文档提交归档。适合直接接手；第一步复验集成后的 XML 和 jar，再按 `docs/plans/MULTI_MG_LIVE.md` 独立记录长局。

## 主代理集成与实机（2027-01-02 12:0x–12:2x +08）

- 合入主线 `6ae9c53`/`2883098`；与多狙击多目标、r97 终局、次级目标入口合并后独立全量 **195 套件/1244 项**全绿（r101 构建）。
- 实机 r99/r100/r101（12v12 custom 双方 `CAPTAIN:1,SNIPER:2,MACHINE_GUNNER:2,ASSAULTER:3,RIFLEMAN:4`，平原 BROKEN）：
  - r99：`MG_STATION_PROBE=22`、`WAIT=12`（fifo 9/lease 3）、`REJECT=7`（column）；`MG_TARGET_CHECK=143`（no_contact 143）；`FIRE=115`、`RELOAD_START/DONE=3/3`、`FIELD_RELOAD_WALK=1`；自然 BLUE_WIN 2675。
  - r100：`MG_STATION_PROBE=14`、`WAIT=6`、`REJECT=6`；`MG_TARGET_CHECK=116`；`FIRE=96`、`RELOAD=2/2`；自然 RED_WIN 2096。
  - r101：`MG_STATION_PROBE=14`、`WAIT=4`、`REJECT=11`（column）；`MG_TARGET_CHECK=61`；`FIRE=83`、`RELOAD=2/2`、`FIELD_RELOAD_WALK=1`；自然 RED_WIN 1782。
- 实机已真实出现多 MG 站点轮转/等待/窄线拒绝 trace（`MG_STATION_*`），无破局器误触发；但三局 `MG_RELOAD_COVER=0`、`MG_TARGET=0`（M249 未进入低弹战术换弹/无副目标有效窗口），说明换弹错峰与副目标分流仍只由离线 11+14 项测试覆盖；需按 `MULTI_MG_LIVE.md` 继续跑更长局（单枪消耗 >50 发/多合法目标/双肩位争用）补实机正例。

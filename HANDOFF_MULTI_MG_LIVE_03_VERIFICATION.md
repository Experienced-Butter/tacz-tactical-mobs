# 多 MG 实机缺口：验证

2027-01-02，`astra/multi-mg-live`，`D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-mg-live`；基线 60147bd，源码与测试提交 2e9ec83。目标：基线 191 套件/1204 项不退化，新增正反例，强制离线构建。已完成。

实际执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，PowerShell 透传 `$LASTEXITCODE`，exit 0，BUILD SUCCESSFUL in 57s，7 actionable tasks: 7 executed。仅有弃用 API 和 Gradle 9 兼容性提示，无失败修复轮。全绿后立即提交 4 个 runtime 文件 + 1 个新增测试类。

用 Select-Xml 统计 `build/test-results/test/TEST-*.xml` 的 `/testsuite`：192 套件、1215 项、0 failures、0 errors、0 skipped；MachineGunCoordinatorTest 原 14 项、MultiMgLiveTest 新 11 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 1161094 bytes，Get-FileHash SHA256 `2D430D75D5CACB026621DEC035F95DF9C25FB2B5B28BAD3A43100C8EF2AF1DE2`。

不启动游戏，未覆盖服务端世界、真实射线与 TaCZ 回调、真实 OPEN 取消/重试和长局出现频率。未提交草稿仅本轮交接、步骤与验收说明，随下一文档提交归档。适合直接接手；第一步复验集成后的 XML 和 jar，再按 `docs/plans/MULTI_MG_LIVE.md` 独立记录长局。

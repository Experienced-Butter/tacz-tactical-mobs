# 狙击手独立与破局验证交接 · 2027-01-02 +08

## 代理与提交

- 前序 `astra-sniper-standoff` 31 步/1 turn 平台中断；全新 `astra-sniper-standoff-b` 完成并提交（32 完整步骤/1 turn，无排队消息）：`1cedcee` 狙击手独立、`78fe91e` 破局；文档由主代理按实际代码/日志补齐并归档。
- 主代理 cherry-pick 到主线：`99cac26`、`815fc1e`；随后合入 roster 分支 `fecb39f/d8cbdbe/01778cf`。

## 真实测试/构建

- 代理分支（`sniper-standoff-b`）报告：`gradlew.bat compileJava/test build --offline --console=plain --rerun-tasks` 全绿；JUnit XML 186 套件/1160 项，0 failures/errors/skipped；JAR 1,123,243 字节（主代理合入后独立复跑同数；哈希以并行复跑为准）。
- **主代理独立强制全程**（`gradlew.bat test build --offline --console=plain --rerun-tasks`）：
  - sniper 两提交合入后：exit 0，BUILD SUCCESSFUL 1m29s，186 套件/1160 项，0 失败/错误/跳过；JAR 1,123,243 字节，SHA-256 `34F06AB82FF28B3D46A4221827F44D6CDA7DB5AD68A875088E648A0CC5B4DA38`。
  - 再合入 roster 提交后：exit 0，BUILD SUCCESSFUL 1m16s，188 套件/1169 项，0 失败/错误/跳过；JAR 1,134,483 字节，SHA-256 `4F694A7065EFCE81C97468D505337D32A3F8AF576F4A8D0768C9FF200FEADD2F`。
- 新增套件：`SniperPositionerTest`(5)、`SniperReadinessTest`(3)、`StalemateBreakerTest`(9)，旧 183/1143 全部保留通过；未改旧断言。

## 实机证据（主代理，RCON + 自然世界 trace）

- r90 `docs/astra/visible-r90-sniper-standoff-c90b59.log`：overwatch vs overwatch（两人 SNIPER），自然 BLUE_WIN 1120；狙击手实际独立占位/开火/换弹见 02_SNIPER。
- r91 `docs/astra/visible-r91-hills-long-8da041.log`：丘陵长局，破局器实际 26 次强制前进（achieved 4.09–4.86）但回退振荡，主代理停止后另开 follow-up 修复；未自然结束。
- r92 `docs/astra/visible-r92-custom-multi-e7e9d9.log`：显式红2狙击/蓝2机枪 custom，自然 RED_WIN 914；两名红狙击手各自开火；无破局器误触发。

## 边界

离线测试用可控体素/路径/状态机；不等同完整游戏回放。r91 破局回退问题尚未修（已移交 `astra/stalemate-followup`）；任何修复合并后由主代理独立复跑并实机复核。未 push。

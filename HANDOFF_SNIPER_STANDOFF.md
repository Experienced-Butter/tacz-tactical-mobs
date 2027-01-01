# 狙击手独立与防死锁最终交接 · 2027-01-02

- **分支/工作树**：`astra/sniper-standoff-b` / `.astra-worktrees/sniper-standoff-b`，基线 `c65f87c`；源码 `1cedcee`、`78fe91e`。前序 `astra-sniper-standoff` 31 步/1 turn 平台中断；`b` 32 完整步骤/1 turn 完成并提交，最终文档由主代理补齐。
- **主线提交**：`99cac26`（独立狙击手）、`815fc1e`（200tick 破局），随后与 roster 分支合并；独立强制全量 `188 套件/1169 项全绿`（JAR 1,134,483 字节，SHA-256 `4F694A7065EFCE81C97468D505337D32A3F8AF576F4A8D0768C9FF200FEADD2F`）。
- **实现**：A 见 `02_SNIPER.md`（`maneuverRoster()` 排除 SNIPER、独立 `SniperPositioner/CheckedWalk`、GunnerBrain 分支、FieldReload 狙击手独立兜底）；B 见 `02_BREAKER.md`（`StalemateBreaker` 200tick 每队计时、真实开火/受伤/机动采样、5格朝敌锥选点与真实逐节点路径、单队单 owner、退避、trace）。
- **实机**：r90 平原 overwatch 双狙击自然结束（狙击手独立占位/开火/换弹）；r92 显式双狙击 vs 双机枪 natural RED_WIN 914（两名狙击手分别开火、无破局器误触发）；r91 丘陵 5v1 长局破局器 26 次强制前进 avg 4.79格，但出现“前进5m后回退原点”振荡、未自然结束；已开 `astra/stalemate-followup` 修复。
- **后续**：`stalemate-followup` 完成并合入后，主代理复跑全量并实机验证“强制前进累积进展、不再回退”；多狙击/多机枪专项由后续代理按 roster 契约继续。
- **边界**：离线单测 + RCON 实机日志，未使用探针画面；未 push/未部署。

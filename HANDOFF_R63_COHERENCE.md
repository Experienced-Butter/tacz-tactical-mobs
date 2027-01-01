# HANDOFF_R63_COHERENCE

## 目标与验收
修复 r63 实机反馈：终局对峙红蓝不开枪且无位移；红突击夺下/接近中央掩体后不驻守而继续冲入交叉火力；远程长枪不随前进支点/屏线伴随压制。验收要求新增回归测试、旧测试不改且全量离线构建通过，实机留待主代理 r64。

## 已完成改动与验证
- 基线 `dcb8dc9`；分支 `astra/r63-coherence` 工作树 `.astra-worktrees/r63-coherence`。工作树基于中断草稿由主线复核补齐并验证。
- 改动文件：`CoverSide.java`（显式半径重载）、`ForwardHold.java`（12格提前选点/驻守时序/支点发布）、`ShortRangeCombat.java`（统一 `forwardHold`、队伍移动接入、`supportedAtPivot`、posts持久、前进支点）、`GunnerBrain.java`（搜索走 `TerrainWalker.search`、队伍推进前驻守检查）、`OpenProne.java`（search/stepping 期间禁止趴下）、`TerrainWalker.java`（searchOrder/stepping/首步即时派发/SEARCH_DISPATCH/PROGRESS）、`SupportStation.java`（RECONTACT/Gap/租约续期/支点路线/速度look控制/长枪与队长候选）、`TeamPhaseDirector.java`（station recovery参数、MOVE duty驻守检查）、`R63CoherenceTest.java`（新增6项）。
- 真实验证：`gradlew.bat test build --offline --console=plain --rerun-tasks` -> exit 0，**170套件/1021项，0失败/错误/跳过**；JAR `build/libs/tacztactical-0.1.0-alpha.1.jar` 1,015,223字节，SHA-256 `799950BD5236E69593A5108FA376291C00B78C9A8973098C32AA57ACFE2E4679`。
- 文档：`docs/plans/R63_COHERENCE.md`。未实机，不宣称验收通过。

## 未完成/风险
- 未启动游戏、未push、未自动传送玩家；需合入主线后重启测试服/客户端做 r64 干净自然局。
- 风险观察：驻守预算/支援到位判定可能造成新的短时停驻或释放过早；`ShortRangeCombat.release` 保留 posts 需在实机确认不会跨非法状态残留；RECONTACT 依赖无视觉记忆只作移动，若 r64 仍不移动需核对 `Gap` 静默40tick窗口、恢复拒绝时机、`TerrainWalker.search` 首步发送与 `OpenProne` 状态；长枪 RELAY/RECONTACT 是否在支点形成真实射界需看 `SUPPORT_STATION_RUN`、`pivot`、位置与真实 FIRE。

## 下一步第一步
主代理审查本分支 diff，`git cherry-pick` 到主线 `main` 后独立运行全量强制构建；重启 test server（保持 `enableTeamWithdrawal=false`）与客户端，在干净超平坦开始 r64，按 `R63_COHERENCE.md` 列出的观察点统计归档。不要修改/删除旧测试，不伪造 FIRE/命中；若平台子代理再次 `INVALID_REQUEST`，不再冷恢复旧会话。

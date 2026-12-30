# 真实地形、定向掩体与探头循环：实现与三轮实机验收（2026-12-30 晚）

本轮把战斗从人工平坦平台迁到自然生成地形，并把“掩体后方 / 探头 / 包围失效 / 突击手中继”做成服务端权威状态机；动作层由 Astra 独立实现并接入 S2C 同步。**纯逻辑、编译与三轮实机证据如下；尚未达到 1.0，已知限制列在末尾。**

## 1. 交付摘要

- 离线测试：`.\gradlew.bat test --offline --console=plain`，**36 个测试套件、267/267 通过**，0 失败/错误/跳过（上轮 24/142）。
- 离线构建：`.\gradlew.bat build --offline --console=plain` 成功，`build/libs/tacztactical-0.1.0-alpha.1.jar`，357,677 字节，SHA-256 `418A316B66178B99B3B5D2007FADFB8F39DF2CD8C79F2F471B4A3F9BE95E59CC`。
- 真实专用服务器（NeoForge 21.1.228 / MC 1.21.1 / TaCZ 1.2.0-hotfix2）与新客户端均加载成功，`Dev joined the game`；客户端注册了自有动画渲染与可选 S2C 通道，无启动崩溃。
- 三轮均在自然世界完成，无填土、无人工战场、无 forceload；只有观战用 `Dev` 切成旁观模式自由悬停（此前试放的玻璃块已全部还原为空气，不参与战斗）。

## 2. 实现范围

| 模块 | 结果 | 文档/证据 |
|---|---|---|
| 地形图与真实选址 | `TerrainSurvey` 只读采样 73×73 自然列：干地/水/高温与尖刺危险/陡边/阻挡、真实掩体密度；`BattlefieldPlanner` 选两队同干地连通、分居不同高度/树丛/坡坎、远离危险与水面边距的站位；`ArenaDirector` 用同一 region ticket 加载并保持，失败清理。`last-terrain-map.txt` 留 ASCII 图。 | `TERRAIN_CORE.md`、`live-forest-terrain-map*.txt`、`live-lakeside-terrain-map.txt` |
| 避水与避危险路由 | 纯 A* 先找干地连通，干路优先绕水；只有唯一湿渡口才按 WATER cost 7 涉水；禁入 HAZARD/CLIFF/BLOCKED，禁切角与高差>1。`TerrainWalker` 用短前瞻分段跟随、原版路径合规复查、停滞/重规划/冷却/一次安全侧移；`TERRAIN_WADE` 统计实际入水。 | `TERRAIN_CORE.md`、`BARITONE_PATH_RESEARCH.md` |
| 势能图叠加地形 | `BeliefField.setTerrain` 对水降低边的扩散导电率和候选分；干地=1、水=0.25、危险/陡边/阻挡不可通行；`SquadTactics.scoutPoint` 实地叠加。 | `TERRAIN_CORE.md`、`BeliefFieldTest` |
| 定向掩体与分散分配 | 真实世界刚性整格体素 DDA：站姿眼 1.62、躯干 1.10，要求主目标到隐藏点先被近邻同一硬墙挡住；多威胁全部评估。掩体 ID 容量 1、确定性匹配、距离/射程/路径约束，尽量让队员分到不同有效掩体。 | `COVER_TACTICS_CONTRACT.md`、`CoverField.java`、`CoverCoordinator.java` |
| 探头循环 | `PeekCycle`：HIDDEN 蓄瞄 → PEEK_OUT → EXPOSED 短确认 → 仅 FIRE 许可可扣真扳机 → burst 结束/取消/受伤/失守/硬预算同 tick 立即 MOVE_BACK。步枪普通 8 tick/3 发、压制 20/9、突击 12/5、机枪 24/10、狙击/霰弹 6/1；多发逐发回报，最后一发或 `BURST_END` 撤回。 | `PeekCycle.java`、`PeekController.java`、`FireControl.java` |
| 包围失效与突击手中继 | 任一新鲜侧后威胁看到隐藏位→COMPROMISED/INVALID，非突击手撤离并重选，不能继续据守；仅 ASSAULTER 在 FLANK/攻势可拿失效墙作 RELAY，路过即消费、不探头不停车。 | `CoverTactics.allows`、`PeekController`、`RELAY` trace |
| 真实遮挡与防偷射 | 到格中心不等于被挡：`protectedAt` 用实际实体位置的站/卧眼、躯干对全部已知威胁再验；`atFiringPoint` 实际探位可见且暴露数不超计划；`FireControl.clearShot` 实枪口视线+友军包围盒射线；TaCZ 真枪结果/连发预算才回报 shot，失败不伪造。 | `RUNTIME_FIXES.md`、`RuntimeFixRegressionTest` |
| 密林接敌与脱僵 | arena 首次接敌只由真实 `Perception` 触发；未看见时沿公开部署锚点的中路/对侧分批搜索，轮换 lane；UUID 名单重绑定但无目击时不当作接触，继续搜索而非永久 halt。 | `RuntimeFixRegressionTest`、各轮 `SEARCH_ADVANCE` / `SIGHT` |
| 抖动收敛 | 赶路不因某个探位暂时失效就换掩体；同一 hide 内可刷新左右/姿态窗口；错峰等待窗口有界；持续被看见仍即时 COMPROMISE。实机对比见第 4 节。 | `COVER_TUNING` 相关实现、`CoverStabilityTest` |
| 自有持枪动作层 | 独立 `GunnerAnimation` 时间线：掩后预瞄、站/卧探出、确认、逐发后坐、急撤、伤害/失守收回；可选 S2C 同步、心跳/过期回退；自有 `GunnerPillagerRenderer` 保留原版材质/持物层，非本模组普通掠夺者走原版。SERVER `GunFirePostEvent` 唯一逐发后坐来源。 | `ANIMATION_WIRING.md`、`YSM_ANIMATION_RESEARCH.md` |

## 3. 三轮自然地形实机

所有原始日志为逐事件 UTF-8 trace，可从表中链接复核；时间用服务器 game tick，20 TPS 理想值仅作换算。

| 轮次 | 位置与地形 | 流派/编制 | 战果 | 关键实机事件 |
|---|---|---|---|---|
| R1 基线 | 森林 `(80,74,-48)`：73×73 中干地 3962、水 50、陡边 559、阻挡 758，均掩体密度 24.07/100 | 红 `line_infantry` vs 蓝 `assault` | **RED_WIN 890 tick**；红 4/蓝 0；生命 54/0；开火 44/23、命中 15/10、换弹 1/0 | 开战 1 tick 后真实 SIGHT/接敌；两队 5 人分到不同掩体；29 次 PEEK_START、13 次 PEEK_FIRE、48 次完整撤回；1 次步枪换弹；全程 TERRAIN_WADE=0。也暴露掩体重选过多（下表）。 |
| R2 收敛后密林 | 同一位置/同一天然快照 | 红 `fire_support`（含 M249 机枪手）vs 蓝 `overwatch`（含狙击手） | **RED_WIN 2400 tick 上限判定**；红 4/蓝 1；生命 89/24；开火 11/9、命中 9/5、换弹 1/0 | 机枪手出现站/卧探位切换，94 次 PEEK_START、136 次完整循环、41 次 EXPOSE、13 次 PEEK_FIRE（占该场地总开火 20 的多数）；2 次 TERRAIN_STUCK 后重规划继续；0 涉水。林冠极密导致观察与射界都差，整场低输出打到上限，是必须记录的地形/平衡限制。 |
| R3 收敛后湖岸 | 湖岸/白桦 `(16,74,48)`：干地 1466、水 3703、陡边 108、阻挡 52，均掩体 11.98/100；选址在离水安全的高地，轴上脊线 16、水 0 | 红 `line_infantry` vs 蓝 `assault` | **BLUE_WIN 179 tick**；红 5/蓝 4；红仍 104.25 血/蓝 80.25；红 `withdrawn=true` 完成整队撤退；开火 16/2、命中 6/2；1 人死亡 | 真实 5v5 高速交火，RED 5 人仍存活却触发 `RETREAT_TEAM → WITHDRAW → WITHDRAW_COMPLETE`，蓝方按竞技场撤离规则获胜。31 次 COVER_SELECT、7 次 PEEK_START、8 次同掩体 PEEK_REFRESH、11 次完整循环、8 次 RELAY；大水体紧邻战场但实际 **TERRAIN_WADE=0**。 |

截图证据（均为真实客户端窗口截取，已去掉系统任务栏）：

- [live-lakeside-combat.png](live-lakeside-combat.png)：湖岸白桦/草坡，左侧大片水体，树间可辨认红色与蓝色名牌的持枪枪手；场地完全自然生成。
- [live-forest-gunner.png](live-forest-gunner.png)：密林坡地/灌丛，仅从枝叶间露出红色名牌与枪手轮廓——直观看到自然遮挡为何会令“探头窗口”短暂且难以从高处观战。
- [live-forest-canopy.png](live-forest-canopy.png)：森林、河谷/溪流与林冠全貌，说明选址不是平台，也说明仅靠高空观战无法评估单兵姿态，需要 trace。

## 4. 实机驱动的收敛

R1 新逻辑首战功能完整，但每 890 tick 出现 COVER_SELECT 203 / PEEK_CANCEL 215 / COVER_REPLAN 215，其中赶路途中 `approach_unavailable` 79、失守 EXPOSED 54、命令切换 new_order 29。原因是目标移动/新增侧后威胁让固定探位或 corridor 每 10 tick 失效，成员还没走到掩体就换任务，探头开火少。

据此 Astra 做的最小收敛：赶路粘住 hide、不在途中因探位暂时看不到就取消；同 hide 可刷新到另一侧/姿态（PEEK_REFRESH）并有界等待窗口；对新鲜侧后威胁仍即时 COMPROMISED；非主威胁记忆降为 48 tick 而主目标仍 80；compatible assault order 不重启同一 leg；长路软惩罚但不硬禁。

- R1：203 次选择/890 tick；R2 收敛后 176 次/2400 tick，重选频率约降至 R1 的 **32%**，完整循环 48→136 次，单位时间完整循环约 **1.05 倍**。R3 在 179 tick 内 31 次选择、11 次完整循环、18 发真枪开火并以战术撤离结束；短局的重选密度仍高于 R2，说明密林拉锯与短促近战中表现并不一致。
- 但探头开火占比仍不稳定：R2 有 13 次 PEEK_FIRE，R3 仅 1 次 EXPOSE 且 0 次 PEEK_FIRE（18 发主要来自未获掩体者的回落射击/警戒接火）。不能据此宣称“探头射击已主导实战”，需要继续调探位 dwell、实际枪口射线、同掩体窗口与移动目标预测。

## 5. 许可证与第三方边界（严格审计）

- **YesSteveModel**：官方开源快照固定提交 `9f11443…` 为 Forge 1.20.1 `3.0-snap4`，开源代码 Apache-2.0；内置资产清单另标 CC0；Modrinth 可安装的 NeoForge 1.21.1 发行版 2.6.5 项目标 ARR。两者不等同。仅做事实性 API/机制研究，**未**增加 YSM 依赖，**未**复制任何 YSM Java 片段、动作曲线/数据表、模型、贴图、JSON 或资源名；所有动作时长、姿态和渲染桥均由本项目独立原创实现。
- **Baritone**：固定快照 `efed17c…` 为 LGPL-3.0-or-later。仅研究其开放集、分段/部分路径、重规划与停滞处理思想，**未**引入依赖、未复制源文件；我们的 A*、预算、跟随器和线程模型是独立实现，只用通用算法概念。
- **TaCZ**：只通过既有外部依赖的公开 API/事件（`IGunOperator`、`IGun`、`GunFirePostEvent` 等）调用，不把 TaCZ 类/资源打包进本模组 JAR，也不复制其实现。
- 最终 JAR 187 个条目，检索无 `ysm` / `baritone` / `com/net/tacz` 内部类、无测试类、无嵌套第三方 JAR；`src/main/java` 64 个源文件检索无上述项目内部包引用。研究用上游副本只在被忽略的 `run/research` 中，最终清理、不进入仓库或产物。

## 6. 已知限制（不可当作已解决）

1. **真实战术数据仍偏少**：R3 枪手大多时间在移动/搜索/换位，探头开火比例低；R2 在过密林冠下打了满 2400 tick 上限，虽然最终按剩余生命判红胜，体感是低强度拉锯。掩体选择/撤离偏低抖动不等于“最佳战术”，仍需更均衡的自然地形（稀疏树、岩坎、缓丘）多轮统计。
2. **视觉姿态未完成近景逐帧验收**：自有动画已编译、注册、同步并收到测试事件，但本轮旁观视角在密林/大场景里距离远、树叶遮挡，截图不能证明每一次站/卧探出、后坐和收回的模型关节完全正确；无真人第一人称/近景录屏，也无 YSM 兼容/其他渲染模组联调。卧姿只是姿态表现与 Tradeoff 策略，不伪造命中加成或改变碰撞箱。
3. **覆盖模型限制**：地表快照/掩体是初段缓存，地形被 TNT 改动后需下场/重采样；体素只判整格硬障碍，不模拟 TaCZ 穿墙/穿透、半砖/墙段微形状、实体碰撞宽度与弹道下坠；树叶只算隐蔽/路线阻挡，不算硬掩体。低掩体站/卧的选择与近距实际枪口偏移还需校准。
4. **真实水体仍无涉水正样本**：两轮均有 TERRAIN_WADE=0，证明避水生效，但“无干路必须过河且真减速”只在纯寻路单测/模拟验证，未在实机强迫渡河。两轮 `TERRAIN_STUCK` 2 次发生于密林斜坡，重规划后继续，没有测长时大面积拥堵/多人堵路。
5. **非竞技场/玩家遭遇**：真实地形、掩体/探头与动画主要仅对 arena 武装；普通自然遭遇沿用旧寻路/战斗路线，未野外长时观察。两队 AI 战果不等于玩家体验、公平性或“好玩”。
6. **性能**：5v5 森林实机服务器可运行并产生 2 次短时停滞恢复；未测 2×7、多队伍并发、低配或客户端 FPS。掩体 DDA 每成员每 tick 用本地缓存，未完成正式微基准。

## 7. 复现/查看

服务端运行新构建，`Dev` 已 OP 并以旁观模式停在湖岸自然地形观察点；`/tacztactical arena start <red> <blue> 4 5` 可继续开局。日志会追加到 `run/world/tacztactical/tactical-trace.log`；本轮归档为 `live-forest-round1-trace.log`、`live-forest-round2-trace.log`、`live-lakeside-round3-trace.log`。归档是服务器原始记录，含战前准备事件，分析时以 `ARENA_FIGHT` 到 `ARENA_RESULT` 为准。

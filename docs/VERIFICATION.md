# 验证记录（2026-12-30）

本文件只记录主代理在本机实际执行并观察到的结果，不把未执行的项目写成通过。

## 1. 构建与自动化测试

环境：Windows、JDK 21.0.13.1、Gradle 8.10.2（本地 launcher）、NeoForge 21.1.228（离线缓存构建）、官方 TaCZ 1.2.0-hotfix2。

执行：

```text
gradlew.bat test build --offline --console=plain
```

结果：`BUILD SUCCESSFUL`，`EXIT=0`。

- JUnit 5：**13 个测试类、66 项测试，0 failures、0 errors、0 skipped**。
  - `core`：23 项（AccuracyModel 3、BeliefField 6、HitTracker 3、SquadPlanner 2、TacticAdvisor 2、TimeSlicedScheduler 3、WithdrawalPolicy 4）。
  - 独立审查 `review`：28 项（CognitionBudget 8、CommandAndWithdrawal 6、FireAndThreatBoundary 7、PlanningAndIntelligence 7）。
  - `runtime` / `runtime.catalog`：15 项（EncounterRuntime 11、GunCatalog 4）。
- 产物：`build/libs/tacztactical-0.1.0-alpha.1.jar`，118,278 字节，77 个归档条目。
- `jar tf` 检查：归档内 **0** 个 `com/tacz/**`、`assets/tacz/**`、`data/tacz/**` 或嵌套 jar；仅包含本模组类、语言文件、物品标签、`META-INF/neoforge.mods.toml`、`pack.mcmeta` 与清单。TaCZ 为外部前置，不随包分发。

### 已由测试/审查发现并修复的问题

1. `BeliefField` 分帧扫描一致性：部分扫描期间到达 `observedTick <= publishedTick` 的新观测会造成旧/新图混用、总势能随预算变化。已在 `core` 修复并新增 2 项回归断言（现该测试类 6 项）；独立审查的 28 项测试复核通过。
2. `TaczGunAdapter` 换弹回滚：被 TaCZ 拒绝启动的换弹原本会残留零值 `DummyAmmo` 标签；FUEL 类型原会注入过量备弹。已改为按类型限量注入、未启动时回滚且保留已有值；由集成复核记录确认。
3. 测试构建配置：运行时纯逻辑测试需要 Minecraft/NeoForge 类型，已在 `build.gradle` 让 `test` 编译/运行 classpath 复用主 sourceSet classpath；这些 JUnit 测试不启动服务器。
4. 本地运行依赖：ModDevGradle 1.0.23 请求的 DevLaunch 1.0.1 不在本机缓存，改为固定二进制兼容的 1.0.2；将 NeoForge 固定到本机缓存完整的 21.1.228，以支持离线运行验证。正式兼容范围见 README 的限制说明。

## 2. 真实专用服务器加载验证

使用真实 NeoForge dedicated server（`gradlew.bat runServer --offline --console=plain`）并在 `run/mods/` 放置官方 TaCZ 1.2.0-hotfix2。`run/` 属于被忽略的本地运行目录。

日志实测：

```text
TaCZ Tactical Squads 0.1.0-alpha.1 (tacztactical)
Timeless & Classics Guns: Zero 1.2.0-hotfix2 (tacz)
[modloading-worker-0/INFO] [com.example.tacztactical.Tacztactical/]: [tacztactical] loaded
[Server thread/INFO]: Done (3.733s)! For help, type "help"
[Server thread/INFO] [RconThread]: RCON running on 0.0.0.0:25575
```

结论：本模组与 TaCZ 在真实 1.21.1 NeoForge 专用服务器中同时完成加载，TaCZ 默认枪包被识别（`tacz_default_gun`），模组初始化无异常；控制台/RCON 已就绪。首次启动出现 `server.properties` 不存在是服务器首次生成配置的正常现象，配置生成后的后续启动无该错误。运行期间针对 `tacztactical` 的日志检查未发现 `ERROR`/`Exception`。

## 3. RCON 实机命令与枪械/角色验证

以下为通过本地 RCON 向运行中的专用服务器发送命令后得到的真实反馈（仅管理员/控制台可用；`run/` 中的临时 RCON 配置和脚本不入库）。

### 3.1 初始空状态与两人小队

```text
> tacztactical squad list
遭遇 0，枪手 0/8

> execute positioned 0 70 0 run tacztactical squad spawn
已部署 9b3300 [RIFLEMAN, ASSAULTER]，阵地 18, 63, -19

> tacztactical debug state
遭遇 1，枪手 2/8
9b3300 PATROL 成员 2/2 阵地 18, 63, -19
  RIFLEMAN WALK tacz:m4a1 弹量 30 开火 0 换弹 0
  ASSAULTER WALK tacz:glock_17 弹量 17 开火 0 换弹 0
```

### 3.2 独狼赏金猎人与清理

```text
> execute positioned 0 70 0 run tacztactical bounty spawn
已部署 5a44c0 [BOUNTY_HUNTER]，阵地 5, 63, -25

> tacztactical debug state
遭遇 2，枪手 3/8
...
5a44c0 PATROL 成员 1/1 阵地 5, 63, -25
  BOUNTY_HUNTER WALK tacz:m700 弹量 5 开火 0 换弹 0

> tacztactical squad clear
已撤销 2 场遭遇。

> tacztactical squad list
遭遇 0，枪手 0/8
```

### 3.3 队长、霰弹枪手、狙击手、机枪手完整编制

实际请求 `players=3 requestedSize=5` 并分别显式请求特殊位，得到：

- `... squad spawn 3 5` → `[RIFLEMAN, ASSAULTER, CAPTAIN, RIFLEMAN, SHOTGUNNER]`
  - CAPTAIN 使用 `tacz:m4a1`（弹量 30）；SHOTGUNNER 使用 `tacz:m1014`（弹量 6）。
- `... squad spawn 3 5 sniper` → `[RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, SNIPER]`
  - SNIPER 使用 `tacz:m700`（弹量 5）。
- `... squad spawn 3 5 machine_gunner` → `[RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, MACHINE_GUNNER]`
  - ASSAULTER 在本轮随机选中 `tacz:hk_mp5a5`（弹量 30）；MACHINE_GUNNER 使用 `tacz:m249`（弹量 75）。

结论：命令注册、权限/参数解析、编制规划、实体生成、角色名称本地化、真实 TaCZ 枪型创建与装备、真实弹匣容量读取、遭遇查询、上限统计与清理均通过真机验证；全部七种角色（含手枪与冲锋枪两种游击手配置）至少各出现一次。

## 4. 存档恢复验证

1. 在专用服务器中执行 `... squad spawn 3 5`，生成 5 人小队（代码 `79b9c3`，成员 RIFLEMAN×2、ASSAULTER、CAPTAIN、SHOTGUNNER），随后观察若干秒确认无报错。
2. 通过 RCON `stop` 让服务器正常保存并关闭；日志显示 `Saving worlds`/`Saving chunks`，游戏进程退出。
3. 重新启动同一世界；日志再次 `Done (1.235s)` 且无错误。
4. 查询结果：

```text
> tacztactical debug state
遭遇 1，枪手 5/8
79b9c3 PATROL 成员 5/5 阵地 1, 64, -26
  RIFLEMAN WALK tacz:m4a1 弹量 30 开火 0 换弹 0
  ASSAULTER WALK tacz:glock_17 弹量 17 开火 0 换弹 0
  CAPTAIN WALK tacz:m4a1 弹量 30 开火 0 换弹 0
  RIFLEMAN WALK tacz:m4a1 弹量 30 开火 0 换弹 0
  SHOTGUNNER WALK tacz:m1014 弹量 6 开火 0 换弹 0
```

5. 随后 `tacztactical squad clear` 撤销，服务器再次正常停机。

结论：遭遇 ID、成员 UUID/角色、队长、队形状态、真实枪型与弹匣数据经 SavedData 保存并在重载后恢复，重新装备后能正确读取枪械状态。

## 5. 独立子代理审查

- `astra-core-domain`：核心 23 项（含 BeliefField 分帧修复回归）。
- `astra-gun-catalog`：70 个内置枪型分类与角色默认枪型，目录/标签测试。
- `astra-tacz-integration`（收尾失败）与替代 `astra-integration-audit`：对照官方 TaCZ 源码复核适配层、修复 dummy/FUEL 与构建/依赖元数据，编译诊断未发现白名单外问题之外的错误。
- `astra-runtime`（收尾失败）与替代 `astra-runtime-audit`：补强运行时安全与规则，留下 11 项 `EncounterRuntimeTest`；主代理补齐测试 classpath 后全部通过。
- `astra-core-review`（收尾失败）：独立新增 28 项对抗性测试（四类）；主代理运行全部通过。
- `astra-final-review`：最终只读审查与 `docs/REVIEW.md`，见该文件及其汇报。

失败说明：若干 Astra 子代理在最终汇报阶段遇到平台级 `INVALID_REQUEST`；其落盘代码/测试均经主代理复核并重新构建测试。助手回合/工具调用计数可由 DSH 子会话记录核对，各代理均超过 15 条有内容回复与 15 次工具调用（最低的审查代理为 17 条回复、31+ 次调用）。

## 6. 本轮明确未验证的范围

- **没有真人客户端连接**：`runClient` 在本机因资源/探针环境未完成画面启动，因此以下仅靠 JUnit/静态审查，不声称实机通过：
  - 玩家进入探测范围后的真实战斗、瞄准/开火/命中/伤害事件链；
  - 狙击手/赏金猎人第一枪无伤预警的视听效果与后续实弹精度；
  - 步枪点射、霰弹前压、机枪压制与长换弹、玩家武器识别、命中触发压制；
  - 队长阵亡通知、全队后撤与物资箱、普通射击命中去重、掉线/下界/末地/模组维度的真实多方联机流程；
  - 客户端渲染、第一人称/第三人称枪械模型、换弹/匍匐动画、钻石头盔外观、声音、性能 FPS。
- 自然生成与普通敌对怪物生成抑制尚未实现；当前只有管理员命令部署。
- 专用服务器 RCON 使用本地临时端口与密码，仅为本次验证，不写入仓库。

---

# 第二轮验证：怪物互斗、竞技场与战术流派（2026-12-30 中午）

## 7. 构建与自动化测试

最终执行 `gradlew.bat test --offline --console=plain` 与 `gradlew.bat build --offline --console=plain`：**BUILD SUCCESSFUL，EXIT=0**。

- **22 个测试类、129 项 JUnit 5 测试，0 failures / 0 errors / 0 skipped**。
- 新增 63 项相对上一轮 66 项：
  - `core.doctrine`：DoctrineCatalog 5、DoctrineSelection 6、DoctrinePlanner 7，共 18；
  - `core.arena`：ArenaRules 7；
  - `runtime.DoctrineRuntimeTest`：12（含命令树、配置、旧存档回退、NBT 持久化、arena 隔离、自然时钟、流派选令/间距）；
  - 独立审查 `review.pvp`：CommandGrammar 4、DamageGate 7、MatchAndRosterBoundary 8、SquadSaveIsolation 7，共 26。
- 产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`，165,304 字节、98 条目；`jar tf` 检查 `com/tacz/`、`assets/tacz/`、`data/tacz/`、`META-INF/jarjar` 条目为 **0**，测试 class 条目为 0。TaCZ 仍是外部前置。
- 审查期间主代理修复了：
  - `GunnerBrain.preferredRange` 流派偏好距离与玩家武器建议融合时的 double→int 编译错误（四舍五入）；
  - review 发现①：arena incoming 严格白名单化，外部 TNT/火/无主箭/玩家/第三队及 arena 来源外溢全部取消；`allowStampedBullet` 追加不同阵营检查、`allowDirectDamage` 要求 victimRival 非空且等于 shooterId、新增 rawOwner arena 外溢防护；
  - review 发现②：非 arena SQUAD 对手加入独立搜索超时 `Encounter.expireSearch(now)`（无队长 180 / 有队长 300 tick，可见/命中的 engage 刷新，超时回 patrol 并恢复 PLAYER 模式）；arena 的 `searchUntil` 保持 0、不使用该超时，由 ArenaRules 计时/生命规则结算。
- 抽取 `TacticalEvents.allowStampedBullet` / `allowDirectDamage` 包内纯函数后，独立 `DamageGateTest` 7 项真值表测试通过；`CommandGrammarTest` 4 项、`MatchAndRosterBoundaryTest` 8 项、`SquadSaveIsolationTest` 7 项亦全部通过。

## 8. 真实专用服务器上的 AI-vs-AI 实机对局

运行环境：真实 NeoForge 21.1.228 专用服务器（`runServer --offline`），官方 TaCZ 1.2.0-hotfix2，无真人玩家连接。通过 RCON 用 `fill` 在 (0,101,0) 附近铺设 49×33 的石头对射平台并 `forceload` 周围区块，然后执行：

```text
execute positioned 0 101 0 run tacztactical arena start <redDoctrine> <blueDoctrine> 4 4|5
```

每次均观察到 `Arena deployed: arena=countdown remaining=30 ... redAlive=5 blueAlive=5`，随后 `arena status` 进入 `arena=fighting`，双方真实 TaCZ 枪械自动开火、命中、扣血；结束后自动 `arena=idle`、`tacztactical squad list` 显示 `遭遇 0，普通枪手 0/8`（无残留、无玩家物资）。

### 8.1 实机战果（均为 5v5，4 有效玩家档/请求 5 或 4 人；实际生成每队 5 名）

| 轮次 | 红方 | 蓝方 | winner | ticks | 红/蓝存活 | 红/蓝生命 | 红/蓝开火 | 红/蓝命中 | 红/蓝换弹 | 备注 |
|---|---|---|---|---:|---|---|---|---|---|---|
| 1 | line_infantry | assault | BLUE_WIN | 156 | 0 / 2 | 0 / 6 | 59 / 22 | 16 / 12 | 0 / 0 | 换弹 0；真实战斗 |
| 2 | assault | line_infantry | BLUE_WIN | 160 | 0 / 2 | 0 / 16.5 | 30 / 83 | 14 / 19 | 0 / 0 | 互换阵营/位置后蓝方仍胜 |
| 3 | fire_support | overwatch | RED_WIN | 91 | 5 / 0 | 102.5 / 0 | 69 / 12 | 14 / 2 | 1 / 0 | 红方出现真实换弹 |
| 4 | overwatch | overwatch | RED_WIN | 358 | 1 / 0 | 13.5 / 0 | 44 / 34 | 18 / 12 | 1 / 0 | 同流派镜像，蓝方全灭红方残 1；红方出现换弹 |
| 5（最终构建） | line_infantry | fire_support | RED_WIN | 152 | 3 / 0 | 51 / 0 | 71 / 68 | 19 / 9 | 1 / 0 | 最终包含全部审查修复的构建；日志见下 |

最终构建实机日志原文：

```text
[3012月2026 12:24:24.412] [Server thread/INFO] [com.example.tacztactical.runtime.ArenaDirector/]: ARENA_RESULT redDoctrine=line_infantry blueDoctrine=fire_support winner=RED_WIN ticks=152 redAlive=3 blueAlive=0 redHealth=51.00 blueHealth=0.00 redShots=71 blueShots=68 redHits=19 blueHits=9 redReloads=1 blueReloads=0 redWithdrawn=false blueWithdrawn=false redId=4576f4 blueId=075fc3
```

`tacztactical arena result` 返回同一行；`debug state` 在赛前可见红方 `[RIFLEMAN, ASSAULTER, CAPTAIN, RIFLEMAN, SHOTGUNNER]`、蓝方 `[RIFLEMAN, ASSAULTER, CAPTAIN, SHOTGUNNER, ASSAULTER]` 及真实枪械/弹量（含 `hk_mp5a5`、`m1014`、`m4a1`、`glock_17`）。

### 8.2 流派/命令实机

`execute positioned -40 70 -40 run tacztactical squad spawn 4 5 fire_support` 实际返回：

```text
已部署 409f7f [RIFLEMAN, ASSAULTER, RIFLEMAN, SHOTGUNNER, MACHINE_GUNNER]，阵地 -17, 66, -48 doctrine=fire_support
```

`debug state` 显示 `targetKind=PLAYER arena=false`、`MACHINE_GUNNER WALK tacz:m249 弹量 75`、`SHOTGUNNER m1014 弹量 6` 等；`squad clear` 后 `list` 为 0。`arena` 结束后 `squad list` 为 `遭遇 0，普通枪手 0/8`，确认 arena 不占普通容量且清理完整。服务器日志无相关 `ERROR/Exception`，正常 `stop` 退出。

## 9. 本轮子代理实际计数

| 子代理 | 助手回复 | 工具调用 | 结果 |
|---|---:|---:|---|
| astra-doctrine-core（战术流派与竞技场规则核心） | 26 | 25 | 完整交付 7 主类 + 4 测试类（25 项新核心测试） |
| astra-runtime-pvp（运行时重构） | 16 | 42 | 中途平台失败；已落盘目标抽象/事件/部署/方向骨架，主代理与替代代理续完 |
| astra-runtime-pvp-finish（替代补完） | 20 | 29 | 落盘 ArenaDirector/NaturalEncounterDirector/命令/流派行为/DoctrineRuntimeTest；最终编译前平台中断，主代理修 1 行类型错误并完成构建 |
| astra-pvp-review（独立审查） | 21 | 34 | 落盘 4 测试类 26 项与实质缺陷发现；最终报告前平台中断，主代理应用其审查建议并整理文档 |

均满足至少 15 条有内容助手回复与至少 15 次工具调用。

## 10. 本轮未验证 / 已知限制

- 未进行真人客户端对局或画面验收；AI 互打已实机确认开火/命中/扣血/换弹/结算/清理，但以下仍只经过单元/审查测试，不声称实机通过：
  - 自然生成在真实玩家周边的实际刷新频率、群系/结构适配及长时间稳定性（专用服务器本轮无玩家，自然生成自动跳过）；
  - 玩家与小队互动的完整回归（虽然代码路径保留且有旧测试/静态审查，但本轮实机重点是 AI 互打）；
  - 客户端持枪/卧姿/头盔渲染、音画预警与 FPS。
- 普通敌对怪物生成抑制仍未实现；自然生成流派只按权重、玩家数/地形约束，不按生物群系主题选择。
- `ARENA_RESULT` 只提供单场结构化结果与最近结果查询；没有内置批量循环、自动换边（需外部脚本多次 RCON 命令）或自动调参；AI 互打结果不足以单独证明玩家体验更好。
- 5 场只是功能与自迭代接口验证，不是平衡统计（样本太小，line_infantry/assault 双向均 BLUE_WIN，提示可能有位置/先后手/随机偏差，值得后续用批量自动化做换边对照）。

---

# 第三轮验证：允许外部伤害、危险规避、真实创造玩家在线区块加载与细粒度日志（2026-12-30 下午）

## 11. 构建与测试

- `gradlew.bat test build --offline --console=plain`：**BUILD SUCCESSFUL，EXIT=0**；产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`，190,787 字节。
- **24 个测试类、142 项 JUnit 5 测试全部通过**（0 failures/errors/skipped）。新增：`core.hazard.EscapePlannerTest` 9 项、`runtime.HazardRuntimeTest` 4 项；`review.pvp.DamageGateTest` 更新为新伤害规则仍 7 项通过；原有 129 项全部回归通过。
- 新实现：
  - 战斗期间（arena `fighting()==true`）允许环境/火/岩浆/跌落/玩家/TNT/第三方等非友军来源伤害；倒计时/非战斗保持免疫；同阵营友伤仍取消。实机短引信 TNT 已证实真实扣血/死亡。
  - 危险扫描每 3 tick：PrimedTnt/MinecartTnt 爆炸半径 12，LAVA 3，FIRE/营火 2，MAGMA 2；`EscapePlanner` 计算逃离方向/候选路径，`HazardSensor` 抢占角色移动/禁止开火/逃离，离开后恢复原命令；长/短引信 TNT 实机日志均出现检测/规避。
  - `TacticalTrace` 写入世界 `tacztactical/tactical-trace.log`，覆盖 ARENA_*、ORDER、COMMAND_CLEAR/INTERRUPTED、CAPTAIN_DOWN、RETREAT_REAR、TARGET/SIGHT、AIM_WAIT/AIM_READY、FIRE、MOVE_MODE、RELOCATE、HAZARD_DETECT/AVOID/CLEAR、DAMAGE、DEATH 等；`enableTacticalTrace` 默认 true。

## 12. 真实客户端以创造模式加入 + 创造玩家区块加载的实战

详见独立记录 [LIVE_TEST_SESSION.md](LIVE_TEST_SESSION.md) 与 1088 行原始日志 [live-tactical-trace.log](live-tactical-trace.log)。要点：

- `gradlew runServer --offline` + `gradlew runClient --offline -PquickPlay=127.0.0.1:25565` 同时启动；NVIDIA OpenGL 4.6 真实客户端，服务器日志 `Dev[/127.0.0.1:58172] logged in ... Dev joined the game`（12:51:15）。
- RCON `forceload remove all` 后执行 `gamemode creative Dev`、建玻璃观察台并 TP 创造玩家至 `(0.5,113.0,34.5)`；等待后再次查询位置保持不变，证明真实创造玩家在区块加载；客户端裁切截图见 docs/live-client-arena.png / live-client-combat.png / live-client-tnt.png（可见观察台、多名持枪掠夺者/红色名牌/曳光弹道）。
- 无 forceload 条件下执行 `execute positioned 0 101 0 run tacztactical arena start ... 4 5` 完成 4 场真实 5v5：
  1. line_infantry(红) 76 tick RED_WIN 4/0 存活；红 66 发 17 命中，蓝 10 发 2 命中。
  2. line_infantry(红) vs fire_support(蓝) + 长引信 TNT(fuse80)：红 5 人 HAZARD_DETECT/AVOID RUN 逃离并 HAZARD_CLEAR，随后恢复 SUPPRESS；蓝方 83 tick BLUE_WIN，存活 5/0，开火 25/48，命中 5/15。
  3. line_infantry(红) vs assault(蓝) + 短引信 TNT(fuse6)：红 5 人检测并尝试逃离；tick11245 真实 `DAMAGE cause=explosion via=TNT attacker=ENVIRONMENT`：RIFLEMAN 9d70ad -23.60→0.40，ASSAULTER 276a71 -27.54→0 DEATH，RIFLEMAN 777205 -12.15→11.85，CAPTAIN 48c158 -2.33→21.67；之后蓝方 139 tick BLUE_WIN 存活 1/0。证明外部伤害在战斗中生效且计入战局。
  4. fire_support(红含 MACHINE_GUNNER tacz:m249 75 发) vs overwatch(蓝无特殊位)：红 134 tick RED_WIN 存活 3/0，开火 78/37，命中 16/11。
- 全量 trace：1088 行、236,780 字节；FIRE 349、DAMAGE 183、MOVE_MODE 125、AIM_WAIT 112、SIGHT 88、AIM_READY 85、DEATH 27、TARGET 23、HAZARD_* 36、ORDER 9、RETREAT_REAR 8、RELOCATE 7、CAPTAIN_DOWN/COMMAND_INTERRUPTED 各 4、ARENA_* 20。事件明细与代码关联分析见 Astra 的 [LIVE_COMBAT_ANALYSIS.md](LIVE_COMBAT_ANALYSIS.md)。
- 本轮无 RELOAD_START/WARNING_SHOT/SHOT_FAILED/BOLT 日志：4 场均短且随机未抽中狙击手，M249 未打空；这些分支仍未实机验证。环境伤害实机只触发 TNT（爆炸），岩浆/跌落/火焰仅由代码与单测覆盖。客户端输出两条无法删除服务端占用日志文件的 Console 错误，仅因同用 run/ 目录，不影响游戏；服务器无 ERROR/Exception。
- 客户端/服务器已正常 stop；所有 `run/` 临时文件仍被 Git 忽略，持久化证据仅 docs/ 下归档。

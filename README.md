# TaCZ Tactical Squads

Minecraft **1.21.1 / NeoForge** 的战术持枪怪物小队模组，基于官方 **TaCZ（Timeless & Classics Guns: Zero）1.21.1 NeoForge 1.2.0-hotfix2**。本仓库目前是首版可构建、可运行的 **0.1.0-alpha.1** 工程：实现了战术规则核心、TaCZ 适配层、服务端小队运行时、命令与测试，不等于 `PLAN.md` 中全部 79 项任务都已完成。

完整策划见 [DESIGN.md](DESIGN.md)，实施清单见 [PLAN.md](PLAN.md)，验收证据见 [docs/VERIFICATION.md](docs/VERIFICATION.md)，前一轮审查记录见 [docs/REVIEW.md](docs/REVIEW.md)，怪物互斗/流派审查记录见 [docs/PVP_REVIEW.md](docs/PVP_REVIEW.md)，创造模式玩家在场实战记录见 [docs/LIVE_TEST_SESSION.md](docs/LIVE_TEST_SESSION.md) 与 [docs/LIVE_COMBAT_ANALYSIS.md](docs/LIVE_COMBAT_ANALYSIS.md)。**最新一轮：自适应“跑步进掩体/边走边压制”、探头立即压制并至少两发、12格近危重锁定、跨队掩体禁用/查重、无前沿掩体交还推进许可、无掩体者不再原地傻站；最终改动离线462项通过但未实时复验，见 [docs/ADAPTIVE_SUPPRESSION_AND_EXPOSURE.md](docs/ADAPTIVE_SUPPRESSION_AND_EXPOSURE.md)**；受限推进许可/压制/近失迟疑见 [docs/BOUNDED_ADVANCE_AND_SUPPRESSION.md](docs/BOUNDED_ADVANCE_AND_SUPPRESSION.md)；初接敌反向后撤见 [docs/CONTACT_MANEUVER_AND_COVER_FIRE.md](docs/CONTACT_MANEUVER_AND_COVER_FIRE.md)。

## 当前状态

| 项目 | 结果 |
|---|---|
| 构建 | `gradlew.bat test build --rerun-tasks --offline --console=plain` exit 0，7个任务全部重跑，产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`（**461,275 字节**，SHA-256 `68AC62BE6569FC2E265EE0D6A26394EFEC27CE839B367E36EDF9877E16D0CA64`） |
| 自动化测试 | **63 个测试套件，439 项 JUnit 5 测试全部通过**（0 失败/错误/跳过）；本轮新增战后保留3秒1、外部开场范围校验1、50格目标范围与调查半径1；此前436项全部保持 |
| 专用服务器实机加载 | 成功，日志列出 `tacztactical` 与 `tacz`，`Done (...)` 正常，无模组运行时错误 |
| RCON 实机命令 | `squad spawn`（含 doctrine）/ `bounty spawn` / `debug state` / `clear` / `list` / `arena start/status/result/stop` 均验证成功 |
| 存档恢复 | 生成 5 人小队 → 正常停服 → 重启 → 遭遇、成员、角色、枪械与弹量全部恢复 |
| 怪物小队互斗实机 | 5v5 红蓝对局实测 5 场：line_infantry vs assault 双向互换均为 BLUE_WIN（line_infantry 两场均胜，但两次都在蓝方，不能排除位置/随机偏差）；fire_support vs overwatch 为 fire_support 胜；overwatch 镜像局 RED_WIN；最终构建 line_infantry vs fire_support 为 RED_WIN。真实 TaCZ 开火/命中/扣血/换弹与自动清理均发生 |
| 创造模式客户端在场加载/画面 | 真实客户端 Dev 以创造模式加入专用服务器（`Dev joined the game`），清除全部 forceload 后在玻璃观察台加载区块；4 场 5v5 真实对局期间截取到持枪掠夺者、名牌与曳光弹画面，服务器/客户端无玩法异常 |
| 战斗期间外部伤害与避险 | 实机 summon 长/短引信 TNT：长引信时红方 5 人检测 `PRIMED_TNT` 并 RUN 逃离、`HAZARD_CLEAR` 后恢复 SUPPRESS；短引信时检测/规避仍在，但爆炸真实造成 `cause=explosion via=TNT attacker=ENVIRONMENT` 扣血与死亡并计入战局。详见 [live-tactical-trace.log](docs/live-tactical-trace.log) 与实战记录 |
| 自然地形、掩体与探头（本轮） | 三轮全部在自然世界实测：森林 `(80,-48)` 两场 + 湖岸 `(16,48)` 一场，无填土/人工平台。真实地形选址、密林搜索接敌、分散掩体、同掩体刷新探位、探头→开火→撤回、被包围失效/突击手 RELAY、整队撤离与换弹均出现在原始 trace；湖岸场紧邻 3703 个水格而 `TERRAIN_WADE=0`。结果与局限详见 [docs/LIVE_TERRAIN_SESSION.md](docs/LIVE_TERRAIN_SESSION.md) |
| 密林策略适配（5人/环境） | 极密林评估为 `CLOSE`，5 人队编制含 CAPTAIN + 1 步枪 + 3 名近距枪手；`fire_support`/`overwatch` 同样有队长并交替发出 `SUPPRESS↔FLANK`，失联/160 tick 无命中进展转搜扫/施压。同场地两场 CLOSE 实机 381/556 tick 分出胜负，旧策略同场景曾 2400 tick 上限；交换流派蓝方获胜，排除固定红方脚本。湖岸评估 OPEN，保持旧教条轮转并实战 689 tick。详见 [docs/LIVE_JUNGLE_STRATEGY.md](docs/LIVE_JUNGLE_STRATEGY.md) |
| 大组保留 MG 与 TaCZ 枪重 | 6/7 人队在所有环境固定保留 1 名 MACHINE_GUNNER + 1 名 CAPTAIN；7 人 CLOSE 编成 3 人支援组（CAPTAIN/MG/RIFLEMAN）+ 4 人近距机动组。运行时从 TaCZ 主手栈读取含附件有效重量及 aim/draw/sprint 时间，记录 `LOADOUT_HANDLING`，重枪追加稳定等待且重 MG 不执行普通冲刺。**10 场 7v7 实机**（8 密林 CLOSE +2 湖岸 OPEN）全部正常结算：20/20 队保留并实装 MG，MG 在6场开火81次（占473次 FIRE的17.1%），全部 FIRE 为 WALK；红5:蓝5，但其中6场由整队撤离决定，3场撤离方结果时人数与总血都更高、另有7人全活零损失仅因 breach 撤离，暴露的阈值问题见系列报告。详见 [docs/WEIGHT_LARGE_BATTLE.md](docs/WEIGHT_LARGE_BATTLE.md) 与 [docs/LIVE_7V7_SERIES.md](docs/LIVE_7V7_SERIES.md) |
| **相对战力撤离（本轮）** | 新 `ForceBalancePolicy` 只看真实己方生命/存活与由人数、可核对存活和确认战果估计的敌方有效战力：**敌方/己方 ≥2.0** 或 **全员生命≤30%** 才可能命令全队撤；仍需队长与全员安全撤点，无路 `LAST_STAND`。breach、失专家、人数损失、两人危重不再单独触发。新十场7v7的118条 `FORCE_ASSESS` 中实际撤队仅1场（2人满血 vs 5人，比值2.50）；5次达阈值无路而固守；两条有指挥的 breach HOLD 比值0.72/1.38。详见 [docs/FORCE_WITHDRAWAL.md](docs/FORCE_WITHDRAWAL.md) 与集成报告 |
| **自然生成地形流派（本轮）** | 只对自然新小队按站位与八向真实碰撞射线分类，配置原权重再乘地形倍率。默认纯抽样：CLOSE 突击47.99%>步兵41.35%；OPEN 警戒33.12%/火力31.22%>步兵29.69%；BROKEN均衡偏步兵47.92%。不强制单一流派、不改手动指定；UNKNOWN回原权重。12项分类/概率/边界测试；**尚未真实自然刷怪实测**。详见 [docs/TERRAIN_DOCTRINE_AFFINITY.md](docs/TERRAIN_DOCTRINE_AFFINITY.md) |
| **寻路算法持续优化** | 有界线程隔离数组+代号标记、索引二叉堆、水陆连通/精确partial终止、正轴/45°合法干路预检，均可独立回归。离线中位数：7v7回放9.82→1.35 μs（−86.3%，约70.9KB→427B/次），5v5 −88.8%，长程森林−40.5%，窄门−52.4%，涉水−59.0%，断路partial−88.0%且展开36,792→8,219。与基线路径摘要/结果一致；是纯路由数据，不等于TPS或实机STUCK下降（新十场有1次原版拒绝后恢复）。详见 [docs/PATH_OPTIMIZATION_LOG.md](docs/PATH_OPTIMIZATION_LOG.md) |
| **战场态势持续优化** | 侧翼扫描按受击优先与队友错峰，混合14人基准全检出13→8次任务；BeliefField跨帧回放偏差552/600格→0/600、最大误差0.258822→0；CoverCoordinator威胁列表新建600→192次（−68%），真实81/49tick窗口不延长。受击方位折中在慢漂MAE11.2444°→9.1416°、反向13.859°仍略差于中心11.2444°，只作12格搜索提示不授权开火。均为离线/合成指标。详见 [docs/SITUATION_OPTIMIZATION_LOG.md](docs/SITUATION_OPTIMIZATION_LOG.md) |
| **10分钟上限与玩家免计时（本轮）** | `arenaMaxMatchTicks`默认**12000 tick=10分钟**，纯怪物竞技场到点按剩余总生命；玩家对场上成员造成正伤害或场内弹丸伤到玩家后，该场锁存免计时直到正常全灭/撤离。`ARENA_PLAYER_ENGAGED deadline=none`及结果`playerInvolved=true maxTicks=none`可核对。临时200 tick对照：纯怪物恰200结束；玩家提前打中蓝Rifleman后跑到589 tick由撤离结束。旧已保存配置需把值改为12000。详见 [docs/ARENA_DURATION_AND_RECOVERY.md](docs/ARENA_DURATION_AND_RECOVERY.md) |
| **残局恢复尝试（本轮，部分缓解）** | 目标失联>80 tick无新观察/命中时，无掩体任务的成员主动再接触；仅这样做时湖岸2v3仍耗到手动停止。再增加窄范围回退：仅OPEN竞技场、未连线突击手、assault倾向≥.75、连续≥240 tick无确认命中且无近距离威胁保持建议，才从固定掩体改为向已观察接触点RELAY推进，新命中重置。最终同配对湖岸1414 tick全灭（旧2400上限），密林对照650 tick，0次STUCK；仍存在最高249次PEEK_CANCEL/167次COVER_COMPROMISED，不能宣称残局已根治。详见 [docs/ARENA_DURATION_AND_RECOVERY.md](docs/ARENA_DURATION_AND_RECOVERY.md) |
| **创造观察者轮廓与路径线（本轮）** | 仅创造模式非旁观本地客户端：**修复了客户端误用setGlowingTag导致轮廓标志写回false的问题，现直接写Entity shared flag 6并配客户端临时队伍色**，原版荧光后处理显示高亮霓虹包边；arena红`#FF5555`/蓝`#5555FF`，其他队伍分配不同色；离开创造恢复原标志/队伍。每2 tick向创造观察者发存活可加载成员及剩余战术路径（arena实际TerrainWalker路线，普通队vanilla fallback）；世界空间无深度测试线宽3.5队伍色折线+白色终点，停步/取消路线即消失。**修复后的真实1920×1080截图**见[总览](docs/observer-overlay-lake-overview.png)、[近景](docs/observer-overlay-close.png)、[活动对局远景](docs/observer-overlay-fire-priority.png)，可见红/蓝霓虹轮廓及同色路线；截图非自动视觉断言。后续河流两岸/沙漠/丘陵的现有选址边界见报告第8节。详见 [docs/OBSERVER_OVERLAY_AND_PACE.md](docs/OBSERVER_OVERLAY_AND_PACE.md) |
| **野战小队分离生成/搜索/战后展示（本轮）** | 不设基地、指挥所、旗点、复活或补给；仅两支野战小队从不同起始点生成。调查半径42，首选48–54目标50格；受限地形依次回退24–40、14–30并trace标记。实跑清叶林缘起始间距**48.55格**：红从18.5,86.5向蓝方向、蓝从-22.5,60.5向红方向各出18条SEARCH_ADVANCE；真实接敌119tick≈6秒时仅蓝先见红，非同时送坐标。战斗410tick RED_WIN5:1，结果tick697733→STOP697793恰60tick；aftermath期间`fighting=false`、状态可查胜方存活，3秒后才清实体/弹丸。聊天实际截图见[生成与50格提示](docs/live-arena-50block-spawn-chat.png)、[相向搜索推进](docs/live-arena-50block-search.png)，原始[50格410tick场](docs/live-arena-opening-48.55-410.log)。详见 [docs/ARENA_STAGED_CONTACT_AND_AFTERMATH.md](docs/ARENA_STAGED_CONTACT_AND_AFTERMATH.md) |
| **步速、转头与可见目标优先（本轮）** | 按原版玩家地面公式标定后，用户反馈仍偏快，再取玩家同档步速的90%：最终无枪重属性0.30、步行倍率1.0/RUN倍率√1.3；实测有效属性轻突击枪0.30、常规枪0.28、重MG0.26，对应理论稳态约为玩家同档90%/78.4%/67.6%。进入RUN及≥60°急转先4 tick(0.2s)WALK windup，实测tick666885→666889转正，消除sprint属性叠乘。6格内已知主威胁退出探头循环(实机28次)；随后新增可见目标直接火力优先：成员自己真实目击、距离在角色射程内且非危重时取消掩体/RUN停步开枪。最终178 tick场FIRE105/DEATH10，首次接触671917→首发671928(11 tick)，12名获优先级成员全部在7–15 tick内开实弹；前一版本同配对840 tick/FIRE58/DEATH11，非固定种子不作稳定统计。局部清叶2,517方块只改run/world验收区。详见 [docs/OBSERVER_OVERLAY_AND_PACE.md](docs/OBSERVER_OVERLAY_AND_PACE.md) |
| 自有持枪动作层 | `GunnerAnimation` 时间线、S2C 快照、客户端渲染器和 SERVER `GunFirePostEvent` 逐发后坐已编译注册并在真实客户端加载；测试 16 项相关通过。密林实机截图不足以逐帧验收站/卧探出与后坐的关节外观，仍需近景录屏。未引入 YesSteveModel/Baritone 代码或依赖 |
| 仍需真人主观验收 | 客户端画面/模型已在本轮获得截图证据，但真人玩家亲自参战的手感、公平性、第一人称反馈与长期平衡仍未经真人试玩验收 |

## 需求

- Minecraft Java Edition 1.21.1
- NeoForge 21.1.x（当前开发构建使用 21.1.228）
- Java 21
- 官方 TaCZ 1.21.1 NeoForge `1.2.0-hotfix2`，**必须由玩家另行安装**；本模组的 JAR 不包含 TaCZ 的类、资源或数据

## 构建

TaCZ 是本地开发依赖，不纳入 Git。首次构建前将官方发布包放到：

`libs/tacz-neoforge-1.21.1-1.2.0-hotfix2.jar`

官方发布包可从 TaCZ 的 Modrinth/CurseForge 项目页面获取。`libs/` 已被 `.gitignore` 忽略。

```bat
gradlew.bat test --offline --console=plain
gradlew.bat build --offline --console=plain
```

依赖缓存齐全时 `--offline` 可避免开发环境在仓库镜像上等待。发布 JAR 仅包含 `com/example/tacztactical/**` 与 `assets/tacztactical/**`、`data/tacztactical/**`、`META-INF/neoforge.mods.toml`、`pack.mcmeta`。

本机 `build.gradle` 将 ModDevGradle 的本地运行辅助库 `DevLaunch` 固定为 `1.0.2`，并把 NeoForge Maven 加入仓库列表；`gradle.properties` 的 `neo_version=21.1.228` 是为了利用本机缓存完成离线运行验证的构建版本。

## 本地运行

在 `run/mods/` 放入同一份官方 TaCZ JAR（`run/` 被忽略）：

```bat
gradlew.bat runServer --offline --console=plain
gradlew.bat runClient --offline --console=plain
```

本章节的实际验证使用专用服务器 + RCON；客户端启动受本机资源下载/探针环境影响，未在本轮完成画面验收。

## 命令

需要权限等级 2（单人作弊/服务器 OP/控制台/RCON）。玩家可站在想部署的地面附近直接执行；服务器控制台无玩家位置时可用 `execute positioned <x> <y> <z> run ...`。

| 命令 | 作用 |
|---|---|
| `/tacztactical squad spawn` | 以 1 名有效玩家、默认编制部署游荡小队 |
| `/tacztactical squad spawn <players> [requestedSize] [captain\|sniper\|machine_gunner]` | 按有效玩家数与请求人数/特殊位生成；实际编制仍受 `SquadPlanner` 档位、特殊位上限与地形替代约束 |
| `/tacztactical squad spawn <players> [requestedSize] [role] <doctrine>` | 指定战术流派（`line_infantry` / `assault` / `fire_support` / `overwatch`）部署普通小队；另支持 `<players> <doctrine>` 简化形式。原有不写 doctrine 的命令保持兼容，默认 `line_infantry` |
| `/tacztactical bounty spawn` | 生成独立独狼赏金猎人（狙击手） |
| `/tacztactical squad list` | 列出遭遇、状态、人数、阵地与命令 |
| `/tacztactical debug state` | 列出每名成员的角色、移动状态、真实枪型/弹量/换弹、开火/命中统计、doctrine、targetKind、faction/rival |
| `/tacztactical squad clear` | 撤销普通小队并停止活动竞技场，移除成员（不留物资） |
| `/tacztactical arena start <redDoctrine> <blueDoctrine> [players] [requestedSize]` | 在命令位置开始一场 1v1 小队对 AI 竞技场；必须位于已加载、entity-ticking、足够宽阔通视的主世界地表；可用 `execute positioned x y z run ...` 指定场地中心 |
| `/tacztactical arena status` | 查看倒计时/交战中/最近结果、双方存活数、生命、已发射/命中弹数、换弹次数、已用 tick |
| `/tacztactical arena result` | 查看最近一场结构化 `ARENA_RESULT ...` 战果（服务器日志同步输出） |
| `/tacztactical arena stop` | 立即清理当前竞技场双方与弹丸，不计战果；无活动时返回提示 |

默认规模/编制为：1 人档默认 2 名（1—2），2 人档 3 名（3—4），3 人档 4 名（4—5），4+ 人档 5 名（5—7）；每队至少保留一名普通步枪手，特殊位（队长/狙击手/机枪手）最多一个。`spawn` 命令允许显式请求特殊位，便于管理/测试。

## 服务端配置

`TacticalConfig` 注册为 SERVER 配置（世界存档中的 `serverconfig/tacztactical-server.toml`）：

| 键 | 默认 | 说明 |
|---|---:|---|
| `enableTacticalAI` | `true` | 是否运行战术 AI/允许生成 |
| `maxActiveGunners` | `8` | 同时活跃的持枪怪物上限（1—64） |
| `netherWaitTicks` | `200` | 目标进入下界后等待返回的 tick 数（20 tick = 1 秒，范围 1—72000）；超时完整撤离且不留物资 |
| `enableNotifications` | `true` | 是否向参战玩家发送队长阵亡等通知 |
| `enableNaturalSpawning` | `true` | 是否允许在世界中围绕符合条件的在线主世界玩家自然生成游荡小队；命令不受影响 |
| `naturalSpawnIntervalTicks` | `1200` | 自然生成检查间隔（tick）；每个间隔全世界只抽一次概率 |
| `naturalSpawnChance` | `0.10` | 每个间隔触发一次生成尝试的概率（0—1）；无玩家/在竞技场/满容量/和平/无空间时放弃 |
| `doctrineLineInfantryWeight` | `4.0` | 世界自然生成各流派相对权重之一；设为 `0` 即禁用该流派 |
| `doctrineAssaultWeight` | `2.0` | 突击流派权重 |
| `doctrineFireSupportWeight` | `2.0` | 火力支援流派权重 |
| `doctrineOverwatchWeight` | `1.5` | 远距警戒流派权重 |
| `arenaMaxMatchTicks` | `12000` | 竞技场纯怪物战斗时限（不含倒计时，12000 tick=10分钟）；到点按剩余生命判胜/平。本场有玩家实际参战则锁存免计时。旧世界若保存2400需手动改为12000 |
| `arenaCountdownTicks` | `30` | 竞技场生成后双方冻结的倒计时，期间不受伤/不开火 |
| `enableTacticalTrace` | `true` | 把关键行为事件追加到世界目录 `tacztactical/tactical-trace.log`（UTF-8 key=value，每行含 tick/day/time/event/squad/doctrine/成员等） |

配置未加载时运行时不会崩溃，并按禁用/默认值安全处理。

## 已实现内容

### 规则核心（纯 Java，可独立测试）

- `core.Role` / `WeaponCategory` / `MovementState` / `CombatState` / `OrderType` / `CommandState`：七种角色、五类武器、走/跑（RUN 禁止射击）、战斗状态与意图级命令。
- `core.SquadPlanner`：人数档位、至少一名普通步枪手、特殊位上限、按地形替代不适合的角色。
- `core.WeaponObservation` / `WeaponKnowledge` / `TacticAdvisor`：按观察到的玩家武器类别与时效/置信度给出压制强度、探头风险、建议距离与换位倾向；未知枪型走谨慎中距。
- `core.HitTracker`：按扳机去重、短窗口阈值、按角色/武器分类；阵亡成员清理且保留扳机墓碑防穿透重复计数。
- `core.AccuracyModel`：统一有界角度误差模型；狙击/赏金猎人第一枪返回 `forcedMiss` 安全门。运行时不发射该发实弹，只播放无伤预警效果。
- `core.BeliefField`：粗粒度态势势能/不确定度网格，带时间衰减、障碍传播、己方覆盖与分帧扫描；已修复部分扫描期间延迟观测导致的总势能漂移。本轮增加有界同格跨帧历史队列，连续多源/分片追赶时发布偏差由552/600格降至0/600，并跳过无证据/全覆盖/零通行率格。
- `core.TimeSlicedScheduler`：按全局/小队回调预算分帧、周期/延迟/错峰、标脏合并与取消。
- `core.WithdrawalPolicy`：保留旧整体后撤规则供兼容与旧测试；运行时个人危重退后仍沿用，整队新命令改走 `ForceBalancePolicy`，需同时比较双方有生力量。

### TaCZ 集成（`integration.tacz.TaczGunAdapter`）

- 仅通过官方 API/源码确认的入口驱动真实 TaCZ：`GunItemBuilder` 创建带 gunId 的枪栈、`IGunOperator.draw/reload/shoot/aim/crawl/bolt`、`IGun` 弹匣/枪膛状态。
- 支持 `equip`、`draw`、`snapshot`、`shoot(mob, yaw, pitch)`、`requestReload`、`requestTacticalReload`、`setAiming`、`setProne`、`bolt` 等。
- 保留真实弹匣、枪械射速/后坐/伤害/换弹事件；普通怪物没有实体背包弹药时，用限定数量的 TaCZ dummy reserve 走原生换弹流程，FUEL 只注入 1 单位；未开始换弹时回滚，避免标签残留改变后续供弹模式。
- AI 主手采用独立掉落保护，避免把其虚拟备弹作为无限弹药掉落物复制给玩家。
- 所有 TaCZ 类型只出现在该适配层/事件边界，发布 JAR 不包含 TaCZ。

### 运行时（`runtime`）

- 以原版 `Pillager` 为统一人形载体，清除原版 AI 目标并保留持久化；主手为对应角色默认真实 TaCZ 枪型；队长配钻石头盔装备槽与金色可见名牌、独立自定义控制。**未实现自定义渲染器**，非玩家持枪/护甲/匍匐姿态的实际客户端外观待验证。
- 七种角色：`RIFLEMAN`、`ASSAULTER`（手枪/冲锋枪）、`SHOTGUNNER`、`SNIPER`、`MACHINE_GUNNER`、`CAPTAIN`、独立 `BOUNTY_HUNTER`。
- 角色默认枪型来自官方 TaCZ 默认枪包目录（70 个内置枪型映射到 CLOSE/MID/SNIPER/MACHINE_GUN/UNKNOWN），如 `tacz:m4a1`、`tacz:glock_17`、`tacz:hk_mp5a5`、`tacz:m1014`、`tacz:m700`、`tacz:m249`。
- 感知扫描（视锥/视线/听觉线索，分帧）、目标记忆、游荡/警戒/交战/搜索/等待/后撤状态；普通角色近距发现，狙击手远距仅观察、不单独用远距观察启动全队战斗；受到玩家伤害可由 `TacticalEvents` 启动交战。
- `GunnerBrain` / `FireControl` / `SquadTactics`：角色化走位、探头瞄准前摇、受控点射/压制/换弹、游击手绕侧、霰弹枪前推、狙击手卧姿与无伤警告射击、机枪手区域压制与长换弹窗口、队长命令/阵亡退化、后撤与一次性物资、武器知识驱动的战术调整。
- `Perception` / `SquadManager.playerChanged`：玩家掉线挂起与恢复、下界等待—返回续战—超时完整撤离（无物资）、末地/其他模组维度立即消失、在线高速逃离卸载消失、停服存档恢复。
- 小队整体以 `SavedData` 持久化（`tacztactical_squads`）；成员以 UUID/持久化标记与遭遇绑定，重载时重新 `draw`；实体卸载/重载/幽灵实体防复制/超时清理。

### 通用对手与玩家专有语义门控

- `Encounter` 新增 `TargetKind {PLAYER, SQUAD}`、`faction`、`doctrine/profile`、`arena/rival/withdrawn/confirmedHits` 等字段；旧存档缺省回退到 `PLAYER`、自身 faction、`line_infantry`、非 arena，旧构造器与 API 保持兼容。
- `CombatTarget` 统一解析玩家或敌方小队成员；感知/掩体/精度/武器知识对两种对手通用，AI 对手的主手 TaCZ gunId 同样映射到武器类别。
- 玩家专有行为只在 `playerMode()`（targetKind==PLAYER 且非 arena）执行：掉线挂起/登录恢复、下界等待/末地及模组维度处理、玩家通知/参与者集合、玩家物资结算、玩家条目的追踪卸载；SQUAD 对手走独立搜索超时 `Encounter.expireSearch(now)` 或竞技场 `ArenaRules` 结算，不会读取玩家列表或发送玩家提示。
- 伤害归属同时覆盖 Player↔Squad 与 Squad↔Squad：TaCZ 发射时给弹丸标记 FIRED_SQUAD/FIRED_FACTION/FIRED_BY；`TacticalEvents.incoming` 在 Pre 阶段门控：**竞技场倒计时/非战斗时保持免疫；`fighting()==true` 后允许任何非友军来源伤害**，包括失控跌落、火焰、岩浆、溺水、玩家/TNT/爆炸、第三方生物与弹道，支持玩家用环境与爆炸物等多样战术；仅取消同阵营/同小队误伤。竞技场单位非战斗阶段不对外造成伤害；非 arena 不同阵营小队被攻击可反击并受独立搜索超时约束，玩家↔普通小队语义不变。纯函数 `allowStampedBullet` / `allowDirectDamage` 的真值表由单元/审查测试覆盖。

### 危险识别与主动规避（`core.hazard` + `runtime.HazardSensor`）

- 每名枪手每 3 tick 扫描一次：已点燃的 `PrimedTnt`（爆炸危险半径 12 格）、被点燃的 `MinecartTnt`、脚边 3×3×3 内的 LAVA（威胁半径 3）、FIRE/点燃营火（2）、MAGMA_BLOCK（2）；远处爆炸物也作为逃生路径约束，避免逃向另一个爆炸区。
- 危险优先于角色行为与队长命令：`GunnerBrain` 在 `HazardSensor.avoid` 返回 true 时中止瞄准/卧姿/开火，以 RUN 速度向由 `core.hazard.EscapePlanner` 规划的更安全方向/候选点逃离（沿可走路径/安全地表，不穿越另一个爆炸半径）；离开危险后记录 `HAZARD_CLEAR` 并恢复原本角色/集体命令。短引信来不及逃离时仍会承受真实环境伤害（已实机验证 TNT 扣血/死亡）。
- 纯 Java 策略 `EscapePlanner` 由 9 项单测覆盖方向、候选、多危险约束与边界；运行时阈值/日志由 4 项 `HazardRuntimeTest` 及真实 TNT 日志验证。

### 行为追踪日志（`runtime.TacticalTrace`）

- 默认开启，世界目录 `tacztactical/tactical-trace.log`；每行空格分隔 `key=value`，包含 `tick/day/time/event`、小队六位代号/doctrine/arena/state、成员代号/slot/role 与事件字段；不记录玩家身份/聊天/背包。
- 事件包括：`ARENA_START/ARENA_COUNTDOWN_START/ARENA_FIGHT/ARENA_RESULT/ARENA_STOP`；`ORDER`（order/earlier/delivery/expires/reason/alive/losses）、`COMMAND_CLEAR`、`COMMAND_INTERRUPTED`、`CAPTAIN_DOWN`、`RETREAT_REAR/RETREAT_TEAM`、`WITHDRAW*`、`SEARCH_START/PATROL`、`TARGET/SIGHT`、`AIM_WAIT/AIM_READY`、`FIRE/WARNING_SHOT/SHOT_FAILED`、`RELOAD_START/RELOAD_DONE/BOLT`、`MOVE_MODE/RELOCATE`、`HAZARD_DETECT/HAZARD_AVOID/HAZARD_CLEAR`、`DAMAGE`（cause/via/attacker/sourceSquad/amount/health）、`DEATH` 等，实际出现与否取决于战局。

### 战术流派（`core.doctrine`）

| 流派 id | 权重 | 进攻/谨慎 | 压制/侦察 | 偏好距离 | 特殊位偏好 | 编制倾向 |
|---|---:|---|---|---|---|---|
| `line_infantry` | 4.0 | .45 / .55 | .60 / .35 | 22 | CAPTAIN | 均衡步枪手、游击/霰弹护卫与队长 |
| `assault` | 2.0 | .90 / .25 | .35 / .40 | 10 | CAPTAIN | 更多 ASSAULTER/SHOTGUNNER，高前压/绕侧 |
| `fire_support` | 2.0 | .35 / .70 | .95 / .25 | 26 | MACHINE_GUNNER | 机枪手 + 步枪手稳固火力 |
| `overwatch` | 1.5 | .25 / .85 | .55 / .85 | 36 | SNIPER | 远距狙击/谨慎侦察屏 |

- `DoctrinePlanner` 复用 SquadPlanner 的人数档位/特殊位/地形约束并做流派化加权编制；自然生成用带真实 Terrain 的五参重载，竞技场/命令用四参重载；显式特殊位参数可替换偏好但不会突破每队一个特殊位。
- `DoctrineSelection.choose` 支持启用集合 + 权重比例抽样，0/负/非有限权重禁用，全部无效返回 empty；`TacticalConfig.naturalWeights()` 提供的四个权重直接控制自然生成比例与内容开关。
- 流派参数已接入 `SquadTactics` 选令、`GunnerBrain` 间距/掩体/前压、`FireControl` 预瞄与点射节奏；与玩家武器 TacticAdvisor 合用时保留“已识别近战威胁必须保持距离”等安全约束。

### 竞技场与结构化战果（`runtime.ArenaDirector`）

- `/tacztactical arena start ...` 生成红蓝两支 `arena=true`、互相 `rival`、`targetKind=SQUAD` 的队伍，各自持有不同 faction；默认沿 X 或 Z 轴在命令中心 ±18/16/20 格搜寻成对安全对射位（横向 ±12），需要约 45×30 的已加载、entity-ticking、无阻挡地表；倒计时内双方冻结且伤害门控关闭，倒计时后互相锁定进入 ENGAGED，使用真实 TaCZ 开火/换弹/伤害。若场地不足会回滚且不残留实体。
- 比赛不占普通 `maxActiveGunners` 预算；成员不写普通 SavedData、不发玩家通知/物资、不掉落物品/经验，弹丸在结束时清理；活动只保留于当前服务器进程（不跨重启恢复）。
- 每 tick 汇总双方存活与总生命，调用 `core.arena.ArenaRules`：一方全灭/撤退则另一方胜，双方同时失去或生命相等则平；纯怪物局达到 `arenaMaxMatchTicks`（默认12000）按剩余生命总量高者胜、`<=1e-6` 差判平。玩家造成/承受正的战斗伤害时，本场锁存免计时；玩家离开不恢复时钟，下一场重新开始。结算写结构化日志并由 `/arena result` 返回；有玩家参战时追加 `playerInvolved=true maxTicks=none`，例如：

```text
ARENA_RESULT redDoctrine=line_infantry blueDoctrine=assault winner=BLUE_WIN ticks=156 redAlive=0 blueAlive=2 redHealth=0.00 blueHealth=6.00 redShots=59 blueShots=22 redHits=16 blueHits=12 redReloads=0 blueReloads=0 redWithdrawn=false blueWithdrawn=false redId=9ff70f blueId=e0e9dd
```

### 自然生成（`runtime.NaturalEncounterDirector`）

- `ServerTickEvent` → `SquadManager.tick` 每 tick 仅做廉价间隔检查；间隔到后全世界只抽一次 `naturalSpawnChance`，无符合条件玩家、和平难度、普通枪手满 `maxActiveGunners`、已有 arena 或玩家周围 64 格内已有遭遇时不生成。
- 选择一名非旁观有效主世界玩家，按 48 格内玩家数决定 1—4 人档位，选其背后半平面约 30 格、距任意玩家至少 24 格（普通索敌约 16 格）的安全地表；先确认完整站位与真实射界，再由 `TerrainDoctrine` 按局部 `CLOSE/BROKEN/OPEN` 配置权重倍率（未知回原权重）抽样，调用五参 `DoctrinePlanner.plan`，经统一 `SquadDeployment.deploy` 生成初始 PATROL 的持久化小队。显式禁用权重 0 仍不会被抽中；抽签失败或站位失败无半成品。自然生成小队按普通遭遇持久化与结算。

## 尚未完成或未验证（重要）

- **自然生成已接线、地形倍率已测试，但仍未做真实自然刷怪观察**：`NaturalEncounterDirector` 的时钟/概率/禁用/配置边界由代码与单元/审查测试覆盖，`TerrainDoctrine` 的12项测试是纯分类/抽样概率，不等于实机刷新率。本轮旁观 `Dev` 不满足有效玩家条件，仍缺非旁观真人长期观察各群系实际比例、刷新频率、与建筑/普通怪物抑制的相互作用。分类按局部遮挡射线而非群系/结构主题，未知时不把缺失当遮挡；普通敌对怪物生成抑制仍未实现。`PLAN.md` 的完整遭遇导演/抑制部分仍待补齐。
- **AI 互打与真实客户端旁观已验证，但真人亲自参战未验证**：真实专用服务器与真实 NeoForge 客户端完成多场 5v5 AI-vs-AI，以真实 TaCZ 弹丸/伤害/换弹产生命中、扣血、击倒、整队撤离与结构化战果。玩家亲自参战的手感、狙击第一枪预警观感、玩家被压制/受伤/通知/后撤物资、掉线/维度切换与 pvp 外的真人平衡仍属未验收。
- **客户端动作层只验证到加载/接线**：已有原创 `GunnerAnimation` 与 `GunnerPillagerRenderer`、S2C 同步、TaCZ 逐发后坐；真实客户端启动、进入世界、多人/旁观同步未见崩溃。但密林截图距离远、树叶遮挡，不能证明每次站/卧探头、后坐回弹、换弹过渡的骨骼外观正确，也未测其他渲染模组兼容；没有宣称 YSM 可直接用于本模组。
- **密林策略已适配但样本仍小**：`CLOSE` 密林改用 CAPTAIN + 近距多数编制与压制↔机动交替后，两场分别 381/556 tick 分胜负，较旧版 2400 tick 上限拉锯显著改善；但只有两场 CLOSE、一场 OPEN、一场 7v7，不能据此断言平衡胜率。5 人 CLOSE 仍会移除无可靠射界 MG 以容纳第 3 名 CQB；6/7 人则保留 MG。BROKEN 均衡地形、更大规模/多队、夜景/洞穴/雨天、玩家带队与真人参战仍未实机验证。`PEEK_FIRE` 次数不再是目标；密林该计数为0但近距枪真实大量命中，胜因来自编制、距离、压制与机动授权。详见 [docs/LIVE_JUNGLE_STRATEGY.md](docs/LIVE_JUNGLE_STRATEGY.md)。
- **大组重量规则是启发式且枪型覆盖有限**：6/7 人保留 MG、5 人按旧制；默认 `MACHINE_GUNNER` 仍固定 M249，尚未给 RPK/其他轻机枪独立装备池或角色。TaCZ 自身已按实际重量降低移速并按 `aim_time`/附件控制开镜；本模组只额外追加 0–5 tick 的稳定等待和重 MG 冲刺限制，没有修改 TaCZ 弹道/后坐/伤害，也不重算玩家开镜。10场 7v7 样本中 MG 在6场开火但 OPEN 两场与两场 CLOSE 镜像为0，发挥不稳定；仍需固定种子、不同枪包附件与真人手感验证，不应把“保留”理解成每场最多火力。
- **新撤离规则仍需更多样本与标定**：旧十场6/10由撤离决定的问题已针对性改掉；新十场仅1次真正撤队且下令时2人满血对5人（2.50倍），5次达阈值但无安全路线改为固守。`all_disabled` 仍只有纯规则用例，无实机合格样本；敌方是可见人数/真实战果估算，不读隐藏血量，2.0与30%也不是经真人平衡确定的最终值。不能把10场结果当作统计胜率。详见 [docs/FORCE_AND_OPTIMIZATION_LIVE.md](docs/FORCE_AND_OPTIMIZATION_LIVE.md)。
- **竞技场时限已改10分钟，残局只部分缓解**：上轮OPEN第10场2400 tick的3v4低伤亡循环是起点；延长至12000并增加失联再接触与独立突击手无命中240 tick回退后，同配对最终场1414 tick全灭、密林对照650 tick全灭且均0次STUCK。但1414 tick场仍有249次PEEK_CANCEL、167次COVER_COMPROMISED、34次TERRAIN_BLOCKED，掩体暴露重分配和原版路径拒绝仍偏高；两个最终默认样本都早于十分钟结束，默认12000 tick真正由计时判胜未实等，只用临时200 tick对照验证了运行时截止。玩家免计时实机验证了玩家打中怪物方向（服务器damage事件），反向场内核弹丸伤玩家、玩家TNT与TaCZ实际手感仍无单独真人样本。旧已保存配置保留原值，需手动将 `arenaMaxMatchTicks` 改为12000。详见 [docs/ARENA_DURATION_AND_RECOVERY.md](docs/ARENA_DURATION_AND_RECOVERY.md)。
- **水/危险/导航仍有余量**：新十场仅1次 `TERRAIN_STUCK`（密林MG，随后恢复），第10场实际 `TERRAIN_WADE=1`，浸水/陡岸/实体拥堵仍缺宽泛样本。寻路降耗只代表纯路由函数基准（森林回放为微秒级），不替代整局TPS、内存或原版寻路成本实测。
- **隐蔽/软掩体仍不完整**：`BeliefField` 已叠加真实地形权重、对水降权并对危险/陡边阻断，运行时侦察方向会用；草丛/树叶对玩家识别/瞄准的隐蔽惩罚仍只按现有轻量实现，未完整做成可玩隐蔽系统。专用 HUD/全图动态势场仍未做。
- **数值为起调值**：默认 2/3/4/5 名、精度误差、探测距离、射速/换弹节奏、后撤阈值、物资内容均需真人试玩调校。
- **性能只完成小规模实机验证**：完成了多场 5v5（10 名活跃枪手）短时 arena、命令部署与存档恢复，尚无 2×7、多场并发、多玩家、长时挂机或客户端 FPS 压测；自然生成满预算后的调度压力需进一步压测。
- **自迭代只提供基础接口**：`ARENA_RESULT` 结构化日志可供外部脚本读取做批量参数搜索，但尚无内置批量系列赛/自动改参/进化循环；AI 对 AI 的结果也不能替代真人“好玩/公平/可读”的判断。
- **TaCZ 兼容范围固定为 1.2.0-hotfix2**；其他枪包/其他模组维度/改装件/脚本枪械未做广泛兼容验证。
- `PLAN.md` 是完整产品计划；本仓库目前是其中核心垂直切片的 alpha 实现，不应视为 79 项全部完成。

## 包结构

| 包 | 职责 |
|---|---|
| `com.example.tacztactical.core` | 纯 Java 确定性战术规则与模型，无 Minecraft 依赖 |
| `com.example.tacztactical.core.doctrine` / `core.arena` | 四战术流派、权重选择/编制规划；竞技场胜负快照判定（纯 Java） |
| `com.example.tacztactical.core.terrain` / `core.cover` | 纯 Java 地形分层、避水代价 A*、阵地评分、定向硬掩体 DDA、容量匹配与探头阶段机 |
| `com.example.tacztactical.core.strategy` | 纯 Java OPEN/BROKEN/CLOSE 环境评估、环境射程/角色偏好、地形改编编制、队长压制/机动/搜扫战略顾问 |
| `com.example.tacztactical.integration.animation` / `client.animation` / `network` | 自有持枪动作时间线、可选 S2C 快照和客户端渲染桥（非第三方模组依赖） |
| `com.example.tacztactical.integration.tacz` | 官方 TaCZ 唯一耦合适配层 |
| `com.example.tacztactical.config` | NeoForge SERVER 配置 |
| `com.example.tacztactical.runtime.catalog` | 官方默认枪型目录与角色默认枪型（纯 Java） |
| `com.example.tacztactical.runtime` | 事件接线、命令、SavedData、感知、火力控制与单兵/小队战术运行 |

## 验证与许可

- 测试与实机证据：[docs/VERIFICATION.md](docs/VERIFICATION.md)。
- 本模组沿用模板的 `All Rights Reserved` 许可占位；正式发布前由作者确定许可证。TaCZ 仅作为外部硬依赖引用，其自身许可（GPL3 / CC BY-NC-ND 4.0）适用于上游项目，本仓库不包含或重新分发其二进制/资源。

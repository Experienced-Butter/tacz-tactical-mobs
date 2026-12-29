# TaCZ Tactical Squads

Minecraft **1.21.1 / NeoForge** 的战术持枪怪物小队模组，基于官方 **TaCZ（Timeless & Classics Guns: Zero）1.21.1 NeoForge 1.2.0-hotfix2**。本仓库目前是首版可构建、可运行的 **0.1.0-alpha.1** 工程：实现了战术规则核心、TaCZ 适配层、服务端小队运行时、命令与测试，不等于 `PLAN.md` 中全部 79 项任务都已完成。

完整策划见 [DESIGN.md](DESIGN.md)，实施清单见 [PLAN.md](PLAN.md)，本轮验收证据见 [docs/VERIFICATION.md](docs/VERIFICATION.md)，独立审查记录见 `docs/REVIEW.md`（审查进行时生成）。

## 当前状态

| 项目 | 结果 |
|---|---|
| 构建 | `gradlew.bat build --offline` 成功，产物 `build/libs/tacztactical-0.1.0-alpha.1.jar` |
| 自动化测试 | 13 个测试类，66 项 JUnit 5 测试全部通过（0 失败/错误/跳过） |
| 专用服务器实机加载 | 成功，日志列出 `tacztactical` 与 `tacz`，`Done (...)` 正常，无模组运行时错误 |
| RCON 实机命令 | `squad spawn` / `bounty spawn` / `debug state` / `clear` / `list` 均验证成功；七种角色均能装备真实 TaCZ 枪型并显示真实弹匣弹量 |
| 存档恢复 | 生成 5 人小队 → 正常停服 → 重启 → 遭遇、成员、角色、枪械与弹量全部恢复 |
| 真人客户端交火/画面 | **未验证**；本轮无真人玩家连接，未完成实弹射击、命中、换弹、第一枪预警、后撤掉落与客户端持枪渲染的实机确认 |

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
| `/tacztactical bounty spawn` | 生成独立独狼赏金猎人（狙击手） |
| `/tacztactical squad list` | 列出遭遇、状态、人数、阵地与命令 |
| `/tacztactical debug state` | 列出每名成员的角色、移动状态、真实枪型/弹量/换弹与开火统计 |
| `/tacztactical squad clear` | 静默撤销全部遭遇并移除成员（不留物资） |

默认规模/编制为：1 人档默认 2 名（1—2），2 人档 3 名（3—4），3 人档 4 名（4—5），4+ 人档 5 名（5—7）；每队至少保留一名普通步枪手，特殊位（队长/狙击手/机枪手）最多一个。`spawn` 命令允许显式请求特殊位，便于管理/测试。

## 服务端配置

`TacticalConfig` 注册为 SERVER 配置（世界存档中的 `serverconfig/tacztactical-server.toml`）：

| 键 | 默认 | 说明 |
|---|---:|---|
| `enableTacticalAI` | `true` | 是否运行战术 AI/允许生成 |
| `maxActiveGunners` | `8` | 同时活跃的持枪怪物上限（1—64） |
| `netherWaitTicks` | `200` | 目标进入下界后等待返回的 tick 数（20 tick = 1 秒，范围 1—72000）；超时完整撤离且不留物资 |
| `enableNotifications` | `true` | 是否向参战玩家发送队长阵亡等通知 |

配置未加载时运行时不会崩溃，并按禁用/默认值安全处理。

## 已实现内容

### 规则核心（纯 Java，可独立测试）

- `core.Role` / `WeaponCategory` / `MovementState` / `CombatState` / `OrderType` / `CommandState`：七种角色、五类武器、走/跑（RUN 禁止射击）、战斗状态与意图级命令。
- `core.SquadPlanner`：人数档位、至少一名普通步枪手、特殊位上限、按地形替代不适合的角色。
- `core.WeaponObservation` / `WeaponKnowledge` / `TacticAdvisor`：按观察到的玩家武器类别与时效/置信度给出压制强度、探头风险、建议距离与换位倾向；未知枪型走谨慎中距。
- `core.HitTracker`：按扳机去重、短窗口阈值、按角色/武器分类；阵亡成员清理且保留扳机墓碑防穿透重复计数。
- `core.AccuracyModel`：统一有界角度误差模型；狙击/赏金猎人第一枪返回 `forcedMiss` 安全门。运行时不发射该发实弹，只播放无伤预警效果。
- `core.BeliefField`：粗粒度态势势能/不确定度网格，带时间衰减、障碍传播、己方覆盖与分帧扫描；已修复部分扫描期间延迟观测导致的总势能漂移。
- `core.TimeSlicedScheduler`：按全局/小队回调预算分帧、周期/延迟/错峰、标脏合并与取消。
- `core.WithdrawalPolicy`：重伤个体退至后沿、整体后撤阈值、无路线固守、交替走跑、仅主动战术脱离且一次性结算物资。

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

## 尚未完成或未验证（重要）

- **没有自然世界生成接入**：当前小队与赏金猎人仅通过管理员命令部署，还未实现按生物群系/结构的自动刷新、玩家数量动态遭遇导演的自然触发、或普通敌对怪物生成抑制事件。`PLAN.md` 中的自然生成/抑制部分仍待实现。
- **真人实战未验证**：本机无法无人值守连接真实客户端，故实时发现、探头瞄准、开火命中/伤害、枪声/预警表现、换弹长窗口、压制玩家、玩家武器识别、队长阵亡通知、后撤留物资、掉线/维度切换等只经过单元测试与代码审查，不等于真人实机平衡验收。
- **客户端表现未验证**：无自定义模型/动画/渲染层；TaCZ 枪械在掠夺者手中的显示、换弹/匍匐姿势、钻石头盔显示、枪口火光位置、第一人称观感、音效、F3/HUD 均未验收；队长识别目前依赖可见名牌/装备槽而非专门美术。
- **无专用 UI/粒子/高级掩体动画**：草丛/树叶隐蔽仅规划、形状退化未完整实现为可玩系统；`BeliefField` 已实现并测试但运行时只做轻量势能/覆盖决策，未接成全图动态势场。
- **数值为起调值**：默认 2/3/4/5 名、精度误差、探测距离、射速/换弹节奏、后撤阈值、物资内容均需真人试玩调校。
- **性能只完成单体与命令级验证**：尚无多队同时交火、多名玩家、长时挂机或客户端 FPS 压测；上限默认 8，超过时运行时降级/限流行为需进一步压测。
- **TaCZ 兼容范围固定为 1.2.0-hotfix2**；其他枪包/其他模组维度/改装件/脚本枪械未做广泛兼容验证。
- `PLAN.md` 是完整产品计划；本仓库目前是其中核心垂直切片的 alpha 实现，不应视为 79 项全部完成。

## 包结构

| 包 | 职责 |
|---|---|
| `com.example.tacztactical.core` | 纯 Java 确定性战术规则与模型，无 Minecraft 依赖 |
| `com.example.tacztactical.integration.tacz` | 官方 TaCZ 唯一耦合适配层 |
| `com.example.tacztactical.config` | NeoForge SERVER 配置 |
| `com.example.tacztactical.runtime.catalog` | 官方默认枪型目录与角色默认枪型（纯 Java） |
| `com.example.tacztactical.runtime` | 事件接线、命令、SavedData、感知、火力控制与单兵/小队战术运行 |

## 验证与许可

- 测试与实机证据：[docs/VERIFICATION.md](docs/VERIFICATION.md)。
- 本模组沿用模板的 `All Rights Reserved` 许可占位；正式发布前由作者确定许可证。TaCZ 仅作为外部硬依赖引用，其自身许可（GPL3 / CC BY-NC-ND 4.0）适用于上游项目，本仓库不包含或重新分发其二进制/资源。

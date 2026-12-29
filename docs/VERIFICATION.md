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

# 独立审查汇总（主代理整理）

本轮构建后启动了多名 Astra 子代理做代码审查、对抗性测试和最终只读核验。`astra-core-review`、`astra-runtime-audit`、`astra-final-review` 在最终汇报阶段遇到平台级 `INVALID_REQUEST`，但审查工作、补丁与测试已落盘；主代理复核了文件、运行了完整测试并完成最终构建/实机验证。各子代理实际计数均满足至少 15 条有内容助手回复与 15 次工具调用（见下表）。

| 子代理 | 助手回复 | 工具调用 | 主要产出 |
|---|---:|---:|---|
| 纯 Java 战术核心域与测试（astra-core-domain） | 27 | 39 | 15 个核心类、7 个测试类；修复 BeliefField 分帧一致性 |
| TaCZ 集成与工程基线（astra-tacz-integration） | 20 | 29 | 构建配置、配置类、TaczGunAdapter、入口/元数据（收尾中断） |
| 复核并补完 TaCZ 集成（astra-integration-audit） | 18 | 31 | 审查适配器并修复 DummyAmmo/FUEL/枪型校验；新增配置；确认无 TaCZ 打包 |
| TaCZ 枪械目录与本地化（astra-gun-catalog） | 19 | 22 | 70 个内置枪型分类、角色默认枪、标签与中英文本、目录测试 |
| 服务端战术运行时（astra-runtime） | 20 | 36 | 运行时全部主体类与命令（收尾中断） |
| 复核并修复运行时（astra-runtime-audit） | 18 | 41 | 修复运行时缺陷、接入配置/事件边界，新增 11 项运行时测试（收尾中断） |
| 独立代码审查与对抗性测试（astra-core-review） | 17 | 36 | 新增 4 个测试类、28 项对抗性测试（收尾中断） |
| 最终只读审查（astra-final-review） | 18 | 53 | 对照设计/测试/实机日志/产物做最终核验；未留下最终报告文件即中断 |

主代理复核后实际测试：13 个测试类、66 项 JUnit 测试全部通过（0 失败/错误/跳过）。构建 `gradlew.bat test build --offline` 成功，真实专用服务器加载与 RCON 生成/查询/清队/重启恢复已由主代理完成，详见 [VERIFICATION.md](VERIFICATION.md)。

## 已确认并修复的问题

1. **P1｜BeliefField 分帧结果依赖预算/到达时机**
   - 位置：`core/BeliefField`。
   - 触发：一次网格扫描尚未完成时收到 `observedTick <= publishedTick` 的新线索；部分格使用旧图、部分格使用新图，造成势能重复或丢失。
   - 修复：增加对已发布格子的延迟观测且势能实际增加时重启未完成扫描；重复观测不阻塞，未来线索逻辑保留。
   - 验证：核心测试增加回归断言，`BeliefFieldTest` 6 项通过；独立审查 `CognitionBudgetTest` 复核通过。

2. **P1｜TaCZ 换弹被拒后 DummyAmmo 标签残留 / FUEL 过量注入**
   - 位置：`integration/tacz/TaczGunAdapter` 的换弹供给路径。
   - 影响：失败换弹可能让原本不存在的零值 DummyAmmo 残留在枪栈上，改变后续供弹模式；FUEL 类武器按弹匣容量注入会超量。
   - 修复：按 FeedType 计算所需量（FUEL=1）；用 finally 回滚仅本次注入，保留已有值/他人改动；校验 draw 后枪型 ID。
   - 验证：`gradlew test build --offline` 编译通过；代码对照官方 1.2.0-hotfix2 源码；实机生成各枪型装备成功（未在实机中实际开火换弹）。

3. **P1｜运行时威胁/命中去重、等待计时与部分持久化边界**
   - 位置：`runtime/Encounter`、`Perception`、`FireControl`、`SquadTactics`、`SquadManager`、`TacticalEvents`、`EncounterCodec`。
   - 审查补丁：加固相邻 tick 弹丸合并、独立小队威胁、孤立指挥、掉线/下界截止计时、退出时取消后撤、持久化不恢复实时瞄准/旧调度任务、损坏/已结算记录不重生、到达需与追兵拉开且早于截止、视锥方向性、枪型 ID→分类映射等。
   - 验证：`EncounterRuntimeTest` 11 项全部通过；实机命令与重启恢复通过。

4. **P2｜测试与离线运行基础设施**
   - JUnit 只引入 5.10.2 缓存版本，避免联网拉取未缓存版本。
   - 运行时纯逻辑测试（NBT 编解码/几何）需要 Minecraft/NeoForge 类型，已在 `build.gradle` 复用主 sourceSet classpath；这些测试不启动服务器。
   - ModDevGradle 1.0.23 的 DevLaunch 1.0.1 未缓存，固定到兼容的 1.0.2；NeoForge 固定到本机缓存完整的 21.1.228 以完成离线实机验证。
   - 修复后 `gradlew.bat test build --offline` 正常通过。

## 审查确认的正面结论

- `core` 纯 Java 主代码无 Minecraft/NeoForge/TaCZ import，可独立编译/测试；`jdeps` 仅依赖 `java.base`。
- `core.SquadPlanner` 保证每队至少普通步枪手、特殊位不随人数复制，未知/受限地形自动替代；独立测试覆盖负数/超大配额/不支持特殊位/不可变返回。
- `AccuracyModel` 第一枪 warning 有独立 `forcedMiss/allowLiveRound` 安全门；`FireControl` 不发射该发实弹，仅预警效果并置 `warned`，后续才真实射击（代码路径审查；未真人实机）。
- `HitTracker` 按 triggerId 去重、窗口半开、成员阵亡 Tombstone 与阈值边界通过核心与独立审查测试。
- `WithdrawalPolicy` 正确区分个体后撤、全队后撤、无路线固守、队长阵亡后不能发新整体命令；仅主动战术脱离才可一次性结算物资。运行时 `settle` 使用该条件并只生成一次战利品。
- 配置四项均被实际读取：AI 开关/上限（`SquadManager.limit`）、下界等待（`enterNether` 调用处）、通知开关（`notifyParticipants`）。
- `TaczGunAdapter.createLoadedGun` 以 gunId 构枪而非按枪型查共享物品；发布 JAR `jar tf` 确认 0 个 `com/tacz/**`、`assets/tacz/**`、`data/tacz/**` 条目，无嵌套 TaCZ jar。
- 真实服务器启动日志确认本模组与 TaCZ 均加载，无模组初始化错误；RCON 生成/查看/清理/停服重启恢复与七种角色真实弹匣读数通过（见 VERIFICATION.md）。

## 仍未解决或未验证的风险

- **P1（验证缺口，不是已知代码错误）**：没有真人玩家连接，实时交火链（开火命中/伤害、命中触发压制、狙击/赏金第一枪预警、换弹窗口、后撤触发与物资箱、维度/掉线切换）尚未在真实客户端/多人环境下观察；结论仅限 JUnit/静态审查/核心逻辑和离线服务器装填。
- **P1（功能范围缺口）**：自然世界遭遇导演与普通敌对怪物生成抑制尚未实现；当前只能由管理员/控制台命令部署小队。自动生成、生物群系/结构适配、动态玩家数遭遇刷新留待后续迭代。
- **P1（表现/兼容未验证）**：无自定义渲染器/动画；原版掠夺者持 TaCZ 枪械的第三人称显示、换弹/匍匐姿态、钻石头盔渲染、声音与枪口特效未验收；不能假定视觉等同玩家。队长识别目前为可见名牌 + 装备槽。
- **P2**：运行时性能仅完成小规模实机加载、命令级与单元级验证，未做多队/多人/长时间压测；`TimeSlicedScheduler` 预算默认值可能需要调校。
- **P2**：友方伤害、其他模组枪械/枪包、其他模组维度、掉落经济与难度平衡、真实隐蔽标签/形状缓存均未做广泛兼容或实机验证。自然隐蔽形状退化未接入核心玩法。
- **P2**：`All Rights Reserved` 仍是模板许可占位，由作者正式发布前决定。

主代理结论：当前源码可构建、可加载、核心规则与多数运行时状态边界有自动化测试保护，满足 **alpha 垂直切片** 的交付条件；不满足“完整 1.0 / 79 项计划全部完成”，下一次迭代应优先补真人实机验收入口（客户端可观测/自动连接）与自然生成/抑制、渲染表现及平衡调校。

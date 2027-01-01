# 战术小队附近的普通怪物自然生成削减

需求：小队存活成员附近减少普通敌怪的自然生成。不清除已生成的实体，不调整小队巡逻的生成频率。

## 服务器配置

在现有 TacticalConfig 配置中设置以下同级字段；停服修改后重启即可做对照测试。

| 键 | 默认值 | 说明 |
| --- | --- | --- |
| `enableMonsterSpawnSuppression` | `true` | 设为 `false` 关闭；与 `enableNaturalSpawning`（生成巡逻队）独立 |
| `monsterSpawnSuppressionRadius` | `48` | 1–128 格，以各有效成员实时位置为球心，包含边界 |
| `monsterSpawnSuppressionChance` | `1.0` | 0.0–1.0；默认 `1.0` 拒绝全部符合条件的附近自然生成尝试，即用户要求的附近0%生成。设 `0.0` 也可关闭，低于 `1.0` 为部分削减 |

默认100% 指对每次符合条件的位置检查全部拒绝，不清除已存在或从范围外走入的怪物，也不影响其他区域的自然生成。调整配置后需重启服务器。低版本配置文件中若仍保存旧的 `0.75`，以实际配置文件为准；新生成的默认配置为 `1.0`。原版在范围外/其他区域生成的怪物仍可能进入范围，不能把“范围外走入”误当成附近自然生成。

## 接入与作用范围

已核对 Minecraft 1.21.1 / NeoForge 21.1.228 缓存中的 `NaturalSpawner.java.patch`：常规自然生成在放入世界之前调用 `EventHooks.checkSpawnPosition(mob, level, MobSpawnType.NATURAL)`；区块生成传入的是 `CHUNK_GENERATION`。`EventHooks` 发布 `MobSpawnEvent.PositionCheck`，`DEFAULT` 继续原版规则与碰撞检查，非默认值仅 `SUCCEED` 返回真。因此使用 `setResult(FAIL)` 拒绝当前尝试，不取消实体加入事件也不删除实体。

`TacticalEvents.suppressNaturalMonsters` 在现有游戏事件订阅类中以 LOWEST 处理，仅接受 ServerLevel、结果仍为 DEFAULT、原因为 NATURAL 且无刷怪笼的检查；其他订阅者已有的明确结果不覆盖。普通敌怪限 `minecraft` 命名空间、`Enemy` 且分类 `MONSTER`。排除有战术队伍标记的掠夺者；小队部署本身直接创建实体。玩家、动物、村民、其他命名空间实体、命令、刷怪笼和区块生成均不在削减范围内。绕过此事件的自定义生成不受影响。

按 `SquadManager.squads` 和 `Encounter.members` 名册遍历，`SquadManager.loaded` 在生成维度按 UUID 获取存活、队标匹配且处于实体 tick 区的掠夺者，并排除旁观者。不使用存档锚点、不加载区块。包括符合条件的竞技场队员。`MonsterSpawnSuppression` 在任意成员进入半径时结束距离检查，随后每次生成至多抽签一次；玩家或小队数量不会叠加概率。

## 单元与主线验证

隔离工作树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL in 34s，7 个任务全部执行。JUnit XML 汇总 127 套件、778 测试，失败 0、错误 0、跳过 0。新增 6 个纯策略测试，覆盖关闭、非自然/非敌对/战术目标、边界内外、空成员、概率端点及多队重叠不重抽。未更改旧测试。存在弃用警告。

未启动客户端或专服，未在游戏中实测事件或刷怪率。建议主线在可见服务器用正常难度、允许自然生成、固定夜间、相同非旁观玩家站位，布置隔离暗平台（离玩家 24 格以上、在模拟距离内），让已登记队员在平台附近保持存活且处于实体 tick 区。分别用概率 0、1 和默认值观察多轮新增僵尸等，另设远离所有队员的暗平台对照；排除其他区域走入的怪物。再检查 `/summon minecraft:zombie`、刷怪笼与巡逻队部署仍能工作，撤走全部队员或切换至无小队维度后自然生成恢复。不要用 `/summon` 代替自然生成来判断削减率。

主线随后把源码默认拒绝率从 `0.75` 改为 `1.0`，并独立重跑完整回归、由可见客户端参与真实专服对照；实际验证结果和边界另见主线交付记录。

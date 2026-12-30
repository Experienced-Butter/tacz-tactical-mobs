# Baritone 寻路研究与持枪小队导航

## 资料与边界

查阅 [cabaletta/baritone 的 1.20.1 分支快照](https://github.com/cabaletta/baritone/tree/efed17c8804252f14bc5ba5b647d91863c5c7e7d)，提交 `efed17c8804252f14bc5ba5b647d91863c5c7e7d`。浅克隆连接被重置，改用 GitHub 官方 codeload ZIP，版本取自 ZIP 注释。研究副本仅在被 Git 忽略的 `run/research/baritone` 下，不属于本模组源码、依赖或分发物。

仓库 [LICENSE](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/LICENSE) 为 GNU LGPL v3；[寻路文件头第 4–7 行](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/AStarPathFinder.java#L4-L7) 明示第 3 版或更高版本（LGPL-3.0-or-later）。这里只借鉴机制，独立实现服务端 NPC 适配，不复制或链接上游类，不接管客户端按键，不改其它模组，不挖掘、搭桥或传送。

## 源码证据与取舍

下列行号以该提交为准。该版本的 open set 为 `IOpenSet` / `BinaryHeapOpenSet`，管理职责在 `PathingBehavior` 和 `PathingControlManager`，并非名为 `AStarOpenSet`、`PathManager` 的类。

| 上游位置 | 观察 | 本项目取舍 |
| --- | --- | --- |
| [BinaryHeapOpenSet 60–121](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/openset/BinaryHeapOpenSet.java#L60-L121)、[AStarPathFinder 81–105](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/AStarPathFinder.java#L81-L105) | 堆节点记录索引以更新优先级；取最低代价节点后判断目标，搜索检查取消、时间和未加载区块。 | 复用有限地图的 `TerrainRouter`，不再维护第二套堆或读取未加载世界。执行层限定短段与重试次数，而非在 tick 中重复搜索。 |
| [Goal 38–55](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/api/java/baritone/api/pathing/goals/Goal.java#L38-L55)、[GoalBlock 58–67](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/api/java/baritone/api/pathing/goals/GoalBlock.java#L58-L67) | 满足条件和启发估计是两个接口；方块目标按坐标精确判断。 | 区分战术目标、地表落点、实际可达终点和当前路点。原版 `isDone()` 不是到达；用实际所处列与高差推进。 |
| [AStarPathFinder 161–196](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/AStarPathFinder.java#L161-L196)、[AbstractNodeCostSearch 190–217](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/AbstractNodeCostSearch.java#L190-L217) | 松弛时用多种权重保留部分路径候选；只返回离开起点足够远的候选。 | `findPartial` 完整优先，耗尽时取严格靠近目标的可达格；没有改善则停。跟随器每次规划只调用一次该 API，不先调用 `find`。湿端点由核心按需先尝试只在端点涉水、再放开湿路。 |
| [AbstractNodeCostSearch 114–126](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/calc/AbstractNodeCostSearch.java#L114-L126)、[CutoffPath 39–48](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/path/CutoffPath.java#L39-L48)、[PathingBehavior 215–232](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/behavior/PathingBehavior.java#L215-L232) | 已加载区和静态截断保留原目标；未达目标且本段剩余时间短时预规划下一段。 | 缓存不可变路线，用两个下标切段，逐段交给原版。地形已在竞技场采样，不需要异步线程或并行拼接路径。 |
| [Favoring 31–53](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/utils/pathing/Favoring.java#L31-L53)、[PathingControlManager 138–175](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/utils/PathingControlManager.java#L138-L175) | 对旧路径、局部避让区域设置乘数；更新目标时重新验证既有终点。 | 同目标优先续用有效路线，换目标方块立即失效。避免对旧路径打折干扰干路优先和水格代价 7。 |
| [PathExecutor 101–143](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/path/PathExecutor.java#L101-L143)、[207–250](https://github.com/cabaletta/baritone/blob/efed17c8804252f14bc5ba5b647d91863c5c7e7d/src/main/java/baritone/pathing/path/PathExecutor.java#L207-L250) | 检查真实位置，重新对齐、偏航取消、代价失效、回头暂停、动作超时。 | 在已下发的窗口里只计前进；被推回不刷新计时。重新检查原版剩余节点和下一格实时风险。有限恢复，不递归执行下一动作。 |

## 服务端执行契约

1. 只有 `Encounter.arena` 且当前位置、原目标都被当前快照覆盖才接管。外部继续使用原版的 14 格限距、地表、加载与热源检查。覆盖内直接解析原始战术向量，避免在河中截断。局部 X/Z 加回地图原点；Y 是绝对高度，水格只作为途中节点，导航点取水面下第一格。
2. `Member` 的 transient 跟随器只在服务器线程保存地图快照、不可变路线、数值与目标；不保留实体、世界或原版可变路径。原有战术节拍决定目标，间隙只续短段。停步、地图更替、离开覆盖或中断（例如紧急避险）清除旧单。有效路线不定时重建。
3. 每段至多 4 步、计划成本至多 16，斜步计 √2 倍。`createPath` 从远到近尝试，必须能到达、末列正确、总节点不超过 9，再检查 `moveTo` 返回值及实际 `getPath()`。只看未消费节点，检查边界、禁行格、相邻高差、斜向两侧和本段确切水格；预检和接受后查全段实时热源/水，行进时再查下一节点。常规探测间隔至少 4 tick，换目标和一次恢复侧移例外。原草稿在下标 0 改回 1、循环递减后又回到 0，可能永不退出；现只遍历严格大于进度下标的候选。
4. 原版失败不会穿越禁区回退。没有推进满 32 tick（在水中 60）则停并安排重新规划。失败后等待 16 tick，重试先走一步；第二次执行失败可额外试一次经同样校验的邻接干地侧移。连续三次失败后至少等待 80 tick 和新战术请求。移动使用 `MovementState` 的 RUN/WALK，停下恢复 WALK。

### 原始目标与结束条件

- 原始 `contact.add(...)` 是战术意图，不一定是脚格。按向下取整定位世界列。起点必须是当前所占可走列且脚高误差至多 1，不把成员投影到墙另一侧。终点只接受与原目标方块 Y 相差至多 2、与成员脚格 Y 相差至多 4 的干地。目标列合法则保留，即使必须涉水过河；不合法时只看周围 5×5，先选与起点干路连通的邻格，再按水平距离平方和目标高差择优。用实时 `TerrainSurvey.classify` 复核加载、支撑、净空、危险物及高度，最终段下发前再查。候选只做局部筛选，不逐个跑 A*。
- 没有落点记 `invalid_endpoint`。对选中的干地只请求一次 `findPartial`；无改善记 `unreachable`。部分终点需仍是合法干地且比起点脚格中心更靠近原始向量，否则记 `no_safe_improvement`。到达部分终点记 `partial_end`，不算最终到达。以上情况和正常抵达均停步，保持同一命令、同一脚格和快照时不再续走或重算；战术停止、中断、目标或地图变化可清除这一状态，位移后可由新指令重新规划。

## 验证与观测

离线运行 `./gradlew.bat test --offline --tests "*Terrain*Test"`。`TerrainWalkerTest` 使用真实 `Path`/`Node`/`Vec3` 值对象和小地图，无需启动游戏。覆盖非零原点、河岸绕行、指定湿格、湿起点离水、危险/悬崖/阻挡、越界、断路、错层、已消耗节点、预算、进度和停滞阈值，并验证视线高度侧移向量、悬空点、错层屋顶、同岸替代点、实时否决和部分终点的实际改善条件。

| 事件 | 判读 |
| --- | --- |
| `TERRAIN_PATH` | 首次或目标方块、成本、湿步变化时记录 `from goal steps cost straight wetSteps dryDetour partial end`。`straight` 是到实际路线末端的八向无障碍估值。干路绕行也可能由墙体引起。 |
| `TERRAIN_REPLAN` | `reason` 为换目标、阻塞、停滞、侧移后再规划等触发原因。 |
| `TERRAIN_STUCK` / `TERRAIN_BLOCKED` | `progress` 为已实际进入的路线下标；前者含 `ticks`、`issued`，后者含 `reason`、`steps`，阻塞日志每成员至少间隔 20 tick。 |
| `TERRAIN_WADE` | 仅当成员位置落在快照 WATER 列时采样，附 `inWater` 实体状态，间隔至少 20 tick。按成员和时间关联路径，不能把事件个数当作涉水步数。 |

限制：地表快照不是三维洞穴图；真实碰撞、击退、河流与原版跳点仍可能使运动偏离。深水、陡岸或起点本身被标作禁行时可能拒绝移动。运行时避险优先于导航，该期间不保证记录涉水。单测不验证实体运动、5v5 tick 耗时或实机涉水率；应在有干路河湾、唯一浅渡口和封闭墙三个场景分别采样。

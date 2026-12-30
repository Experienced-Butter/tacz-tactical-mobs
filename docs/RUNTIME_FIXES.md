# 竞技场搜索、掩体与探头：运行时回归记录

2026-12-30 离线验证。新增 [RuntimeFixRegressionTest](../src/test/java/com/example/tacztactical/runtime/RuntimeFixRegressionTest.java) 共 20 项，既有测试未改。以下用例名按方法名前缀索引。测试验证生产决策函数和状态转换；没有启动游戏、连接服务器或模拟 TaCZ 武器后端。

## 发现、实现与证据

| 发现 | 实现位置和当前行为 | 回归用例或证据 |
| --- | --- | --- |
| 部署双方可以全程互相遮挡，名单本身不代表看见目标 | `CombatTarget.canRefreshRoster/refresh` 在竞技场尚无锁定时不查询名单；已有锁定失效时仍可按顺序选择另一个已加载成员。非竞技场玩家和小队模式保留原有差异。`Perception.scan/observe` 负责视线确认；受击处理仍是独立入口，不能将身份或来袭方向当成精确目击。 | `aDeploymentIsNotFirstContact` 直接以空世界调用开局短路分支，并检验已锁定、巡逻及非竞技场资格；真实死亡/加载查询未实测。 |
| 换目标会清空目击，原先已有 UUID 却无任何坐标时会一直 `halt` | **本次补修**：`GunnerBrain.needsSearch/tick` 让无目击、上次位置及线索的重绑定成员继续搜索；已有探头任务先自行退出。`Encounter.engage/Member.forgetContact` 清掉旧准星、连发和移动计时。 | `aRosterReplacementRestartsSearch` 检验前后两次锁定、丢弃旧信息、搜索恢复和探头优先级。 |
| 无接触时需主动接近，不能追踪隐藏实体 | `GunnerBrain.search/waypoint` 只取双方公开部署锚点，依次走纵向 35%、64%、90%、54%，每四段轮换三条横向路线。用 `floorMod` 和长整型中间值修复有符号槽号或加法溢出导致横向越界的边界；正常 0–4 槽号不变。重合锚点的归一化返回零方向。搜索清瞄准和连发，使用 `TerrainWalker` 的 `WALK` 并在进入火控之前返回。 | `fiveSlotsSweep`、`coincidentAnchors`；无实体坐标读取、无开火为调用链审查结论，不是实机射击结果。 |
| 搜索点可能落在水、断开的区域或地图外 | `GunnerBrain.searchGoal` 在目标周围 ±3 格内，只取与脚下干地连通、高差至多 4 的最近格心。`advanceSearchLeg` 在投影为空、距离 ≤1.5 或到 160 tick 时切段，下一段延后 10–14 tick；行进中每 10 tick 重新决策。 | `searchProjectsAcross`、`searchRejectsOffMap`、`legsAdvanceOnArrival`，含负坐标、越界、159/160 tick。 |
| 脚下已到达，不等于有物理遮挡 | `PeekController.protectedAt` 在成员实际坐标分别检查眼和躯干，对所有报告都必须是 `BLOCKED`；卧姿还须检查低位。`atFiringPoint` 要求真实到位、主目标眼射线畅通、射程有效且暴露数未增加。未知几何不能证明安全。 | `twoCentimetresInside` 重放 `(0.5,64,0.5)` 安全、Z 增加 0.02 后仍到位却暴露、合法探位可见；`aRearThreatUnknownVoxel` 覆盖未知、后方、空快照和上下墙体。 |
| 纠偏计时会把离开掩体的时间算进去 | **本次补修**：`PeekController.centeringExpired` 只计连续靠近且暴露的纠偏尝试，离开或恢复安全即重置，满 40 tick 放弃。靠近期间 `move` 请求格内 `MoveControl` 纠偏；已在 `HIDDEN` 时漂出遮挡，`PeekCycle` 已会转 `MOVE_BACK`，撤回 30 tick 未果则 `REPLAN`，无需第二条移动路径。首次接近另有 100 tick 总上限。 | `centeringCountsForty`、`driftingWhileHidden`，分别核对 39/40 和 29/30 tick。 |
| 主报告过期不应抹去仍新鲜的后方射手 | `CoverCoordinator.refreshReports/knows/ordered` 保留 0–80 tick 的全部去重威胁；过期、未来或更旧的脚部回填不能取代新鲜目击，同 tick 以实测眼位优先。`ordered` 限 8 个，防御快照不截断。主目标不明时禁止新分配及探头开火。 | `expiredPrimaryVetoes`：只剩后方报告时无法证明原遮挡；另有新鲜正面报告确立掩体面时为 `COMPROMISED`，并非用过期主报告凑出墙面。另见 `sameTickRefresh`、`selectionCapAndDeduplication`。 |
| 隐藏格恰好够射程，侧移后可能超出 | `CoverCoordinator.inRange/usablePeek` 按三维距离预筛首选探位，`PeekController.atFiringPoint` 复查实际位置；`FireControl.clearShot` 仍要求当 tick 真实目击与安全射线。 | `aShotgunInRangeAtHide` 核对 12 格界限、垂直偏移和可射击的近端对照。 |
| 武器暂时不能开火与长期卡住不同 | `PeekController.settled/stalled` 要求导航结束且水平速度平方小于 0.0001。无服务且连续未就绪 120 tick 才触发放弃；换弹、拉栓、拔枪计时、下一枪等待或重新定位等服务信号会重置计时。`FireControl.outcome` 对 `COOL_DOWN` 返回 `WAIT`，不消耗射击预算；并没有按实体类型一律延长时间。 | `movementAndWeaponReadiness`、`longServiceDoesNotStall` 检验速度阈值、119/120 tick、长服务重置和机枪第十发。 |
| 四向预算误拒短斜路；直接斜走又会切墙角 | `CoverField.dryCosts(...,true)` 用有界八邻 Dijkstra，直行 1、斜行 √2、总成本 ≤16；两肩必须是干地，且与两端各自高差 ≤1。`CoverCoordinator.travel` 保留小数。`distances` 只作四向对照。 | `diagonalDryCosts`：位移 (9,9) 的四向结果为 -1、八向为 9√2 ≈ 12.728；`neitherDryShoulder`、`diagonalRequiresBothHeights` 核对单肩绕行、双肩阻塞、非干地和高度。 |
| 调整移动不应误触发侧身动画 | `SquadManager` 在大脑更新后传递 `PeekController.animationPhase/animationSide`；仅探出和暴露阶段传方向，接近和中继不传阶段。 | 既有 `AnimationWiringTest` 5 项与 `GunnerAnimationTest` 11 项均通过；不代表已观察客户端渲染。 |

## 构建证据

在工程目录依次执行：

```powershell
.\gradlew.bat test --offline --console=plain
.\gradlew.bat build --offline --console=plain
jar tf .\build\libs\tacztactical-0.1.0-alpha.1.jar
```

- `test` 退出码 0，实际执行 `compileJava`、`compileTestJava`、`test`。Gradle 汇总 258/258；35 个 XML 套件均为 `failures=0, errors=0, skipped=0`。报告位于 `build/reports/tests/test/index.html` 和 `build/test-results/test/`，后续构建可覆盖。
- `build` 退出码 0，实际执行 `jar`，`test` 复用上一步结果。此次产物 355,669 字节；`jar tf` 已确认含 `CombatTarget`、`GunnerBrain`、`CoverField`、`CoverCoordinator`、`PeekController`、`FireControl`、`GunnerAnimationServer`，不含新增测试类。Gradle 9 弃用提示及 Java 过时 API 警告仍在。

## 风险与授权边界

未实机验证：首次视野获取和目标死亡后的加载顺序、动态障碍与挤碰下的格内纠偏、TaCZ 实际姿态/换弹/拉栓和射线、联机动画同步及客户端渲染。投影和步数是规划约束，不保证真实路径一定走通；全部搜索点均不可用时会轮换尝试，不会凭空提供敌人位置。持续报告服务中的武器不会触发 120 tick 非服务超时，不能据此保证异常武器后端会恢复。

本次新增修复、测试与说明均为原创，按本工程原有许可管理；未复制 Baritone 或 YSM 的实现、模型、贴图或动画，未引入这两者作为依赖。第三方 API 和依赖仍受各自许可证约束。

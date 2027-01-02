# R102 红队停滞 · 验证与移交（主代理接管）

2027-01-02（上海）。`astra/r102-overwatch-red` 子代理完整执行 30 个助手步骤后因平台 `INVALID_REQUEST` 中断，未提交。它在隔离树留下 2 个源码改动、`R102RedStallTest` 6 项和本地测试产物（196/1250）。主代理逐项审查 diff/测试后接管验证与提交，不修改其实现。

## 主代理独立验证

| 检查 | 真实结果 |
|---|---|
| 隔离树 `gradlew.bat -p <worktree> test build --offline --console=plain --rerun-tasks` | exit 0，BUILD SUCCESSFUL 47s，196 套件 / 1250 项，0 失败/错误/跳过；`R102RedStallTest` 6/6 |
| 隔离树首次误在会话根目录调用 Gradle | `Task 'test' not found in root project 'workspace'`；改用 `-p <worktree>` 重跑成功，不是代码失败 |
| 源码/测试提交（分支） | `d886c5f`，3 文件 +142/-4；旧测试与断言未改 |
| 主线 cherry-pick | `d873e87` 干净合入 |
| 主线合并 r102+r104 后强制全量 `gradlew.bat test build --offline --console=plain --rerun-tasks` | exit 0，BUILD SUCCESSFUL 39s，197 套件 / 1255 项，0 失败/错误/跳过；`R102RedStallTest` 6、`LeaderlessSearchTest` 5、`EndgameSearchTest` 7、`LeaderlessAdvanceTest` 8、`MultiMgLiveTest` 11、`SniperSecondaryFireTest` 8 全绿 |
| 主线 JAR | `build/libs/tacztactical-0.1.0-alpha.1.jar` 1,185,450 字节，SHA-256 `CEEAFD6456F157D1C67EF2F1C07B166419C548366357C08638D89B1451E6457A` |

隔离树 JAR（该树单独构建）：1,184,266 字节，SHA-256 `1F82740B41E2A8D61368A60F8894023A7118530A21D58E5F89228A1145EFC7F7`。两者指纹不同是源码合并后重新编译的正常结果。

## 离线覆盖与未验证边界

- 6 项测试断言：低姿重伤狙击手在 LAST_STAND/REAR/STRANDED 且有真实可见身体点时可按角色射程直接瞄准射击（区域压制窗口对狙击手关闭）；仅报告/无视线/未满足距离与朝向时不得举枪或获授权；其他角色/后方 20t 稳定门槛不变；受阻候选被短期排除后真实换站、无备选时停下、负坐标和成员隔离。
- 这些测试只驱动 `WoundedCombat`/`WoundedPolicy`/`ShortRangeCombat.RejectedBounds`/`ForwardHold` 的受控输入，不是游戏内射线、TaCZ 回调或实机位移验证。
- **尚未用新构建重启服务端做实机对照**；r102 的红狙击手 2e6af3 和红突击手 516811 是否真的在同类局面下恢复射击/换站，需要下一步实机复测。
- 未覆盖：红方步枪手 `a77f02`/`8f7d20`/`8bab04` 的长期无输出或迟开火、`COVER_UNAVAILABLE UNREACHABLE` 的普通支援站候选、蓝方早期 COVERING_FIRE 与红方 SIGHT 差异的战术/地形因素。分析节点明确本局证据不足以单独确定这些的解法，故未放宽真实路径/射击约束。
- 本修复针对“低姿、重伤、狙击手、区域压制窗口在典型远距打不开且无角色回退”；它不改变健康狙击手在 `clear=false` 时是否换位的行为（r105 蓝狙击 b558eb 是另一种形态，需另行处理）。

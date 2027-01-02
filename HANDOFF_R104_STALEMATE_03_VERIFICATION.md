# R104 无指挥残局僵持 · 验证与移交（主代理接管）

2027-01-02（上海）。`astra-r104-stalemate` 完整执行 28 个助手步骤后因平台 `INVALID_REQUEST` 中断，未提交。它在隔离树留下 3 个源码改动、`LeaderlessSearchTest` 5 项和本地 196/1249 产物。主代理审查后接管验证/提交，不改实现。

## 主代理独立验证

| 检查 | 真实结果 |
|---|---|
| 隔离树 `gradlew.bat -p <worktree> test build --offline --console=plain --rerun-tasks` | exit 0，BUILD SUCCESSFUL 43s，196 套件 / 1249 项，0 失败/错误/跳过；`LeaderlessSearchTest` 5/5 |
| 源码/测试提交（分支） | `9807139`，4 文件 +153/-8；旧测试与断言未改 |
| 主线 cherry-pick | `81d73ce`，与 r102 的 `WoundedCombat` 自动合并（新增 `lastStand()` 与 r102 的 `areaRole/directAim` 互不重叠） |
| 主线合并 r102+r104 后强制全量 | exit 0，197 套件 / 1255 项，0 失败/错误/跳过；`LeaderlessSearchTest` 5、`R102RedStallTest` 6、`EndgameSearchTest` 7、`LeaderlessAdvanceTest` 8、`MultiMgLiveTest` 11、`SniperSecondaryFireTest` 8 全绿 |
| 主线 JAR | `build/libs/tacztactical-0.1.0-alpha.1.jar` 1,185,450 字节，SHA-256 `CEEAFD6456F157D1C67EF2F1C07B166419C548366357C08638D89B1451E6457A` |

隔离树 JAR：1,183,405 字节，SHA-256 `B5DB12F2705FD3A5017EEBE7F956D308EBAFC9135F5C6034AA163014E62A9F63`。

## 覆盖与边界
- 5 项测试：无指挥冷场时健康近枪优先被选、仅剩最后坚守者可轮转、不授予视线/报告、队长/长枪/健康装弹队友保持原角色、真实接触/本地视线/报告立即把控制权交还守备、不可穿越枪态/危险门。
- 仅离线单测：没有实机验证 r104 同编成 assault 12v12 镜像的 47.44 格残局是否真能自然结束；地图若无安全路径仍可能停步，不保证自然胜负；全体均为狙击手的伤员专属规则未改。
- **尚未用新构建重启服务端做实机复测**；r104 是玩家击杀终结，不计作 AI 自然收局。

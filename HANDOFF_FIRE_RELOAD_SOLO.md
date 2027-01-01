# FIRE_RELOAD_SOLO · 最终交接 · 2027-01-02 +08

分支 `astra/fire-reload-solo-c`，工作树 `D:/DSH/workspace/tacz-tactical-mobs/.astra-worktrees/fire-reload-solo-c`，基线 `b397e05`，源码与测试 `045cdeb`。可直接审查集成，无未提交源码；文档独立提交。未 push，未启动游戏。01/02 顶部为现状，其余段落和旧 STEPLOG 是历史，不再按其中的旧分支或待办操作。

## 实现和验收边界

- R1：新增 `runtime/FieldReload.java`；`Encounter`、`FireControl`、`GunnerBrain`、`TeamPhaseDirector` 接入。普通空匣不再依赖团队换弹指派；有移动余量才尝试 ≤3 格可达安全硬掩体，否则停步请求实际装填。战术补弹只在无射机且低于三分之一时考虑。保留枪态、伤员/紧急任务和已有 OPEN 物理流程。
- R2：`ShortRangeCombat`、`core/team/ShortRangePolicy`、`TeamPhasePlanner`、`RecoveryManeuverPolicy` 及上述个人/团队入口。普通与压制入口按人检查冲突，不新增移动射击；实际射程和 LOS、友军、枪态仍有效。失去枪线或有新窗口时可向 ideal 内推进；原有射线且无新窗口时比较盲换位收益，避免无益弃位。前屏、配额、近敌和旧恢复兼容接口仍有保守限制。
- R3：`SquadManager` 和 `Encounter` 只在唯一存活成员为队长时切换；重建团队状态，保留目标与正在进行的换弹，转入个人射击和寻路；队长加伤员或离链队友不等于独存。

`gradlew.bat test build --offline --console=plain --rerun-tasks` exit 0；183 套件、1143 项，失败/错误/跳过均 0。原测试未改，新增 `runtime/FireReloadSoloTest.java` 11 项。JAR 1099580 字节；[命令、哈希与两例修复](HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。只验证决策、状态和离线构建，没有 TaCZ 运行证据。

## 接手第一步

先审 `git diff b397e05..045cdeb -- src`，重点核对团队调度与枪态入口是否和主线并发改动冲突；合入源码后再合文档，不带 build、libs。集成树重跑同一命令后按[实机清单](docs/plans/FIRE_RELOAD_SOLO.md)验收，特别是 41.97 格 FIRE 与耗弹、换弹完成、短枪射后推进及独存租约。不要把诊断文字当实弹收据。

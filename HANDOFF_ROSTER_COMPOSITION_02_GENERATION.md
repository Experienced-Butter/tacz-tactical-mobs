# 生成与角色决定里程碑

2027-01-02 04:19 +08，`astra/roster-composition` / `.astra-worktrees/roster-composition`，`c65f87c` → `6519378`（含 `3b9242e`）。生成与命令共同编译提交；仅文档未提交。

- `ArenaComposition.legacy` 用同一 RNG 按红蓝顺序调用旧 `SquadDeployment.roles`，按实际人数选址并走旧适配。`large` 固定精确人数，等 `ArenaDirector.start` 的 `BattleEnvironment.assess` 后调用 `DoctrinePlanner.plan(LARGE_BATTLE, …)`，MG 看 reliableLane，狙击还要求非 CLOSE，掩蔽接近为非 OPEN；沿用 Phase1 学说槽位。`custom` 不抽签，环境不合只警告。两种新入口均走显式容量版 `TacticalRoster.adaptForLargeBattle`。
- 三档选址、排除玩家、占用检查、双方失败撤销不放宽；按部署后的对方 initialSize 初始化兵力，两个 trace 带模式、人数和实际角色。自查：旧 MAX 未改，旧默认 4/0 未改，未新增战术控制。`ArenaCompositionTest` 已验证固定种子、射界与 1..12 人地表选址，完整回归 exit 0；真实装备、对战性能和专家协同仍须实机。
- 可直接接手；下一步以 `6519378` 或包含它的集成基线按 UUID 分配战术，不要按 Role 单例覆盖同职成员。

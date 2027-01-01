# 编成命令里程碑

2027-01-02 04:19 +08，`astra/roster-composition` / `.astra-worktrees/roster-composition`，`c65f87c` → `3b9242e` → `6519378`。命令与自动生成是同一部署入口，一并提交，未提交的只有交接、契约和日志。

- `runtime/SquadCommands.register/start` 在 `arena start <redDoctrine> <blueDoctrine>` 后保留全部旧参数和权限 2，增加 `large <players:1..64> <size:1..12>` 和 `custom <redSpec> <blueSpec>`。两个补全示例，不新增预设名。`custom` 用 greedyString 接收含逗号/冒号的一段，再严格拆成两份无内部空格的名单。空参数、格式错误、数量越界、非法角色、双/缺队长、赏金猎人、两边人数不同会报错；非法自定义在选址之前返回并附示例。
- `runtime/ArenaComposition.custom/parse` 负责大小写归一、重复计数相加、正整数和队长校验，以 `SquadPlanner.compose(LARGE_BATTLE, counts)` 规范排序，不承诺用户输入顺序。`ArenaDirector.status` 与部署成功回执包含初始名单合计、模式、人数和警告；实时存活仍看原战报。
- `ArenaCompositionTest` 离线注册并解析 Brigadier 的 arena 子树及名单逻辑，完整回归 exit 0。未执行真实权限与命令处理器，不声称实机通过。下一步由集成人员在有效地表执行契约示例。可直接接手，有命令和测试，未改旧断言。

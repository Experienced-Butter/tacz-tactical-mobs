# 编成接入：调查

2027-01-02 04:09 +08；`astra/roster-composition`，`.astra-worktrees/roster-composition`，基线/当前 `c65f87c`（委派基线）。静态检查完成，未编译、未运行游戏。当前草稿仅本交接及步骤日志。

- `src/main/java/com/example/tacztactical/runtime/` 下，`SquadDeployment:51–91` 用 7 限制所有部署；实际已按 roles.size 创建 Encounter，逐一装备并用 UUID + role 加入。`EncounterCodec:74–90` 读时同样限 7，写时已有 arena、原始人数及逐人数据。`SquadManager:75–87` 明确不保存/加载临时竞技场，不能只去掉过滤让无 Match、票据或双方关系的孤队进世界。验收为编解码往返，不承诺整场跨重启恢复。
- `ArenaDirector:97–185` 先 legacy 抽签，再按名单选址并走旧适配，已有等员、双方位置校验、回滚、兵力估计及 trace。`SquadCommands:45,63,93–95` 老入口不扩大。`core/terrain/BattlefieldPlanner:70` 与 `core/strategy/BattleEnvironment:82` 可到 16；`network/ObserverOverlayPayload:25` 上限 128，不是瓶颈。未发现必须改战术控制器的原因。
- 计划只改部署、codec、命令、竞技场及独立编成桥接和新测试。保留普通人数、部署安全、瞬时对局语义与禁改清单。风险：Brigadier word 不能吃逗号冒号；自动大队须先按人数选址再按环境生成；自定义不可走旧改写。下一步先隔离容量并验证 NBT。可直接接手，入口与范围已定位。

# P1 · OPEN_RELOAD 启动配置与放行条件

**生产保持 OFF。** 实验只接受服务端 JVM 的 `-Dtacztactical.openReload=true`（静态对照），另加 `-Dtacztactical.openReload.walk=true` 才请求步行。两项都不传即可回退；每次修改都重启服务端 JVM。不是客户端偏好、存档配置或热更新。即使双开，非 arena 遭遇一律 OFF；开启只允许策略评估，不保证 GRANT。

## 解析契约

`OpenReloadMode.resolve(enabled, walk)` 返回固定的 `Startup` 原因码；`startup.forEncounter(arena)` 才是本次遭遇的模式。原 `parse` 入口共用相同解析逻辑，仍须按遭遇调用 `forEncounter`。缺省指属性不存在，不是空字符串；仅接受 ASCII `true` / `false`，可混合大小写，不裁剪空白。按表从上到下匹配：

| 主开关 | walk | 启动原因 | arena 模式 |
|---|---|---|---|
| 非法 | 任意 | `INVALID_ENABLED` | OFF |
| 合法或缺省 | 非法（含空值、`sprint`、长 s 拼成的 `falſe`） | `INVALID_WALK` | OFF |
| 缺省或 false | true | `WALK_WITHOUT_OPT_IN` | OFF |
| 缺省 | 缺省或 false | `DEFAULT_OFF` | OFF |
| false | 缺省或 false | `EXPLICIT_OFF` | OFF |
| true | 缺省或 false | `STATIC_OPT_IN` | STATIC_CONTROL |
| true | true | `WALK_OPT_IN` | WALK_INTENT |

`TeamPhaseDirector` 在类初始化时各读取一次两个 JVM 属性，只保留固定原因码。读取抛出运行时异常（包括 `SecurityException`）与该项值非法同样处理：`INVALID_ENABLED` 或 `INVALID_WALK`，模式 OFF；两项都失败时主开关优先。读取 walk 失败不能当作缺省。启动脚本须另查重复 `-D` 或键名拼错。

建立 arena 指挥时，原 `OPEN_RELOAD_MODE` 事件在 `maxTravel` 后追加 `startup=<原因码>`，`mode` 仍为遭遇生效模式。不记录属性原文或异常消息。此事件不在 JVM 启动瞬间输出，非 arena 不新增事件；未见事件不能推断配置为 OFF。

## 为什么只保留步行实验

以下为[已有硬化记录](P1_OPEN_RELOAD_HARDENING.md)及[返程记录](P1_REJOIN_TODO.md)的证据边界，并非本增量新跑的样本。

- 正向后撤窗口 38 tick，`WALK_INTENT`、`sprinting=false`，实测约 0.135 格/tick。只支持保留 arena 步行对照；没有 sprint 下 TaCZ 装填连续性、同枪增弹或合法复出的对照，不能由步速外推。不开 sprint，也不强写 sprint 状态。
- trial4 在 GRANT 后 9 tick 被 `tacz.bullet` 击伤至 18，低于 20，策略因 `UNFIT` 撤销；物理装填仍从 10 增至 31。后续增弹不等于策略成功，更不能算复出开火。
- 返程修复后三局分别 7、11、9 次请求，共 27 次，零 GRANT，未进入返程，不能判定修复后复出成败，也不能据此认定配置为 OFF。

## 主线待实机验收

1. 同一构建用独立 JVM 复核上表各档：全缺省、显式关闭、仅 walk、关闭却请求 walk、任一错值、静态省略/显式 false、双 true，再撤掉两项重启。核对实际传给游戏 JVM 的选项、启动原因与遭遇生效模式；不能只看日志里有没有 GRANT。
2. 双开时在同进程交替创建 arena 与普通遭遇，确认普通遭遇始终 OFF、无实验授权和实验后撤；默认档在两类遭遇也应如此。保留普通换弹和正常火力对照，不把它们算作实验。
3. 静态和步行在相同条件下分别采真实授权；按同一持枪者和枪实例串起 GRANT、TaCZ reloading 连续性、逐 tick 位移与 sprint、同枪增弹、返程及后续合法 AIMED/SUPPRESS FIRE 回执。对账 FIRE、TEAM_SHOT、OPEN_RELOAD_SHOT、OBSERVED；无窗口单列，不强制授权。
4. 覆盖丢失、受伤/压力、超时/计划结束、队长阵亡分别核对撤销及后续物理结果。无自然样本的仅标回归覆盖或待采样，真实复出证据齐备前不放宽默认值。

## Wave3 根因复核（7474 tick）

最新只读日志 [`live-wave3-diagnostics-and-exposure-7474.log`](../astra/live-wave3-diagnostics-and-exposure-7474.log) 的两条模式事件均为 `mode=WALK_INTENT startup=WALK_OPT_IN`，所以不是启动配置未生效。该局 `OPEN_RELOAD_REQUEST=34` 全由红 CAPTAIN 发起，拒绝均为 `cover=UNAVAILABLE safe=false decision=UNSAFE_ROUTE`；候选有时为一个、有时为空。代码中的拒绝链为：先要求硬掩体不可用、合法低弹/健康/计划/真实 SUPPRESS 覆盖，再要求 `openPath` 证明平直走廊；任何未知或不安全格都 fail-closed。`safe=false` 不是“已找到可走路线但没触发”，而是没有取得路线安全证明。

同一时段后续 readiness 可见 CAPTAIN `rounds=1`、`fit=true` 但 `ready=false`，原因是 `LOW_SUPPRESS_AMMO|NEXT_SHOT|RELOCATE`；另有成员因 `HEALTH` 或 `OUTOFRANGE` 不合格。这些是计划/战斗条件，不构成 route 判定缺陷。当前证据不能把“候选为空”归因于导航 bug：候选是硬掩体搜索结果，`UNSAFE_ROUTE` 则由直退走廊或危险/占位/碰撞/指挥距离任一检查失败产生。

### 不降门槛的验收夹具

下次真实采样必须同时保留同一请求的 `plan/requester/cover/safe/candidates/decision`，并在相邻 tick 采集 `TEAM_MEMBER_READINESS`、路线起点/目标、`openPath` 失败类别（建议新增只读原因字段，不记录实体 NBT）。至少准备三类场景：

1. **合法路线**：硬掩体不可用，平坦无 TNT、无占位/碰撞、导航完成、队长在指挥距离内；应得到 `safe=true`，随后才可能 GRANT。
2. **故意阻断**：仅改变一个条件（例如走廊占位或危险格），应保持 `safe=false/UNSAFE_ROUTE`，证明 fail-closed。
3. **覆盖不足**：路线安全但没有满足真实 SUPPRESS 预算的 coverer，应得到 `NO_COVERAGE`，不能混同为 `UNSAFE_ROUTE`。

在没有这三类对照和真实 GRANT 前，不改硬掩体、覆盖、健康、射程、真实回执或默认开启策略；WALK 继续限于实验，sprint 继续不开放。

# 竞技场时限：怪物队十分钟，有真人参战不限时

本轮改动针对上轮 OPEN 湖岸 7v7 的 2400 tick 残局：只延长计时会让双方继续在掩体循环里耗时间，因此同时做了两轮可验证的恢复尝试。结论先说清楚：**计时的默认值、运行时截止和玩家免计时均已验证；残局得到一次较短对局和一次压力回退生效的证据，但还没有证明卡顿/超时问题已根本解决。**

## 1. 构建与回归

- 主代理最终运行 `gradlew.bat test build --rerun-tasks --offline --console=plain`：exitCode **0**，7 个任务全部重新执行，**55 个套件、427 / 427 项通过**，失败、错误、跳过均为 0。上轮为 52/420。
- 新增 3 个套件、7 项：`ArenaDeadlineAndPlayerTest` 3、`ArenaRecontactRuntimeTest` 2、`ArenaPressureFallbackTest` 2；旧 420 项均保持不变。没有修改测试去迁就实现。
- 最终 JAR **427,101 字节**，SHA-256 `8A3F64460772A6075DAE07FC5E01AD1C4F3317D82F00CC2C6BA0B4E363E88BFC`。首次新增压力用例时一条断言把“已连线队长原本就有的突击权限”误当成回退权限，测试正确失败；修正的是断言语义与注释，不是生产行为或旧测试。

## 2. 现在的竞技场计时规则

配置键仍是 `arenaMaxMatchTicks`，新安装的默认值改为 **12000 tick = 600 秒 = 10 分钟**（按 Minecraft 名义 20 tick/秒，从倒计时结束开始计）。允许配置范围仍为 100–72000 tick。

- **纯怪物对局**：一方全灭/整队撤离先于计时决定结果。双方仍有存活且未撤时，经过 `arenaMaxMatchTicks` 按剩余总生命判胜，差不超过 `1e-6` 判平。不会因某方人数多就跳过生命比较。
- **玩家实际参战后**：该场不再有计时上限；全灭、双方同时失去或整队撤离仍会正常结束。不会因为玩家走远、停止射击或断线而恢复时钟。这是一场比赛内的锁存，下一场 `arena start` 重新开始，观察者不会把锁存带给别的对局。
- **“参战”的判定是可观测的正战斗伤害**：非旁观、存活在线玩家直接命中/击伤任一方成员（玩家枪械/近战/弹射物，或该玩家引燃的 TNT），或场内成员的直击/带标记弹丸对玩家造成正的赛后伤害。仅在附近站立、旁观、创造模式仅围观不触发；创造玩家若主动打出正伤害则确实参战。没有可用来源归属的自然火焰、环境伤害不冒充玩家战果。
- `ARENA_FIGHT` 仍记录本场配置的 `maxTicks`；玩家首次被确认参战时写一次不含名字/UUID的 `ARENA_PLAYER_ENGAGED players=<人数> deadline=none evidence=player_damage|squad_damage`。之后状态/结果追加 `playerInvolved=true maxTicks=none`。原 `ArenaRules.Snapshot` 八参构造保留，默认无玩家；裁判纯逻辑不读取实体或隐藏坐标。
- 核心规则由 `ArenaDeadlineAndPlayerTest` 验证：默认值和600秒换算、第11999 tick仍进行、第12000 tick怪物局按生命结束、玩家锁存后超过原上限及 `Long.MAX_VALUE-1` 仍进行；同时玩家锁存不妨碍全灭/撤离/同归于尽。运行时事件接线由下述真实服务器验证。

**已有世界的配置不会被模组静默覆盖。** 若旧配置已保存 `arenaMaxMatchTicks = 2400`，需要把服务器的战术配置该行改为 `12000`；新安装才自动获得新默认。项目开发服务器配置已恢复并加载为 `12000`，最终服务端与客户端保持运行。

## 3. 尝试解决的残局问题

### 3.1 失联后的主动再接触（保留，但单独不够）

旧代码 `GunnerBrain.needsSearch` 只有 `lastSeen == null && clue == null` 时才让无掩体任务的成员搜索。目标一旦曾被看见，旧 `lastSeen` 长期保留；日志里的 `SEARCH_START` 可以反复出现，但人员仍围绕冷掉的旧点转。上轮超时场 48 次 `SEARCH_START`，只有 5 次 `SEARCH_ADVANCE`，且主要发生在开赛部署和个别成员死前。

新运行时重载 `needsSearch(e, m, sighted, now)`：在竞技场中，无当前覆盖任务的成员若超过 **80 tick（4秒）** 没刷新本队真实视觉或有效命中证据，就进入现成的路线扇区搜索，直到重新目击。新鲜度只取 `lastVisualAt / lastHitAt / seenAt`（含真实隐藏命中扇区），不读敌方当前位置；仍有掩体 sortie 的成员先由原控制器结束，避免搜扫打断合法探头。旧三参方法和自然遭遇行为保持，5 项旧搜索回归继续通过。

**第一轮实机只加这一项**：默认 `maxTicks=12000`，同一 OPEN 湖岸 `assault` 红对 `fire_support` 蓝。实跑至状态 `ticks=3837`、2 对 3、总血34.17:33.87 仍未结束；120 次 FIRE、9 次阵亡、0 次 STUCK，PEEK_CANCEL 525、COVER_COMPROMISED 322、TERRAIN_REPLAN 611。最后一发 FIRE 在 tick623836，之后397 tick直到tick624233仍无新开火或伤亡，主代理 `arena stop` 手动终止，**没有 ARENA_RESULT，不算胜负样本**。原始轨迹见 [live-arena-recontact-only-aborted.log](live-arena-recontact-only-aborted.log)。这证明仅失联重搜不足以解决持掩体对射的残局。

### 3.2 独立突击手的有限时施压回退（窄范围）

新增 `CoverCoordinator.pushes(..., now)` 运行时重载，旧的静态策略调用保持不变。只有同时满足以下条件，才把 `OPEN` 竞技场中一名未连线 `ASSAULTER` 的原 `STATION` 处理临时改为 `RELAY`，使其沿已有合法路线接近已观察接触点，重新争取近距离交战：

1. 本场是竞技场，地形 `OPEN`，角色 `ASSAULTER`，所在教条攻击倾向 ≥0.75（当前为 `assault`）；火力支援等谨慎教条不会继承此权限。
2. 该成员**未与存活队长连线**；有线队长原本就有 OPEN 推进/压制交互，本回退不扩权给其他兵种。
3. 自本队开战或上一次确认命中起已经 **≥240 tick（12秒）没有新的确认命中**。若已收到近距离高威胁建议 `keepDistance`，仍否决前进。
4. 整个决定只用己方角色、指挥链、自己的命中时间与 Advice，不读隐藏敌人信息。任何新确认命中会立刻结束回退；再连续静默240 tick才重新满足。不是永久狂暴，不改伤害、精度、移动速度、武器参数或普通遭遇。

`ArenaPressureFallbackTest` 验证边界：239 tick不触发、240 tick触发；仅无连线突击手且 `assault` 教条；队长/步兵/霰弹/机枪/狙击不因该规则自动冲锋；新命中重置240 tick窗口；`keepDistance` 是否决条件；旧调用和非竞技场不触发。

## 4. 最终构建的实机证据

以下前两场用恢复后的默认 `arenaMaxMatchTicks=12000`；后两场是**故意把运行配置临时改成200 tick**的短程对照，用以在有限时间确认“纯怪物到点结束”和“玩家参战后同一场截止失效”。测试后已恢复并被服务器重新加载为12000。场景均为自然密林/湖岸7v7、真实专用服务器与真实客户端；Dev除短程玩家对照外均为旁观者。

| 试验 | 配置 / 构建 | 结果与时间 | 关键观测 |
|---|---|---|---|
| 只加再接触 | 12000 / 中间候选（无压力回退） | 无结果，手动停止于状态ticks=3837 | 2:3，FIRE120、DEATH9、STUCK0；证明第一轮单独不足；此原始日志不是最终代码成绩 |
| 最终构建·湖岸同一问题配对 | 12000 / 最终 | **BLUE_WIN 1414 tick**，红0:蓝5，血0:92 | FIRE87、DEATH9、STUCK0；越过旧2400上限，在1414 tick正常全灭结束 |
| 最终构建·密林反向交叉 | 12000 / 最终 | **RED_WIN 650 tick**，红4:蓝0，血57.5:0 | 开局 `ARENA_FIGHT ... maxTicks=12000`；FIRE37、DEATH10、STUCK0，无玩家事件 |
| 短程期限对照·纯怪物 | 200 / 最终；临时测试配置 | **BLUE_WIN 200 tick**，红5:蓝6，血120:133.5 | `ARENA_FIGHT maxTicks=200` 后恰在200 tick写 RESULT/STOP，没有玩家参战事件；证明运行时真的执行截止，不是只看状态显示 |
| 短程玩家对照 | 200 / 最终；临时测试配置 | **BLUE_WIN 589 tick**，红3:蓝5，蓝胜因红方撤离；`playerInvolved=true maxTicks=none` | tick634038 Dev直接伤害2点，蓝Rifleman血22；`ARENA_PLAYER_ENGAGED players=1 deadline=none evidence=player_damage`。tick306状态仍fighting，最终589>200，证明截止在本场失效且全灭/撤离仍有效 |

### 4.1 湖岸最终场：压力回退确实接手了无指挥残兵

最终场红 `b92c2d` 为 `assault`，蓝 `48465b` 为 `fire_support`。红队长 `92a5dd` 在 tick **626914** 阵亡（`CAPTAIN_DOWN`、`COMMAND_INTERRUPTED`），红只剩 `912aed`（ASSAULTER）与 `31160b`（MACHINE_GUNNER）。之后没有红队长可连线：

- tick **627566 / 627572**，`912aed` 在 `order=HOLD purpose=RELAY` 被派往藏身点 `-5.5,64,71.5`，并分别以 `reason=assigned`、随后 tick627586 `consumed` 完成中继。
- tick **627677** 再以 `order=HOLD purpose=RELAY status=COMPROMISED` 接续到 `-11.5,63,62.5`，tick627713完成。
- 在 OPEN 且无存活队长连线时，普通 `pushes` 返回 false；使 ASSAULTER 获得 RELAY 的只有本轮240 tick无命中回退。这是从最终代码与最终原始trace可交叉验证的行为。
- 红突击手于 tick627844阵亡，余下机枪手 tick627870阵亡，蓝胜1414 tick。此样本证明回退在真实残局被调用并产生连续位置推进，**不证明它提高胜率**；红方仍然输了。也无法从单场确定若没有回退是否会再次超过2400，需多轮/固定种子统计。

### 4.2 尚未解决的部分

- 最终湖岸1414 tick虽结束，仍有 `PEEK_CANCEL=249`、`COVER_COMPROMISED=167`、`TERRAIN_BLOCKED=34`、`TERRAIN_REPLAN=297`、`TERRAIN_STUCK=0`。掩体失效后的反复重分配、探头受挫和原版寻路拒绝依旧偏高；本轮的有限施压只让部分独立突击手打破僵持，没消除这些事件，也没改敌方支援兵的长期固守或原版碰撞。
- 两个最终默认构建样本都在旧2400 tick前结束，因此**没有实际等到默认12000 tick由计时判胜的纯怪物对局**。实际截止执行由临时200 tick同构建短程对照证实；默认12000的边界由纯规则测试和启动日志确认。不能声称已等待十分钟实测。
- 玩家免计时实机只验证了**玩家向怪物造成正伤害**这一方向；反向“场内核弹丸伤到非旁观玩家”的锁存接线已实现但没有单独实机样本。实机用服务器 `/damage ... minecraft:player_attack by Dev` 给已连接、非旁观、生存模式 Dev 发起正伤害，走真实服务端伤害事件，不是实际手持TaCZ枪械瞄准的手感测试。玩家TNT归属也无单独实机样本。
- 玩家参战后免计时是设计选择：即使玩家只打一发后停止或离开，本场仍不计时，直到正常胜负。若未来需要“玩家离线即恢复剩余时钟”，那是另一条规则，本轮没有擅自改变。

## 5. 原始日志

| 证据 | 文件 |
|---|---|
| 中间候选只加再接触，手动停止，无胜负 | [live-arena-recontact-only-aborted.log](live-arena-recontact-only-aborted.log) |
| 最终构建默认12000，湖岸问题配对1414 tick全灭 | [live-arena-pressure-resolved.log](live-arena-pressure-resolved.log) |
| 最终构建默认12000，密林650 tick | [live-arena-pressure-forest-control.log](live-arena-pressure-forest-control.log) |
| 同构建临时200 tick，纯怪物恰好到点结束 | [live-arena-short-deadline-ai-control.log](live-arena-short-deadline-ai-control.log) |
| 同构建临时200 tick，玩家参战锁存到589 tick后由撤离结束 | [live-arena-player-exempt-control.log](live-arena-player-exempt-control.log) |

项目运行配置最终已恢复 `arenaMaxMatchTicks = 12000`；最终构建服务端与客户端仍在运行，场地为空闲。上一轮完整十场与其它验证保留在 [FORCE_AND_OPTIMIZATION_LIVE.md](FORCE_AND_OPTIMIZATION_LIVE.md)，本页的计时新默认取代其中的历史2400上限。

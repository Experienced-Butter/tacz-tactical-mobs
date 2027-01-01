# 玩家作为竞技场成员参战

## 功能

玩家可在开战后用 `/tacztactical arena join red|blue` 加入当前竞技场对局，用 `/tacztactical arena leave` 离队。成员关系保存于本局 `Encounter.humans`，不写入 AI `members`，因此：

- 不占 AI 指挥席/角色/容量，不成为 AI 指令接收者；CAPTAIN 死亡不会被玩家顶替。
- 玩家算作该队成员，`ArenaDirector` 状态/结算输出 `redPlayers/bluePlayers`、`redPlayerKills/bluePlayerKills`、`redPlayerDeaths/bluePlayerDeaths`；AI 全灭而人类存活时对局不判负。
- 敌方 AI/玩家可通过 `CombatTarget` 把对方活着的玩家作为对手候选；会检查当前维度、存活、未被移除、非创造/旁观、非无敌、在线、ticking；入队名单本身不伪造视觉。
- 玩家开枪/近战伤害按成员所属队伍结算，敌我识别与 `FireControl` 友军射线保护都包含人类成员；友方子弹不会伤害同队玩家；掉线/死亡/离开竞技场范围会被移除。
- 战力估算按每个真实存活人类 +1 力量参与，不改变 AI 角色、命令槽或既有最低火力编制。
- 仅可加入开战后、结算前的当前 ticket；不能直接换队，需先 leave；普通/未配对遭遇不会纳入玩家。

## 实现位置

`ArenaPlayers.java`（本局成对名单/ticket/loaded 校验/统计）、`ArenaDirector.java`（join/leave/prune/status/结算）、`CombatTarget.java`（对手候选）、`Encounter.java`（combatant/humans）、`FireControl.java`（友军射线）、`SquadCommands.java`（命令）、`SquadManager.java`（人类存活不清理空AI队）、`SquadTactics.java`（战力估算）、`TacticalEvents.java`（伤害归属/友军/子弹 stamp/清理）。

## 验证

- `ArenaPlayerMembershipTest` 11项：命令/过期ticket fail-closed、重复入队幂等/换队需先离队、仅对方玩家为对手且名单不等于视野、伤害不覆盖已有 lock、玩家加战力但不改AI角色/指挥槽、最后人类存活但不继承指挥/不阻止合法撤退、断线/死亡不能按UUID复活/stop清理两队、普通遭遇拒绝、stamped/direct射击一致友军保护、玩家身体挡射线、真实适配器接线与清理路径。
- 主线强制离线 `test build --rerun-tasks`：exit 0，**174套件 / 1057项，0失败/错误/跳过**；JAR 1,031,062字节，SHA-256 `E7FA1C5720489C256AB991EACF818DECF6CB2086743122B372B8C43DAB9C455F`。
- 实机尝试：对局开始后执行 `execute as Dev run tacztactical arena join red`，因 Dev 当时 `playerGameType=1`（创造）且位置 x≈-18 在竞技场地形图覆盖外，按设计返回“请以存活的生存或冒险玩家身份进入主世界竞技场范围”。尚未实机入队成功，需生存/冒险玩家进入覆盖范围后再验。
- 实机验证（生存后）：
  - 7v7 局 `redId=7914f9 / blueId=2aa3ac`：`execute as Dev run tacztactical arena join red` 成功，`redPlayers=1`，自然结算 **RED_WIN 758，红方8存活（7 AI+玩家）/蓝0，redPlayerKills=5、redPlayerDeaths=0**；日志归档 `docs/astra/visible-r67-player-red-7914f9.log`。
  - 3v3 局 `redId=4d00a2 / blueId=fdea6d`：玩家入队后 `redAlive=4`，自然结算 **RED_WIN 569，红方3 AI存活/蓝0**；玩家局中死亡离队（`redPlayerDeaths=1`），之后以外部玩家身份继续用真实子弹击杀两名蓝方 AI（`DAMAGE/DEATH attacker=PLAYER`），但队伍击杀统计不再归属（`redPlayerKills=0`），且蓝方 AI 未将外部玩家作为队伍目标还击（详见 `docs/astra/visible-r69-3v3-player-4d00a2.log` 与玩家 AI 接敌专项）。

## 实机验收脚本

1. 让 `Dev` 切回生存/冒险并进入超平坦场地覆盖范围（不要由主代理自动传送/改模式）。
2. 开战后执行 `execute as Dev run tacztactical arena join red` 或由 Dev 输入 `/tacztactical arena join red`。
3. 核对 `arena status` 出现 `redPlayers=1`，`redAlive` 仍只统计 AI 编制（玩家加成通过独立字段/战力体现，不挤掉 AI 席），并观察敌方是否索敌/开火、友军是否不误伤、玩家开火是否造成真实伤害。
4. 结算时核对 `redPlayerKills/Deaths` 与结果、人类存活时的胜负判定；再测试 `arena leave`/死亡/出界移除。

# 真实创造模式测试玩家在场的实战记录（2026-12-30 午间）

本文件记录主代理实际执行的环境、过程与可复查证据。更深入的代码关联与问题分级见 [LIVE_COMBAT_ANALYSIS.md](LIVE_COMBAT_ANALYSIS.md)（由独立 Astra 分析代理生成）；原始逐事件记录见 [live-tactical-trace.log](live-tactical-trace.log)。

## 1. 测试环境与玩家加入

- 服务端：`gradlew.bat runServer --offline --console=plain --no-daemon`，真实 Minecraft 1.21.1 / NeoForge 21.1.228 专用服务器，官方 TaCZ 1.2.0-hotfix2 + 本模组最新构建（含危险规避/环境伤害/行为追踪），jar 构建 190,787 字节。
- 客户端：`gradlew.bat runClient --offline --console=plain --no-daemon -PquickPlay=127.0.0.1:25565`，真实 NVIDIA RTX 3060 Ti OpenGL 4.6 客户端窗口；首次启动的村民/无障碍欢迎界面由主代理通过 Windows 鼠标输入点掉 Continue，随后 `--quickPlayMultiplayer` 自动连接。
- 服务器日志（`run/lead-server.out.log`）：

```text
[12:51:15] [Server thread/INFO] [minecraft/PlayerList]: Dev[/127.0.0.1:58172] logged in with entity id 9 at (10.5, 63.0, -17.5)
[12:51:15] [Server thread/INFO] [minecraft/MinecraftServer]: Dev joined the game
```

- RCON：`forceload remove all`（Unmarked all force loaded chunks in Overworld）；`gamemode creative Dev` → `Set Dev's game mode to Creative Mode`；建造玻璃观察台并 `tp Dev` 到约 `(0.5, 113.0, 34.5)`、俯仰约 18° 朝北观察场地。`data get entity Dev Pos` 在等待数秒后仍为 `[0.5d, 113.0d, 34.5d]`，确认创造玩家真实在线上且区块由玩家位置加载。
- 客户端窗口截图（裁出游戏窗口，避免带入宿主界面）：
  - [live-client-arena.png](live-client-arena.png)：玩家高台视角，可看到石质对射平台、周围玻璃观察台与地形；
  - [live-client-combat.png](live-client-combat.png)：真实交战中，可见多名持枪掠夺者、红色名称/血条与白色曳光弹道；
  - [live-client-tnt.png](live-client-tnt.png)：第二场引燃 TNT 附近的战斗画面。
- 客户端启动输出中仅有两条 `Unable to delete ... run/logs/latest.log/debug.log`，原因是客户端与服务端共用 `run/` 目录且服务端正占用日志；不影响游戏运行，也并非模组错误。服务器日志无 `ERROR/Exception`。

## 2. 对局方式

所有对局在 (0,101,0) 附近的 49×33 石质平台（y=100）进行，无 `forceload`；实际由创造玩家所在区块加载 + ArenaDirector 对局的区块票据提供实体 tick。主代理通过 RCON 执行：

```text
execute positioned 0 101 0 run tacztactical arena start <redDoctrine> <blueDoctrine> 4 5
```

每次均先生成 5v5 真实持枪掠夺者（真实 TaCZ 枪型/弹匣），倒计时 30 tick 后 `ARENA_FIGHT`，真实弹丸飞行/命中/伤害/扣血/死亡，最后自动 `ARENA_RESULT`、清场并 `arena=idle`。所有过程写入世界目录 `tacztactical/tactical-trace.log`（同时归档到本仓库 `docs/live-tactical-trace.log`，1088 行、236,780 字节）。

## 3. 四场对局结果

| 场次 | 红方 vs 蓝方 | winner | 战斗 tick | 存活(红/蓝) | 总生命(红/蓝) | 开火数(红/蓝) | 命中数(红/蓝) | 换弹(红/蓝) | 关键事件 |
|---:|---|---|---:|---|---|---|---|---|---|
| 1 | line_infantry vs assault | RED_WIN | 76 | 4 / 0 | 96.0 / 0 | 66 / 10 | 17 / 2 | 0 / 0 | 红方（实际有 CAPTAIN）快速压制突击队，蓝方仅 10 发 |
| 2 | line_infantry vs fire_support | BLUE_WIN | 83 | 0 / 5 | 0 / 85.0 | 25 / 48 | 5 / 15 | 0 / 0 | 红方阵地被团队引燃长引信 TNT；5 人检测并逃跑，蓝方趁机击败红方 |
| 3 | line_infantry vs assault | BLUE_WIN | 139 | 0 / 1 | 0 / 24.0 | 62 / 23 | 9 / 9 | 0 / 0 | 红方阵地被短引信 TNT 炸伤/炸死；之后蓝方险胜 |
| 4 | fire_support vs overwatch | RED_WIN | 134 | 3 / 0 | 47.5 / 0 | 78 / 37 | 16 / 11 | 0 / 0 | 红方含真实 MACHINE_GUNNER（M249）；蓝方无狙击手（随机特殊位未抽中） |

## 4. 危险规避与外部伤害实录

### 4.1 长引信 TNT：主动规避

第二场在 `arena start` 后约 300ms（倒计时期间）执行 `summon minecraft:tnt -18 102 0 {fuse:80}`；TNT 引信在倒计时内自然递减，红方 5 名成员在战斗首 tick 10872（fuse 剩 58）检测到脚下/身边的 `PRIMED_TNT`：

```text
tick=10872 ... event=HAZARD_DETECT squad=1191b1 ... member=67c17a slot=0 role=RIFLEMAN type=PRIMED_TNT distance=0.00 fuse=58 ...
tick=10872 ... event=HAZARD_AVOID ... member=67c17a ... goal=-11.50,101.00,10.50 direction=0.51,0.00,0.86 route=path mode=RUN
tick=10872 ... event=HAZARD_DETECT ... member=bf62f8 slot=2 role=CAPTAIN type=PRIMED_TNT distance=3.00 fuse=58 ...
tick=10872 ... event=HAZARD_CLEAR ... member=bf62f8 ... pos=-17.51,101.00,13.94 order=-
...
tick=10899 ... event=HAZARD_CLEAR ... member=67c17a ... order=SUPPRESS
```

全员 RUN 向两侧散开，跑到 12 格外后 `HAZARD_CLEAR`；TNT 爆炸前已撤离爆炸半径，随后恢复 SUPPRESS/交战。期间蓝方 fire_support 继续射击，最终 BLUE_WIN。

### 4.2 短引信 TNT：环境伤害与死亡被允许

第三场 `summon minecraft:tnt -17.5 102 0.5 {fuse:6}`。红方在 fuse 仅剩 3 tick 时检测并试图 RUN 逃离（`HAZARD_DETECT`/`HAZARD_AVOID` 日志可见），但来不及离开；tick 11245 爆炸产生真实伤害：

```text
tick=11245 ... event=DAMAGE squad=cc97ea ... member=9d70ad ... role=RIFLEMAN cause=explosion via=TNT attacker=ENVIRONMENT amount=23.60 health=0.40 ...
tick=11245 ... event=DAMAGE ... member=276a71 ... role=ASSAULTER cause=explosion via=TNT attacker=ENVIRONMENT amount=27.54 health=0.00 ...
tick=11245 ... event=DEATH ... member=276a71 ... role=ASSAULTER cause=explosion via=TNT attacker=ENVIRONMENT ...
tick=11245 ... event=DAMAGE ... member=777205 ... role=RIFLEMAN cause=explosion via=TNT attacker=ENVIRONMENT amount=12.15 health=11.85 ...
tick=11245 ... event=DAMAGE ... member=48c158 ... role=CAPTAIN cause=explosion via=TNT attacker=ENVIRONMENT amount=2.33 health=21.67 ...
```

之后战斗继续，红方剩 4 人最终被蓝方击败（BLUE_WIN ticks=139，蓝方存活 1）。这证明 **竞技场战斗期间环境/TNT 伤害不再被免疫/过滤，能真实扣血并计入击杀与胜负**；同时怪物仍会先尝试规避（只是短引信物理上来不及）。

## 5. 行为追踪日志覆盖（原始 1088 行事件统计）

| 事件 | 次数 | 事件 | 次数 |
|---|---:|---|---:|
| FIRE | 349 | DAMAGE | 183 |
| MOVE_MODE | 125 | AIM_WAIT | 112 |
| SIGHT | 88 | AIM_READY | 85 |
| DEATH | 27 | TARGET | 23 |
| HAZARD_AVOID | 13 | HAZARD_DETECT | 12 |
| HAZARD_CLEAR | 11 | ORDER | 9 |
| RETREAT_REAR | 8 | COMMAND_CLEAR | 7 |
| RELOCATE | 7 | COMMAND_INTERRUPTED | 4 |
| CAPTAIN_DOWN | 4 | HOLD | 1 |
| ARENA_START/COUNTDOWN/FIGHT/RESULT/STOP | 各 4 | — | — |

每行统一为 `tick= day= time= event= ...`，可看到 `SIGHT`、`TARGET`、`AIM_WAIT`、`AIM_READY`、`FIRE`、`ORDER`（order/earlier/delivery/expires/reason/alive/losses）、`COMMAND_CLEAR/INTERRUPTED`、`RETREAT_REAR`、`HAZARD_*`、`DAMAGE`（cause/via/attacker/sourceSquad/amount/health）、`DEATH`、`MOVE_MODE`、`RELOCATE`、`ARENA_RESULT`。详细字段与逐场分析由 Astra 分析代理写入 [LIVE_COMBAT_ANALYSIS.md](LIVE_COMBAT_ANALYSIS.md)。

本轮没有触发 `RELOAD_START/BOLT/WARNING_SHOT/SHOT_FAILED`：四场对局均较短且未抽中狙击手，机枪手在第四场未耗尽 75 发弹链；这些分支仍只有单元测试，不应据本次日志声称实机已验证。熔岩/跌落/火焰也没有在实机中出现（只在单元/白名单测试覆盖）；实机环境伤害使用了 TNT。

## 6. 本地临时运行产物（不提交）

`run/world/tacztactical/tactical-trace.log`、`run/lead-client.out.log`、`run/lead-server.out.log`、`run/*.png`、`run/rcon-client.js` 等位于被 `.gitignore` 忽略的 `run/`。提交到仓库的持久证据为 `docs/live-tactical-trace.log`、三张裁切截图与两份分析/验证文档。

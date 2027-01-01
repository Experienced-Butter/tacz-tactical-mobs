# WALK 推进火力：r60 验收方案

分支 `astra/walking-fire`，基线 `3330fd8`，实现与测试 `4914ca8`。

## 为什么之前没打

`movement=WALK` 也用于停车，不代表有实际位移。r58、r59 两份可见战斗日志均未检出 `walking=true` 或 `TEAM_MOVE_START`。r59 的 `0ee5c0` 在 tick 244297、244551 仍有队长、机枪手、步枪手三人列队分配；244368 时步枪手距离 54.65、直射上限 42，244413 时机枪手距离 53.29、直射上限 46，都发生了 `NO_PLAN_ADVANCE`。分配本身也不等于移动开火。

`GunnerBrain.tick` 在竞技场优先交给阶段执行器，后面的 `advancePermit` 分支不是这些移动的执行点。正式 `ASSAULT_WALK` 依赖 MOVE 分配；不能假定本局走过该路径。原先 `TeamPhaseDirector` 在列队移动时压枪后直接返回，无计划长枪转移则默认 RUN；r59 新增的 `COVERING_FIRE` 只接受静止枪。给所有成员打开许可既不能解决提前返回，也会越过职责边界。

## 改动和不变量

1. 仅在既有竞技场对队、无正式计划的列队 WALK 和有指挥的 `NO_PLAN` 转移执行点补充机会。步枪手/机枪手在正常射程外、原有覆盖射程内，有静止可用长枪队友和双侧安全射线，才可为新转移选 WALK。伙伴在最多 24 tick 内让出普通转移和列队机会；高优先级防卫、换弹和撤离不让位。无配对、独存、无指挥和救援转移仍使用 RUN。不改变支援站、普通怪、短枪、正式计划及搜索的权限。
2. 同一焦点真实目视报告最多 20 tick；只看固定报告点，不访问隐藏敌人的当前位置。核验本人实际前进（水平步长 0.04–1.5，向报告靠近至少 0.03 且不低于步长 35%）、WALK、没有冲刺/跑步转向且有导航或有效的地形短步。卡住、横移、后退不算。开枪时重新检查队友、伤情、枪况、冷却、职责和射线。地形短步由移动控制器驱动，不能只看原版导航。
3. 静止和移动共用每队一份 `CoveringFire` 节奏。正常间隔 5 tick，原射手额外等 3 tick，每三发后间隔 16 tick。失败不占名额。移动枪冷却只允许原路线继续，不授权再射。移动者只发 `SUPPRESSIVE`，使用既有区域散布，报告线与散布后的真实方向均要避开遮挡与友军。具名精准射击的 ADS 规则不改。移动枪必须 TaCZ SUCCESS 且同型号装弹数减少，才记 FIRE；不经正式 `recordShot` 或短枪交接，不产生 TEAM_SHOT、保底或预存瞄准。

## 验证和实机观察

运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，最终 exit 0，7 个任务执行，164 套件 / 991 项，失败、错误、跳过均 0；新增 `WalkingFireTest` 7 项，未动旧测试。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`，SHA-256 `4190A760A1BBCD9FDC915696FBCD7BB8CD2597635EC57708E5779AE0CAF299D8`。

本分支没有启动游戏。单测用报告、位移、枪况快照和射线谓词验证策略，不代表已观测真实弹道。r60 在同档开阔地对战，分别按全场和蓝队三人推进时段统计 `event=FIRE result=SUCCESS` 中 `walking=true` 比例，另列 `aimSource=WALKING_FIRE` 子集。对应 `event=WALKING_FIRE` 是同一发的诊断，不可重复计数。按 tick 与 member 对齐，检查 `movement=WALK`、`intent=SUPPRESSIVE`、`reportAge<=20`、`roundsAfter<roundsBefore`、不同 anchor、位移和交替的静止 `COVERING_FIRE`。核对 RUN、错误回执和同 tick 重复均为 0。若符合条件的长枪推进仍无移动实弹，优先核查 `NO_PLAN_ADVANCE gait=WALK` 是否出现、伙伴可用窗口和 TaCZ 回调后弹量是否同步；不要放宽安全门或虚报开火。

## 主线集成与r61实机正例

主线 `94b46cb`/`6f7ad66` 合入，与wounded-peek合并后独立强制离线 `test build --rerun-tasks`：exit 0，**166套件/1000项**，0失败/错误/跳过；JAR995807字节，SHA256 `2981EA285409FA7070E54910B1ECB4DD316C7F9C55A3217BA4D331E6DCC77BFC`。

r61干净超平坦自然局 `docs/astra/visible-r61-walking-wounded-3b03be.log`：BLUE_WIN485，红2/蓝7，红撤退。全场 `FIRE=46`：AIMED20（全adsReady=true）、COVERING_FIRE18（静止队友区域压制）、DIRECTIONAL7（短枪近距）、**WALKING_FIRE=1**，`AIM_ADS_WAIT=0`。该发的真实日志（相对tick277337，squad3b03be）：红RIFLEMAN `757d17` 以M4A1在目标距离59.92（直接射程42）移动中发射 `walking=true, intent=SUPPRESSIVE, aimSource=WALKING_FIRE, spreadDegrees=2.60, roundsBefore=29`；同事件`mover=757d17`、`focus=e91636`、`anchor=28c431`、`reportAge=1`，证明行走者本人真实压制而非只有静止队友；`WALKING_FIRE=1`已经是实际正例，但频率很低，需多局确认为正常节奏问题还是配对窗口过窄。双方仍保持真实区域/ADS分离；r61红13发1中、蓝33发21中，蓝方大胜，行走压制本身不影响ADS精准弹的独立统计。

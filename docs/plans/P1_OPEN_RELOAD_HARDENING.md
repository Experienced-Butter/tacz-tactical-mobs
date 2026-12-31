# P1：OPEN_RELOAD 复出、撤销和实验边界

基线 `main 272cf24`。本轮没有开启 Minecraft。以下实机数字只来自已归档的 [M4 原始样本](../astra/live-m4-open-reload-success.log)，不是新版本的运行结果。

## 蓝队长没有再出弹：可证的主因是射程，不能据此给他补发命令

对 5924 行按 `event`、`squad=d73bc3`、`member=1d72de` 精确分组，团队 TARGET/DECISION 不要求 member；不要把敌方的 sector、覆盖者的 requester 或队长作为发令人混成换弹者的行动。

| 时间 / 原始行 | 结果 |
| --- | --- |
| 15113–15116，634–670 | 最后一发 M4A1 距离 38.93。旧焦点 `1d7a12` 在 15115 死亡，蓝方 TARGET 切到 `16a98d`，新目标距离 39.91。15116 直射/区域均 PASS，但 `nextShot=15`、`aimAge=1 delay=11`，未就绪。**换弹之前**已是 OVERWATCH，MG `9e9582` 是 SUPPRESS。 |
| 15117–15155，681–850 | 计划 15116（至 15164），`command=c1185828-0efa-4046-8c2a-6f47de55cf94 request=1`，截止 15157。15117 启动，15155 END COMPLETED 和 RELOAD_DONE，15156 第 853 行 OBSERVED 同栈 10→31。9/30 指弹匣，10/31 含膛弹。 |
| 15158–15165，858–896 | 15158/15161 的 DIRECT 复核属于 MG。15161 补发计划仍将队长列为 OVERWATCH，15164 到期，15165 全队 NO_ACTIVE_FIRE；本人 31 发、可射但双线 OUTOFRANGE。MG 虽双线 PASS 却仍有 NEXT_SHOT。 |
| 15170–15484，903–1646 | 15170 新 HOLD，15173 本人复核双线越距（927）。连同 15161 补发，结束后 8 次本人 TEAM_ASSIGN 全是 OVERWATCH，25 次本人 HOLD_REVIEW 全为 NO_QUALIFYING_LANE、center/area OUTOFRANGE。15327、15426 两次 PREPARE_GRANT 虽以队长发令，members 只有 MG。蓝队最后 FIRE 在 15484。 |
| 15196、15248，1019–1020、1210–1211 | 本人受伤 24→18.72→13.45，位置约 (25.25,62,99.78)。首伤晚于越距，不是授权中受伤样本。15240 死亡并解散的是**红队**队长（1179–1181），非蓝队长。 |
| 15165–19946，891–5916 | 236 个团队决策快照同一焦点：7 PLANNED、229 NO_ACTIVE_FIRE。对应本人 236/236 均 LINKED、31 发、fit/ready/live/still/canFire=true、aiming=false、NEED_AIM 与 UNSETTLED，direct/area 均 OUTOFRANGE。日志末为 19956（5924），不是每 tick 都采样。 |

部署时的 `BattleEnvironment` 是 BROKEN（如 887）；战中清墙不重置分类。`FireControl.range(role, environment)` 在此环境下队长 42、MG 46。用 15327/15426 的观测点 XZ (27.60,54.70) 与站位估算，队长从约 39.91 后撤至 END 约 44.97，惯性后约 45.14；MG 在 (26.43,97.57) 约 42.89。横距已足以排除队长，即使纯视线无遮挡也不够；这不是把 MG 或红方射线倒推给队长。`direct` 和 `pressure` 分别检查真实可见目标和新鲜报告点的距离，HOLD 复核允许 OVERWATCH 在未举枪时先查射界。没有证据证明清姿态导致永久拒绝。计划空缺时本地自卫仍须自己的可见射界与举枪。**没有记录到合法复出窗口**，不代表每个未采样 tick 或换个目标都已证明不可射。

## 运动与弹药对账

- `[15117,15155)` 38 个连续 MOVE 采样均 `sameStack=true reloading=true canFire=false movement=WALK_INTENT sprint=false navActive=false`。MoveControl 单步意图不是寻路器导航。用每条 TICK 加 END 的两位小数 XZ，按相邻点 `hypot(dx,dz)` 累加 38 段约 5.151 格，平均 0.13556 格/tick，最小约 0.072、最大约 0.150。`progressAtLastMove=5.01` 只算到 15154，不是 END 的总路程。没有双采样或 TPS 校准，不能推出真实秒速，也不开放 RUN 或强写 sprint。
- 蓝 MG 的 `FIRE SUCCESS` / `TEAM_SHOT SUPPRESS SHOT SUPPRESSIVE_BURST` / `OPEN_RELOAD_SHOT` 均是 15120、15124、15128、15132、15136、15140、15144、15148、15152。共 9 发，9 个不同 tick，直射 0；授予前和 15156 的发射不计。换弹者窗口和之后 FIRE/TEAM_SHOT 都为 0。实发不等于命中或量化压制效果。

## 本轮加固和验收分界

- `OpenReloadMode` 仅接受主开关 `-Dtacztactical.openReload=true`（静止）；同时另设 `-Dtacztactical.openReload.walk=true` 才步行。布尔值大小写不敏感，未设主开关、只设 walk、拼写错误、非法组合和非 arena 均 OFF。类加载读取，切组重启服务端。启用战术日志时每个 arena 新指挥一次 `OPEN_RELOAD_MODE`，包括 OFF；不输出属性原文。无新配置文件、无生产默认启用。
- `blocksFire` 只依赖当前租约；`cancel()` 清 active，结束不创建新职责，`finishOpen` 停本租约并压低姿态，不覆盖危险避让/CQB。`awaitingRearm` 只锁下一次开放后撤。旧运行时见同栈高弹就丢失跟踪，即便策略因换容量/型号而拒绝退款；现在以策略的实际 spent 状态为准。未观测到原栈、原枪、原容量停止装填且超阈值，不退款。
- 旧物理账只按 gunId 判定，替换同型号满枪可能误报 RELOAD_DONE。现在只对已接受的开放装填额外核对手中对象身份、型号、容量、匣弹范围与起始 tick；失配不能记成功，即使替代枪仍在装填。战术撤销、解散不会取消 TaCZ；单人的物理凭据不含命令或租约，结算或丢员后回收。普通换弹没有改门槛。成员执行前补验枪锁、健康、压力及机动冲突，避免队级采样后状态已变仍发步行意图。
- END 补 plan/started/blocked；OBSERVED 补 matched/blocked、当时职责、plan、可射/瞄准、位置、角色射程、是否原焦点、最近报告水平距离。仅诊断，不查询隐身敌人或新增射线，不能把 observedXZ 当作直射授权。实际复出仍要求同成员新鲜 `FIRE SUCCESS` 对应合法 `TEAM_SHOT` 和职责，不能只看 OBSERVED。

| 类别 | 已有证据 | 下一步实机（由主代理单独执行） |
| --- | --- | --- |
| 正向 | 旧版 M4 步行、增弹及掩护实发；新测试只验策略、射程和记账 | 对照 OFF / 静止 / 步行。BROKEN 下选择有约 6 格以上距离余量的初始窗口（如 30–34 格），保留真实枪线、同伴余弹和后撤路线。收集同枪增弹后新职责、实际 FIRE 与 TEAM_SHOT；不人为赋予授权。 |
| 覆盖、伤害、压力 | 策略用例覆盖 NO_COVERAGE、UNFIT、失去回执。旧局 NO_COVERAGE 是拒绝，不是已授权撤销 | 真实覆盖射线丢失、射手 LAST_SHOT 停顿、换弹者受伤或承压；检查 END 后无旧租约 MOVE/SHOT。可能先由整体计划以 lane_lost、gun_or_health 等结束。 |
| 超时、计划与队长 | 纯策略独占截止、错命令、换计划、旧回调、丢帧；旧局红队长死时未持有该租约 | 实际装填超过截止，或计划/焦点先失效，或持租约期间同队队长阵亡。区分 TIMED_OUT 与更早的 lease_roster_or_focus；解散后只期待个人 RELOAD_DONE/INTERRUPTED，不期待旧指挥 OBSERVED。 |
| 同型换枪与步态 | 身份和容量用纯对象验证；旧步行只有一次正例 | 真正换同型枪/改附件/中断，核对两账。空仓和战术低弹各至少三次静止/步行，双采样、TPS 和脚下安全复核；未验证更快步态。 |

## 主代理对加固版的实机复核（尚未取得新的复出样本）

强制重跑：107套件682项，exit 0。随后在人工岛实验存档恢复端部掩体、真实部署`line_infantry`镜像，开战后清除内部掩体；同一专服JVM开启`-Dtacztactical.openReload=true -Dtacztactical.openReload.walk=true`。原始记录 [live-p1-hardened-walk-4746.log](../astra/live-p1-hardened-walk-4746.log)。

- `OPEN_RELOAD_MODE=2`，两队各自指挥对象均在真实开战时记录`mode=WALK_INTENT,minWindow=20,maxTicks=40,gain=6,maxTravel=10`，证明fail-closed模式解析与只读启动日志在专服生效。
- 本局运行到约4746 tick手动停服仍ONGOING：红5蓝5，红70.37/168蓝78.50/168，红77发15中蓝114发17中，FIRE191、DAMAGE60、DEATH4，普通reload0。战斗正常，默认/实验边界没有破坏射击。
- `OPEN_RELOAD_REQUEST=0`，因此没有本版新的GRANT/TICK/END/OBSERVED样本；本局没有自然出现“低弹且另有一名真实固定覆盖者”的窗口，不能把旧版成功冒充为本加固版成功，也不能宣称复出已证。P1的复出/撤销实机目标仍待继续。

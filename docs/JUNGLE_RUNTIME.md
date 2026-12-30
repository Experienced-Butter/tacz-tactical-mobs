# 密林战术：服务端接线与离线验收

本轮为原项目内独立原创实现，沿用工程许可证。不复制或分发第三方寻路、枪械、动画代码或资产。下述 trace 为应观察到的字段和顺序，并非新一局实机记录。

## 部署与信息边界

`ArenaDirector` 先按双方教条各取一次模板，验证非空且等员；调查、排除玩家位置、确定连通站点后，`BattleEnvironment.assess(map, site)` 评估两队之间的走廊。`TacticalRoster.adapt(template, environment)` 不重抽、不增员。角色数必须与各自站点数一致才能部署。双方 `Encounter` 与 `Match` 共享一个不可变环境，`stop` 清掉 match 后 `environment()` 返回 null。普通遭遇和旧档默认 OPEN，竞技场不写入普通遭遇存档。

真实目击和受击方向不是同一种信息。`engage` 启动本队交战时钟，竞技场开战倒计时和接敌前巡扫不计入停滞。`SquadManager` 在有目标的活动 tick、发令之前采样。`confirmedHits` 增长才刷新 `lastHitAt`，开枪、换弹、伤员及对方剩余血量均不算进展；未命中过从 `engagedSince` 计。普通存档的累计命中作基线，回巡逻重置时钟与轮次，不抹掉成绩。`lastSeen` 非空且 `seenAt` 合法才接受视觉时间；单独的 `clue` 不能刷新目击。玩家离线恢复只平移战略时钟，不把旧射击样本变新。裁判统计双方存活和血量，队长决策只用己方快照。

## 指令与执行

`SquadTactics` 在到期 tick、每十 tick 的错峰复查或待验证撤离路线期间检查，安全留守优先。快照含己方实际角色、队长、均血/最低血量、危重人数、上一条已送达未到期指令、轮次、搜索、距目击/命中间隔和是否受压。成员未加载时推迟判断，不当作阵亡。已核准的整队撤离由原状态机接管，不续发战略令。未找到安全后方时原地警戒 60 tick。队长死亡清令，无人接任；无队友时不递增轮次，按独立节拍复查。

普通战略令延迟 5 tick，送达包含首 tick、过期不含末 tick；40 格内已加载且存活的队长才可授权。CLOSE 下标准五人及以上四教条均含队长，近距职业以突击、霰弹为主。健康且近期目击时先 SUPPRESS 再 FLANK，激进每 30 tick、其余每 36 tick。搜索或距目击超过 80 tick 时 FLANK 搜扫与 OVERWATCH 整队交替；目击仍在但超过 160 tick 无确认命中时改为压近与掩护，受压可先掩护。低血或严重减员优先防守。BROKEN 使用 36/48 tick 节奏；OPEN 保留旧三拍、射程及掩体用途，仍受安全与编组条件约束。详见 [策略契约](JUNGLE_STRATEGY_CONTRACT.md)。

仅已送达且 `advance=true` 的机动角色受命推进；压制期全员 STATION，侧翼期远处突击手 RELAY、霰弹手 ADVANCE，步枪、队长和机枪留守。无有效指挥时近距角色仍可自行接敌。RELAY 只作中转，不能探头。换令时允许已开始的动作安全回撤；失去射界、掩体失效、危重和危险接管优先。STATION 的 CLOSE/BROKEN 寻路成本上限分别为 5/8。CLOSE 突击、霰弹偏好 7/5 格，射程上限 21/12；步枪与队长 32，机枪 36，狙击与赏金猎人 44。仅支援组在压制或掩护侧翼时使用长压制；机枪及整队撤离沿用专门规则。突击手在 CLOSE 非压制时至多三发，不超过探头预算。冲刺禁射；仍须满足真实目视、枪械状态、警告、友军和采样射线检查。TaCZ 只有 SUCCESS 计实弹。

## 复核修复与追踪

- 移除倒计时结束时提前启动的停滞时钟，处理首个竞技场样本已有命中、旧统计基线和暂停后的视觉间隔。排除不匹配、未签发、撤离及留守中的待送达指令。
- 换目标保留本队交战时钟与命中进度，清除旧目标的视觉时间、坐标及授权。OPEN 中仍按有效武器报告优先压制已识别狙击手（`weapon_advice`），不抢占受压、搜索和防守判断；过期情报不生效。
- 独立状态不再调用会清空受压与调度时间的全量重置；按 40 tick 复查。撤离清除分组授权，战略轮换不能覆盖撤离命令。
- 修复无合格驻守点时火力组即使超射程也会无限停步的分支：非 OPEN、非防守的整队停驻拍只在送达时尝试一次。需无掩体任务、未受伤、80 tick 内真实目击、距离超过偏好加 4 且自身没有射程内目视。只向上次目击方向取 4 格参考点，投影到连通干地后距自身不超过 5 格、至少改善 1 格才交给原导航 WALK。无合格点就停步，不用受击方向代替目击，不跟随侧翼冲锋。路径与动态安全仍由 [导航执行器](JUNGLE_NAV_FIXES.md) 复核。
- 开启追踪后按 `TERRAIN_SURVEY → TERRAIN_PLAN → STRATEGY_ROSTER → ARENA_START → ARENA_COUNTDOWN_START → ARENA_FIGHT` 核对环境、摘要、cqbWeight、双方 template/roles 和编号。摘要中的内层等号在 trace 会转成下划线，例如 `summary=CLOSE,cells_…`。接敌后检查 `ORDER` 的 `issuedTick/deliveryTick/expiresTick`、`environment/tempo/order/reason/cadenceTicks/advance/coordinated/maneuverRoles/baseOfFireRoles` 和 `ticksSinceSeen/ticksSinceHit/critical/meanHealth/minHealth/searching`。健康近期目击的典型顺序是 `close_cover → close_bound`；线索搜索可先见 `sweep_contact`。`CONTACT_SWEEP`、`SUPPORT_STEP` 只说明提交目标，不证明抵达；结合 `TERRAIN_PATH/BLOCKED/RECOVER`、`COVER_UNAVAILABLE`、`PEEK_CANCEL` 和 `FIRE` 核对实际动作。队长丢失看 `COMMAND_INTERRUPTED`，有旧令时还应见 `COMMAND_CLEAR`；不应伪造独立状态的 ORDER。

## 验证边界

最终离线执行 `.\gradlew.bat test build --offline --console=plain`（exitCode 0）：**41 个套件、333 项全部通过**，失败 0、错误 0、跳过 0；其中原有 267、运行时密林专项 28、导航加固 12、策略核心最终 26（实机森林快照校准 CLOSE 后新增 3 项）。最终 `build/libs/tacztactical-0.1.0-alpha.1.jar` 为 **395,957 字节**，SHA-256 `690B27C6D956E2E9639C221AB14BC65869E103AE949F236CB3FA6BAD84BCABAE`，不含新增测试类或第三方内部类。Gradle 仍提示存在未来 9.0 不兼容的弃用用法。

专项 `JungleStrategyRuntimeTest` 使用真实运行时对象、合成掩体和可控己方健康采样，不启动世界。最终实机已在原始极密森林和湖岸自然地形复测：极密林被评估为 CLOSE，原无 CAPTAIN 的 fire_support/overwatch 均发出交替压制/机动令，两场 381/556 tick 分胜负；交换流派蓝方 fire_support 获胜。湖岸评估为 OPEN，保持旧教条轮转，一局 689 tick。完整战果、编制、距离、日志限制见 [LIVE_JUNGLE_STRATEGY.md](LIVE_JUNGLE_STRATEGY.md)。这些是小样本，仍不能替代平衡/7人以上/多玩家/长时性能验收。

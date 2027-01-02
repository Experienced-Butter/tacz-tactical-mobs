# R104 01 复核与诊断 · 2027-01-02

分支 `astra/r104-assault-stalemate`，隔离树 `.astra-worktrees/r104-assault-stalemate`，基线/当前 `bc6e5ea`。阶段验收：定位候选断层，代码未改、未跑测试。只新增本记录及 STEPLOG。

## 对局证据

`docs/astra/visible-r104-12v12-assault-mirror-95c021.log`，相对 t = tick − 768116（比赛开计 t30）。PowerShell 按 event/member 汇总并逐行复核 L7256–7279、7652–7669。扣除前 20 个阵亡者还剩以下四名；以下为末次可见快照，不把 3 千 tick 无个体快照推断成枪态不变。

|成员|最近枪态与位置|行为|
|---|---|---|
|红 20b435 步枪 slot1|L7181 t2204 HP6 fit=false canFire=true rounds=29（之后还开了三枪）；-15.44,67,-18.30|退 t1553→后 t1594→坚守 t2206；t2273/2279/2283 FIRE，L7264 wounded=true、aiming=true、visibleTarget=true、SUCCESS，目标 f6bc62；到玩家击杀位置一样。|
|蓝 859e8d 突击 slot7|L7256 HP3 fit=false Glock17 17 发；37.34,67,-33.02|退842→后910→坚守2285。|
|蓝 04235c 霰弹 slot8|L7257 HP3 fit=false M1014 6 发；37.68,67,-25.57|退1236→后1315→坚守2285。|
|蓝 aec476 霰弹 slot9|L7258 HP24 fit=true M1014 6 发；31.77,65,-22.87|未伤，L7263 t2281 SHORT_RANGE_INDEPENDENT ADVANCE，距47.46、outer=10.42，是意图非位移。|

蓝三人 t2264 L7227–29 均 aiming=false、aimAge=-1；t2281 均 reload=false、canFire=true、direct/area NOT_SAMPLED；均无 FIRE，HP 和为最终 30。红队长 t2206 阵亡，蓝队长 L7267 t2285 死于 RIVAL。红刷新焦点 859e8d 但 NO_REPORT；蓝焦点 20b435 一度有 age5 报告却 NO_COMMANDER，后失报。L7274/7658 两次最近水平距离 47.44、三对 near=0、NO_CAPTAIN，红蓝 t2305/2301 进入 SEARCH，未见有效推进。后段只有团队采样、搜索开始和破局拒绝，不能证明每人逐 tick 的 LOS、ADS 或地形卡点。无狙击，不支持把瞄准卡死当本局根因。

500t FIRE 分桶红 9/22/15/5/4、蓝 35/25/3/6/5，其后零；最后 AI 开火 t2283。3079t 无死亡后，L7664–67 t5364 玩家弹伤46.88→PLAYER_ENGAGED→DEATH attacker=PLAYER→BLUE_WIN playerInvolved=true ticks=5334，非自然胜。TEAM_COMMAND_GAP 20，SEARCH_ADVANCE 28 最后 t2206；FORCED_ADVANCE **4** 条 t1922/1956/2156/2191（2122 非结束）。STALEMATE_BREAKER 20，L7653/55 双方 idle=3000 attempt=71 DEPLOYMENT reason=no_eligible_gunner，非 no_safe_route。

## 机制与下一步

`StalemateBreaker` L210–254 仍在调用 `EndgameSearch.observe/lead`，HISTORY/DEPLOYMENT 是导航线索，不是报告；每40t重试、相同拒因400t节流。没有 ENDGAME_SEARCH 字面事件；普通 sweep 发 SEARCH_ADVANCE（GunnerBrain L235–268，仅 leg 启动且有合格地面/Front），独立 ENDGAME_SCOUT 限静止健康狙击手。本局不缺方向，缺执行者：available L95–112 排除 CLOSE 和不适战成员，GunnerBrain L42–51 更先执行 WoundedCombat L108–115 原地守备并中断破局；健康近枪的 ShortRangeCombat L219–234 失去有效接触也不保证推进。没有证据能判定 aec476 的普通 searchGoal 具体因哪块地形失败。无队长/无报告的团队门与近距扫描不能生成射击许可。

下一步：仅在无指挥冷场补漏，健康近枪优先、全队最后坚守才允许伤员有限步行，接回现有 CheckedWalk；不改 200t、固定 Front、角色常规权限、狙击、实弹与收据。范围 StalemateBreaker、GunnerBrain、必要的 WoundedCombat 只读状态与新测试。风险：地图无安全路时仍可能停步。可交接：是，证据及入口如上。

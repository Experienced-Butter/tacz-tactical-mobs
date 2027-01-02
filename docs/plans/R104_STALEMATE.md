# R104 无指挥残局僵持：分析、修复与实机复测计划

## 证据底稿
- 对局 `docs/astra/visible-r104-12v12-assault-mirror-95c021.log`；assault 镜像 12v12（1 CAPTAIN、5 ASSAULTER、4 SHOTGUNNER、2 RIFLEMAN），无狙击/MG；红 `95c021`/蓝 `1f22c2`。
- 死亡：最后 AI 死亡蓝队长 `f6bc62@2285`；红队长 `733fee@2206`；红步枪手 `20b435` 于 t5364 被 PLAYER 击杀（`attacker=PLAYER sourceSquad=-`，随后 `ARENA_PLAYER_ENGAGED players=1 evidence=player_damage`）。`ARENA_RESULT ticks=5334 winner=BLUE_WIN redAlive=0 blueAlive=3`，结束非自然。
- 2285→5364 约 3079 tick 无死亡、无 AI 开火（最后 AI 开火 t2283）；FIRE 分桶红 9/22/15/5/4，蓝 35/25/3/6/5，之后为零。
- 幸存者：红 `20b435` HP6、fit=false、canFire=true、29 发，`(-15.44,67,-18.30)`；蓝 `859e8d` HP3 Glock17 17 发 `(37.34,67,-33.02)`、`04235c` HP3 M1014 6 发 `(37.68,67,-25.57)`（均 WOUNDED_LAST_STAND）；蓝 `aec476` HP24 M1014 6 发 fit=true `(31.77,65,-22.87)`。最近水平距离约 47.44 格，`PROXIMITY_SCAN gate=NO_CAPTAIN OUTSIDE_ENVELOPE near=0`。
- `STALEMATE_BREAKER=20`：`FORCED_ADVANCE` 4 次（t1922/1956/2156/2191）；t2485 起 attempt=1→71，source HISTORY→DEPLOYMENT，reason=`no_eligible_gunner`；`TEAM_DECISION_TRACE stage=GATE status=NOT_RUN reason=NO_REPORT`；`ENDGAME_SEARCH/ENDGAME_SCOUT=0`。

## 根因与修复（`81d73ce`）
- 原破局器对非狙击者只接受 `available`（fit 且非伤员），最后坚守者被 `WoundedCombat` 早返回抢占；健康近枪 `aec476` 在失联后不会自动搜；无指挥/无报告又锁住团队射击许可。于是目标坐标虽有，没有能走的人。
- 修复：冷场且无指挥时允许受检 WALK 借给 (a) 健康近枪（无健康非近枪队友时）或 (b) 全队其余均最后坚守时的非狙重伤最后坚守者；`GunnerBrain` 对已进入 LAST_STAND 的重伤者先执行破局 offer，失败/接触即回落守备。`ready` 增查真实可见 `CombatTarget`，`coldWalker` 遇接触、威胁、受击、冷却、装弹、换弹等一律拒绝；只移动与转头，不产生射击许可/报告/收据。
- 保留：200t 整队计时、40t 重试、单人轮转、固定 Front、后翼搜索、CheckedWalk 路径安全与到达复核、20t 后方稳定、角色常规权限、狙击手资格和旧测试。

## 测试与实机复测
- `LeaderlessSearchTest` 5 项：健康近枪+孤身坚守者选择不授予视线；全员伤员时只有最后坚守者可轮转；队长/长枪/健康装弹者保持原角色；真实接触/本地视线/报告立即交还守备；枪态/危险门不可穿越。全量 197/1255 全绿。
- 主代理待做：重启服务端到新构建；同编成 assault 12v12 镜像，以及必要时的定向残局；用 trace 核对 `STALEMATE_BREAKER channel=LAST_STAND/CLOSE_SEARCH`、`ENDGAME_SEARCH/ENDGAME_SCOUT`、真实位置变化、重新接敌后的真实 FIRE/DAMAGE、自然 ARENA_RESULT；`playerInvolved` 必须为 false，玩家不得出手。若地图无安全路仍停，记录为未解边界。

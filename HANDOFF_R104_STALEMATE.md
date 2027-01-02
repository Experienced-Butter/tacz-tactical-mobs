# R104 无指挥残局僵持 · 最终交接

## 目标与验收
调查第 3 局 assault 镜像 12v12（红 `95c021`/蓝 `1f22c2`，`docs/astra/visible-r104-12v12-assault-mirror-95c021.log`）在双方无指挥后约 3079 tick 无死亡、最终由玩家击杀红步枪手 `20b435` 才结束的问题。用户确认“第三轮最后一个人是我杀的，不是蓝队杀的”。

## 复核结论
- 终点日志：t5364 `DAMAGE/DEATH member=20b435 … attacker=PLAYER sourceSquad=-` → `ARENA_PLAYER_ENGAGED players=1 evidence=player_damage` → `ARENA_RESULT winner=BLUE_WIN ticks=5334 redAlive=0 blueAlive=3`。最后 AI 击杀是蓝队长 `f6bc62@2285`；红队长 `733fee@2206` 已死。r104 不是自然终局。
- 末段四名幸存者（相对 t=tick−768116）：红 `20b435` 步枪 HP6、fit=false、canFire=true、29 发，位置 `(-15.44,67,-18.30)`；蓝 `859e8d` 突击 HP3、Glock17 17 发，`(37.34,67,-33.02)`；蓝 `04235c` 霰弹 HP3、M1014 6 发，`(37.68,67,-25.57)`；蓝 `aec476` 霰弹 HP24、fit=true、M1014 6 发，`(31.77,65,-22.87)`。三者 `WOUNDED_LAST_STAND`；`20b435` 在 t2273/2279/2283 仍真实开火击杀蓝队长，随后不再有射击。t2281 蓝三人 `aiming=false/aimAge=-1/reload=false/canFire=true/direct=NOT_SAMPLED`；日志不足以断言每人逐 tick 的 LOS/ADS。
- 机制：`StalemateBreaker` 有 HISTORY/DEPLOYMENT 目标、attempt 跑到 71，但 `available` 排除 CLOSE 类与不适战成员；`GunnerBrain` 先走 `WoundedCombat` 并中断破局控制器；健康近枪 `aec476` 失联后 `ShortRangeCombat` 不保证推进；无队长（`NO_CAPTAIN`）与无报告（`TEAM_DECISION_TRACE reason=NO_REPORT`）使团队门无法给射击许可。缺的是能执行导航/推进的人，不是缺方向，也不是 r102 式的瞄准卡死。

## 已完成改动（`9807139` → 主线 `81d73ce`）
- `WoundedCombat.lastStand()`：只读暴露 `Mode.LAST_STAND`。
- `GunnerBrain`：仅对 `arena && lastStand() && critical(p)` 且已有破局 offer 的成员，先尝试 `breaker.execute`（真实 CheckedWalk）；本 tick 无 offer/遇敌/被拒即回落到原 `WoundedCombat.tick` 守备。
- `StalemateBreaker`：抽出 `armed` 枪态门；无指挥且冷场时，`coldWalker` 允许 (a) 健康近枪在无健康非近枪队友时，或 (b) 全队其余均最后坚守时允许非狙重伤最后坚守者，借同一受检 WALK 搜索；须装弹/解锁/未换弹/冷却/受击威胁/位置/无接触等全过。`ready` 增验真实 `CombatTarget` 可见+在视野内的 contact 则交还守备；保留 200t 整队计时、40t 重试、轮转、Front/后翼、真实地面路径与到达复核。不新增开火接口、不写报告/收据。
- `LeaderlessSearchTest` 5 项，旧断言未改。

## 检查与实际结果
- 中断前代理本地：196/1249 全绿（未提交）。主代理独立强制：隔离树 exit 0 196/1249；主线合并后 exit 0，197/1255，0 失败/错误/跳过，JAR 1,185,450 字节，SHA-256 `CEEAFD6456F157D1C67EF2F1C07B166419C548366357C08638D89B1451E6457A`。
- 中断原因：平台 `INVALID_REQUEST`（步骤 28，turns=1），不是上下文满；不冷恢复。

## 剩余工作与第一步
1. 用主线新构建重启服务端，实机复测 r104 同编成 assault 12v12 镜像，或定向复现“无指挥+双方 WOUNDED_LAST_STAND+健康近枪失去报告”的局面；在 trace 核对 `STALEMATE_BREAKER channel=LAST_STAND/CLOSE_SEARCH`、`ENDGAME_SEARCH/ENDGAME_SCOUT`、真实位移、重新接触与 ARENA_RESULT 是否自然产生（不得再用玩家伤害）。
2. 若地图无安全 CheckedWalk 路径仍会停下；这是已知边界，需要地形/路径层后续诊断，不可伪造位移或放宽安全。
3. 该修复不覆盖全伤狙击队专规、也不直接解除无指挥团队门对“射击许可”的限制；它只给受约束的推进执行者。
4. 不 push、不改旧断言；待 r105 返回后合并复建。

## 约束与教训
玩家击杀必须与 AI 击杀严格分开记录；`playerInvolved=true` 的局不算自然结束。不要将 70 余次 STALEMATE_BREAKER 尝试当作有效推进，要看真实事件/位移/结束来源。

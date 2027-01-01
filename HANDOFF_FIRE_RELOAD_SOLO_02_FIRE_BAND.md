# 02 开火与距离 · 2027-01-02 +08

**最终状态（2027-01-02 +08）**：`.astra-worktrees/fire-reload-solo-c` / `astra/fire-reload-solo-c`，`b397e05` → `045cdeb`。FireControl 与 TeamPhaseDirector 逐人检查任务及姿态，短枪按真实射程与枪线判断，保留起瞄重试；TeamPhasePlanner 对放弃既有枪线的盲移计分，恢复路线用 routePurpose 区分实际几何与旧接口。队长前屏保护及兼容接口仍有保守限制。两例旧回归已消除，全量 exit 0，183/1143 全过，见 [验证](HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。无源码草稿；接手先实测移动者禁射、同队空闲者扣弹和射后再进。以下仅为历史记录。

复核 B（astra/fire-reload-solo-b 同名树，基线/当前 b397e05）：Director 对 MOVE/FLANK/DECOY/EVACUATE/RELOAD、撤离、探出、归队、OPEN、恢复 mover 等逐人拦截，FireControl 直射和压制共门，移动压制仅由已有路径请求。个人警戒/恢复非 mover 先于驻点与降枪。ShortRangeCombat 先用真实射程和枪线停步，Planner/Director/Recovery 取消距离带的硬拒，保留安全门与打分。草稿编译 exit 0；本次修订未验证未提交，下一步跑旧断言并检查软化边界；可直接接手。下文是历史。

astra/fire-reload-solo，.astra-worktrees/fire-reload-solo，基线/当前 b397e05。草稿 GunnerBrain.tick 去八格停火门，个人 clearShot、静止开火；TeamPhaseDirector.occupied 与 FireControl.fire 初步逐人拦截。未编译未提交；不适合合并。可直接接手：是，先补 RELOAD/DECOY 和压制通道，仅放行原授权的移动压制，确认 station/longGuns 处于驻射而非移动时仍可用。

待改：TeamPhaseDirector.execute 空闲/OVERWATCH 与恢复非 mover 不能一律 lower，仍不得伪造支援收据；ShortRangePolicy.decide L77、ShortRangeCombat L237–301/333 按 actual range 与真实枪线、冷却决策，不能打后钉死；TeamPhasePlanner 195–196、TeamPhaseDirector 476/567/580、RecoveryManeuverPolicy 161/180/182/216 去硬 band，保留近敌保护、队长屏线排序、安全、ETA、floor。旧断言不动，未跑验证。

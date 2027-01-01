# 逐人战斗修复 · 集成与验收 · 2027-01-02 +08

`.astra-worktrees/fire-reload-solo-c` / `astra/fire-reload-solo-c`，`b397e05` → `045cdeb`。离线通过，尚未实机。可由主代理直接接手，无未提交源码。先审 [改动与集成说明](../../HANDOFF_FIRE_RELOAD_SOLO.md)，合入源码与独立文档提交，再串行复跑 `gradlew.bat test build --offline --console=plain --rerun-tasks`。本树 exit 0，183 套件、1143 项、0 失败/错误/跳过；[验证与产物](../../HANDOFF_FIRE_RELOAD_SOLO_03_VERIFICATION.md)。

| 目标与改动 | 主线实机验收（待执行） |
| --- | --- |
| 空匣兜底：FieldReload、FireControl、GunnerBrain、TeamPhaseDirector | 无掩体、被占、危险、直线近但实路 >3 时原地请求；有安全短路且无移动冲突时入掩后请求。确认 TaCZ 装填开始、结束和弹量增加；打断后不得反复寻路。低弹有射机先打。 |
| 逐人开火：ShortRangeCombat、ShortRangePolicy、TeamPhasePlanner、RecoveryManeuverPolicy 及上述入口 | 同帧对照 MOVE/换弹/探头者和空闲队友；前者不新增射击，后者可停步瞄准扣弹。短枪看起瞄两 tick 重试、射后冷却和无 LOS 再进，不得卡在收枪循环。核查近敌、友军遮挡、配额与既有压制例外。 |
| 独存队长：Encounter、SquadManager、个人入口 | 先保留一名伤员或离链队友，确认不解散；再只留活队长，BROKEN 41.97 格清晰枪线查 FIRE 与弹量下降，42.01 格不得越界。连续观察团队租约释放、无新 TEAM_PHASE/NO_TEAM 循环、目标保留、无射机寻掩及空匣兜底。 |

新增 FireReloadSoloTest 11 项只验证规则和状态；真实移动、枪械与长时运行仍须按表复核。对照 r85 场景，同时关注 CaptainScreen、HillBound、SupportStation，检查真实收据而非名义机会。

# 竞技场多狙击：独立副目标开火

## 判定依据

主线提供的 r99（`docs/astra/visible-r99-12v12-allfixes-d8316d.log`）和 r100（`docs/astra/visible-r100-12v12-allfixes-5c3a80.log`）各有 11 次 split，旧入口个人实射分别为 0、1 次。split 只表示分配，既非命中也非已经完成 ADS。r99 可见仅持续数 tick 的分配，M700 则有 27 tick 起瞄样本。目标是消除不必要的 watch 和重配中断，不保证每次分配都开枪。

## 不变量

1. 有团队主目标和敌队、至少两名存活狙击手及两名候选敌人，才做副目标分配。只有本人空闲、已警告、健康、无威胁/压制/冲突、非换弹/移动且枪态合格时才提供副线；团队正在使用本人的火力时不得抢占。普通防务仍走原逻辑。
2. 每 tick 只从本人的真实可见、视锥内、实际射程内、友军与方块不挡的体点取样。当前 tick 建议绑定团队焦点和敌队。搭档中断时只能延续上 tick 已持有的同一条安全副线，瞄龄上限 40 tick；搭档恢复时仅在覆盖数不下降且不丢原有主线时优先保留。本人丢线、换目标或断帧不能借用旧瞄龄。
3. `SniperPositioner` 保留错峰，切换时降枪，个人时钟与主目标时钟互斥。`FireControl.fireSniperSecondary` 不查普通 watch，但查当 tick 个人权限、实体身份及存活搭档，转入同一 `fire(..., personal)`。不改 ADS、枪械服务、延时复验、体点和散布后枪线、TaCZ 或伤害逻辑。副线不调用写团队观测的 `clearShot`，不发团队收据，不替换团队焦点。分配器原有的同 tick 各自推荐缓存与开火记账分离。

## 验收

- 离线：`gradlew.bat test build --offline --console=plain --rerun-tasks`；见 `HANDOFF_SNIPER_TARGET_FIRE_03_VERIFICATION.md`。27 只用于回归样本，实际延时由原枪械与建议计算。
- 主线实机：复现 r99/r100 同编成 12v12，按队伍、射手、时间和 `victimAim` 关联 `SNIPER_TARGET reason=split` 与 `FIRE personal=true result=SUCCESS`，排除中途 return、换敌或主目标变化；统计多局有持续合法射线的窗口，勿以日志行数代替命中率。
- 逐次核对 ADS、枪态、M700 射前射后弹量、弹道与实际伤害事件（允许正常脱靶），以及失线、友军穿线、换弹、受伤、行动或只剩一名狙击手时的停止/回退。检查团队目标、报告和 `TEAM_SHOT` 不被副线写入；MG、单目标错峰及终局继续运行，无新增长期停火，确认自然结束。

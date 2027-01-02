# R105｜line_infantry 镜像复测清单

对照 `docs/astra/visible-r105-12v12-line-infantry-mirror-aa029c.log`，按 squad 分组、按 member 归一 UUID，区分首行相对时间和 ARENA_RESULT 时长。基线 50dfa46，修复 3243e3d。详见根目录 HANDOFF_R105_LINE_RED_01_ANALYSIS.md。

1. 集成后重跑离线全量并在 BROKEN 平原开 12v12，同为 line_infantry：每方队长 1、MG 2、狙击 2、步枪 4、突击 3。无玩家介入，保留原始完整 trace，自然结算；建议换侧多次区分地形与出生差异。
2. 首名重伤前后对齐 WOUNDED_RETREAT、NO_ROUTE/REAR、TEAM_RECOVERY_MOVE_DENY/GRANT、ARRIVED/END。当仍在指挥半径、已停稳且无其他危险时，检查有无 `settledCasualties>0` 的健康成员新机动，路径是否真正抵达并重采样。仍在退、掉队、缺员、危险、低于最小人数时不能借伤员凑数。无可达安全位置不能强行签发。
3. 分别列四步枪和两 MG 的首次/末次位置、搜索前后 SIGHT、DIRECT_SAMPLE、TEAM_ASSIGN、AIM_READY、FIRE、弹量和伤时，核对有无长期滞留、满匣零发、长瞄不开或反复退掩体。若仍出现，先区分没有机会与有合法射界仍不执行；后者补精确拒射分支追踪，不能拿 canFire 代替 LOS、配额或射击授权。
4. 核对能自然结束、无持续互相停火、无穿墙/友伤门退化。成功标准是有效机动不再单因已确认停稳伤员被拒，非强求所有成员开枪或固定某方获胜。本分支未实机。

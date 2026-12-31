# P4 共享掩体验收夹具（离线设计，非实机样本）

旧的 `CQB_END reason=clear_or_unlinked` 把失联和撤开混在一起；`AIM_WAIT targetDist` 是脚到瞄点的三维距离，不是冲突门限。新诊断只记录已有物理判定，不把敌人位置写到感知或枪线。

1. 用有地形图的 arena 和真实互敌队伍，保持两队队长存活、队员在指挥范围且人数达标，无撤退/危险。先建立真实焦点，选已正常拔枪、有弹且非警告阶段的双方各一人，其他队员离开射线。记录实体与队伍身份、开始 tick。不要手写订单、注入目击或关闭安全检查。
2. 平地上选地图内已有的两格高硬柱，以柱底为相对 `(1,0,1)`，一次性布置双方脚点 `(0.5,0,0.5)`、`(1.5,0,0.5)`，相向、同高、直线不穿柱，后方保留干燥可走格。此后不再传送。阻射对照换成柱子两侧 `(0.5,0,1.5)`、`(2.5,0,1.5)`，不得穿柱；无柱、无身体接触、无既有藏点的平地对照不应签令。
3. 同一局按队伍、plan、成员及 opponent 关联 `CQB_PLAN`（队长、status、until，名义期 12 tick，可能提前结束）→ `CQB_CONTACT reason=COMMON_OBSTACLE`（水平 ≤2、|dy|≤1）→ `CQB_* stage=assigned`。`BODY_CONTACT` 与 `ASSIGNED_HIDE` 单列，不能冒充共同硬柱。分开统计以下结果：
   - 撤开：核对移动者与出口、连续坐标及 `CQB_PAIR_END reason=separated` 的实际距离；同令全部旧冲突对实测越界才有 `CQB_END reason=separated elapsed=…`。越界本身不能证明是谁主动撤开的，仍须排除外力、人工传送。只丢了藏点或实体不可用不算。
   - 射击：要求同令同近距成员 `CQB_CLOSE_FIRE stage=attempt result=SHOT/LAST_SHOT` 并交叉核对后端实射回执、弹量或伤害来源。`TEAM_SHOT`/`DAMAGE` 若有须另核对射手、目标与 tick；远处支援枪、计划、WAIT 不计近距实弹。未核实近战分支，不承诺近战效果。
4. `CQB_REJECT` 区分危险筛空、队伍不足或规划器拒绝；`command_lost_or_withdraw`、`team_unlinked`、`reassess`、`contact_unconfirmed` 均不能单独算解除。没有任何日志时先确认 arena、地形、敌对与通信前置条件；没有对所有远距未命中逐 tick 打日志。保留完整原始日志、对应构建版本和对照结果，主线实测前正向样本仍为零。

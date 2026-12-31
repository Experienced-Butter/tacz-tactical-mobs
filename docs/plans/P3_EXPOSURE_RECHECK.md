# P3：把授权和真实出弹分开验收

备位路线预检使用格心；出口格心通过，不代表成员走到同格时已经到位。按同一遭遇、成员、plan、目标和时间顺序关联，不能用旁人或前一计划的枪声补链。

1. 搜 `TEAM_EXPOSURE_OFFER_ACCEPTED`（任务所称 `TEAM_EXPOSURE_ACCEPTED` 的 offer 日志）。核对本计划近期真实回执和最低火力；只有候选、到达备位或授权均不计出弹。
2. 先看 `TEAM_EXPOSURE_REVIEW.supported`。若为 `false`，同一行的 `supportAudit` 是正式火力地板的只读解释（例如 `NO_DIRECT`、`NOT_SETTLED`、`NO_RECEIPT`、`RECEIPT_AGE=n`）；它不是放行建议，必须先在后续 tick 看到 `supported=true` 才会扫描候选。若为 `true` 仍无授权，再看 `TEAM_EXPOSURE_SKIPPED`/`TEAM_EXPOSURE_OFFER_REJECTED`。
3. 若 `window_lost`，看同 tick `TEAM_EXPOSURE_RECHECK_REJECTED` 的 `phase/side/entryAge/reason`。这是原窗口复检的首次失败，`LANE_*` 指出口预检射线，不等于真实枪口通过。
4. 若 `TEAM_EXPOSURE_EARLY`，先看实际位置 `firingPoint`：`NOT_ARRIVED` 包括进格但未进 0.32 半径、垂直误差超过 0.2；到位后仍分射程、未知射线、主目标被挡及暴露超额。`protection` 是按威胁顺序首次无法证实遮挡的头部或躯干射线；`*_UNKNOWN` 不能当作看见敌人。退出条件不变，不多打一条射线。`floor_lost` 单独查火力回执，不归为射点问题。
5. 正向样本须有授权 → 实际开火 → `TEAM_EXPOSURE stage=attempt result=SHOT/LAST_SHOT burstRecorded=true` → 同成员同计划 `TEAM_SHOT`，命中另看对应 `DAMAGE`。`burstRecorded` 仅表示本地连射计数成功，不替代计划回执；失败、冷却、零发或缺记录均不报正向。

本次只细分判定证据，未调整候选排序、保护、射程、样本时限、火力门槛或射击逻辑。离线几何回归不代替专服样本。

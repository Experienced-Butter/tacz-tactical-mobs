# P3：把授权和真实出弹分开验收

## 第四轮：预留前排除提前开线的出口

110652、110751 的撤回点在实际轨迹、直线及轴线上均为 HEAD_CLEAR，且轴线仍未到位；出发时威胁点复查实际位置也已清线。原走廊只确认起点保护、方向、通行和终点视线，未检查出口格内尚未到位的过渡段。110701 的独立原因是支撑者 NOT_READY + RECEIPT_AGE_9。110751 首次撤回后才出现火力地板告警。

正式 offer 从实际起点向出口格心连线，备位提示从假设掩体格心连线。单格侧探在出口格边界及其到到位半径的中间处（沿主轴剩余 0.50、0.41 格）检查全部威胁的站姿头、躯干遮挡。任一点无法证实保护就跳过该侧，继续扫描，不占位。全部失败时，查 OFFER_REJECTED 的 APPROACH_RIGHT_HEAD_CLEAR 等原因。采样不证明全程安全，也不替代逐 tick 实际位置检查。下一局应区分提前拒绝、另一侧获准与真实出弹三种结果。

备位路线预检使用格心；出口格心通过，不代表成员走到同格时已经到位。按同一遭遇、成员、plan、目标和时间顺序关联，不能用旁人或前一计划的枪声补链。

1. 搜 `TEAM_EXPOSURE_OFFER_ACCEPTED`（任务所称 `TEAM_EXPOSURE_ACCEPTED` 的 offer 日志）。核对本计划近期真实回执和最低火力；只有候选、到达备位或授权均不计出弹。
2. 先看 `TEAM_EXPOSURE_REVIEW.supported`。若为 `false`，同一行的 `supportAudit` 是正式火力地板的只读解释（例如 `NO_DIRECT`、`NOT_SETTLED`、`NO_RECEIPT`、`RECEIPT_AGE=n`）；它不是放行建议，必须先在后续 tick 看到 `supported=true` 才会扫描候选。若为 `true` 仍无授权，再看 `TEAM_EXPOSURE_SKIPPED`/`TEAM_EXPOSURE_OFFER_REJECTED`。
3. 若 `window_lost`，看同 tick `TEAM_EXPOSURE_RECHECK_REJECTED` 的 `phase/side/entryAge/reason`。这是原窗口复检的首次失败，`LANE_*` 指出口预检射线，不等于真实枪口通过。
4. 若 `TEAM_EXPOSURE_EARLY`，先看实际位置 `firingPoint`：`NOT_ARRIVED` 包括进格但未进 0.32 半径、垂直误差超过 0.2；到位后仍分射程、未知射线、主目标被挡及暴露超额。`protection` 是按威胁顺序首次无法证实遮挡的头部或躯干射线；`*_UNKNOWN` 不能当作看见敌人。`floor_lost` 单独查火力回执，不归为射点问题。
5. 正向样本须有授权 → 实际开火 → `TEAM_EXPOSURE stage=attempt result=SHOT/LAST_SHOT burstRecorded=true` → 同成员同计划 `TEAM_SHOT`，命中另看对应 `DAMAGE`。`burstRecorded` 仅表示本地连射计数成功，不替代计划回执；失败、冷却、零发或缺记录均不报正向。

本次只细分判定证据，未调整候选排序、保护、射程、样本时限、火力门槛或射击逻辑。离线几何回归不代替专服样本。

## 第三轮：如何分辨半程失去保护的原因

红队 59b301、成员 7ad380、计划 94876/94924/94978 均从 (26,62,59) 向西侧探。开始到撤回相隔 6/5/5 tick，未到 14 tick 超时；仅 X 轴就距出口中心约 0.50/0.53/0.55 格，消掉 Z 偏差也不会到位。首轮显示 26.00 但脚格是 25，不能用两位小数反推跨格。没有逐 tick 轨迹，不能据此断言碰撞或速度错误。

1. 启用战术日志，保持相同掩体、部署和交火规则。按 squad/member/plan/sector 排序，取 `start` 到 `EARLY` 之间的 `TEAM_EXPOSURE_OUTBOUND`。`STEP` 是将下达出口格心 WALK 命令，`VETO` 不再向外走；`gap` 是距上一次 STEP 的 tick 数，首帧 -1。比较 `moved`（位置差，不是速度）、`remainingMilli`（千分之一格）、`collision`、`yaw`、`speed`、`velocity`。连续多帧位移小且碰撞为真才有受阻线索；`wantedBefore` 和 `modifierBefore` 是重写前的控制器读数，`wantedActive=false` 可能只是上一命令已被消费，不能单独证明被抢占。
2. 仅在真实保护门已否决且日志开启时，用当前地形额外做 `TEAM_EXPOSURE_PATH_AUDIT` 只读对照。`previousNow` 查上一受保护位置现在是否仍安全；`actualVsStartThreats` 用出发时威胁点复查当前真实位置，若它仍受保护而实际已清线，则威胁更新足以解释差异。`sameThreats` 比较有序点列表，不代表目标身份。
3. `straight` 是真实起点至出口格心直线上同推进坐标的位置，`axis` 是格心轴线上同推进坐标的位置，均保留当前高度。若实际清线但 `straightProtection=COVERED`，优先查横漂/转向；若直线清线而 `axisProtection=COVERED`，查起步偏心；若轴线也清线且 `axisArrived=false`，则本 tick 即便走正也有到位前暴露。缺失起点或超出线段时不外推直线。任何对照点都不是实际移动、射点、授权或回执，也不据此加速越过遮挡缺口。

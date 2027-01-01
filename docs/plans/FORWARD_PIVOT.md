# 前进据点安全到站与支点发布

## r64 证据

`docs/astra/visible-r64-coherence-94d5c5.log`：`FORWARD_APPROACH=7`、`FORWARD_HOLD=0`、`ADVANCE_RESUME=0`，所有 `SUPPORT_STATION_RUN pivot=-`。

- 红 ASSAULTER d85992 t223 在(7.46,67.17)选到中央墙后点(7.50,77.50)，`crossed_true/open_true/support_false/buddy_true`；t230 `OPEN_PRONE active=true height=0.60`，t238 转独立 ADVANCE goal(10.50,80.50) 并 RUN，t295死于(11.17,79.11)。
- 蓝 ASSAULTER a34915 t307 选到(7.50,79.50)，t357/373/389/412多次在目标相邻格(6.60,79.28)重选 approach，但从未 `FORWARD_HOLD`，t427死亡(6.58,79.15)。
- 根因：普通 WALK 据点未被 `OpenProne.stepping()`识别；`threatUntil`同时用于初选和清点导致已有据点被清空；到站只认目标格中心，安全相邻受保护肩位永不发布；站失效时 `goal==null` 让普通 ADVANCE/RUN 穿过墙线。

## 实现（主线 c94f561，来源 85da6a2）

- `ForwardHold` 状态重构为 `update`：初选仍需真实新鲜目视与危险触发，已有据点只按真实几何/可达/受保护/距离/超时失效；`threatUntil`不再清除已占点。
- 到站允许目标格或曼哈顿相邻格，但要求脚位与目标均受保护、可走、同高、位于支点后侧且在1.25格内；`occupied`发布实际受保护脚位作为 `pivot`，不再发布未到达的墙后目标格。
- 风险采样与驻留计时分离：初始风险只决定选点；到站后每4tick采样，受击/真实交叉火力可延长至最多约120tick但不会永久锁定；无支援约64–76tick后按槽位错峰释放，释放后有8tick刹车再交回。
- `OpenProne` 在 `ShortRangeCombat.forwardAssigned` 期间禁止趴下；`ShortRangeCombat.tick` 优先续持已分配据点，`GunnerBrain.position`/`TeamPhaseDirector` 对 SUPPRESS/OVERWATCH/MOVE 接线；导航短暂被拒重试同站，连续12tick失败或几何失效才刹车释放，`goal==null` 且仍assigned时停止而不是落入RUN。
- `pivot`发布前检查人物存活/可用/枪械一致/新鲜报告/有弹/未换弹/未重伤；不使用记忆点或空闲格当支点。

## 验证与边界

- 新增 `R64ForwardPivotTest` 9项：r64红蓝轨迹模拟（非实机回放）、WALK期间不趴不丢路线、相邻肩位发布实际脚位、到站同tick发布与错峰驻守、掩体丢失停发/恢复/超时刹车、危险延长但有限、失败同对象重试与释放、新鲜视觉/有弹/未换弹/未重伤负例。
- 主线强制离线 `test build --rerun-tasks`：exit 0，**171套件/1030项，0失败/错误/跳过**；JAR 1,017,449字节，SHA-256 `104C19F37553ED2F208272278B51807ABDF920182EE6465B682AAA08C815CCE6`。
- 尚未实机。r65观察：`FORWARD_HOLD`是否出现且pivot非空、`OPEN_PRONE`在据点接近/驻守期间是否消失、红突击是否不再越过中央墙、蓝a34915附近能否发布实际肩位；还需观察释放后是否仍过度冲墙、是否出现新停滞、以及长枪是否因pivot出现而开始RELAY（长枪RECONTACT频繁提前结束仍由下一阶段处理）。

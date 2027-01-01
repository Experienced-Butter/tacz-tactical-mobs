# 远程支援梯队跟随战线与持续协同

## r61实机证据

`docs/astra/visible-r61-walking-wounded-3b03be.log`：红3b03be长期退在z40–43，蓝d39ff9远程仍在z96–108，而蓝突击/霰弹已前出到z52–60。红长枪28c431仅5发、757d17 7发、7d6abd/队长0发；蓝长枪e91636/73d9e3各10发，但停旧阵位；`SUPPORT_STATION_RUN=0`，仅`COVERING_FIRE=18`零散原地掩护。远程长枪没有随前方队员的超距/推进接续移位，导致“畏缩、脱节”。

## 实现

- `SupportStation.Mode.RELAY`：同队真实新鲜接触持续≥8tick、前方健康突击/霰弹屏线lead≥10、静止可用长枪当前已不在有效射界/射程时，允许支援枪跟随屏线移到下一预期射位。不再要求本人从未开过火（旧FOLLOW_SCREEN只服务首轮0发）；真实交火中也可轮换接力。
- `Contact.relay`只看当前持续接触/屏线，不因每轮射击重置；`SupportStation.screened`把预期位置限制在真实屏线后2格内，不因pinned/reloading outliers越线；`find RELAY`搜索半径24、向前偏置并优先真实掩体肩部，开放地只作合法可行候选，仍要求真实可达路径/占用/安全/射线/掩体方向。
- `SupportStation.spare`：仅在当前正式HOLD_FIRE计划中，当前值班为OVERWATCH、且实时live floor在排除该移动后会保持的前提下，允许空闲OVERWATCH枪作为支援移动候选；不占用正式SUPPRESS/AIMED_FIRE/REL OAD/CQB/最低火力；计划/命令/聚焦/楼层/生命/枪况/路径变化即撤销。
- `SupportStation.run`支持HOLD中值班OVERWATCH的受控迁移；RELAY且plan<0时真实WALK（与WalkingFire/CoveringFire配对），有plan时RUN，绝不冒充正式火力回执；move起点要求真实支援条件（静止/健康/有弹/非换弹/非近身/有安全掩体）；到达有效位置settle并交回正常射控，失败/超时/阻挡回退释放。
- `TeamPhaseDirector`接线：HOLD期间传plan id；station可用条件扩展到当前值班OVERWATCH但只在该枪非掩护者/无租约/有独立liveFloor时；`station.walking`允许与CoveringFire行走压制共享当发节奏；`stationaryAlly`要求静止队友不处于暴露前侧，并允许其真实cover节奏冷却中维持配对；`coverAdvance`支持maintaining。

## 验证与边界

新增`SupportCohesionTest`5项：持续火力不阻止新bound、过期/已就绪阵地不重复；r61红蓝几何在真实lead内可到达自身射程且不越过屏线；优先侧肩、不选暴露面/阻挡lane；无路径/失能屏线fail-closed；只有当前spare OVERWATCH且有liveFloor可迁；接近步枪与静止MG共享真实覆盖预算。代理被平台INVALID_REQUEST中断后主线复核/测试。工作树全量离线test：exit0，167套件/1006项全绿（旧167套件含withdrawal? baseline support worktree lacked dbd0d82; main merge后独立重验）。

未实机；需r63观察SUPPORT_STATION_RUN mode=RELAY/WALK、长枪位置随战线移动、OUTOFRANGE下降，同时确保不全队搬空/不抢正式保底/不站前侧/不卡退。单测非世界时序。

## 主线集成

主线 `f464e81` 合入，独立强制离线 `test build --rerun-tasks`：exit 0，**168套件/1007项**，0失败/错误/跳过；JAR998864字节，SHA256 `414F0A19F774C36EAFE8132C4254A469B10492B579886CED1643641ABF391BC5`。尚未实机，需下一局确认RELAY/WALK迁移正例；r62已显示突击手越中央掩体被交叉火力清剿，raid前出驻守规则另案处理。

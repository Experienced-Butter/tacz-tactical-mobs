# P0T：首次真实侧探授权为何没有出弹

用户继续要求不创建 Astra 子代理，本记录由主代理直接对照 [完整12000 tick原始日志](astra/live-p0s-natural-timecap-12000.log)、`TeamPhaseDirector`与`TeamExposureDirector`完成。时间均为相对`ARENA_CONTACT`的tick。

## 原始事实

三次`TEAM_EXPOSURE_OFFER_ACCEPTED`均为红队`3c8df8`队长`14a396`，来自机枪手`5283d0`的`TEAM_AREA`样本，`sampleAge=1`、`side=RIGHT`。同一人的`TEAM_RELIEF_ARRIVED`在+306到达`Foot[x_7,y_64,z_75]`，随后才出现侧探接受。

| 授权接受 | 所属计划 | 同tick阶段 | 下一tick结果 | 实弹/伤害 |
|---|---|---|---|---:|
| +323 | HOLD 881421，OVERWATCH→sortie SUPPRESS | `TEAM_EXPOSURE stage=start reason=ready`，进入PEEK_OUT | `stage=retreat reason=floor_lost` → `stage=release reason=protected_return` | 0 / 0 |
| +378 | HOLD 881476，OVERWATCH→sortie SUPPRESS | `stage=start reason=ready` | `stage=retreat reason=early_exposure`，3tick后`protected_return` | 0 / 0 |
| +427 | HOLD 881525，OVERWATCH→sortie SUPPRESS | `stage=start reason=ready` | `stage=retreat reason=floor_lost` → `protected_return` | 0 / 0 |

计划下唯一正式有效火力是红机枪手`5283d0`的`AIMED_FIRE`。他在新计划881421之前+270/+272/+274仍用旧计划打区域压制；新计划从+276开始，直到+322才首次产生该计划下的真实`AIMED_FIRE`。第一次侧探+323被接受、+324因`floor_lost`撤回，距该枪首次实弹还早。第二次+378进行时，机枪已有本计划真实回执，因此没有再报`floor_lost`，而是在出掩体位姿检查中`early_exposure`。第三次+427再次`floor_lost`。日志仅能确定这些状态，不能断言机枪姿态抖动的具体底层原因或哪一发命中由侧探造成。

## 代码路径与确定结论

- `TeamPhaseDirector.reviewHold`约1484–1505行：HOLD每4tick在`covered(..., budget=30)`通过时尝试给OVERWATCH成员`offer`；`offer`只做窗口、占用与路线准备，不启动射击。成功后`extra=id`，计划被发布为带`sortie=true`的SUPPRESS分配，预期由`TeamExposureDirector.expose`在真实可见/稳定后再开火。
- `TeamPhaseDirector.execute`1809–1811行：每tick先检查`covered(level,e,null,now)`；不满足即`exposure.withdraw(..., "floor_lost")`，随后`TeamExposureDirector.execute`走撤退/保护归位。第一次和第三次在进入`PEEK_OUT ready`后下一tick被此门撤回。
- `covered`约1589行起要求某正式active shooter本人可加载、健康可战、静止、枪可用、余弹/预算足、真实射线存在，并经`floorReady`接受“当前可射或本计划近期真实回执”。这是团队最低真实火力保底，不能伪造、不能直接删掉。
- `TeamExposureDirector.expose`323–330行：`PEEK_OUT`若尚未到达出掩体射位，要求本人当前位置仍`protectedAt`；否则返回`early_exposure`。这是真实暴露安全门，也不能为了出弹跳过。

所以三次0发不是没有实弹凭证的偶发统计，而是两条不同的保守安全门在侧探刚开始时触发：两次是团队保底瞬时失效，一次是离开受保护位的位姿/步进时序。`early_exposure`的精确几何原因（路径一步与真实包围盒偏差、出掩体速度或窗口位置）目前无法只据事件日志唯一确定。

## 后续可验证的改动方向（本轮未改玩法）

1. 为`floor_lost`增加只读诊断：记录每个正式active shooter被`covered`拒绝的具体条件（加载/健康/静止/枪种/余弹/姿态/稳定瞄准/冷却/射线/回执年龄），先区分瞬时瞄准抖动、正常射速冷却、换弹/受伤或真实失界。没有该证据前不应加“保底宽限”或放宽TTL。
2. 对`early_exposure`记录进入PEEK_OUT时的实际脚位、中心偏差、`protectedAt`检查结果以及一步目标，判断是合法安全中止还是几何判定与实际步进不一致；不得简单允许暴露中开火。
3. 若证明`covered`在已满足真实回执/姿态的同一准备阶段因非安全原因抖动，可评估与现有`SHOT_TTL`同口径的有界迟滞，但必须要求真实在射枪、真实近期实弹回执、有限tick、保底人仍可战，且侧探不得在保底断档期间开火。

本轮没有放宽任何战斗安全门；P0目标仍未完成。

## 已落盘诊断实现与验证

主代理按上述第1、2项补了只读诊断，不改`covered`、`floorReady`、`SHOT_TTL`或`expose`判定：

- `TeamPhaseDirector.floorAudit`在`floor_lost`分支记录`TEAM_EXPOSURE_FLOOR`，逐名正式active shooter输出`UNLOADED/GUN_UNAVAILABLE`或复合原因（`UNFIT/NOT_STILL/RELOCATING/JITTER/EMPTY/WEAPON_CHANGED/NEEDS_WARNING/LOW_AMMO/NO_AREA/NO_DIRECT/NOT_RAISED/NOT_SETTLED/NOT_READY/NO_RECEIPT/RECEIPT_AGE`），并带`minimumFire`所需数量。
- `TeamExposureDirector.expose`在`early_exposure`分支记录`TEAM_EXPOSURE_EARLY`：计划、sector、phase、实际position/block、hide、exit、exitCenter、grantedAge、windowSide、shots。只在追踪启用时计算。

强制执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，99套件609项，0失败/错误/跳过；JAR691598字节，SHA-256 `16A7FF452B30765D848E0AEA962D8C451217D3563E77AD4C31B2D3D3EF163EA1`。随后真实专服约200.7秒到开战后4017 tick人工停止并归档 [live-p0t-exposure-diag-4017.log](astra/live-p0t-exposure-diag-4017.log)：红7蓝6、红148/168蓝135.75/168、红62发4中、蓝104发3中、FIRE166、DAMAGE14、无自然结算。此局`TEAM_EXPOSURE_OFFER_ACCEPTED=0`，因此新`TEAM_EXPOSURE_FLOOR`与`TEAM_EXPOSURE_EARLY`均为0，只证明代码可运行且该局未见接受侧探，未取得新诊断实际样本。下一轮待现有Astra复盘。

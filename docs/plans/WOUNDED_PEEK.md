# 后翼压制与墙后侧肩射位（r60 待验收）

分支 `astra/wounded-peek`，基线 `3330fd8`，实现与测试 `9afd6ec`。只修改既有服务端伤员防守和有支援的 HOLD 出击，不新增移动控制器，不提高计划的最低火力。

## 证据与判断

- `docs/astra/visible-r58-close-threat-77c12c.log`：WOUNDED_RETREAT / REAR / NO_ROUTE 为 4 / 1 / 4，FIRE wounded=true 为 1。蓝 67c059 在 224760 进入后翼，224763 OPEN_PRONE，224766 aimAge=2，224772 成功压制 46.53 格，224776 弹匣从 30 降至 29，224778 阵亡。红 323811 则在开始撤退两 tick 后阵亡。不能用这些样本断言射速异常，更不能为其补发。
- `docs/astra/visible-r59-covering-fire-0ee5c0.log`：4 / 1 / 3，伤员 FIRE 为 0。红 a384d4（MP5）244254 撤退，244338 到达，244344 OPEN_PRONE（眼高 0.45），244357 / 244502 / 245404 仍有 29 发，aimAge=12 / 157 / 1059，still、settled、canFire 均真，未换弹、未冷却。健康计划的 HEALTH 和 NOT_SAMPLED 并不代表伤员被取消射击：GunnerBrain 在普通战术前调用 wounded.tick 并返回。现有日志没有逐发伤员拒因，不能证明每一 tick 的具体距离和射线都安全。
- 可复现的硬冲突：WoundedPolicy 允许低姿定点压制至 96 格，但旧公共 fireSuppression 再按前进短枪上限拒绝（突击 27、霰弹 18），发生在设置 nextShot 和抽样之前。另一个空档是失联即丢弃刚刚收到的报告，LAST_STAND 只剩本人当前可见、近距射击。不是简单移除 ADS、掩体方向或低姿限制。
- r58 红 224210 两名 OVERWATCH 都是 hardCover=true、30 发、OUTOFRANGE；224214–222 缺真实支援；224226 / 228 支援成立后，768f81 被 FIRING_POINT / NOT_SINGLE_STEP 拒绝，d15441 无出口。224521 / 525 队长则因 APPROACH_LEFT_HEAD_CLEAR / NOT_SINGLE_STEP 被拒。原接近检查要求从出口中心 0.50 至 0.32 格之间仍全身遮蔽，硬墙边上已具合法射线的站位也会拒绝。FIRING_POINT 旧日志为合并原因，不能反推一定是距离。224752 步枪兵确实在别处有 41.25 格 AIMED_FIRE 和 TEAM_SHOT；224753 队长 NO_HARD_COVER；224887 CANDIDATE_OK 是支援审查条目，同条 supported=false，224889 队长阵亡。两局 TEAM_MOVE_START 都为零，不是侧肩出击成功与否的指标。

## 改动及拒绝边界

1. 仅 WoundedCombat 防守入口可走专用压制距离。REAR_SUPPRESS / STRANDED 读取带原始时戳的有效报告；LAST_STAND 可保留本人可见点或失联前已收到的点，不再接收新队报。换目标、失效、超过 20 tick 清空；不拿声音、隐藏实体坐标或连续读同一份报告刷新。实体必须真卧倒、静止且持可击发同枪，满足观察、警告、瞄准延迟和真实 ADS。站姿仍须本人可见且在原射程内，撤退不开火。保留卸弹、上膛、空匣物理请求和观察完成流程，服从实际射击冷却与分角色连发上限；只有 SUCCESS 记账，伤员压制不写团队收据或 CQB 交接。弹药只由 TaCZ 改动。
2. 墙后仍由 TeamPhaseDirector 的 HOLD 定期审查、同计划其他射手的有效收据及实时火力底线驱动，限合格 OVERWATCH 单人出击。未扩大普通 PeekController 的导航到达半径、恢复路线或候选可达性。要求当前硬掩体、有效出口、单格水平侧移、占用/碰撞/危险检查和可撤回原位；不为 NO_PEEK 创建假出口。入口两处样点若已露头，须可在该处直接形成合法侧肩射位：主方向清晰、未知射线拒绝、不超原暴露数，且真实报告方向无墙和友军。实际每 tick 重算，离出口中心沿轴最多 0.60 格、横向误差不超过 0.20 格才可在正式到达前停步转入 EXPOSED。受击、压制、失去支援、过期、无弹等仍触发拒绝或撤离。
3. 仅支援出击的队长、步枪和机枪区域射击额外允许 12 格（上限 64），不改变精射、短枪及普通计划距离。仍从真实眼位复核报告中心、散布后射线、ADS 和 TaCZ 结果。队报盲入只打一发；连续射击仍依赖自己的观察和既有时间预算。不把已打通的侧肩误报为导航到达。

## 验证与下一轮

独占运行 `gradlew.bat test build --offline --console=plain --rerun-tasks`。首次 exit 1，AimSpreadTest:124 要求普通射击入口继续明确走原四参数 areaAllowed；拆开普通与伤员入口后复跑 exit 0，BUILD SUCCESSFUL in 50s，7 项执行。JUnit XML 165 套 / 993 测试，失败、错误、跳过均 0；旧 163 套 / 984 测试未改。新增 WoundedSustainTest 和 SupportedShoulderTest 使用真实策略/几何与模拟快照和返回值，不是实体实机测试。

`build/libs/tacztactical-0.1.0-alpha.1.jar` SHA-256 `120242CCE5EACCE92E8DD423223E67B054D56D47D5E20F595B78642E7E814F45`。

r60 请按相同地图和人数重跑多局，对比每个存活伤员 REAR/NO_ROUTE/LAST_STAND 后的低姿时长、FIRE wounded=true 成功数与间隔、剩余实弹、RELOAD_START/DONE 后复射；将死亡、遮挡与无报告分开。按 member/plan 对齐 TEAM_EXPOSURE_REVIEW supported、OFFER_ACCEPTED、start、exposed（含 shoulder）、attempt、同 tick FIRE/TEAM_SHOT、retreat、protected_return；记录零发撤回、每百个静止有掩体样本的 OUTOFRANGE/NOLOS 和 ADS-ready 占比。普通 readiness 的距离定义没改，不应靠重标状态美化数字。复查无支援、横穿友军、受击、无可行出口与场景切换时绝不强探。未启动游戏；实弹回升、动作和回收率均待实机确认。

## 主线集成与r61实机边界

主线 `073dd14`/`13d4618` 已合入，并与walking-fire在FireControl冲突中合并两侧逻辑；独立强制 `test build --rerun-tasks` exit 0，166套件/1000项全绿，JAR995807字节，SHA256 `2981EA285409FA7070E54910B1ECB4DD316C7F9C55A3217BA4D331E6DCC77BFC`。

r61 `docs/astra/visible-r61-walking-wounded-3b03be.log` 中 `WOUNDED_RETREAT=1`、`WOUNDED_REAR=0`、`WOUNDED_NO_ROUTE=3`、`FIRE wounded=true=0`，`TEAM_EXPOSURE_REVIEW=15`，`PEEK_`事件0。该局红方快速崩溃/撤退，未出现伤员抵达后翼或可用墙后peek的稳定窗口，因此**这些离线修复尚未获实机正例验证**，不能声称持续伤员火力/探头已通过；需在更长/更均衡局或多局中观察WOUNDED_REAR后连续FIRE、RELOAD_START/DONE与真实EXPOSED/shoulder/撤退循环。

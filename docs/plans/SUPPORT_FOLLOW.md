# 长枪伴随：移动租约不继承射权

分支 `astra/support-follow`，基线 `ff28a40`，实现及回归提交 `0becff2`。

## r65 判断

7v7 记录中 12 次起跑，红 MG 在 288→295 只挪约 0.6 格，红步枪 767→773 也未离开旧墙。旧 `normal/regroup` 同时控制起租和存活，`available` 又把分配机会与成员互斥混在一起。RECONTACT 的 40 tick 静默与 48 tick 观察时限在起步后仍被检查，窗口尾部起步便可能在几 tick 内中断。旧 `invalid` 合并大量物理门，不能据此断言每次早停都是计划刷新。

## 规则

- 保留新租的 12 tick 视觉、指令、拒案及 Gap 门，不延长任何报告寿命。RELAY、RECONTACT 和合法 STALEMATE 已租路线使用自身最后真实观察点做移动几何复核。只有新观察可同时换点换焦，不重置起始 tick、路径、预约或起步步态。到 110 tick 即释放；FOLLOW_SCREEN 不借用此宽限。STALEMATE 遇来火或实际射击计数变化立即退出。
- 无计划时允许通过短暂的分配空档；有计划时仅当前 HOLD 的空位或合法 OVERWATCH、且 LIVE floor 排除移动员仍成立时允许续行。不得抢占 MOVE、射击、换弹职责。未起租者不能据此出发。保留近防、CQB、撤退、指挥半径、成员健康、弹量、伙伴和现有路径逐节点复核。
- 以屏线起跑的路线仍受动态屏线和两格间距约束；旧 pivot 只额外约束端点，不能顶替丢失的屏线。r65 原日志第 2356 行红步枪 `lead=0.00 pivot=-`，此类 RECONTACT 仍需实际可用的静止伙伴与原有 standoff，不强制假设有突击手在前。无计划 RELAY 继续要求真实长枪搭档与火线。
- 当前没有正常授权或分配资格时，下压枪口并朝端点，不把移动记忆传给射击。只有无计划、原本 WALK 的 RELAY 才可在恢复资格后进原 `coverAdvance`；该链另取新鲜报告、查伙伴/射线/抬枪/实射结果。不新增 FIRE、WALKING_FIRE、COVERING_FIRE 事件。到位复核脚位与预约，释放后原 24 tick 冷却；盲到位当 tick 不再下发其他动作。

## 验证与边界

`.\gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，172 套件 / 1038 项，0 失败、错误、跳过；其中新 8 项为生产策略、合成走廊和时序测试。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`，1020962 字节，SHA-256 `11F44250B1A8AB3B84C3AA54F00EEC84166BA5D351B7B1A9B84233C81FABD5BA`。

没有启动游戏。测试不模拟实体导航、真实 TaCZ 冷却、地形占位争抢、伙伴离位或整队计划器调度。路径对象被替换、换焦后端点射线或距离失效、最低火力无法实时证明均保守释放，不自动抢回别人的路线。

## r66 观察

1. 同条件超平坦 line_infantry 7v7，中央墙 x7..9,z78；按成员配对 RUN 与 END，分阵营统计 2–8 tick 比例、持续时间中位数、起止净前移和到位率。红长枪是否离开 z≈48，蓝方是否减少重复起跑；不要只统计旧 reason 消失。
2. 对照 `duty`、`safety`、`member`、`weapon`、`partner`、`support`、`screen`、`path`、`occupancy`、`front`、`lane_or_range` 等结束原因检查早停。若集中于 path，先查是否其他调度接管或导航换对象；若集中于 duty，复核新 HOLD 的真实 floor，不放松 floor。
3. 核对旧视觉断档时无移动压制/ADS，恢复后真实行射、掩护与弹药扣减对应；观察短枪 FORWARD_HOLD 与 pivot 的前出是否正常。按位置和真实开火评估，不以某方必胜为标准。

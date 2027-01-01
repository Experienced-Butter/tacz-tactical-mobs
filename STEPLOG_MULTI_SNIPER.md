# 多狙击协同步骤 | astra/multi-sniper | 2027-01-02 +08:00

1. 复核 Astra 规则、节点交接协议，限定隔离树与源码白名单。
2. git status 核实干净分支和基线 4fdbea5。
3. 核实 SniperPositioner 评分、真实路线、停步、开火和 HOLD 语义。
4. 核实两组单狙击用例，保留全部 8 个旧测试。
5. 检查 GunnerBrain、FireControl 的责任边界和真实 shots 更新。
6. 筛选 r92 FIRE、站位、到位、换位和结算事件。
7. 按队复算 r93 射手、目标、同 tick 换位和复用目标格。
8. 核实 CheckedWalk 的所有权、到位、期限及 Encounter 成员字段，记录 01 分析。
9. 增加同袍快照、目的格避让和双向射角几何。
10. 接入换位间隔、真实开火回执与末弹错峰，落盘 02 协同实现。
11. 离线 compileJava 成功；复核 WoundedCombat.active 判定。
12. 新增 MultiSniperTest 12 项，集中转换伤员/重装快照并复核等待封顶，落盘 02 测试。
13. 仅暂存两个运行时文件与新增测试；旧测试不变。
14. 全量离线 test build --rerun-tasks 成功，7 executed，exit 0。
15. 立即提交源码和测试 a07e3d8。
16. 核实 XML 汇总 189/1181、失败错误跳过均 0，记录 JAR 字节及 SHA-256。
17. 整理验证记录、实机观察计划和最终交接，文档单独提交。

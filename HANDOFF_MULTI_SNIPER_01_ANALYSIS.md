# 多狙击协同 01 | 诊断

2027-01-02 +08:00，工作树 `D:\DSH\workspace\tacz-tactical-mobs\.astra-worktrees\multi-sniper`，分支 `astra/multi-sniper`。`git status --porcelain=v2 --branch`：干净，基线/当前 `4fdbea5`。分析完成，尚未改代码或运行构建、游戏。

## 已核实的旧实机证据

- `docs/astra/visible-r92-custom-multi-e7e9d9.log`：按 event 和 role 筛选，PERCH/REPOSITION/HOLD=5/12/18；2062 行 RED_WIN 914。501fb8/738c45 分别 SUCCESS 6/4 发；540、542 行 tick 179904/179905 从 (23.74,69,-58.51) 与 (25.69,68,-51.66) 射同一 99fb92、同一瞄点 (-18.58,68.98,-22.96)，平面间距约 7.1 格、夹角约 7°，非同一条直线。776–1068 行前者连续开火时，后者也有 clear=false 并寻找新射位；1708–1712、1771 行两人相隔 2 tick 出发，目标格不同，先后到位。不能把所有重复目标断言为浪费。
- `docs/astra/visible-r93-12v12-custom-97c8fe.log`：按 squad 分组，比较不同 member 的 tick 和 goal，PERCH/REPOSITION/HOLD=20/46/31，FIRE=136；ARENA_RESULT RED_WIN 1724、红 52 蓝 81（结算数和 FIRE 事件数分列）。红 4ea361/d00a5a 成功 5/3 发，均曾瞄 9514fc，相差 79 tick。蓝 60a004/300108 成功 2/6 发，181965/181970 均瞄 d00a5a，从 (29.59,67,-31) 与 (21.25,68,-38.76) 开火，非同位。红 181595 同 tick 选 (-28,68,-30)/(-30,68,-21)，181897 同 tick 选 (-28,68,-27)/(-25,68,-21)。红另有两组跨人同格的复用，但相差 295/522 tick；蓝 181921/181922 相邻出发。没有同期抢同格、实际互挡或两人都丢失有效射界的直接证据；REPOSITION 不等同于到位。

## 根因与边界

- 基线 SniperPositioner:60–106 只评自己到同一报告的视野、掩体与路线，无同袍目的格或射角比较；121–160 每人独立重评估、独立开火。CheckedWalk:31–71 已验真路径和所有权，保留。Encounter:46、466 为有序 roster 与逐人实例，不需要全局表。
- GunnerBrain:41–58 已先处理撤退、伤员、FieldReload，再进入狙击行为；不能拦截强制换弹。FireControl:348–361、382–418 依赖本 tick 真实观察与 e.target，个人防御路径另需所有权。绝不改全队目标或自行获取隐藏敌人。以真实成功 shots 增量做短时同目标错峰，不伪造开火，末弹错峰不延迟已空匣的补弹。
- 已读旧 SniperPositionerTest 5 项 / SniperReadinessTest 3 项：单人评分、记忆过期、独立 roster、枪态与可射门禁不变。只改 runtime/SniperPositioner.java、新增包内 SniperCoordinator 及新 MultiSniperTest 和交接文档。风险：狭窄区域候选减少、换位频次、少量错失射击窗口，需主线实机。无阻塞，适合直接接手，草稿仅本分析与步骤日志。下一步：先做对局内真实同袍位置、有效行走目标快照及协同策略。

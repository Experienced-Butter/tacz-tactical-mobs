# P0J：保留真实安全底线，改走另一条原版路径

## 诊断

基线 00696d5。P0I 部分专服日志 `live-p0i-partial-4019.log` 的 3513、6991 行红队默认路线可达 1、超暴露 1（SAFE 长途）；7003 行蓝队可达 3、超暴露 3（SCREENED 两条、EXPOSED 一条）。统计是全队级，不证明该地图一定有更安全的路线。旧逻辑对每个掩体只看一次导航器生成的路径；在静态局面反复重复同一选择，不能据此判定终点不可安全到达。缺少实际暴露值和危险分布，不能推论是短暂穿越，故不增加任何暴露预算。

1564、1576 行蓝方 eecede 先获得 SAFE REPOSITION 后让位。1622、1666、1682、1826、1867 行中，偶见 hardCover=true 时仍在移动，多次静止时 hardCover=false；1808、1832、1869 行同焦点拒绝 lostStart=1、retryStarts=0。hardCover=false 不能排除 SCREENED，拒绝计数也不能定位到个人；只能确认后续未见重试授权，不能证明重试必被暴露预算拒绝。2855 行本人阵亡，故让位不解释末段双方静默。保留原有退避、焦点和本人重采样，不把让位当到达。

## 改动与安全边界

- `TeamPhaseDirector` 只对常规寻路可达、合乎 ETA、暴露有限但被拒的候选追加原版 `PathFinder`。使用 `WalkNodeEvaluator` 的真实邻居，只剔除边，不构造节点或伪造 canReach。固定同一终点、搜索距离参数 10、访问上限 32，预检周围 ±12 格区块已加载。每队每次最多 3 个二次搜索，溢出下轮轮换。原候选、额外长途检查与冷却限制不变。
- `RecoveryDetourPolicy` 提取旧分段采样和线段最近威胁距离；原路、绕行、执行共用。每格至少三段，任一端眼或躯干对任一威胁可见即计整段，未知、无威胁或距威胁 ≤12 拒绝。SAFE/SCREENED 绕行预测和执行均限 0（短程也如此）；EXPOSED 仍是 SEEK_COVER，搜索只允许起步边花费暴露，整路含偏心起步仍限 1 格、32 tick，执行累计仍限 6 tick。没有应急穿越。
- 结果必须从真实脚格出发、canReach 且精确到达同一 SAFE 硬掩体，经原 leg 核验平地、干燥、危险、最小距离、碰撞、队友、占位，绕行节点也查预留。按整条实际路径重新计算 ETA、暴露、收益和排序，仍用 grantRoute；一个绕行只是一条普通租约，不增加次数、不增加截止时间。RUN 禁射，执行沿获批 Path 复核剩余实际节点与当前坐标，不重新按终点选默认路；非终点途中被替换则停止。抵达只触发重采样，正式火力、准备、CQB、换弹和 HOLD 不变。

## 专服验收与限制

1. DENY 的 overexposed 及起点分类仍计默认路径。detourChecks 为本次追加检查数（≤3），detourMiss 是无可复核的替代路径（含区块、图搜索、节点和安全门失败），detourRejected 是绕行整路 ETA 或暴露不合格；不与 reachable 相加。
2. GRANT 看 detour=true、defaultExposed 对比 exposed、origin、exposureTickLimit、eta、step、retry；按 squad/member/start/focus 串联 ARRIVED 和 END（detour、exposedTicks、reason），核对 detour_replaced、unsafe_path、exposure_limit、path_exposure_or_unknown、stalled 及固定 until。核对有无新决策→准备/正式计划→实际 FIRE，不能把绕路获批或落地算作开火。
3. 对比实机 detour 命中率、落地率、持续静默、tick 开销与终局。平地、图上限、候选窗口、转角擦边、途中路径替换、持续压力或真正无遮挡仍可能导致无路或终止。单测只验证采样、预算与授权边界，未在游戏内运行原版寻路，不承诺此局一定可解。

## 离线验证

`gradlew.bat test build --offline --console=plain` 首轮已编译主代码、生成 JAR，558 项中仅新增的错墙场景失败（exit 1）。直路中点距敌恰 12 格，近威胁优先返回无穷而非有限暴露。保留 12 格拒绝断言，并在新场景用 24 格威胁隔离测试暴露；未变更任何旧测试或生产阈值。相同命令复跑 exit 0，BUILD SUCCESSFUL in 37s，7 项任务中 2 项执行、5 项缓存。JUnit XML 共 90 套件、558 项，失败/错误/跳过均 0，含新增 RecoveryDetourPolicyTest 六项。git diff --check 无空白错误（仅行尾提示）。JAR 652967 字节，SHA-256 B554734C1F8058555E4C0AFE82914FC7392A184C2D5F90CA4874288A95BE93B5；核实策略、邻居过滤器和路线记录已入包。未启动服务端或提交。

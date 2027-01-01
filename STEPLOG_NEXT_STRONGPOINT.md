# 短枪下一据点 · 步骤证据

1. 隔离与入口诊断：`git status --porcelain=v2 -b` 为干净的 `astra/next-strongpoint` / `ff28a40d5454ca55645804f83027a86758ce2f07`。定向读 ForwardHold:125–222、grep ShortRangeCombat 与 GunnerBrain：驻守仅在离锚前推 8 格、超过 outer、危险触发时选 12 格内的墙；释放制动 8 tick 与重扫 20 tick 之间，独立 advance:508 和队伍 position:349–384 仍可派发无墙点，move:504 还可能把 WALK 提升为 RUN。未改代码，未运行测试。下一步核查脚位几何、执行路径和旧断言。
2. 契约诊断：定向读 CoverSide:66–101、CoverFront:77–84、TerrainWalker:56–57/145、R64ForwardPivotTest:42–139。旧墙轴宽仅 ±3；可复用硬墙腹线、干地连通、占用碰撞及精确 toStation，须保留引用身份、危险驻守和超时。TeamPhaseDirector:2703–2747 自行验证并前往预留 hide，不改其职责。下一步分离主动据点查询。
3. 几何实现：CoverSide.nextStrongpoint 复用硬墙与一步侧肩，主动搜索轴宽 ±10，要求敌我分处墙面两侧、前进且缩短敌距、站位近墙，射界只给有限加分。原 foothold 仍保留局部选择语义。已应用补丁，未编译；下一步接入前进租约与实际导航。
4. 租约实现：ForwardHold.begin 只接受新鲜视觉、通过 safeLeg 且不跨停火距离的前方硬墙，28 格上限与原 12 格危险驻守隔离；复用同一 station、失效制动、到站 pivot，主动腿末 3 格改 WALK。定向读 CoverField:41–74、ShortRangePolicy:48–75，非竞技场需实地干脚位和原版精确路径。补丁已应用，未编译；下一步接通独立与队伍入口、验证实际路径。
5. 导航接线：独立 advance 和受令 position 改走 startBound；无墙停步、让出移动名额，不再投影或盲扫。新鲜视觉、占用、路径干地、顶点未越线与精确目标纳入执行；非竞技场不再经过 14 格截断。保留先行撤退、重伤、换弹、近距直射、已预留队伍 hide。补丁已应用，尚未构建；下一步编写 r65 回归与负例。
6. 回归实现：新增 R65NextStrongpointTest 8 例，用给定出生区、墙与红蓝坐标构造体素场和代表性目击方向；覆盖偏轴、跨档租约、末段步态、占位发布、释放后有墙与无墙、射界和负例。R63/R64 原断言未动。未运行；下一步独占全量离线 test build。

7. 失败后的主线核验与集成：子代理在完成代码与测试、尚未运行时因平台`INVALID_REQUEST`中断，失败会话不补发消息。主线审查 diff 与 8 项新测试，未改旧断言；在隔离工作树独立运行`gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**172套件/1038项，0失败/错误/跳过**；JAR 1,020,161字节，SHA-256 `55259CCF7F4AC183A3019AC0BD87871C84C3C1AABE7D7B1B5FA3D1F38E3E35ED`。未实机，下一步合入主线并与 support-follow 一起重跑全量、做 r66 验证。

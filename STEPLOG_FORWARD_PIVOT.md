# r64 前进支点 · 分步记录

## 6 · 全量离线测试、构建与产物
隔离目录前台独占运行 `.\gradlew.bat test build --offline --console=plain --rerun-tasks`，保留原生进程退出码：exit 0，BUILD SUCCESSFUL in 43s，7/7 executed，仅弃用告警。`Select-Xml` 汇总 build/test-results/test：171 套件、1030 项，失败/错误/跳过均 0，含 R63CoherenceTest 6 项、R64ForwardPivotTest 9 项。`Get-FileHash -Algorithm SHA256`：build/libs/tacztactical-0.1.0-alpha.1.jar，1017476 字节，0886936E911EB2CD3F6B17DBD4F4B0C3F6127AF3DD824937CC29503822C308EB。未启动游戏。下一步核查提交范围、提交本分支代码及交割材料。

## 5 · 新增行为测试
`apply_patch` 新增 R64ForwardPivotTest，9 项覆盖红蓝逐帧插值轨迹（模拟，不是实机回放）、WALK 目标对象身份和不趴、换目标/失效停发、超时与错峰释放、保留危险、无视觉及枪况负例。未改旧测试。下一步在隔离工作树独占 `gradlew.bat test build --offline --console=plain --rerun-tasks`，核验 XML 与 JAR。

## 4 · 接管、姿态与回退接线
`grep TerrainWalker` 证实 stepping 只看 shortStep/searching，owns 按对象身份，stalledStation 含 parkedAt。`apply_patch` 接通原站对象复用、短时导航拒绝重试、失败/释放期间停步与直接解除 OpenProne；OpenProne 准备和收尾均看实际租约。短枪既有站优先于普通所有权交接，SUPPRESS/OVERWATCH 只续持，MOVE 仍过原火力检查；发布另查新鲜报告、人物、枪况。未改 SupportStation 或搜索。待新增轨迹与负例测试，再全量重建。

## 1 · 边界与基线
已核对 AGENTS 及 `git status --porcelain=v2 --branch`：隔离工作树 `.astra-worktrees/forward-pivot`，分支 `astra/forward-pivot`，基线 `6b30e3d7a6baeb19cd99c27d61b9049da53e89a6`，初始无改动。只处理短枪接近、驻守、发布与回退，禁动 SupportStation、长枪调度与旧测试，不启动游戏或推送。尚未实现或测试；下一步先读 ForwardHold 与短枪接管条件，对照委派给出的 r64 事件。

## 2 · 诊断（静态调用链，对照委派提供的 r64 摘录）
`grep` 定位短枪入口并分段 `read`：ForwardHold:114 把 threatUntil 同时用于选点和清点，:133–151 仅下次调用且同格才记到站，:178 每次重算初选风险；ShortRangeCombat:182/227/313 在交接、非 RUN 或失效时可让出动作，:317 仅当帧刹车；OpenProne:58 不识别普通 WALK 据点；GunnerBrain:321 另有 threat 门，TeamPhaseDirector:3291 不覆盖 SUPPRESS，MOVE:2712 已有入口。CoverSide:37–54 支持有真实可走内缩格的肩位，不能仅凭距离发布。上述足以解释 t223→230→238、蓝方相邻格停滞的可能路径，未断言单一触发帧。旧 Risk 与 r63 测试约束已定位，未改代码。下一步：建立可测的占点、实位校验和有限刹车状态，再接入动作层。
## 3 · 据点状态与几何
`apply_patch` 已将 ForwardHold 重构为可测的 update：初选门与续持分开，固定初始路程预算，同帧确认到站，真实脚位与站位均需受保护、可走、同高且不超前，实际占位发布；几何失效立即停发，短暂等待后刹车，风险初选和驻留计时分离。尚未编译；下一步接通动作、姿态及队令分派，确保空目标不会在刹车期落入 RUN。

## 7 · 失败后的主线核验与集成
子代理在提交`85da6a2`后因平台`INVALID_REQUEST`中断，未写交割文档；失败会话不补发消息。主线逐项审查diff与9项R64ForwardPivotTest，未发现旧断言修改；将`85da6a2` cherry-pick为`c94f561`，在主树独立运行`gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，**171套件/1030项，0失败/错误/跳过**；JAR 1,017,449字节，SHA-256 `104C19F37553ED2F208272278B51807ABDF920182EE6465B682AAA08C815CCE6`。未实机，下一步重启专服做r65验证`FORWARD_HOLD`、`pivot`与是否仍有越墙冲锋。

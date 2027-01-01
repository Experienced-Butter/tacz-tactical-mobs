# FIRE_RELOAD_SOLO · 步骤与证据

## B · 2027-01-02 · astra/fire-reload-solo-b

01 核对工程规则。
02 核对关键节点交接协议。
03 记录实现、验证、提交清单。
04 核实当前分支与 b397e05、五处修改和新文件。
05 离线 compileJava 成功。
06 对照原交接、计划与审计范围。
07 复核 r85 事件、抽样与因果边界。
08 检查 FieldReload 路长、枪态、占位、超时。
09 检查普通与压制入口、团队和独存调度。
10 逐分支审阅恢复、预备、授权移动与降枪。
11 核对优势带用途及旧契约断言。
12 检查短枪 report、前站、接敌与方向火。
13 核对队长构造及旧 stillForward 断言。
14 核对 burst、起瞄、射后冷却与重定位。
15 核对恢复目的与接力限制。
16 核对范围、评分、物理 OPEN 观测接口。
17 记录二次分析节点。
18 区分偏好和可达性、恢复非 mover 与个人冲突。
19 接入弹匣兜底、双入口门、短枪和恢复路径，补三个节点。
20 新增 FireReloadSoloTest 十个测试。
21 第一次全量：新测试环境构造错误。
22 定位 BattleEnvironment.of 与原有测试契约。
23 复核 EnvironmentKind 和经验证路线区别。
24 修复新测试构造，保留未核路线保守模型；约束 ASSAULT_WALK。
25 第二次全量：183 套件 1142 项，两处既有守位断言失败。
26 定位两例均为已有瞄准线、放弃后没有新窗口。
27 修复已有枪线与盲换位的权衡，不改旧断言；保留短枪两 tick 起瞄重试。

## 前一分支历史

- 01 核对 AGENTS 与 docs/plans/ASTRA_HANDOFF_PROTOCOL：隔离改动，旧测试不动，分节点交接；下一步确认分支。
- 02 `git status --porcelain=v2 --branch`：astra/fire-reload-solo，b397e05，初始无变更；下一步查历史样本。
- 03 FIRE_GATES_AUDIT L3–25：r85 第 1701 tick 末枪，空匣与超距非一回事；下一步比对节奏。
- 04 FIRE_CADENCE_AUDIT L5–7：三局枪声稀疏也受编制影响；不缩 ADS，下一步确认执行链。
- 05 GunnerBrain L41–148：团队执行早于个人停步，单改八格无效；下一步确认枪态。
- 06 FireControl L43–182：物理请求及完成观测独立，普通/独立入口分叉；下一步查团队任务。
- 07 TeamPhaseDirector L3283–3451：恢复移动会压住其他人，站点/探头/归队/正式 MOVE 等需逐人区分；下一步查切换点。
- 08 SquadManager L252–385：先战略和团队，再危险、感知和个人；成员丢失在 lost 处理。下一步落地换弹，未运行测试。
- 09 TeamPhaseDirector L276–315 与 CoverCoordinator reserve/release：确认复用站立遮挡、占位、枪态；下一步统一分支。
- 10 FireControl L345–458 与 ShortRangeCombat L163–301：clearShot 会刷新真实射点，短枪另有入口；下一步改服务。
- 11 FieldReload 和四个接线类已写；一次实路、超时转原地、枪态真实请求。尚未编译；下一步查冲突清单和射程策略。
- 12 GunnerBrain.position L315：无 advancePermit 会停；独存必须单独接入 terrain.move。下一步在团队调度前解散。
- 13 Encounter/SquadManager/GunnerBrain/FireControl：单人按 roster 解散，改个人真实选点与静止射击，保留实际换弹栈。未构建；下一步完成团队与短枪 band 门。
- 14 定向 grep 及 read 核对 RecoveryManeuverPolicy L158–218、TeamPhasePlanner L139–201，另有队长屏线特例；上下文估算到交割线。短枪/团队 R2 未做完，未运行 gradle，未提交；下一步先补完整冲突门。

## 2027-01-02 +08 · fire-reload-solo-c 最终收口（以上为历史）

- 核对协议、独立分支及基线 b397e05；9 个生产文件修改，新增 FieldReload 和 FireReloadSoloTest。
- compileJava 离线 exit 0；两组旧回归及新增套件定向 test exit 0。
- 检查旧 HOLD_FIRE 断言、逐人冲突和短枪重试；将放弃已有枪线的盲移改为位置收益比较，保留无枪线/新窗口分支。
- 新增第 11 项，覆盖 ideal 内、outer 外可推进和接力超限、非有限距离拒绝。
- 强制重跑离线 test build，exit 0，7 tasks executed；源码和测试先提交为 045cdeb。
- XML 统计 183/1143，失败、错误、跳过全 0；核对 JAR 1099580 字节和 SHA-256，详见 03_VERIFICATION。
- 更正交接与计划，移交主代理审查集成及实机；本树无游戏运行或远程推送。

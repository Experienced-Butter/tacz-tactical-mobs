# 短枪独立前压与方向射击

## 需求与问题

> 短枪角色（突击手、霰弹枪手等近距枪手）可以朝向大致敌人方向做不精确的真实火力射击；如果本队失去全部远射火力，或队长死亡，则短枪角色独立战斗，主动向敌人方向前进直到自己的优势/有效射程然后开火。

主线提供的可见 r16（14 人 line_infantry 镜像）统计：4 步枪、2 机枪、2 队长均有成功 FIRE，4 突击手与 2 霰弹手合计 0 次。蓝方突击手 845cbb 持 Glock17、17 发、range=21，个人 direct/area 均 OUTOFRANGE。此为修复前证据，非本分支运行成果。参照主线归档 `docs/astra/visible-r16-leaderless-fire-partial-9f2375.log`。静态定位：GunnerBrain 先调用 TeamPhaseDirector.execute；后者在无任务本地自卫前会无条件停步，个人精准与区域火力又都要求进入角色射程，因而仅改普通移动分支不够。

## 实现与边界

- `ShortRangePolicy` 只让默认 CLOSE 的 ASSAULTER/SHOTGUNNER 接管。`ShortRangeCombat` 在同一 Encounter 每 tick 首次需要时冻结一次支援结论：本队已加载、存活、有 AI、健康高于撤离临界、实枪弹容与弹匣读数正常、已装至少一发的步枪手、队长、机枪手或狙击手；实际已识别为 CLOSE 的枪不算，未知类别按长枪角色保守计入。长枪瞄准、短时冷却、拉栓、临时无射线不等于耗尽。空匣暂不算，装填恢复后重评。队长按项目现有无队长信号 `e.captain == null` 判断（含原本无队长的小队），不以距离远或无线电断链代替阵亡。
- `Encounter` 仅持瞬时状态。`TeamPhaseDirector` 在无任务或 OVERWATCH 的停步点前接入；`GunnerBrain` 在未托管时接入。CQB、紧急避险、正式移动/开火/换弹、准备/恢复专属行动、探身与 OPEN_RELOAD/归队等既有优先路径不产生新的队伍回执。撤退、初遇反应、危血、缺枪、空匣、重装、失去新鲜报告均不接管前压。无报告后让原搜索/巡逻机制接手，不跟踪敌方实体坐标。
- 只用本人 10 tick 内的 sight 或同一焦点团队 80 tick 内的 lastSeen/clue；团队目击超过 20 tick、受击扇区线索只能导向移动，不能用于新增方向火力。队长缺失或支援耗尽时由 TEAM 切 ADVANCE，分段最多向前 12 格，每 12–15 tick 重选路，竞技场调用 searchGoal 与 TerrainWalker 检查地面连通性、高差、路线和实时危险，普通世界走原导航。近距遇遮挡尝试侧移。进入按实枪类别、操控、弹容估算的 EngagementBand.outer 且原方向通畅则 ENGAGE 停步；本人重新通过 clearShot 后走 fire 实弹。精准上限仍为突击手 21、霰弹 12。
- 远处尚未入带或只有团队目击时，可在 56 格常规竞技场感知上限内独立进行方向射击，不放宽精准射击或更改 TaCZ 枪械参数。远处方向射击保留至少 1/3 弹容，成功后间隔至少 24 tick，带内方向射击为 8 tick，均服从原射击冷却、动作、真实弹量。`FireControl` 复用 fireSuppression 的散布、服务与 TaczGunAdapter.shoot。短枪压制的报告方向和散布后方向都须通过区块、实体碰撞方块与本队友军射线检查；短枪精准也复查散布方向。弹道、额外弹丸散布和伤害仍由 TaCZ 运行时决定。没有新伤害、补弹、瞬移或伪造 TEAM_SHOT。

## 验证

隔离分支 `astra/short-range`（基线 d2ba18e），执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，BUILD SUCCESSFUL in 47s，7 tasks executed。XML 汇总 128 个套件，786 项，失败/错误/跳过均 0；原 127/778 断言未改。新增 `ShortRangeCombatTest` 8 项覆盖角色、支援与临时冷却无关、两个独立触发、远近阈值和遮挡、空匣与保留弹量、情报过期/替换、步点方向和双射线友军负例。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`，809073 字节。存在原 Gradle/API 弃用警告。

未启动客户端、专服或 GameTest；策略测试不证明实际火力或移动。主线可见复验建议：

1. 同场景逐 UUID 核验短枪 `FIRE result=SUCCESS intent=DIRECTIONAL_FIRE`、弹匣递减；区分 `AIMED_FIRE` 与正式 `SUPPRESSIVE`，以实际 DAMAGE 另核伤害，绝不按尝试或状态算命中。
2. 分别制造队长死亡但仍有长枪、队长存活但所有长枪空匣两个场景。对照 `SHORT_RANGE_INDEPENDENT mode=ADVANCE`、每水平位移满 4 格才记录的 `SHORT_RANGE_STEP` 的 from/pos 和剩余距离、`mode=ENGAGE` 后停步开火。位移可能含侧移或外力，应配合画面复核是否接近。
3. 密封墙、友军挡线、过期情报、空匣、P1 OPEN_RELOAD 及归队、长枪临时冷却分别做负例。地形断路、没有合规换弹条件、正式动作占用时不保证能到达或开火。与卧姿分支集成时留意 GunnerBrain/FireControl 同文件变动，保留其独立的姿态处理。

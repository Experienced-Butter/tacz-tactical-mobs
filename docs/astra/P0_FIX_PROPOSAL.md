# P0 修复建议：恢复队长指挥下的观察与有效交火

基线：573e8d8（代码 a9751db）。仅诊断与设计，不包含实现或新测试结果。定位行号对应这版代码。

## 结论摘要

**先修重签与守射升级，不降 floor、不延长情报寿命。** 双方只有两支枪用过正式计划，随后各自退化为同一拒签结果。实机最强反证是：325 条恢复出现时都已经通过主焦点报告年龄门；3 张守射全部满租；不是“停火后报告必定过期”或“`covered` 要举枪所以全队永远签不出来”。已证实的问题是：射界采样短路、没有独立准备令、固定压制不转精瞄、恢复时只能原格选位。哪一类拒绝在这场占主导仍缺逐人数据。建议先记录每一门，再做队长有界准备、真实射界重采和守射重签；没有独立保底不得迈步、侧探或战术换弹。BREACH / FEINT 继续禁用。

## 1. 实机证据与置信边界

交接基线（非本轮运行）：[最终审查](../FINAL_ADOPTED_DESIGN_ASTRA_REVIEW.md) 第 3、28–33 行记载离线 78 套件 / 501 项 exit 0，JAR 574751 B、SHA-256 前缀 **5FED**（按原文，非口述 F5ED，本轮未复算）；约 1076 tick 取样双方仍 7 人，红 162/168、蓝 168/168；红 73 发 0 命中、蓝 28 发 1 命中，摘要称伤害 1。**原始口径有别**：[实机归档](live-integration-1076.log) L474–475 在 792982 对同一红方 4eec33、来自蓝方的 tacz.bullet 记录 4.80 + 1.20，健康落至 19.20、18.00，合计扣血 6。无弹丸 ID，不能由两次 DAMAGE 断言两发命中，也不宜把摘要的 1 写成实际只扣 1 HP。复测分开记录弹丸命中数、伤害事件数、实际扣血。

### 1.1 日志复算（以下为事实，时间为世界 tick）

流式解析 1060 行，取 `event` 精确值，按 `squad + plan` 联结；`squad + member + tick` 下 FIRE 与 TEAM_SHOT 合并后均为一对两条，不双计。L18、20、59：红 cf7846/assault，蓝 ed5dcd/fire_support；792746 开战，792777 接触，归档尾 793839（开战后 1093 tick，不等同于约 1076 的状态采样）。9 张计划均 7 人、minimumFire=1；共 9 SUPPRESS、48 OVERWATCH、6 MOVE/SPRINT_BOUND，0 AIMED_FIRE、0 sortie=true、0 TEAM_EXPOSURE、0 CQB。6 次 COVER_OCCUPY，**6 次起步仅 4 个不同成员**。

|队 / plan（签发 tick）|阶段|实弹首–末 tick（含）|发数|起步者 @ tick|结束 tick / reason|日志起止行（含他队交错）|
|---|---|---|---:|---|---|---|
|蓝 792918|LIMITED_ADVANCE|792918–792926|5|0c856d @792918|792928 arrived|265–325|
|红 792921|LIMITED_ADVANCE|792921–792923|2|114ba1 @792922|792925 pinned_or_defensive|285–308|
|红 792926|HOLD_FIRE|792926–792972|24|—|792974 lease_roster_or_focus|309–447|
|蓝 792929|LIMITED_ADVANCE|792929–792937|5|cc414c @792929|792939 pinned_or_defensive|328–373|
|蓝 792940|HOLD_FIRE|792940–792980|18|—|792988 lease_roster_or_focus|376–483|
|红 792975|HOLD_FIRE|792975–793021|24|—|793023 lease_roster_or_focus|450–528|
|红 793024|LIMITED_ADVANCE|793024–793034|6|cb94cb @793025|793036 arrived|530–561|
|红 793037|LIMITED_ADVANCE|793037–793051|8|114ba1 @793038|793052 arrived|563–598|
|红 793053|LIMITED_ADVANCE|793053–793069|9|cb94cb @793054|793071 hide_exposed|600–637|

首枪在接触后 141 tick；全部 101 发落在 **152 tick** 内。守射 66、推进 35。红 4eec33/M249 独发 73，蓝 5b363f/M4A1 独发 28；其余 12 人合计 0。101 条 FIRE 全 SUCCESS / SUPPRESSIVE / visibleTarget=false，TEAM_SHOT 全 SUPPRESSIVE_BURST（99 SHOT、2 LAST_SHOT）。该字段不能反证所有成员都看不见；蓝 L417、470 两次 LAST_SHOT 之间仍发弹，不能据标签判定已空仓。两队末发距离均 40.76，散布均 6.30°（L469、632）。L263、282 两名射手在各自首份计划前 1 tick 有 SIGHT；L638 红队长又在最后一拍结束同 tick 报 33.05 格目击。

### 1.2 两张实令按 slot 还原（均 sortie=false）

蓝 792918（L265–275、325），队长 cc414c。无射击回执只表示该计划未实射，不表示没枪或没视线。

|slot / member|duty / profile|实际状态|
|---|---|---|
|0 5b363f|SUPPRESS / STATIONARY|最低 6 发；首枪 L273–274 在 L275 起步前，本拍实射 5 发|
|1 b7e2ac|OVERWATCH / STATIONARY|无实射|
|2 cc414c|OVERWATCH / STATIONARY|签发，无实射|
|3 d4959a|OVERWATCH / STATIONARY|无实射|
|4 958210|OVERWATCH / STATIONARY|无实射|
|5 0c856d|MOVE / SPRINT_BOUND|目标脚格 (-21,62,62)，同拍起步，+10 arrived，无实射|
|6 73dfc0|OVERWATCH / STATIONARY|无实射|

红 792926（L309–316、447），队长 cb94cb；前拍受压结束后转守，满 48 tick 以 lease_roster_or_focus 结束，次 tick 又签守射。三个 HOLD 都恰满 48 tick，**无需用频繁丢焦解释这三个结束**。

|slot / member|duty / profile|实际状态|
|---|---|---|
|0 114ba1|OVERWATCH / STATIONARY|上一拍 mover，本拍无实射|
|1 f97b86|OVERWATCH / STATIONARY|无实射|
|2 cb94cb|OVERWATCH / STATIONARY|签发，无实射|
|3 01ad57|OVERWATCH / STATIONARY|无实射|
|4 ec0cf9|OVERWATCH / STATIONARY|无实射|
|5 ec1870|OVERWATCH / STATIONARY|无实射|
|6 4eec33|SUPPRESS / STATIONARY|最低 6 发；实射 24 发，至 +46 仍非精瞄|

### 1.3 两个不同时间开始的恢复长尾

蓝 L486–1060：792989–793839 每 5 tick 一次，共 171 次；红 L639–1059：793072–793837 同节拍 154 次。**325/325 均 NO_ACTIVE_FIRE**，不是 325 个无火 tick。蓝先停，红仍打到 793069。红 793071 L635–638 释放暴露终点、队长 RUN→WALK、终拍、目击；至归档尾距最后一枪 770 tick 未再见 FIRE。观察右截尾，非整局结局。

从 793072 起双方各 154 条恢复（members=7），各 8 次 FORCE_ASSESS/HOLD；红 ORDER 为 SUPPRESS 11、FLANK 10，蓝 SUPPRESS 7、FLANK 8、OVERWATCH 1（其中两条 broken_rotation）；红 114ba1、cb94cb、ec1870 各 13 次，蓝 cc414c、0c856d 各 11 次 COVER_UNAVAILABLE/UNREACHABLE，共 61。末例 L1054：STATION、16 candidates、1 threat。无新计划、起步、换弹或实射事件。可证仍在发宏观命令和尝试选位；**不能**将 ORDER 当作支援，不知每位的实时姿态、余弹、真实 LOS 或每个候选被拒的原因。

## 2. 根因排序与排除项

### P0 证据边界：报告有效 ≠ 本人身体点可精射（链路高置信，地形解释中等置信）

- `SquadManager:347–349` 可直接 `Perception.scan → phase.observe → cover.observe`；`Perception:97–98,120,139–155` 记录个人身体中心与主目标目击，掩体报告取眼点。`FireControl:184–191` 的 clearShot 经本人可见、同目标同拍样本再 remember / observe，**先写目击再返回射线结果**，所以存在“仍看见但不能射”的合法状态。`CoverCoordinator:64–74,92–99` 以目标 UUID 查报告，回填 lastSeen 用原 seenAt 而非当前 tick；`Perception:170–176` 的受击方向会清空 lastSeen，不足以生成目击。`TeamPhaseDirector:39,252–264,285–293` 区分 12 tick 目击和较长防御记忆；seen==null 提前返回，不走 L326。报告更新依赖同焦点目击时间，**不要求 SUPPRESS 开枪**。日志只有 7 条 SIGHT，并非报告刷新账本；不能把最后一条当成最后一次刷新，亦不能推出 325 次各是哪位在看。
- `TeamPhaseDirector:144–155` pressure 是本人眼位到报告眼点的范围及安全线；direct 要 `Perception.visible`（`Perception:31–39` 校验有效、非隐身、距离、加载、LOS）再到身体中心过 `FireControl:168–180` 方块/友军线。两者端点不同，身体被坡沿遮住、眼部可见或队友截线都可能只有压制；这解释**可能性**，无逐射线日志不能指定本局遮挡物。`FireControl:157,332` 的 LAST_SHOT 由 burst 上限产生，压制日志 visibleTarget 硬写 false。`integration/tacz/TaczGunAdapter:38,43–46,151–160` 把 aiming 与 advisory canFire 分列，后者还受冲刺余时等影响；`FireControl:203–207` 的精瞄延时是执行门。`CoverCoordinator:301–302,313–329` 恢复只准已居中同脚格 STATION，路径候选数不代表同格可用；这会放大固定几何阻塞，却不能证明所有 61 次失败都来自同格门。

### P0-1：重签把瞬时枪态和射界压成同一位，失败后没有队长准备令（代码高置信；哪一位实际失败未观测）

下列路径相对 `src/main/java/com/example/tacztactical/`，D = `runtime/TeamPhaseDirector.java`，P = `core/team/TeamPhasePlanner.java`，S = `core/team/TeamSnapshot.java`。代码中构造快照的实际入口是 D:79–85、132–142 `sample`、312–322 `update`，不是独立 `snapshot()`。

- D:125–141 将弹药样本合法、非拔枪/换弹/拉栓、健康、canFire、非冲刺、毫秒冷却、nextShot、relocateUntil 汇成 ready；S:61–75 `live = ready && !reloading && !warningOnly && rounds>0`。D:315–318 两个 lane 都用 `gun.live() && …` 短路。即使地形完全不变，冷却或短暂冲刺也会令“没测”和“测了不通”同为 false。**未显式把未举枪或未计满稳定延时作为签发条件**，不应删不存在的门；当前眼位/身体点不通时也无先行姿态准备令。
- P:51、70–83、91–99、114–140 普通 floor=1，先预占 mover 扇区压制、不得挪走唯一火力，后分静止职责，active 不足才拒绝，最后才允许有余量换弹。`suppressionLane` 还需 live 且够 6 发，直射只需 live 与 aimedLane。**1–5 发 + 仅眼点压制线 + 全队无其他合格枪**可稳定复现拒签，即使仍有余弹；与“仅瞬时冷却”应分测。恢复换弹只允许硬掩体后空枪，不能救低弹非空者（D:105–108、429–441）。本场余弹未记录，不能将其归因于耗尽。
- D:285–327 先过滤失联、缺图、缺新鲜目击、撤退；只有进入 decide 后空结果才统一打 NO_ACTIVE_FIRE。D:79–85 扔掉规划器 Status，也过滤不支持阶段；不能把该字符串当成七人的物理射线全堵。七人、已判指挥、普通 contact 的 sharedCover=false、无破局输入使 floor 失败成为首要检查点。失败按 +5 重采，同焦点期间进入恢复。D:554–582 在 managed 时接管，未分配者可走已有 STATION peek 或符合条件时尝试 `shoot(false,false)` 本地自卫，并非一概禁止开火；有正式令的普通 OVERWATCH 则通常停步降枪。L639 后无 FIRE 证明这些路径没产生实弹，不证明都没尝试。反锁风险来自**无有效枪时没有队长授权的准备路径，靠下一次瞬时采样或本地自卫自行变好**，不是需要把 floor 改成 0。

### P0-2：守射与推进共用角色偏好，固定压制不转精瞄（高置信）

P:91–99 机枪手有压制资格时即使也有直射线仍选 SUPPRESS；P:114–140 另有推进专属扇区锁。D:294–300 在计划有效时直接返回，D:528–550、574 固定 SUPPRESS 只取 `pressure`、发 `fireSuppression`，没有“新获直射→转精瞄”；只有已分配 AIMED 的固定枪走 `clearShot` 和精瞄链。故红两次 HOLD 共 48 发即使后来具备直射也不会切换。蓝 792940 无 mover，5b363f 是步枪手且获 SUPPRESS，反推在签发的普通 station 判定中 live 为真而 aimedLane 为假；不能将蓝也归因于机枪偏好。另 12 人是无 lane、暂不 ready、超距还是被遮挡待埋点。固定射手等到稳定时也没有重新评估分工的时机，不能靠降低散布解决。

### P1：执行保底与失效粒度（代码高置信，非本场 325 次的直接入口）

D:347–348、402–418、441、457 的 `covered` 用于额外侧探、换弹和 mover 消费，不是 D:322 正式计划初签门。排除 extra、规避、无效枪、移动者；普通分支是 lane +（canFire 且过 nextShot 或近期实弹）计数，**没有直接要求已举枪且已稳定**，反而可能把尚未稳定的枪提前用于换弹保障；mover 分支才额外要求 aiming、同计划有效时段、同扇区 SUPPRESS 实弹（D:95–103）。不能对二者统一放宽。D:371–398 对任一固定枪不 operable、失线且无合法续压就可结束整拍，未以剩余枪重新算 floor；但没有将单纯瞄准延时未到列为 lane_lost。本场 9 次终拍均非 lane_lost 或 gun_or_health；3 次满租、3 次到达、2 次受压、1 次到位却失保护。优先修重签、补原因，不延租掩盖。

### P1：额外侧探机会窄，和重签共享采样问题但不是同一故障；CQB 需专场

`TeamPhaseDirector:294–300,347–356` 只有 HOLD 草案发布前、已有独立 covered 才尝试 offer；本场最多 **3 个发布时刻**，不是 325 次恢复或 144 个守位 tick 都会重试。`TeamExposureDirector:95–138,156–164` 要原 OVERWATCH、硬掩体、live 且 ≥6 发、角色可多发、未受压受伤、居中站姿受全威胁保护、本人同焦点 ≤12 tick 样本，还要一步同高侧窗、通道/占位安全、从**侧窗**到旧点的射线且出窗前持续新鲜。已藏好的人不易刚目击，刚露身的人难已藏好，非逻辑矛盾但交集短。超时或未曾亲见时即使队友刚报告也不能入选。没有 offer 拒因，不断言唯一原因。`TeamExposureRuntimeTest:44–155` 覆盖改令、资格、一步、Burst 意图/预算/时钟及旧信号等单项，未见实际 offer → reserve → publish → execute → protected return 完整联调；`TeamPhaseRuntimeTest:36–139` 同样不能替代逐 tick 场景。

`SquadManager:281–282`、`GunnerBrain:41–42` 均先冲突后普通；`CoverConflictDirector:44–51,105,237–255,279–292` 需实际近邻冲突集合与指挥条件，非远距目标自动触发。此局开距 48.55、两末枪 40.76、最后目击 33.05，不具备已确认的同掩体 ≤2 格样本；既不能证明从未有人接近，也不能以 CQB=0 反推抢占失败。保持物理占位仅做否决或冲突，不准借它给普通射击提供隐藏位置。

## 3. 推荐变更契约与顺序

### 3.1 主方案：运行时保留证据，纯规划只接真值；另发不含火力的准备令

不让同一布尔量同时代表“这里能看到”“这枪现在能工作”“已稳定”“刚打过”。优先保留 S.Gun、Contact、TeamPhasePlan 记录形状及 `Gun.live()`、`Assignment.activeFire()`、原 `plan(snapshot)` 调用契约；CQB 仍用旧入口。新增不可变的每人每焦点采样旁表，由运行时持有，纯策略仅接不含实体的值。提议字段如下（非存档）：

|数据|字段与生产者|消费者和明确禁止项|
|---|---|---|
|Observation|focus、reporter、observedAt、source=SELF_VISUAL / TEAM_VISUAL / CLUE、pointKind=BODY / UPPER / EYE、point；感知写，个人点和共享点分表|同焦点真实目击才可进 12 tick 区域窗；CLUE 只引导观察。队友点永不写本人最后点，发弹、转述、锁定、受击不推迟 observedAt|
|LaneProbe|member、focus、tick、实际脚格/姿态/眼位、directPoint、areaPoint、direct/area 各自 verdict=PASS / NO_LOS / OUT_OF_RANGE / UNLOADED / BLOCK / ALLY / STALE / NOT_SAMPLED；另记 poseHint|按当拍真实眼位测，先验本人可见才取目标身体样本；区域仅用有来源的报告。poseHint 只是同格可安全试的姿态，绝不变成 lane、不得从拟议侧窗向隐藏实体查询|
|GunProbe|gunId、实装弹/容量、health、warning、draw/bolt/reload、sprint、原生冷却、nextShot、relocate、canFire、aiming 回读、settledSince、拒因位集|区分不可用、可短时准备、可签发、可扣扳机。缺枪、异常样本、空仓、警告未完、换弹均不计火力；计时不替代原生回读|
|PrepareOrder / ShotReceipt|前者含 issuer、team、focus、generation、issuedAt、deadline、每人唯一 PREPARE 或 WATCH；后者含 planKey、focus、sector、member、gunId、duty、intent、tick、result、stationary|准备令与正式令互斥，无 mover/开火/额外侧探/战术换弹许可。回执只由 TaCZ 成功返回产生，不能用准备开始、警告、WAIT、END 或命令代替|

**签发与执行分界**：几何 PASS 与 `ready` 独立计算；`Contact.aimedLane/suppressionLane` 只传实际 PASS，P 仍显式与 live 及余弹门求交。已有真直射线、枪已可操作但尚未举枪/稳定者，可领 HOLD/AIMED_FIRE 并在令内举枪，不能因此立刻承担实际保底。只有冷却/收步/姿态可能恢复者走独立 PREPARE；绝不把 `ready=false` 强写 true。若确需把旁表移入 S，使用新增可选值及旧签名委托构造器，默认 UNKNOWN 不给新权限；逐个回归 CQB 构造点、纯策略固定样例和 `decide` 兼容包装。不要全局放宽 `live()`。P 新增显式守射策略入口或参数，旧签名保留原行为；运行时保留拒绝状态与自有拒因，不再用 Optional.empty 抹平所有错误。

### 3.2 每 tick 调用顺序与状态机（设计伪流程，不是实现）

1. **先抢占**：危险、真撤退、冲突/归位所有权按既有顺序核对；`conflict.update → phase.update`，执行 `conflict.execute → phase.execute` 只消费一次。失去队长、通信、地图或焦点变化立即撤旧令和回执，只释放自己仍拥有的普通租约。无队长/单人不发准备令。重伤、规避者不计数。
2. **观察 → 冻结**：在 D 的 `seen==null` 提前返回前，合并本拍已完成的合法扫描；按焦点、成员、时间戳去重，缺新鲜报告时轮询至多两名可观察者做真实复看，其他成员沿原扫描节拍。若现有扫描调度在阶段更新之后，则消费上一拍有原时间戳的报告并在需要时补测；不在规划器内调用会换焦的 scan。补测导致焦点变化则放弃这一帧、下拍重建。没有新目击只可依记忆定向观察/到期搜索，不能刷新射击窗。快照捕获后如成员执行时换焦，取消余下旧令。
3. **测量 → 分配**：对每人分测真实枪态和两个 lane，不依赖本 tick 是否会开火。统一 D.direct、clearShot、fire 与 invalid 的可打点选择：本人已通过可见性后，先身体中心，必要时仅尝试一个包围盒内可见上躯干样本；每点独立范围、加载、方块、队友线测试。选中点一路传到实际弹道，拒绝 `FireControl:220` 无条件改回中心；散布后最终安全线仍复核。若项目只允许中心点，关闭第二点、保留拒因对照；眼点可压制并不自动允许精瞄。
4. **可签则签**：保留 P 的推进配额、受压禁进、个人 outer/ideal 和短程安全硬掩体约束，不把最大射程当优势带。先为每个 mover 锁同扇区另一人静止 SUPPRESS，完整计划中预定 SPRINT_BOUND 或 ASSAULT_WALK，绝不中途切模式；无效果证据后者仍不签。HOLD 不锁推进压制，真实直射优先于机枪角色偏好，只有 area 时才分 SUPPRESS；常规 floor=1 不变，只有合格枪可作计划席位。若尚无可执行保障则先 HOLD，不派移动/战术换弹。规划前预检与签发后支援凭证分开，**不要求新计划在签发前已有本计划回执**。
5. **不可签时**：`无有效枪 → 有界 PREPARE → 实际复测 → 正式 HOLD 或退出`。有同焦点新鲜证据、合格成员、短时可恢复枪态及真线，或新鲜报告指向同格可安全调整的观察姿态，才选 1–2 人停步、转向、举枪、收冲刺/观察；不换脚格、不开火、不要求动用唯一隐藏者冒险。其余 WATCH，旧 peek 和本地自卫不能并发消费准备成员。首版准备最多 8 tick，逐拍实测，首个真实可签样本即结束准备并重算；姿态失败、受压、失新鲜或超时取消，回到无火恢复，至少 5 tick 后再选，连续两次无变化则轮换/等待新的证据或枪态变化，不滑动续期。无可恢复点则保留原防御/搜索及统一的硬掩体单人空枪自救，禁止借恢复发起前压。只有 1–5 发且仅有区域线时仍不得当压制手，先找其他枪、本人直射或合法换弹；若持续物理无解，明确报告而非虚发令。
6. **正式执行 → 精瞄转化**：`停步 → 举枪回读 → 本人复看 → 稳定 → 真射 → 冷却`。切枪、失姿、换焦或移动重置真实稳定时钟，不倒填；首次真回读才起算，按 `FireControl.delay(...,false)`、当前目标、本人同拍可见、选中点安全、移动与原生枪务门最终裁决。HOLD 每 3 tick 及可见性变化时检查固定压制/备用者；连续两次有效直射样本则由队长原子重发一份完整 HOLD，把非锁定枪改为 AIMED_FIRE，必要时留独立压制。保留同枪同焦点且持续回读的真实姿态时间，不能继承任何支援回执。源租期内最多一次机会性重签，继承原截止上界；与在途侧探/换弹冲突时先等安全交还，紧急抢占除外。推进锁定枪不擅改意图。失线已开火者只可按本人最后可见点 ≤2 发/6 tick 续压，重签不能刷新预算，友军穿线、过期、失焦立停。
7. **分开核保**：`coveredForFloor` 逐个重验同枪、静止、非 RUN、正当射线、已举枪及对应意图实际就绪；正常枪间冷却仅在有同令近期真回执且当前仍可保障时桥接，不将准备、额外侧探、续压或换弹者计入。`coveredForMover` 起步和在途每拍另查 **另一名** 同 planKey（队伍+代次+签发 tick）、同焦点、同扇区、静止、未规避、仍有弹和有效压制线、举枪的指定 SUPPRESS，在 `[max(issuedAt, now−8), now]` 有 SHOT/LAST_SHOT；首次等 ≤5 tick，未得证据不走，起步后失保立停撤令。先执行 mover 也只能等，不能倒借未来射击；RUN 全程不射。换弹签发和执行均检查剔除换弹者后保底，实际硬保护、全队无在途且同 tick 独占；已开始不伪取消。CQB 独立 3 tick 支援窗不改。
8. **失效 → 重评**：硬失效（撤退、CQB、失指挥/焦点/名单、危险、预约/路径、失去真实支援、到位暴露）立即停相关动作，解除旧令；阻射先停枪，不给任何宽限射击。短暂姿态/冷却变化只转等待，重测其余枪和 floor；无 mover 的 HOLD 若有其他真保底可重分，若跌破保障则停止保障消费、转准备或恢复。正常 `[issuedAt,issuedAt+48)` 到期不续租，下一 tick 复评；新目击、收步完成、枪务就绪、失线等事件唤醒重评，最多每队每 tick 一次，静默失败保持 5 tick 重试。区分 `lease_expired / roster / issuer / focus / lane / blocked / pose / ammo / no_report / no_ready / reservation`；同一 tick 只发布一次，不允许旧回执串入新令。

### 3.3 侧探另案：共享证据模型，不放宽本人精射或续压

先补 `offerRejected` 逐门计数；在独立固定保底已成立、未派 mover、未用过 sortie 的 HOLD 内，每 4 tick 或新报告到达时由队长复评一次，剩余时间不足一次安全出入则不派。只允许发布新版完整表，不原地篡改旧令；沿用原截止时间与单次预算，撤回可在旧拍结束后有界无火完成。保留硬掩体、同高一步、双向通道、保护、实际占位、预留与近失门；不假定侧窗已有原子双格锁。

**需裁决的扩展**：把 `entry` 分为 SELF_BODY 与 TEAM_AREA。本人新鲜点优先；无本人点时，同焦点有来源、≤12 tick 的真实队友报告只能授权队长签发的额外侧探与到位首发区域压制，侧窗至区域的射线与到位实测都要通过；过期或首发失败立撤。没有本人新视野则首发后撤，不以队友报告续压；有本人真实样本才建 lastVisible，稳定后精瞄，丢失后本人点 ≤2 发/6 tick，整次 ≤6 发/18 tick 暴露，出入各 ≤14 tick。近失/受伤/危险即回撤并降低后续意愿，窗口被占、回撤失败有明确拒因。若不批准 TEAM_AREA，保留本人首发条件，只做拍内复评并单列实测机会数。**侧探不能用来为零火力自举**。

## 4. 分层验证与放行门槛

以下是后续门槛建议，不是本轮运行结果。先在相同场景仅加观测复现，再做同种子、同枪包、双方换边、相同采样窗的对照；原有 501 项全部保留，新增独立测试，不改已有断言。

**观测先行**：每次决策记录 `squad/tick/planKey/issuer/focus/reportAge/source/status/active/floor/readyCount/preparingCount`，每人记录上述两路 verdict、余弹、警告、冷却、aiming/稳定年龄、步态及原因位集；拒签时完整一次、后续变更或每 20 tick 汇总。记录 `PREPARE_START/END`、`HOLD_REISSUE`、`FLOOR_RECHECK`、`MOVE_SUPPORT`（射手、回执 tick/年龄）、`EXPOSURE_OFFER`、`CQB_CONFLICT`、每次真实触发意图/结果与可见性来源。独立记录一次试验的决策总数、可恢复窗口、长尾、伤害与路径耗时；禁止诊断为敌方隐藏信息开采样后门。原日志可见的 9/(9+325)=2.69% 只是签发/已记录尝试代理量，不是全 tick 签发率。

**纯策略**：真线 + 未举枪可领守射但不能担保；真线 + cooldown/冲刺余时只能准备；假设站姿线/未加载/友军线无资格。机枪双线 HOLD 应选精射，推进锁定仍 SUPPRESS；1、5、6 发边界，唯一支援不可换弹，全员空仓仅串行自救；失队长/撤退/同掩体不发普通令。区域报告 12/13 tick、未来时间、换焦、单方向线索、盲射不刷新样本；零伤害、未知枪数/行为/效果不启用破局；个人带内、外沿及过冲分别测。

**运行时逐拍**：用受控时钟、真实控制器和可替换枪态/射线/预约输入，不能只调用静态布尔助手。重放两张表，分别模拟枪间冷却跨租期、只眼点通、上躯干可见、全遮挡、无弹、观察者与射手不同；准备超时不续租，失姿恢复不倒填，成员执行顺序互换、同 tick 换焦、旧回执/异扇区/自己/额外枪/续压拒绝，起步 5/6、回执 8/9、租期 47/48 边界。模拟 `offer→reserve→publish→HIDDEN→PEEK_OUT→EXPOSED→首压→稳定精射→失线续压→WITHDRAW→归位/释放`，含本人/团队来源、迟到报告、首发 WAIT、友军穿线、近失后再选、回路堵塞、提前终拍、CQB 抢占不删新出口。验证跨队禁配及同障碍 ≤2 格与略大于 2 格对照、同 tick 两人换弹竞争、队长死亡、危险抢占。

**实机**：建议原地形 7v7 至少 5 场，每场开战后 1100 tick 或先结束，另做固定可见、全遮挡、近身与侧窗夹具各 5 次；无合格分母记 N/A 并补夹具，不记通过。所有数值为试验筛查线，不写进 AI 决策或要求为达指标乱开火。

|项目|分母与建议门槛|
|---|---|
|签发与活性|分别报所有尝试和独立复测有合格枪的指挥机会；后者 5 tick 内正式签发 ≥90%，纯准备令不计。可恢复条件持续时 NO_ACTIVE_FIRE 最长 ≤40 tick、无超过 80 tick 的无解释无火窗；全遮挡对照必须零违规射击/启动，允许保持观察|
|精瞄与战果|直射持续足够完成真实 delay 的 HOLD 窗内，≥80% 获 AIMED 分配；另报 AIMED/全部职责与 AIMED 实弹/全部实弹，原场后者 5 场合计目标 ≥15%，固定直射夹具 ≥50%。原场至少 3/5 场各有 ≥2 次独立确认命中且敌方实际总扣血 >6 HP；按弹丸去重、核对 HP，不把压制每发命中率当目标|
|受限推进与时长|原场按队报起步/到达/终止、相对距离、从接触至首枪和最长停火；至少 3/5 场出现合法推进或有连续带内守射证据。固定有路线夹具至少 4/5 次在 48 tick 内到保护位；无支援前压、RUN 开枪、带内强推、串用回执、超租和换弹并发均为 0|
|侧探 / CQB|条件齐备夹具各至少 4/5 次出现完整侧探回路和首拍压制；真可见持续够久必须见精瞄回执，近失/失线预算违规 0。受控同掩体冲突 5/5 次下一次队长更新抢占，危险/失指挥对照不签普通令，跨队冲突占位、出口误删、无支援绕侧均 0|
|禁止项|未建立可靠行为、压制效果及敌活跃枪数证据前，BREACH/FEINT/依赖效果的 ASSAULT_WALK 签发均 0；无证据续压、警告计作火力、隐藏信息用于攻击均 0。任何硬违规立即停止放行|

## 5. 白名单、分工、回滚与待裁决

本次只写本提案。下列为**未来建议白名单**，非本轮授权；按阶段顺序交给 Astra，涉及同一文件必须串行，由 lead 审核差异、独立构建测试和实机验收。

1. **A 观测与复现**：`runtime/TeamPhaseDirector.java`、`FireControl.java`、`CoverCoordinator.java`、`TeamExposureDirector.java`，复用 TacticalTrace，必要时 `SquadManager.java` 只调整真实采样接线。先不改行为，量化拒因、隐式冷却、眼点/身体线差异及目标变更；若主要是实遮挡或低弹，调整后续优先级，不能宣称光拆 ready 就能恢复。
2. **B 纯策略**：`core/team/TeamPhasePlanner.java`、新增准备决策值类型，只有必要时改 `TeamSnapshot.java`，保持原构造/调用契约；锁定支援与守射偏好分开。新增 `TeamFireReadinessTest` 等新测试，禁止改旧测试。
3. **C 运行时**：`runtime/TeamPhaseDirector.java`、`FireControl.java`、新增采样/准备值对象；只在需要时调整 `Perception.java`、`SquadManager.java`、`CoverCoordinator.java` 的真实报告与调度。新增 `TeamPhaseLifecycleTest`；先验证中心点基准，再独立比较上躯干回退。若只有区域线且全队余弹均不足 6，维持无火防御，另报需不需要队长专门低弹恢复策略，不暗开战术换弹。
4. **D 侧探与冲突回归**：`runtime/TeamExposureDirector.java` 和 D 的签发接线；新增 `TeamExposureLifecycleTest`、`TeamPriorityIntegrationTest`。不改 CQB 策略、占位注册、TaCZ 适配器、配置、构建、资源、存档或现有测试。独立测试新报告分支、负例及 CPU 成本；每 tick 缓存仅本次采样，实际扣扳机前不能复用过期安全判定。

**风险与回滚**：每阶段独立可回退变更。射击越权、同 tick 双消费、支援失效未停或预约泄漏立即退回上个经验证阶段；先撤 D 扩展，再撤上躯干采样和提前重签，必要时成对回退 C/B，保留 A 诊断，不能用恢复自由交火或降低 floor 兜底。跟踪重签次数、每队射线数与服务端 p95 tick 用时；相同负载 p95 较观测版升幅 >10% 时先停额外轮询、查重复采样，保留最终安全检查。基线本身不作为已通过玩法版本。

**待 lead 裁决**：① 是否接受独立非火力准备令，推荐接受，不伪造成零保底 HOLD；② 是否允许已确认可见的上躯干第二点，推荐独立对照后开启；③ 是否允许 TEAM_AREA 仅作额外侧探首发，推荐在明确变更原本人首发约束后试验，未批准仍本人限定；④ 上述实机筛查线和低弹无解场景是否另立需求。无论选择如何，真实同令支援、个人续压、禁止透视与破局禁用均不变。

# 团队控制审计：命令撤销后，谁还能阻止单兵行动？

基线 `66839d8`，工作树 `astra/team-control-audit`。仅审计，不改玩法、测试、配置，不启动游戏。下文 Java 行号均为此提交，路径相对 `src/main/java/com/example/tacztactical/`，未特别注明的类在 `runtime/`。目标是解除协同义务，而不是让枪手无条件开枪。

## 方法与结论

沿 `SquadManager → TeamPhaseDirector.update → GunnerBrain.tick → execute / ShortRangeCombat.tick → FireControl` 检查接管顺序、失效出口及物理回执，抽查感知、开放地形队列、姿态、掩体和探头的入口条件。以 [r25 原始记录](../astra/visible-r25-multi-regression-a3c011.log) 按队伍、成员、事件与 tick 定向抽样，用 [r20/r21 主线复盘](LEADERLESS_FIELD_RELOAD_INTEGRATION.md) 作历史对照；不是 r16–25 逐局重放。静态分支可证不等于该局发生，不根据一张画面或一条动作意图认定真开火。以下排名以阻塞持续性、可达性和用户目标为准。

|排名|严重度|结论|证据级别|
|---|---|---|---|
|1|高|空匣短枪从 TEAM 切到无指挥时，独立换弹入口与模式切换互相等待|静态可推导；日志只证实其他入场状态|
|2|高|有队长、无有效计划时，长期断线的有弹长枪仍足以让短枪退出自主接近|静态可推导；需持续遮挡对照|
|3|中|失去指挥后，独立短枪在接敌带外仍受固定三分之一保留门限制|静态确定；不等于带内停火|
|4|中|独立装填缺少同一把枪的完成校验，可把换枪算成换弹完成|静态条件成立；未证实实战中换过枪|

### 1. TEAM + 空匣无法启动独立换弹

**触发**：竞技场短枪先以 TEAM 打空再失去队长，或原本独立但短暂失去报告、失去适战条件等导致 `release`，恢复时仍是空匣。设当下人、枪、备弹与环境合法，有新报告，未处于紧急冲突、撤退或其他有效独占动作，原地无硬掩体。

**链路**：`Encounter.java:367` 初值 TEAM。`GunnerBrain.java:41–43` 优先处理冲突与阶段；`TeamPhaseDirector.java:2838–2841` 无任务时仍调用短枪逻辑。`ShortRangeCombat.java:61–75,82–97,168–171` 在重算指挥和支援前，用**上次** `shortMode` 判独立换弹；旧值 TEAM 不通过，随后的零弹分支直接 `release`，不可能执行后面的 `decide`。`core/team/ShortRangePolicy.java:35–39,50–52` 还要求 `armed` 才能进入 ADVANCE/ENGAGE。下 tick 输入不变仍走同一出口。长枪独立入口 `TeamPhaseDirector.java:2765–2779` 不能替短枪解决。若回落到普通 `shoot/service`，`TeamPhaseDirector.java:2695–2701,237–239,2590–2595` 与 `FireControl.java:57–63` 对竞技场空匣仍要求硬掩体，即便 recovery 也一样。拒绝日志有 `now % 20` 采样，不能用没有 DENY 反推准许。

**后果与最小修复**：无掩体且外部状态不变时，既不能获得首颗子弹进入独立态，也不能因独立去装第一颗。把“当前成员是否已解除协同义务”与“上一帧移动模式”拆开；先确定当前权属，再决定空匣的合法停步、真实请求及观测，最后才对有弹者算跑/射。不能把纯函数的 TEAM 分支改成一律 true；旧值为独立而新有效计划重新接管时也要反向防越权。覆盖 TEAM→失令、报告暂断→恢复、已有独立态、原计划仍有效四组。非竞技场另有入口不对称：`GunnerBrain.java:43` 也会调短枪，而 `FireControl.java:115` 在非竞技场必拒；`ShortRangeCombat.java:70–73` 忽略拒绝仍返回 true，会吃掉当次下游处理。应显式转交非竞技场原有的物理服务，不把竞技场授权扩散到全局。

### 2. 有枪、在范围内，并不证明能提供持续支援

**触发**：队长活着且存在有效位置报告，但无可执行正式任务；仅一名健康、有弹、射程覆盖报告点的长枪被固定墙面隔断多轮，短枪在接敌带外有合法路线。`ShortRangeCombat.java:20–39,82–89` 按 tick 缓存支援，传入角色、枪种、健康、容量、弹量与距离。`core/team/ShortRangePolicy.java:17–28` 有意忽略本 tick 射线、操作状态等；没有“长期从未可射”的时间维度。只要这些静态输入保持成立，`decide:35–39` 就持续返回 TEAM，`release` 取消自主态，跳过 `ShortRangeCombat.java:102–120` 的独立 RUN 接近。此时有机会走其他队形、近射或方向射击路径，**不能**断言必然全队零 FIRE。此项与队长死亡不同：`e.captain == null` 时支援短路为 false。

**修复与验证**：只在无有效职责/计划的恢复窗口，按焦点、名册和支援者跟踪近期可交付射线或实际开火，给予短暂循环/换姿容忍；持续不可交付才释放本地接敌。仅剩一名长期隔墙长枪与偶发一拍冷却做正反对照，切换焦点、移除支援者后不得沿用旧证据。不要将单帧 `canFire=false` 解释成指挥死亡，不能把潜在火力当作正式压制回执。

### 3. 保弹策略仍进入独立分支

`ShortRangeCombat.java:102–113,130–136` 的 ADVANCE 与通用方向射共用 `core/team/ShortRangePolicy.java:42–47`。例：实际容量 6、余 2、带外但仍在合法射击窗口、目视且枪与射线可用，`2 > (6+2)/3` 为假；余 3 才过。函数没有权属输入，所以队长已死也一样。这是与新要求冲突的既有战术保弹规则，不是残留计划对象；不限制带内 `inBand=true`，也不阻止 RUN。为独立者单列保弹选择，保留真实射程、当前射线、弹量与冷却复检，不能用感知上限替代合法距离。测试同距离、同枪、同一条射线，余弹 0/1/2/3，交叉正式团队和独立模式；仅比较合法窗口，不要求超射程出弹。

### 4. 独立装填的完成回执弱于 OPEN_RELOAD

`FireControl.java:71–90,93–123,131–153`：正式 OPEN 记录 `hand` 对象、枪 ID、容量及起始 tick；独立路径只走 `startReload`，保存 `m.weapon` 和旧弹量。没有对应 feed 时，`observedReload` 仅检查当前枪 ID 和弹量上升。若同 ID 的另一把已装弹枪在轮询前替换空枪，且无进行中装填，可能报 `RELOAD_DONE`。这不是凭空造弹，但会污染“本人原枪真实装填复出”统计。建议复用不带任何团队权限的物理身份记录，在请求前捕获栈，完成时核对同栈、同容量、同请求及真实增弹；同 ID 不同栈、原枪正常、受击中断各测一次。不要因解散清掉尚在观测的物理装填。

## 生命周期复核与反证

- `SquadManager.java:132–136` 队长移除时清空 captain 并调 `disbandCommand`。`TeamPhaseDirector.java:1232–1300` 处理 rejoin、open、recovery、understudy、preparation 和 exposure；有计划时释放 reserved、清 plan/extra/aimedBursts/bands/shots/shotHands/moving/weapons，解散还清 watches、awaitingRearm、relief 与 retryAt。`Encounter.java:89–90` 在实际 `disband` 后记录事件。**不能把全部集合未清当作已知根因**。`end` 在 plan 空时提前返回，但未证明存在同时非空且会再次授权的集合。`openFeeds` 是物理对账，不是权限。
- `TeamPhaseDirector.java:1316–1319,1353–1367,1386,1429` 会检验实载队长、队伍、焦点和观察；失令后仍可有 `managed/recovering`，这是本地执行入口，不等于正式计划存活。`reconcileCommand:1280–1282` 可按 `captain_unavailable` 解散，但 `execute:2759,2765,2771`、`Perception.java:70`、`FireControl.java:290–291` 用 UUID 是否为空判无指挥；若卸载保留 UUID，可能出现权属分歧。需核实上游卸载时序，不能直接推断每次死亡都中招。`prepareAborted/recoveryEnded` 在 1209/1063 写入并在 2767、2795–2807 检查等于 now，属于同 tick 交接风险，不能解释长期死锁。
- `OpenLineDirector.java:40–41,192–205` 对队长为空或不可用有防线；`CoverCoordinator.java:290–316`、`PeekController.java:272` 的 hold 需结合来源和真实站位验证。`GunnerBrain.java:45` 导航完成也可写 WALK，`ShortRangeCombat.java:109–120,147–159` 有真实停步射击与失败转 RUN 的分支；单条 WALK 标签不证明在普通走路。应联查位移、导航、冲刺、匍匐、开火结果。未证明 `OpenProne`、编队或探头租约导致实战贴脸僵持。

## 日志能证明什么

- r25 蓝 `371fa5`：1006/1008 行 tick 546082 解散并清 FLANK；1032/1036/1040 行 546083 三名短枪进入 ADVANCE；1053 行 546085 步枪 `125bbe` 在 42.76 > 42 时发起接近。1449/1587 行 `8d103a` 546200 空匣独立换弹，546244 观测 30 发，间隔 44 tick。1569 行 `f21910` 546236 才申请，1661 行 546264 已终局，不能借用另一成员的 DONE。该样本反驳“一解散所有人永远不动”，不能证明 TEAM 空匣切换成功。
- r25 `b9d48e` 1439/1445/1463/1474 行，在距离 11.16–11.31、outer=12 时于 546198/199、546202/203 连续 ADVANCE↔ENGAGE。`ShortRangeCombat.java:83–99` 要求 visual 与 lane，切换重置 aimSince/burst；可能是挡线、视点或报告变化，单凭切换不能说目标未刷新或该人从未发射。
- 主线复盘 32–35、41、46–47 行：r20 已独立短枪有空匣→DONE→本人 FIRE 正例；r21 红 `0a1e91` 仍 14/30 但 HEALTH 不适战，不能按有弹计为可射。早期长枪空匣拒绝不能直接当本基线短枪缺陷的实证。

## 不应改与待验证边界

保留真实生存/健康、个人受击与危险、地形可达性、友军挡线、目标时效、实射距离、LOS、拉栓/拔枪/冷却、真实备弹消耗和动画等待。`TeamPhaseDirector.java:2668–2692` 的 TEAM_SHOT 要有任务和 fired 结果，固定支援还另受条件约束；无计划时只看本人的 `FIRE result=SUCCESS`、弹量和位置，命中伤害另查 DAMAGE，不给空枪、警告、单纯方向意图补团队回执。不要通过清空所有个人计时器、全局关闭硬掩体门、伪造压制或放宽健康条件解决。现有历史正例无法覆盖空匣入场、长时失线、身份替换、同 tick 撤销及正式计划对照；本审计未跑构建、单测或实机。
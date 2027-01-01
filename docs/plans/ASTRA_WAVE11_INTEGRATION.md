# Astra Wave 11 集成：视线锁停摆恢复修订及可见实机边界

## 1. 来源与修复范围

真实可见负样本见 [ASTRA_WAVE11_VISIBLE_STALL.md](ASTRA_WAVE11_VISIBLE_STALL.md)。Astra `astra-p2-visible-stall` 两次异常中断，未交最终报告；但第二次中断前已在隔离分支提交 `5cca7f6`，主线核对后 cherry-pick 为 **`c369977`**。没有把草稿直接当成果。

修复只针对本地恢复时的观察目标锁死：

- 新 `StalledFocusRecovery`：只有本地恢复且无可用正式火力、连续安静达到80 tick后，才允许以20 tick/观察者为上限轮换探查；目标、恢复状态、枪声计数或观察间隔变化会清零窗口，恢复退出后不得继承旧静默。
- `Perception`：仅在arena、非玩家模式、ENGAGED且原目标非即时威胁时，从**该观察者真实当前视野**与真实可见性/武器射程范围内轮候选目标；最多检查4名，不根据名册坐标透视。新目标还必须通过真实可见射击点检查。
- `TeamPhaseDirector.canSearchAlternate`：要求本地恢复、无队长或焦点已不可用、无撤退/首次接触反应/pinned等冲突、队友没有换弹/peek占用；候选必须持可用已装弹武器、非冲刺、已满足警告/稳定/冷却，且当前没有安全直接射击或压制机会。**轮换只重新观察，不开火、不下令、不改射程/掩体/最低火力/伤害。**
- `StalledFocusRecoveryTest` 5项覆盖静默窗口、任意枪声/退出复位、只接受新鲜可见且友军安全候选及4项轮换预算。

## 2. 离线集成验证

主线工程目录内真实执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：

- **exitCode=0，BUILD SUCCESSFUL**；125测试套件 / 767项，0失败/错误/跳过（原124/762全部保留并新增5）。
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：**792,762字节**，SHA-256 `8DFD8F59CA8AFA6EB036ECA0E6F39BF66A27C1C173CC705E9E63254071E2BFEB`。
- 首次误在错误工作目录调用wrapper失败（root project workspace无test任务），改为工程目录后完整成功；不是实现失败。

## 3. 可见实机复验：部分有效，但长局仍停摆

使用含修复JAR的真实专服、三开关（`openReload/openReload.walk/openReloadRejoinSuccessor`）和可见真实客户端`Dev`；7人line_infantry镜像，红`cd2c16`蓝`2bbd00`，同人工岛流程。用户实时观察并指出“依然卡住，但是队员有间歇性放枪举枪动作”。原始日志：[visible-r15-focus-recovery-partial-cd2c16.log](../astra/visible-r15-focus-recovery-partial-cd2c16.log)。本局未人工停局时仍在fighting，无ARENA_RESULT；该日志是运行中快照，不冒充自然终局。

### 3.1 修复确实接通了真实火力

- `ARENA_FOCUS_RECOVERY=2`：
  - 蓝`2bbd00` RIFLEMAN `2359c9`：tick465357由`6bfa4f`改锁`60ee32`，真实武器M4A1范围42。tick465369–465443该成员**12次 `FIRE result=SUCCESS`**（后续真实射弹结算），中间有真实重新瞄准/稳定与短暂间隔，不是伪造状态。
  - 红`cd2c16` RIFLEMAN `c11e7c`：tick465487由`af467a`改锁`4d1313`，范围42。tick465499–465679该成员**24次 `FIRE result=SUCCESS`**，M4A1，目标距约41.69，order=HOLD、suppress=false、commandLinked=false。
- 恢复后对应 `sourceSquad` 的真实枪伤：蓝`2359c9`连续射击阶段，红CAPTAIN `60ee32`在465373/465443受伤并于465445阵亡（sourceSquad=2bbd00）；红`c11e7c`恢复后，蓝ASSAULTER `4d1313`在465523/465597/465649受伤，log生命由20降至6（sourceSquad=cd2c16）。DAMAGE事件`attacker=RIVAL`是相对来源，不伪称写有个人attacker；按同窗口唯一成功射击成员和sourceSquad关联。蓝恢复后的成员自身也在465148–465154受伤，未证明全程无伤/稳定输出。
- 这些是真实可见回合中的**恢复后再次实弹**，但属于自主/本地恢复火力，`commandLinked=false`且该窗口`TEAM_SHOT`无该成员回执；不能冒充正式团队精瞄/压制授权或P1 OPEN_RELOAD复出实弹。

### 3.2 仍存在的确定性停摆

- 指挥先损失：蓝CAPTAIN `13672a` tick465280阵亡、蓝`SQUAD_COMMAND_DISBAND reason=captain_down`；红CAPTAIN `60ee32` tick465445阵亡、红同理由解散。两次`CAPTAIN_DOWN alive=5`。
- 全回合成功`FIRE=182`，第一发464946、最后一发**465679**（红恢复后的`c11e7c`）；`DAMAGE=58`、`DEATH=5`、`TEAM_SHOT=137`、`ARENA_FOCUS_RECOVERY=2`。`OPEN_RELOAD_REQUEST=6/GRANT=0`；P3/P4正向事件未产生。
- 用户观察时相对tick3782、绝对trace tick468760；相对ARENA_START tick464853约3907tick，最后一发后已**3081tick**无成功FIRE/DAMAGE。状态仍`fighting`，红5蓝4，红102.50/168蓝54.50/168、红103发20中蓝79发11中，数值自末枪后完全不变。
- 最后双方决策均是`stage=GATE status=NOT_RUN reason=NO_COMMANDER`：红`cd2c16` tick468750 members=5 focus=4d1313 focusAge=3；蓝`2bbd00` tick468745 members=4 focus=6bfa4f focusAge=2。最后trace为红`c11e7c TEAM_RELOAD_DENY reason=NO_HARD_COVER empty=true recovery=true`；末枪后收到308条TEAM_DECISION_TRACE、279条TEAM_COMMAND_GAP、357条COVER_UNAVAILABLE、155条TEAM_RELOAD_DENY等，但无一条新FIRE/DAMAGE。
- 用户肉眼可见间歇举枪/准备姿态，而真实射弹回执没有增加；因此不能把姿态动画计作有效战斗。修复解决了“有恢复状态但旧观察锁锁死”的一个真实断点，没有解决**无队长后自主fallback不持续进入/保持有效恢复或正规射击**的剩余根因，更没有解决自然终局。

## 4. 后续

保持目标active。下一增量应接手NO_COMMANDER分支：查清为什么无指挥后没有持续合法自主火力/恢复、如何在不放宽LOS/射程/健康/掩体/最低火力前提下由现有自主或撤退/认输规则自然续战或结束。必须有可见客户端复验，并把间歇动作与实际FIRE/DAMAGE分开报告。未推送、未部署；本次验证未改默认开关或非arena范围。

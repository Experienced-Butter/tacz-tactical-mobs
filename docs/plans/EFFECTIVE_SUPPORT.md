# 短枪恢复窗口：长枪是否真的能支援

基线 `3db1cbc`，分支 `astra/effective-support`。对应 `TEAM_CONTROL_AUDIT.md` 第 2 项。静态分析证明旧分支可达，不证明任何既往实战全员停火。

## 根因和边界

队长在场、已有上报位置但无正式计划时，旧 `ShortRangeCombat.support` 将 `ShortRangePolicy.effectiveSupport` 的适战/武器/弹量/名义距离筛选当成每 tick 的充分条件。隔墙步枪会一直让 `authority` 返回 SUPPORTED，短枪进不了原有独立接敌路径。现在静态筛选只是候选条件；不改队长身份、计划、命令、火力下限或目标。

- `TeamPhaseDirector.execute` 仍先处理冲突后的恢复、准备、开放地换弹、归队、探头与正式职责；`currentPlan` 命中时不做支援采样。阶段控制之外可执行的已联络命令保留原名义支援优先级。原有撤退、暂停、受击、掩体/探头、`validCloseGun`、`reloadStep`、个人目击、投影制动与 RUN 停步射击均不由新窗口执行。
- 每场遭遇一个内存 `SupportWindow`，相同队长、焦点、名册每 tick 最多一次物理扫描，所有短枪共用。支援人 UUID、主手对象与枪 ID 隔离历史。离开候选、换人/枪、换锁、换队长、换名册或采样断档不继承旧结论。观察首帧及最后一次有效证据后保留 80 tick，覆盖 54 tick 警告周期和常见装填；短时操作、冷却、移动、换位不续期。同枪已在装填可消耗原宽限，空枪不能凭装填建立支援。
- 射线只探测 `lastSeen + (0,1,0)`：20 tick 内上报、在射程、现有 `ready`、可射移动状态、无换弹且 `laneFrom` 通过加载/方块/友军检查。陈旧报告和未加载区间不作持续封堵的证据。无报告、纯扇区或无焦点不搜索敌人。支援探测不写瞄点，不拉取敌方实体，不能当成真实出弹。
- 仅在 `FireControl` 的 TaCZ SUCCESS 分支，非个人转火的主焦点实射可刷新同一支援者；远程区域射另要求当前报告附近的瞄点及散布后的实际方向均畅通。同 tick 迟到回执不分裂已冻结的结论。AIM_READY、警告、请求、冷却或日志本身都不是实射；没有增加 TEAM_SHOT、伤害、压制或开枪路径。
- `SHORT_RANGE_SUPPORT` 仅记录过期边沿和离开过期的原因；结合 `SHORT_RANGE_INDEPENDENT`、`SHORT_RANGE_BRAKE`、本人 `FIRE result=SUCCESS` 与实际位移判断，单看过期不证明跑动或命中。

## 第一轮验证

隔离工作树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，7 个任务执行，JUnit XML 合计 139 套件、856 项，失败/错误/跳过均为 0。产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`。新增 `EffectiveSupportTest` 6 项覆盖持续阻挡、换位恢复、一帧冷却、实射时效与身份、换锁/名册、装填、正式权属、制动、无报告不探测。

证据等级为纯策略和注入物理观测的调用边界测试，非 Minecraft 世界、真实 TaCZ 武器或视觉验收。未启动游戏；还需对照固定墙与开阔地、真实掩体探头及长装填，验证真实节奏和位置变化。Gradle 9 兼容性及旧 API 提示不影响本次构建。

## 主线接续审查

原代理被平台 `INVALID_REQUEST` 中断后，主线只读审查了提交 `c320be9`。初版把 `UNKNOWN`（陈旧报告或未加载射线）和 `LANE` 一样刷新 `Track.since`；虽然陈旧报告会先被 `fresh` 检查排除，但若 `e.lastSeen` 仍保留旧坐标，`UNKNOWN` 每 tick 都可能无限续期，违背“持续不可交付才释放”。现改为只有当前真实清晰射线 `LANE` 或同手/同焦点的真实成功实弹刷新；`UNKNOWN` 仅享首次进入的 80 tick 有限宽限，连续不刷新的 `UNKNOWN` 到期转 `EXPIRED`，之后重新有真实 `LANE` 才能重启宽限。新增 `unknownOrUnloadedEvidenceCannotRenewSupportForever` 连续逐 tick 边界测试（初稿两次跳过 tick / 差一边界导致测试失败，已修正测试节奏与到期断言，未改任何旧断言）。

主线接续后强制命令 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，7 个任务执行，1m14s；JUnit XML 139 套件、857 测试，失败/错误/跳过均 0；JAR 873464 字节，SHA-256 `2E909BE575571C3677A12C7FEE9B71615F86C794F899894C83EE78A12BD92754`。仍为纯策略/注入调用边界测试，未世界内实机验证。

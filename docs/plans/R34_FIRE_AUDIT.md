# r34 后排长枪审计（基线 63cc7a0）

**结论：** 红步枪手 416e07 在唯一正式 HOLD 期间并非只差一个目标。主目标超距，正式保底实弹到来前自己已经中弹；独立的 40 tick 受击限制覆盖所有可用的私有转火检查点。`fit`/`ready` 不是 `mayDefend`。没有证据证明存在可合法开火却被选择器漏掉的帧，因此不改射击策略、血量线、射程、确认次数、扫描预算或平衡；修补的是无法定位拒绝阶段的观测缺口。

## 原始实机证据

以下来自 `docs/astra/visible-*.log` 的 `ARENA_RESULT`（红:蓝）。不同版本的四局只作个案，不是同条件胜率实验。

|日志（行）|胜方|存活|Shots|Hits|Reloads|
|---|---|---|---|---|---|
|r31-watch-f66a79 (1863)|红|3:0|122:186|23:16|1:2|
|r32-watch-9d166f (1877)|蓝|0:3|73:204|15:25|1:3|
|r33-red-longgun-5a8e81 (2011)|蓝|0:4|153:173|16:22|0:2|
|r34-assault-cf2fb8 (1612)|蓝|0:7|60:166|5:26|0:1|

r34 467 tick，蓝余血 143.35。按事件字段精确计数，FIRE 226，TEAM_SHOT 110（不是额外 110 发），TEAM_WATCH_CONTACT / PERSONAL_RETARGET / SHORT_RANGE_SUPPORT / LEADER_GUN_ADVANCE / LEADER_GUN_ENGAGE 均 0；SHORT_RANGE_STEP 14、BRAKE 2、INDEPENDENT 5；OPEN_RELOAD_GRANT / RELOAD_START / RELOAD_DONE 各 1。没有红换弹并不等于红方都缺弹。r33 的另一局即使打空也不能解释 r34 仍有 30/61 发的两把枪。

## 逐 tick：416e07，槽位 0

- 647859：双方各七人、同编制同 doctrine，出生锚点间 32.06，最近水平对 28.02（行 1–6）。M4 按 RIFLEMAN 环境射程为 CLOSE 32、非 OPEN 其它 42、OPEN 52；出生距离不是各枪在各帧的目标距离。416e07 初始路径自 (26.50,62,59.50) 出发，受击时已在 (7.69,62,57.48)。不能用锚点断言 M4 一开始就全部超距，更不能从对方命中推出自己有正向视锥和净射线。
- 648008：行 452、459、461：M4 30/30，fit、ready、canFire 均真，未举枪，delay 11；direct、area 都 OUTOFRANGE，目标 f100ef，分配 STATIONARY OVERWATCH、最低 0；队长 dce2f2 AIMED_FIRE 最低 1。行 480、515、545、604 的 648011/023/035/047 正式复查均 NO_QUALIFYING_LANE，center、area 超距。不是对蓝方其余成员的射线报告。
- `closeAvailable` 首 6 tick 禁入、到期即失效，[648014,648056) 内无既有跟踪时 `watchDue` 只在 648016/020/024/028/032/036/040/044/048/052 为真。队长实际 TEAM_SHOT 于 648019/021/025/043/045/051。`covered(..., omit, LIVE)` 对省略本人的保底枪强制当前计划、非未来、年龄 **≤8** 的实弹，并复查姿态、净射线、健康、武器、弹药等；不是 SORTIE 的 <8。冷却可由有效回执跨越，回执不能替代净射线。
- 即便假设队长一直有正确姿态与合法射线，检查点中只有 648020/024/028/032/044/048/052 的时间门能过（最新回执年龄分别 1/3/3/7/1/3/1）。016 无回执，036/040 已过期。实际净射线与执行顺序未逐帧记录，七次只是上界，非七次可射机会。
- 行 492–493：648015 两条敌方 DAMAGE，血量降至 15；507、522：020/024 另一路曝光评审也记录 INJURED。`Encounter.hit` 独立设置 `hurtUntil=now+40`，`spareWatch` 要求 `now>=hurtUntil`；首击限制至 055，044 再次中弹降至 7.50（行 583），延至 084，已越过 056 截止。即便只计首击也没有剩余槽位检查点。072 行 712 仍 fit/ready、30 发、超距、plan=-，074 行 726–728 死亡；第二个 648147 计划已无法参与。该结论不把离散 readiness 快照当逐帧证据，也不声称排除了更早的并发拒绝条件。

## 其余入口与未证项

- 红 6954f7 14 发（647937–981），648008/072 的 M249 61/75、direct/area PASS 但 HEALTH、fit=false（457、717），不能强令射击；f966e2 6 发（647939–973），队长 21 发（647938–648187）；另三人 6+9+4 发，合计 60。蓝突击 322885/917287 实弹 10/12 发，不足以把全队 166 发或所有死亡归于两人。后排并非统一在冲锋开始时被禁枪。
- `closeAvailable` 限 HOLD 的静止零最低 OVERWATCH，步枪或机枪；全 OVERWATCH、minimumFire<1、正式枪数不足、自己是唯一正式枪都不允许挪用。`usable` 还要同类枪、loaded>6、扣一发后至少三分之一弹匣。`fullRangeWatch` 只对步枪、最新报告点超出本枪上限且自己无原目标直射，不能把它扩给机枪；机枪仅近威胁路径。正式空档走 `localRecovery`，不是自动解除全部门控。无队长推进也需要失去队长、空闲、适用角色等；0 次事件本身不能说明卡死。
- `PersonalThreat` 换计划清历史；可获取时每 4 tick 轮转四个名单槽，原目标跳过，持续跟踪者逐 tick 重验。`visible` 要有效、非隐形、距离、区块和 LOS；`inView` 是前方 120° 或距眼 ≤3，仍不绕过 LOS。另有能见度与 `visiblePoint`。`original` 用本人可见且在视锥内的原目标，或新鲜报告，报告不生成候选。近威胁入口要求新鲜基准和两次本人有效观测（相隔 2–12 tick，持有者例外），再做相对距离、逼近、留持判定；全射程例外新选也要两样本。无计划近身 ≤12 的个人选择并非一律要两样本。短窗口、轮转、友军阻挡、朝向都可能影响其他人员，但 r34 没有逐帧记录，不能归因其中某项。
- 先选中才有 PERSONAL_RETARGET，姿态满足才有 TEAM_WATCH_CONTACT 和随后的瞄准心跳；心跳仅同计划当前/前一 tick 排他，`tracking` 由上帧持有而非 `claim` 维持。首个成功 `firePersonal` 后才认领同截止时间的私有预算，最多三发；不写正式回执。全局零转火不能归因于认领太迟或心跳争抢，也不等于扫描必定发生但没人可见。`SupportWindow` 用于短枪对有效支援的判断，不是 `spareWatch` 或正式 `covered` 的开火授权；零支援事件不等于零正式支援，不能从该计数反推每次短枪决策。

## 新诊断与验证

`TEAM_WATCH_BLOCKED`：私有 HOLD 在前置结构守卫之后的 RECENT_HIT（hurtRemaining）、NO_REPORT 或 LIVE_FLOOR（组合失败，非必然缺回执）。`TEAM_WATCH_NO_PICK`：实际扫描但无选择，报告本次 checked → visible → inView → detectable → clear → confirmed 的计数及 fullRange、range；visible 同时含射程和 LOS 等，clear 减少也不能直接认定是哪种阻挡。两类各自每成员最多每 16 tick 一条，不读额外坐标，不多发射线，不代表尝试或实弹。早于观测点的拒绝及限频期间可以无日志。

独立工作树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，首轮 exit 0，BUILD SUCCESSFUL 36s，7 tasks executed；JUnit XML 141 套件 867 测试，失败/错误/跳过均 0，含新增 2 项。`build/libs/tacztactical-0.1.0-alpha.1.jar` 876004 字节。保留原有 Gradle/API 弃用警告。未启动游戏；测试验证时序上界与候选安全边界，不模拟原场景或预测胜率。

## 第二轮反证审查

对首轮 5d5c1c2 的两个运行时改点复核：受击、报告与 LIVE 保底仍以原条件短路；扫描仍只在通过原有 visible 后才做 inView，使用已有射线结果计数，不读取被拒绝者的新坐标或加入候选。新增时钟仅影响日志，未改变扫描、持有、心跳、预算、最低火力、权威、轮换、短枪支援、防穿越或换弹。没有发现应放宽 HEALTH、EMPTY、超距、不可见或友军挡线的依据。不能把 416e07 在正式计划中的受击结论外推到无计划时段或整场败因。

补测 12 tick 的历史样本：当先前距离为 32 的下一可表示浮点数而当前射程为 32 时，时间确认仍真，但 close 和全程候选都拒绝新选；恰为 32 可以入选，13 tick 则再拒绝。这里用合成样本验证边界，不声称 r34 环境曾切换。因此 `confirmed` 只表示时间上存在第二样本，不是选中，更不是实弹。

主线复测建议：按 squad/member/plan/tick 联查 TEAM_ASSIGN、TEAM_MEMBER_READINESS、DAMAGE、其他保底枪的 TEAM_SHOT 与两个新事件。RECENT_HIT 对照 hurtRemaining；LIVE_FLOOR 即使有回执也须复核该枪的姿态与当前射线。NO_PICK 中 checked>visible 不一定是墙，visible>inView 才表示视角筛除；detectable>clear 表示没有合格瞄准点，需更多射线证据才可归因友军。持续 clear>0、confirmed=0 再核验同一候选能否在 2–12 tick 内复见；confirmed>0 还须核验历史距离与相对优先级。PERSONAL_RETARGET / TEAM_WATCH_CONTACT 仅代表选择和举枪；只按同成员实际 FIRE 统计射击，私射不能补正式 TEAM_SHOT。限频采样未出现不能作反证。

同一命令第二轮 exitCode=0，BUILD SUCCESSFUL 31s，7 tasks executed；JUnit XML 141 套件 868 测试（本类 3 项），失败/错误/跳过均 0；同名 JAR 876004 字节。本轮未启动游戏，新增日志仍待主线实机验证。

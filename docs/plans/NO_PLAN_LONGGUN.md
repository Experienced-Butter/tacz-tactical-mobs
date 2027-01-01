# 有队长、无正式计划：长枪受限自主前压

## 干净平地实机证据

服务器已从普通世界切到内置 `redstone_ready` 定义的超平坦世界：基岩1、石头3、砂岩116，沙漠群系、无特性/湖泊/结构；RCON 实测 y=-64 基岩、y=-63..-61 石头、y=-60..55 砂岩、y=56 空气且无水/无草。旧世界保留。

- r41 `docs/astra/visible-r41-superflat-e3aa88.log`：红0蓝5，但红159发11中、`TEAM_WATCH_CONTACT=8`、`PERSONAL_RETARGET=10`、换弹3次完成；7次 `visible>0` 的未选中扫描全部 `inView>0/confirmed=0`，侧向拒绝计数为0。说明平地消除了旧世界部分可见性/地形噪声，但红仍会败。
- r42 `docs/astra/visible-r42-superflat-3dc131.log`：红0蓝5，红仅11发3中（全部来自短枪/方向射击），蓝58发18中。红两名步枪、队长、机枪手四名长枪均 **0次成功 FIRE**，末次 READINESS 仍 `fit=true ready=true`、余弹30/30/30/75，`DIRECT_OUTOFRANGE|AREA_OUTOFRANGE`、未瞄准；随后分别在6270/6309/6231/6339阵亡。红 `TEAM_PHASE=0`、`TEAM_ASSIGN=0`、`TEAM_WATCH_CONTACT=0`、`NO_PICK=0`。
- 红 `TEAM_DECISION_TRACE`：早期 `REACTING`，之后17次 `DECIDE NO_ACTIVE_FIRE`，队长死后 `NO_COMMANDER`。ORDER 为 `SUPPRESS/FLANK/OVERWATCH` 轮换、tempo `BROKEN_FIRE_MOVEMENT`；NO_ACTIVE_FIRE 约每5或10 tick连续出现。直到队长阵亡后才有 `LEADER_GUN_ADVANCE`：MG29931d tick6235（距52.57>46）、步枪f29b36 tick6236（距51.94>42），随后很快死亡。无 `TEAM_WATCH_BLOCKED` 的普通拒绝可用来说明此局，是计划根本未生成。

因此本修复只解决一类有证据的断点：队长仍在、轮换命令有效，但连续 `NO_ACTIVE_FIRE` 使全队无计划时，健康有弹长枪不应无限空等。它不保证胜率，也不把所有红败归因于这一条；真实 `HEALTH/EMPTY`、射程、LOS、友军、障碍与冷却仍须满足。

## 设计

- `NoPlanWindow` 记录连续且相邻的 `NO_ACTIVE_FIRE` 决策，只在 `offerPeek`、`localRecovery()`、当前 `noFireFocus`、活动队长指挥、已过 hold/threat 等待且未暂停/撤退/换弹等恢复窗口满足时推进；`RETRY=5`，三次连续失败宽限 `GRACE=15`。issuer、focus、CommandState、free 或决策节奏变化都会重置。仅 `SUPPRESS/OVERWATCH/FLANK` 已交付且可执行、tempo 为 `BROKEN_FIRE_MOVEMENT` 或 `OPEN_DOCTRINE` 的轮换允许；明确的 HOLD、压力/防御、移动职责不授予此例外。
- `TeamPhaseDirector.update` 把原计划更新拆为 `updatePlan`，先让原计划/准备/恢复/开放阵形/暴露/CQB 等控制器优先；随后推进窗口。CQB、计划恢复或窗口不成立时立即释放本控制器拥有的长枪路径，正式 ORDER/计划永远收回路权。
- `LeaderlessAdvance` 保留原 `eligible(captain==null)` 入口，抽出 `equipped` 只检查长枪、健康、READY、有弹、非危险与 STALE 时效；新增最多两条同时推进腿的容量和保留活成员清理。有队长例外必须同时通过 `baseGunFree`：在指挥范围、已发警告（若需）、非私人瞄准占用、当前 directive 允许该角色作为 base-of-fire 且不是机动角色。
- 前压沿用原 `LeaderlessAdvance.walk` 的真实地形路径/不超过7格单腿/40tick 重测/路径所有权规则。有队长的例外额外要求真实距离超过自身射程且真实射线 `laneFrom` 通过，隐藏/过期报告、伤重、空匣、换弹、危险、友军/墙挡线都不得直接前压或开火。近距已能直射则记录 `NO_PLAN_IN_RANGE` 并交回正常射控；个人前压 trace 为 `NO_PLAN_ADVANCE`，不是 `FIRE/TEAM_SHOT/DAMAGE`，不满足最低火力/压制，不写正式计划。
- 不改变正式计划、最低团队火力、轮换、压制、OPEN_RELOAD、独立换弹、权威交接、枪型校验、防穿越制动、SupportWindow、个人近距转火和有效警戒自卫。

## 验证与限制

隔离树执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`：exit 0，BUILD SUCCESSFUL，7个任务执行，57s；JUnit XML 144套件、887测试，失败/错误/跳过均0；JAR 882109字节，SHA-256 `23D45A98A46723C7472D81D10BF51B7FDF8B4EC94CFA9C44BDB0CF35A51CEBA4`。新增 `NoPlanWindowTest` 5项，覆盖连续拒绝宽限、短暂/非free重置、issuer/focus/order变化、仅轮换ORDER与旧无指挥资格；旧断言未改。首次新测试夹具在到期时间/空闲撤销边界/CommandState时间范围上写错，修正测试夹具后通过，生产实现未因此改变。

尚未启动游戏；纯策略/接线测试不等于r42世界内会成功前压。下一局需核对 `NO_PLAN_ADVANCE` 只在连续 `NO_ACTIVE_FIRE` 宽限后出现、有效计划恢复后立即停止、长枪真实位移后形成真实 `FIRE`，以及没有 `TEAM_SHOT` 虚增/伤重或空匣开火。若实际没有 `NO_PLAN_ADVANCE`，先查 free 门控/retry/tempo 的现场值再决定，不能放宽成永久独立。

## 首次实机边界（r43）

同一 Redstone Ready 超平坦世界、最新构建 JAR 882082：`docs/astra/visible-r43-noplan-3104c6.log`，BLUE_WIN，红0蓝4，红133发17中、蓝159发25中。全局 `TEAM_PHASE=12`、`NO_PLAN_ADVANCE=2`、`NO_PLAN_IN_RANGE=0`、`LEADER_GUN_ADVANCE=2`、真实换弹完成1次。两个无计划推进都来自蓝步枪cd1195：tick30448距focus53.07>42，位置(-26.86,56,86.90)，目标(-21.50,56,84.50)；tick30480距52.09，位置(-26.13,56,86.15)，目标(-20.50,56,83.50)。后续计划30501/30628恢复，30628被正式分配OVERWATCH；到30694受伤时实测位置(-20.57,56,82.57)，累计真实推进约6.3格，期间无持续NO_PLAN_ADVANCE，显示正式计划收回路权。该成员期间仍无成功FIRE（READINESS DIRECT_OUTOFRANGE）、也未把移动记作TEAM_SHOT；因此这局只验证了“受限真实前压+计划回收”，不证明增加了实弹或改善胜负，红方仍未改写0:4结果。红方虽仍出现NO_ACTIVE_FIRE，但本局没有红NO_PLAN_ADVANCE，原因尚未逐条归因，不应放宽门控凑红方行为。

# P1后续：换弹完成后的有界归队复进

基线 `main 8fcb124`。P1硬化（`32dbd4c`）已证明旧成功样本没有再开火的主因是射程：BROKEN环境M4A1 42格，目标39.91，后撤约5.15格至约44.97/惯性后45.14；之后本人236份readiness均有效持枪但双线OUTOFRANGE。不是授权锁死，也不能强发FIRE。

## 已失败代理记录

- 旧 `astra-open-reload-hardening`：交付P1硬化代码/报告后 `INVALID_REQUEST`，本地16响应步骤，未达17硬底线，已失效不续派。
- 新 `astra-open-reload-rejoin`：调研阶段触250K上限，`INVALID_REQUEST`，本地19响应步骤，未写任何源码/测试，已失效不重试。

当前没有可用Astra；按协议先搁置，主代理接管。

## 下一实现契约（建议）

新增 `OpenReloadReturnPolicy` 纯策略并接线，仅在arena且`OpenReloadMode`实验开关开启、且允许移动的WALK模式下启用：

1. 起点仅来自同一指挥对象下真实`OPEN_RELOAD_END COMPLETED` + `OPEN_RELOAD_OBSERVED sameStack=true,gained=true`的成员；必须有原始请求记录（成员、起始XZ、威胁XZ、起始距离、武器有效射程/余量、完成tick）。
2. 目标：沿来路/已验证安全可走平地朝原起点附近归队，最多回到初始接敌距离以内；不得越过原起点、不得突入近威胁、不得越出队伍通信/arena边界。返程总时长、总距离有硬上限。
3. 开始前和每tick要求：指挥仍有效（SquadCommand active、队长活着）、焦点/计划合法、返程者健康、未受压/未打断、同枪已增弹且非reloading；有至少一名其他正式武装队友真实压制/直射coverers与原最低火力，有真实TEAM_SHOT回执。
4. 返程者不计正式火力、不得射击、不得伪造掩体；移动意图保持已实测的WALK级别，未经验证不开放RUN/sprint。返程使用真实直线/占地/边界/爆炸物/通信检查，不能用原路自动绕路穿过未检查区域。
5. 结束：到达目标或已回到自身有效射程内且正常planner重新接管，立即停返程；不自动授予AIMED/SUPPRESS，不延长计划。受伤、压力、失去覆盖、命令解散、焦点变化、换枪、超时、距离上限、路线不安全立即撤销。
6. 控制优先级：紧急规避/CQB/硬掩体换弹/恢复机动仍高于返程；若正常正式计划能安全让该成员回归/开火，应由正常planner处理，不并发返程。
7. 诊断：`OPEN_RELOAD_RETURN_REQUEST/GRANT/TICK/END`，含command/request/member/start/goal/current/range/weaponRange/deadline/coverers/shotTicks/reason；只读，不把移动或授权当FIRE。
8. 测试：纯策略覆盖未COMPLETED/未真实增弹/换枪/不健康/受压拒绝；目标不越过起点/近威胁/边界/时限/距离；失去覆盖/受伤/命令撤权即停；到达/进入射程结束；不自动授权火力；默认关闭时零行为变化。运行时新增测试需保持旧107套件682项全绿。

## 实机验收目标

- 重跑相同`line_infantry`人工岛WALK实验，优先保留初始目标30–34格（或至少后撤后仍在自身射程内）的场景，观察低弹者完成装填后是否在真实掩护下回到有效射程/队形。
- 最终正向证据必须包含同一成员的真实`OPEN_RELOAD_OBSERVED gained=true`之后，经正常规划产生合法`TEAM_ASSIGN`与`FIRE SUCCESS`/对应`TEAM_SHOT`和真实DAMAGE；若条件仍不成立则如实失败。
- 真实验证至少一种撤销：覆盖丢失、受伤/压力、计划/指挥撤销；其余由回归覆盖并注明。
- 默认继续关闭，不推远端/不合并其他环境；主代理独立test build和日志验收。

## 主线进展（第2轮）

- 已新增纯Java `OpenReloadRejoinPolicy`：只对启用模式、有效SquadCommand与队长、健康且落地未受压、同枪已真实rearm、存在其他武装覆盖、平地安全路线通过；返回途中距原起点≤0.5格为ARRIVED，或进入自身射程（含0.5格余量）为IN_RANGE；60tick/8格为硬上限，任何输入缺失/非有限值fail-closed，不产出任何开火授权。
- 新增7项纯测试覆盖disabled/command loss/未rearm/不健康或受压/无cover/坏路径/边界入程/回到起点/时限距离硬截断。主代理独立强制全量：exit0，108套件689项，0失败/错误/跳过；JAR749127字节，SHA-256 `53C9ECB54D2C61C0636B9AD33FC3D5C090D03594CCDE7186D272024E26CE33F6`。
- **尚未接入运行时/未实机**：下一步需要把OBSERVED gained=true作为唯一起点，在TeamPhaseDirector中保存原始startXZ、威胁XZ、武器射程、request/command，逐tick用真实地面/走廊/覆盖者回执填Gate与Route，WALK级有界返程并让正常planner决定复出；当前没有任何代码声明复出成功。

### 主线运行时第一版（尚未实机）

- `observeOpenReloads`只有在真实同栈、已增弹且`WALK && arena && 指挥有效`时建立唯一`Rejoin`候选；记录原起点/威胁/枪对象/枪型/重装前弹量/武器射程/command/request。
- `updateRejoin`逐tick按真实位置与累计位移评估；其他队员近8tick内必须有正式SUPPRESS的真实成功发射回执且仍可战有弹，才满足掩护；回程者自己开火被FireControl拦截，并在覆盖统计中排除。
- `rejoinPath`只允许朝原起点缩短的直线/平地走廊，逐样本检查footprint、真实方块、爆炸物、占位、碰撞、队伍通信与即时威胁；超8格/60tick/失去覆盖/健康/受压/指挥/同枪即停。
- 到达自身有效射程或原起点后结束返程并交回原planner，不授予射击。当前退出前只完成编译/旧回归，尚需补针对运行时接线的非MC测试并做实机验证，不能据编译通过声称复出成功。

### 主线实机尝试（未触发新返程）

2027-01-01在人工岛恢复端部掩体、真实规划部署`line_infantry`镜像后清除内部掩体，JVM开启`openReload=true,walk=true`。运行约230s到开战5009tick手动停止：红7蓝4、红117.47/168蓝73.50/168、红110发18中蓝96发8中，FIRE206/DAMAGE50/DEATH3，无自然RESULT；`OPEN_RELOAD_MODE=2`。原始 [live-p1-rejoin-not-triggered-5009.log](../astra/live-p1-rejoin-not-triggered-5009.log)。

- `OPEN_RELOAD_REQUEST=34`：红MG `HARD_COVER_FIRST cover=REACHABLE`6次、`UNSAFE_ROUTE UNAVAILABLE`3次；蓝MG `HARD_COVER_FIRST REACHABLE`5次、`NO_COVERAGE UNAVAILABLE`9次；红队长`UNSAFE_ROUTE UNAVAILABLE`11次。
- 因无任何`GRANT/END/OBSERVED`，`OPEN_RELOAD_RETURN_*`全为0；TEAM_RELOAD_DENY466为空枪无硬掩体旧规则。该局没有形成“低弹且另有一名真实固定压制手”的合法情境，不能证明返程运行成功或失败，只证明新分支在本局安全地没有越权触发。
- 下一步：补运行时专项测试；实机选择更有利时机/场景（如机枪低弹且队长/步枪手可独立压制）或更长时间等待合法窗口；不能降低NO_COVERAGE/UNSAFE_ROUTE门槛。

### 追加两局定位（仍无合法授予窗口）

- `line_infantry`镜像第二局：[live-p1-rejoin-not-triggered-4898.log](../astra/live-p1-rejoin-not-triggered-4898.log)，约4898 tick手动停，红4蓝7，红71发8中蓝114发19中，FIRE185/DAMAGE52/DEATH3；`OPEN_RELOAD_REQUEST=31`,所有GRANT/RETURN均0；该局大量请求没有通过预检。
- `fire_support`镜像：[live-p1-rejoin-not-triggered-4886.log](../astra/live-p1-rejoin-not-triggered-4886.log)，约4886 tick手动停，红5蓝6，红21发7中蓝69发17中，FIRE90/DAMAGE45/DEATH3；`OPEN_RELOAD_REQUEST=9`：蓝步枪手5次`HARD_COVER_FIRST cover=REACHABLE`（其中3次已有候选coverer）、4次`NO_COVERAGE cover=UNAVAILABLE`。仍无GRANT，不能说明返程代码出错；只是该随机编成/站位没有同时满足旧硬掩体优先、平原、独立固定压制和低弹请求者。
- 连续两局说明实验命中率低且依赖把特定角色打低弹/双方站位；下一轮不应继续纯碰随机局，优先补运行时专项测试、可复现的受控初始配置/更长时间直到合法窗口，或评估在不降低安全条件下允许机枪长弹链自然成为低弹请求者。不得把无请求当成功。

### 运行时启动闸门回归（已通过）

将真实`observeOpenReloads`使用的返程创建条件收敛为包内纯函数`TeamPhaseDirector.mayStartRejoin`，并新增`OpenReloadRejoinRuntimeTest` 4项：仅arena+WALK+有效command+同栈真实gained+commandId匹配+无既有返程可建立；关闭、非arena、非walk、指挥失效、错/null command、未同栈或未实际增弹、已有返程一律拒绝。主代理`test build --offline --console=plain` exit0：109套件693项，0失败/错误/跳过；JAR754080字节，SHA-256 `4567D268F621B2344E4C8C51651C3D711CAD29AC13304F99A37762781D3E104C`。这验证了启动闸门，不替代返程路径跟随、撤销和复出实弹实机样本。

### 真实受伤撤销与物理装填分离（trial4）

第4局 `line_infantry`镜像：红`19c98b`蓝`04b204`，人工岛恢复端部石墙真实部署后清除内部墙；运行约257s到绝对值tick45929，状态为开战后约5324tick手动停：红4蓝6、红69.67/168蓝108/168、红59发10中蓝125发16中。原始 [live-p1-unfit-revoke-and-gain-5324.log](../astra/live-p1-unfit-revoke-and-gain-5324.log)。

计数：`OPEN_RELOAD_REQUEST=51, GRANT=1, END=1, OBSERVED=1, RELOAD_START=1, RELOAD_DONE=1, FIRE=184, DAMAGE=49, DEATH=4`；但`OPEN_RELOAD_RETURN_REQUEST/START/TICK/END`均为0。

- tick40905：蓝RIFLEMAN `0ae6b1`，M4A1 mag9/30，真实`OPEN_RELOAD_GRANT` request1，command `f45fc9c2-1c3a-4dbe-a018-971972913beb`，唯一真实coverer蓝MG `0f894e24`，goal后撤到`XZ[23.8191,102.1660]`，deadline40945。
- tick40905–40913：9条`OPEN_RELOAD_TICK`均为`WALK_INTENT`、`sprinting=false`、`aiming=false`、`reloading=true`、`magazine=9`、`navActive=false`；位置约从`(23.90,62,96.17)`到`(23.79,62,96.99)`，累计progress0.89格。
- tick40914：`OPEN_RELOAD_END reason=UNFIT`，已started、`reloading=true`、`blocked=false`、progress0.89。同tick真实`DAMAGE`：`tacz.bullet via=PROJECTILE attacker=RIVAL sourceSquad=19c98b amount=4.80 health=19.20`，随后`amount=1.20 health=18.00`，低于策略健康阈值20；下一tick readiness为`OVERWATCH rounds=10 reload=true warning=false canFire=false`，计划以`open_reload_ended`退出。这是**真实受伤导致的战术授权撤销**，不是超时或人工停表。
- tick40943：TaCZ物理装填未因授权撤销而回滚，真实`OPEN_RELOAD_OBSERVED sameStack=true before=10 after=31 gained=true elapsed=38 matched=true blocked=false plan=40915 duty=OVERWATCH canFire=true aiming=false pos=23.79,62,97.29 range=42 sameFocus=true observedXZ=43.08`。`RELOAD_START/DONE`各1。此时距原目标约43.08格，仍大于本枪42格；该队员没有重新开火。
- 蓝指挥对象在40943仍有效；41063才由`SQUAD_COMMAND_DISBAND reason=captain_down`解散（蓝队长`87e52297`），这是独立于受伤撤销的另一真实指挥撤销。此后该队不再有合法返程依据。

### 修复返程创建实参反转，并追加一局未获合法窗口

- 主线查字节码确认运行的是含新闸门的类，随后定位真实调用点错误：`mayStartRejoin`最后参数语义是`alreadyReturning`，调用却传了`rejoin == null`（没有返程时反而拒绝）；纯函数测试传`false`无法捕获实参反转。已修为`rejoin != null`，只改调用点，策略安全门与阈值不变。重新`test build --offline --console=plain` exit0：109套件693项，0失败/错误/跳过；JAR754080字节，SHA-256 `1E4F830C7868DD031140F0FF2C33B758D67AE8CC81A3A3D5D2687C2EAB178CB0`。
- 修复后受控`line_infantry`镜像红`c88eb2`蓝`464908`，运行约366s到开战后约7512tick手动停：红5蓝5、红66.16/168蓝50.25/168、红71发18中蓝107发17中；`FIRE=178, TEAM_SHOT=161, DAMAGE=67, DEATH=4`。原始 [live-p1-rejoin-fixed-no-grant-7512.log](../astra/live-p1-rejoin-fixed-no-grant-7512.log)。
- 本局`OPEN_RELOAD_REQUEST=7`：蓝CAPTAIN `UNSAFE_ROUTE cover=UNAVAILABLE safe=false`1次、蓝MG `UNSAFE_ROUTE cover=UNAVAILABLE safe=false`6次（多数候选为空）。没有任何`GRANT/END/OBSERVED/RELOAD_START`，所以返程创建分支没有执行机会，`RETURN_*`仍全为0；只说明修复版在无合法窗口时安全不触发，**尚未证明修复后真实返程移动成功或复出实弹**。

- 再一局修复版同条件：红`b2735b`蓝`4b8e07`，约306s到开战后约6281tick手动停；红4蓝5、红74.00/168蓝74.25/168、红66发14中蓝134发15中；`FIRE=200, TEAM_SHOT=121, DAMAGE=56, DEATH=5`。原始 [live-p1-rejoin-fixed-no-grant-6281.log](../astra/live-p1-rejoin-fixed-no-grant-6281.log)。`OPEN_RELOAD_REQUEST=11`，全为蓝RIFLEMAN：3次`HARD_COVER_FIRST cover=REACHABLE safe=false`、8次`NO_COVERAGE cover=UNAVAILABLE safe=true`；仍无GRANT/OBSERVED和任何RETURN事件。累计修复版两局都无合法授予窗口，不能据此评价返程路径跟随或开火。

### 新的Astra审查失败记录

- 应用户建议派 `astra-rejoin-audit`（gpt-6.3-astra，static review only，不构建/不改源码）审查返程运行时的启动、覆盖回执、生命周期、移动/禁射与测试缺口。其运行21个完整响应步骤后因250K上下文上限`INVALID_REQUEST`失败，未写`P1_REJOIN_ASTRA_REVIEW.md`，无交卷。此前 `astra-open-reload-hardening`、`astra-open-reload-rejoin` 也都失效。现阶段不再派会大段读取`TeamPhaseDirector.java`的开放式审查；若再用Astra，应限定为小文件/小片段的单一实现或测试任务，主线负责实机与集成。

- 修复版第三局：红`abf886`蓝`51a987`，约396s到开战后约8098tick手动停；红4蓝5、红53.47/168蓝73.25/168、红60发15中蓝123发19中；`FIRE=183, TEAM_SHOT=140, DAMAGE=64, DEATH=5`。原始 [live-p1-rejoin-fixed-no-grant-8098.log](../astra/live-p1-rejoin-fixed-no-grant-8098.log)。`OPEN_RELOAD_REQUEST=9`：蓝RIFLEMAN `NO_COVERAGE cover=UNAVAILABLE safe=true`2次、红CAPTAIN同类7次；仍无GRANT、无RETURN。修复版累计三局无合法授予窗口；不将无窗口算返程失败或成功。
- 用户随后明确要求把P1–P4剩余任务交给Astra子代理执行。主代理不再自行抢做实现，只负责隔离工作树/任务派发、集成审查、串行全量构建与真实专服验收。Astra各自在独立工作树工作，禁止触碰主线`run/`或启动共享专服。

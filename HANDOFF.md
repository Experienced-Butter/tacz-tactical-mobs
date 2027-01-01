# HANDOFF：战术小队指挥与开阔地作战（用户暂停保存，2027-01-01）

> 目标 `goal-74f3d774-adfb-45eb-953c-ddf3de61f2cb` 已由用户明确暂停，goal phase=`paused`、activation=`disarmed`、revision=4。用户未恢复前不要自行继续跑实机/改代码。恢复时先问是否从本文件继续。

## 1. 目标与验收

原目标：把 `tacz-tactical-mobs` 合并后能力推进到稳定可玩成品：P1 OPEN_RELOAD硬化/产品化及复出实弹、真实撤销/中断/受伤/超时/冲刺证据；P2长局不再长期静默或只靠时间上限，多射手/恢复/换班持续转化为真实FIRE/DAMAGE/阵亡；P3侧探授权真实出弹；P4必要CQB正向样本；多局真实专服归档+完整离线回归+可安装JAR+限制。未经用户再次明确授权不push、不部署。

本次会话新增/明确的用户验收要求：
- 实机必须开可见真实Minecraft客户端加入专服，让用户肉眼观察；脚本仅辅助记录，不得用后台统计代替。
- 新要求“生成削弱”后明确改为**战术小队附近普通怪物自然生成0%**；用户已确认正常。
- 大平原无遮挡时，小队射击与待命应真实趴下，降低暴露和受弹面积。
- 短枪（突击手/霰弹枪手）可朝真实敌情报点的大致方向做不精确真实射击；如果本队失去全部有效远射火力或队长阵亡，短枪独立向敌前进到自身优势射程再开火。
- 开阔平原战斗小队应面朝敌人方向排成一字、避免扎堆吃流弹；蓝队三人扎堆/不开枪和双方后段停火是必须继续解决的实机负样本。
- 用户现在要求暂停并保存、清理共享任务；未完成事项不能标为成品验收通过。

## 2. 已完成改动（main）

仓库 `D:\DSH\workspace\tacz-tactical-mobs`，main HEAD **`c453761`**，本地领先 origin **81** 提交，未push/未部署。不要复用旧 HANDOFF 的 M3/675项/738661字节状态，现已过时。

关键提交（由旧到新）：
- `c369977` 视线锁恢复：本地静默80tick后从本人真实视野/射程轮候选；仅重新观察，不开火。
- `002cc8e`→`3c5f9f0` 无队长个人真实射界/瞄准点：TaCZ crawl与正式计划状态不冒充射击授权；真实可见恢复后打出实弹。
- `44fcc6e` + `d2ba18e`：普通原版敌对怪物自然生成压制。`MobSpawnEvent.PositionCheck`默认启用，半径48、拒绝率**1.0（附近0%）**；仅自然生成、默认事件结果、无刷怪笼的普通怪物；排除动物/玩家/战术小队标记/命令/召唤/区块生成；多队只抽一次。实现 `runtime/TacticalEvents.suppressNaturalMonsters`、`core/spawn/MonsterSpawnSuppression`、`TacticalConfig`三项。文档 `docs/plans/SPAWN_SUPPRESSION.md`。
- `308920d`→`87e9230`：开阔平地射击/瞄准/待命真实卧姿。`OpenProne`/`OpenPronePolicy`，实体尺寸高**0.60**、眼高**0.45**（原版高1.95/眼1.62），宽度保持；连续停稳3tick且非CLOSE; 逐tick检查露天/实地/3×3坚实/无碰撞液体/低眼位射界；移动/危险/掩体/离队恢复，复用原动画通道同步客户端尺寸。文档 `docs/plans/OPEN_PRONE.md`。
- `12cb996`：主线实机修订卧姿误拒。真实竞技场采样为`BROKEN`而非`OPEN`，原策略要求`OPEN`使首轮`OPEN_PRONE=0`；现允许OPEN/BROKEN，仍排除CLOSE并保留逐tick严格物理检查，更新相关新测试/文档。
- `de01723`→`b837713`：短枪方向射击与独立前压。`ShortRangePolicy`/`ShortRangeCombat`，只ASSAULTER/SHOTGUNNER；真实TaCZ射击入口`FireControl.fireDirectional`→`fireSuppression`，真实弹道/散布/耗弹/冷却；原始方向与最终散布方向都过 `laneFrom`（区块、方块碰撞、队友）。独立模式由无队长或有效长枪支援耗尽触发，真实TerrainWalker/寻路向报告点前进到EngagementBand，再停步/贴近开火。现有准备/换弹/避险/撤退等优先。文档 `docs/plans/SHORT_RANGE_INDEPENDENT.md`。
- `16a47a9`→`64c739f`：开阔交战一字阵。`OpenLinePolicy`/`OpenLineDirector`，固定阵心/敌向法线、横向按投影排序、槽距3.5、寻路格取整后相邻目标≥2.5，朝敌、真实寻路、0.48/0.90到位滞回、短窗口/危险/换弹/正式计划让路、指挥失去不列队。文档 `docs/plans/OPEN_LINE_FORMATION.md`。
- **`c453761` 最新修订，已构建但尚未真机复验**：
  - `OpenLinePolicy.shifted` + `OpenLineDirector.survey` 整体沿横轴滑动找全员安全槽（0,+1,-1,+2,-2…±16），优先assigned全员，trace加shift/assigned；解决蓝队长/突击手右侧理想槽不可站时被丢在出生点、和边缘步枪手扎根。纯策略新测试验证平移保持朝向/偏移/间距。
  - `ShortRangePolicy.effectiveSupport` + `ShortRangeCombat.support`：远射支援必须已装填长枪且当前`e.lastSeen`在成员真实`FireControl.range`内；空匣/伤重/超范围不算。全部不可达则短枪进入独立ADVANCE，解决蓝方有备用弹但都在43格外仍被误算支援。新增边界回归。

文档/日志：本会话集成报告 `docs/plans/ASTRA_WAVE10_INTEGRATION.md`、`ASTRA_WAVE11_INTEGRATION.md`、`ASTRA_WAVE11B_INTEGRATION.md`、`SPAWN_SUPPRESSION_LIVE.md`及各自功能文档。原始trace在`docs/astra/visible-r14…r18…`等。`docs/support/`是会话前已有未跟踪支持草稿，保持未提交。未改TaCZ本地JAR，未改旧测试断言；新增测试文件/新类测试为主，12cb996把Astra新加的卧姿错误假设测试改为新需求。

## 3. 检查与实际结果

### 最新离线（真实由主线执行）
- 工程目录内 `gradlew.bat test build --offline --console=plain --rerun-tasks`，最近一次在 `c453761` 的源码改动上：**exit 0，BUILD SUCCESSFUL 30s，130套件/800项，0失败/错误/跳过**。
- 当前产物 `build/libs/tacztactical-0.1.0-alpha.1.jar`：**834,564字节**，SHA-256 **`7C7BBC1ED95BCAF9F5CAE42D673A5E4CA8FAD81E155D2711C20B946BDCBEE74C`**。仅离线/编译验证c453761，未实战。
- 之前含卧姿修订`12cb996`的JAR 833486字节/A7BB…D585，130/798，用于r18实机。

### 生成0%真实专服对照（已实机验证，用户确认正常）
- 同夜间18000、normal、doMobSpawning=true、既有普通怪清基线，60秒同半径统计。测试JAR分别为44fcc6e功能构建；最后1.0来自d2ba18e构建。
- 关闭对照47只（僵尸6骷髅12苦力怕14蜘蛛14溺尸1）。
- 默认0.75时9只（僵尸3骷髅3蜘蛛2溺尸1），逐只真实坐标复核均在存活队员48格内。
- 默认1.0时范围内**0只**；随后枚举全世界已加载九类普通敌怪**70只**（僵尸12骷髅18苦力怕33蜘蛛5末影人1僵尸村民1），逐只计算到9名存活Pillager的48格并集，**在内0只**。证明附近完全拒绝而世界自然生成照常。证据 `run/spawn-*.txt`，归档 `docs/plans/SPAWN_SUPPRESSION_LIVE.md`。专服`run/config/tacztactical-server.toml`试验后保留enable=true chance=1.0 radius48；源码默认同样1.0。

### 可见实机多轮
- r14/旧代码：用户在窗口肉眼确认“一动不动”。最后成功FIRE后>1600tick静默，红NO_ACTIVE_FIRE/蓝NO_COMMANDER。归档visible-r14。
- 随后修复中：r15蓝队长阵亡后无队长步枪手真实30次成功FIRE等；r16用户确认“一开始正常后来开火者减少又卡住”，成功FIRE189，蓝无队长`078d1c`队长死后30次真弹至弹匣空，最后477393；之后红队长与蓝步枪都NO_HARD_COVER空匣、有弹短枪OUTOFRANGE，冻结>2100tick。逐人14人中8人曾开火；4步枪2机枪2队长都开过，4突击+2霰弹0次，多数短枪fit/ready/live但OUTOFRANGE。归档visible-r15/r16。
- **r17 四项首次联测**（JAR F925…7767D，red45fe4c blue087705）：真实自然终局 **ARENA_RESULT=BLUE_WIN,tick418,redAlive0,blueAlive4,redHealth0,blueHealth73.25**。成功FIRE150，短枪6人全部实弹：60次`DIRECTIONAL_FIRE`（实际MP5/Glock17/M1014）+若干短枪AIMED；多人在队长死后真实ADVANCE/STEP/ENGAGE。`OPEN_LINE_ASSIGN=14`，但4人无goal、红队长42tick后阵亡，不能算全员完整列队。`OPEN_PRONE=0`暴露BROKEN误拒。证据visible-r17。
- **r18 卧姿修订后**（JAR833486/A7BB…D585，reddd2520/bluece395c，用户肉眼看到红先扎堆后散、蓝3人挤、后段双方不开枪并截图观察）：`OPEN_PRONE=55`次active=true，全部实际height0.60/eyes0.45，其中7次`aim=true`，覆盖双方多角色；之后有成员恢复站姿由代码/readiness`prone=false`可见，`active=false`未单独记trace，不能声称已单独取到起身事件。成功FIRE253（DIRECTIONAL46/AIMED182/SUPPRESSIVE25），5名短枪有真实方向或精确实弹。
- r18停火量化：成功FIRE最后tick508290，DAMAGE最后508292，DEATH最后508292；trace到509184后静默894tick仍在fighting（相对tick1512 redAlive4 blueAlive7, redHealth24.24 blueHealth129.13, redShots101/blueShots152）。红`DECIDE NO_ACTIVE_FIRE` ready0/live0：存活者全 unfit 或 MG空匣。蓝`DECIDE NO_ACTIVE_FIRE` ready5/live5 activeFire0：5个ready者全OUTOFRANGE，MG和另一步枪空匣。蓝队长fcd085、步枪cfc269有备用弹但43格>步枪42，误被当支援；后排队友挡住方向射线。
- r18蓝三人团按窗口名/坐标：Rifleman `cfc269` at~(25.27,97.58)有边缘goal x≈25并已到位；Captain `fcd085`~(25.60,98.50)、Skirmisher(Assaulter)`56d4e6`~(25.50,99.55)因右侧槽无goal留在出生点。三个位置z差/ x差约1格；同队MG x11.78、Rifleman446d2b x15.61、Assaulter72343c x22.32、Shotgunner7c0dc8 x18.50已明显沿横线。队长/步枪早先各有7/11次AIMED真实成功FIRE，突击手56全程0；不能说三人都从未开过，但后段三人确实都不开火。r18原始日志已提交`docs/astra/visible-r18-four-features-dd2520.log`，报告尚未统一收尾。
- r18用户可见窗口截图确认雨中双方低伏、红左蓝右、真实曳光/受击粒子；CUA只读观察，无键鼠注入。截图未提交为仓库资产，控制台曾显示用户自行保存过Minecraft截图。
- c453761修复后仅启动专服就收到用户暂停指令，未启动客户端、未开第三轮、未验证三项新修订。不能把离线800项通过说成r18问题已解决。

### 原有目标仍未完成（必须如实保留）
- P1 OPEN_RELOAD：历史有真实完成/返程/接班计划和单/多枪回执进展，但**没有换弹完成后重新参战实弹的正向实机样本**，没有IN_RANGE/ARRIVED自然到达实证；默认非arena关闭/仅JVM opt-in未改变。r17有REQUEST2/GRANT1/END(captain_down)，不构成复出。
- P2长局：r17曾418tick自然BLUE_WIN是正信号，但r18又真实双方停火；总体稳定性未达成，c453761待验证。
- P3真实侧探授权到出弹仍0；有拒绝分布但无正样本。P4真实CQB_CONTACT/PLAN/CLOSE_FIRE仍0，远距/离线不能冒充。
- 卧姿全场景（联机迟到/区块重载/模型替换兼容模式/起身事件/真实受弹率下降幅度）只部分验证；只能说实体尺寸/眼高日志+窗口观感，不应宣称测得实际减伤比例。
- 墙在时红队发呆严重、拆后改善是用户报告的真实观察，未专门定位；人工拆墙不算修复。仍需记录障碍对路径/射界/恢复的影响。
- 快照统计是单/少数局，非统计显著胜率；默认开关/配置变化未作为成品发布。

## 4. 剩余工作与第一步

恢复后第一步（需用户解除暂停）：
1. 读本文件，核对 `git status/log`、目标paused。启动 latest主线 `runServer`（三步JVM flags `-Dtacztactical.openReload=true -Dtacztactical.openReload.walk=true -Dtacztactical.openReloadRejoinSuccessor=true`），`mcstudio_game launch visible=true`，等`Dev`真实加入后开arena，别先跑半局。探针缺`mcdev_probe-dev.jar`，mcstudio_game wait不可靠；用真实窗口截图+CUA只读/RCON。
2. c453761第三轮重点验证：`OPEN_LINE_ASSIGN`应有`shift`和`assigned=全员/全员`或至少蓝7人不再三团、实际实弹时各队真Pos横轴相邻距离；若仍边缘槽被拒/后排队友挡线，要看是否窗口太短/路径/align规则。检查短枪在蓝远射全部OUTOFRANGE时是否`SHORT_RANGE_INDEPENDENT mode=ADVANCE captainLost=false`、真实FIRE `intent=DIRECTIONAL_FIRE`、进ENGAGE；区分尝试vs成功、实弹vs命中/伤害。确认没有友军误伤/穿墙。
3. 继续P2剩余：红方最后`fit=false`全员/空匣MG，蓝方长枪全超距+两个空匣；合法硬掩体/OPEN_RELOAD/换弹后复出实弹仍未闭环。不得放LOS/射程/伤害/免费补弹/假状态/缩超时。关注蓝色三人团修复后是否还能连续输出，长局自然终局比例。
4. 再补P1正样本、P3、P4真实正样本；多局回归、完整报告/JAR。若要委派，遵守最新`D:/DSH/AGENTS.md`：新Astra要全新自包含、单工具/短输出、至少17尽量20响应、预排真实后续任务；不要冷恢复已结束或INVALID_REQUEST旧代理。本次多位旧代理已退役。
5. 交付前停服/清进程、更新报告真实通过/失败边界，未经明确授权不push/deploy。

## 5. 约束与教训 / 当前清理状态

- 只写工程目录 `D:\DSH\workspace\tacz-tactical-mobs`；其它workspace根/模组未碰。`docs/support/`未跟踪草稿不提交。
- 保留真实约束：不伪造射击/伤害/压制/TEAM_SHOT回执；方向射击也通过TaCZ真弹道/耗弹并检查方块+队友；卧姿是实体尺寸/眼高变化，不是伤害倍率/闪避。用户最新授权方向射击/短枪独立前压/0%生成优先于旧策略假设。
- 重要教训：只看测试绿灯不够；实际arena环境`BROKEN`误拒卧姿、`support`只看库存不看真实射程、阵形只放弃无槽成员导致三人团，均由可见/坐标证据发现。不要宣称“已解决”直到同条件可见复验。
- 当前清理：目标paused；无活跃子代理（capacity running0，多家旧代理inactive/退役）；无Java进程；最新专服已RCON stop并已清理，第三轮从未开局，无客户端运行。共享任务板旧task-10/11/12/13（旧P1/P2/P3/P4 in_progress，owner均退役）已按用户要求删除占用；task-1…9 historical completed保留，不伪标新任务完成。
- 隔离worktrees留给接续审阅：`.astra-worktrees/p2-visible-stall`、`spawn-shield`、`p2-ammo-range(空)`、`open-prone`、`short-range`、`open-line`等，分支对应`astra/*`；已合并提交保留历史，不必删除worktree。最新主线跟踪树在本HANDOFF写入前除`docs/support/`外clean；HANDOFF提交后以git status为准。
- 当前构建/源码干净可复现，但最新JAR只离线通过；暂停期间不要后台继续跑游戏或构建。

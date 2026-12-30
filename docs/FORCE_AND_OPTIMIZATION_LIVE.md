# 相对战力撤离、地形流派与两条优化线：集成验收

本轮代码由四条并行 Astra 实现线落盘，主代理审查、补跑全量、构建并实机验收。平台在部分代理收尾时返回 `INVALID_REQUEST`；已核对四份会话日志的实际助手回复/工具调用数，并对落盘代码独立复核，不把平台中断当作任务未完成或测试通过。

## 1. 最终构建与测试

- 主代理无并发运行 `gradlew.bat test build --rerun-tasks --offline --console=plain`，exitCode **0**，7 个任务全部重新执行。
- **52 个套件、420 / 420 项通过**，失败、错误、跳过均为 0。相较上轮 44/374，新增 8 个套件、46 项：相对战力纯规则 8、运行时接线 7、地形流派 12、寻路回归 5、侧翼预算 3、信念回放 4、受击方位 3、运行时态势/快照 4。
- JAR **425,310 字节**，SHA-256 `A0186445985F82C00C980CA57F47C3F37A77E4257B99485757F3FA414A26FE9C`；220 个条目，只有本模组类/资源、清单与原版语言文件，无测试类或第三方库。`git diff --check` 无空白错误。
- 实机使用该次构建的真实专用服务器和真实 NeoForge 客户端；`Dev` 仅为旁观观察者，不是 AI 目标。

## 2. 整队撤离现在比较什么

新 `core.conflict.ForceBalancePolicy` 替代运行时原先宽松的整队判定；旧 `WithdrawalPolicy` 保留以兼容个人危重退后与旧回归，不再直接决定全队撤离。**这里计算的是有生战力，不是伤害倍率；不改变枪械伤害、命中去重、环境伤害或胜负规则。**

- 己方：逐名读取存活成员的真实 `health / maxHealth`，以角色少量权重修正受伤影响，`ownPower = 存活人数 × Σ(w×生命比例) / Σw`。全满时等于实际人数；队长权重 1.05、机枪/狙击 1.03、其余 1.00。未加载或非有限血量不做推断，直接暂缓新决定。
- 敌方小队：部署时互记初始人数，普通遭遇锁定敌队时记当时人数；之后只数当前敌队中可核对的活人，绝不被允许读取敌方血量。按掠夺者 24 点为参照，用己方确认造成的实际伤害估计剩余有效战力。每个受伤者按 24 点封顶，阵亡已体现在当前存活上限里，不重复扣杀。
- 敌对玩家：只算当前锁定的一个有效玩家，以 20 点基准和确认伤害估计；旁观、创造与其他玩家不算。环境、TNT 爆炸、误伤、无归属、无关目标不计为己方有效战果；真实环境和友军伤害本身仍按原规则结算。

只有队长可指挥、至少 2 名存活、敌方估计仍有效时才可能发整队撤离令：

1. `force_ratio`：**估计敌方有效战力 ÷ 己方有生战力 ≥ 2.0**。例如满血 3 对满血 6 可撤；满血 3 对满血 5 不会仅因人数差而撤。
2. `all_disabled`：**每名存活成员**生命比例均 ≤ 30%。不是平均低、两人危重或只有队长危重。
3. 两者都不成立为 `HOLD/can_fight`，只表示不放弃全队，不禁止普通防御、找掩体、轮换或个人退后。`breach`、失专家、损失人数、短时被压制都不再单独授权全队撤离。
4. 认定无望后仍要先证明所有成员都有安全撤点。无路线记 `LAST_STAND/unsafe_rear`，继续战斗并经过冷却复核；不是原地停机。已进入交替掩护撤离的命令不被后续战果重写。

证据链是每名队长周期评估的 `FORCE_ASSESS`（己方/敌方战力、比值、存活、危重、均血、损失、敌初始人数、累计确认伤害、决定与原因）以及真实命令 `ORDER ... order=WITHDRAW_TEAM` / `RETREAT_TEAM` / `WITHDRAW_COMPLETE`。详细公式与边界见 [FORCE_WITHDRAWAL.md](FORCE_WITHDRAWAL.md)。

## 3. 自然生成如何偏向优势流派

`core.doctrine.TerrainDoctrine` 只调整**自然生成新小队**的流派相对概率；手动 `arena start`、指定教条的生成命令和已有小队不重抽。原来的开关、间隔、名额、有效玩家和队形部署条件不变，只在完整站位与射线证据齐备后使用地形倍率：

| 地形证据 | 步兵 | 突击 | 火力支援 | 远程警戒 | 默认权重抽样得到的比例（步兵/突击/火力/警戒） |
|---|---:|---:|---:|---:|---|
| `CLOSE`：八向畅通 ≤2，且队形畅通射界不超过人数一半 | ×1.5 | ×3.5 | ×0.6 | ×0.25 | 41.35% / **47.99%** / 8.06% / 2.59% |
| `BROKEN`：其他完整证据，包含局部冲突地形 | ×1.6 | ×1.4 | ×1.3 | ×1.1 | **47.92%** / 20.69% / 19.35% / 12.04% |
| `OPEN`：八向畅通 ≥6、队形至少两条且不少于人数一半、有 ≥28 格长射界 | ×1.0 | ×0.4 | ×2.1 | ×3.0 | 29.69% / 5.98% / 31.22% / **33.12%** |
| `UNKNOWN`：路径区块缺失或采样异常 | ×1 | ×1 | ×1 | ×1 | 回到配置原权重，不把缺失当遮挡 |

倍率乘在配置原权重上，配置为 0 的流派仍禁用；没有强制只能刷一种流派。八向射线只读、忽略流体、不 ticket 区块，不按群系名称判定。以上是默认配置各 50,000 次纯抽样/分类单元测试，不是实机刷怪率。本轮旁观 `Dev` 不满足真实自然生成的有效玩家条件，**自然加权生成未在真实世界刷怪实测**；`DOCTRINE_SELECT` 会记录环境、射线、原始/调整权重，部署后的 `NATURAL_SPAWN` 带最终地形。详见 [TERRAIN_DOCTRINE_AFFINITY.md](TERRAIN_DOCTRINE_AFFINITY.md)。

## 4. 新构建的十场 7v7 实机

与上一轮相同的两类自然场地：极密林 `(80,74,-48)` 与湖岸 `(16,74,48)`，不铺人工平台。每场 `arena start <红教条> <蓝教条> 4 7`，双方各 7 人。结果、开火/命中取 `ARENA_RESULT`，FIRE 为原始事件条数；逐项见 [live-force-7v7-series.csv](live-force-7v7-series.csv) 与本页底部归档日志。

| 场 | 地形 | 红 → 蓝 | 结果 / tick | 存活 红:蓝 | 开火 红:蓝 | 整队撤离 | 备注 |
|---:|---|---|---|---:|---:|---|---|
| 01 | CLOSE | fire_support → assault | RED_WIN 738 | 2:0 | 26:43 | 无 | 红 2.07 倍劣势无撤点固守，后翻盘 |
| 02 | CLOSE | assault → fire_support | BLUE_WIN 239 | 0:4 | 13:35 | 无 | 火力支援无论红蓝均赢该配对 |
| 03 | CLOSE | fire_support 镜像 | RED_WIN 1110 | 3:0 | 27:27 | 无 | MG 实弹 21 次；一次原版路径碰撞后恢复 |
| 04 | CLOSE | assault 镜像 | BLUE_WIN 394 | 0:4 | 11:29 | 无 | 上轮此组合曾健康方撤离，这次打到全灭 |
| 05 | CLOSE | line_infantry → overwatch | BLUE_WIN 423 | 0:6 | 7:36 | 无 | 红曾达 2.14 倍劣势但无安全撤点 |
| 06 | CLOSE | overwatch → line_infantry | BLUE_WIN 357 | 0:5 | 18:39 | 无 | 上轮“步兵双胜”未复现为固定排序 |
| 07 | CLOSE | assault → line_infantry | RED_WIN 197 | 7:0 | 13:7 | 无 | 零死亡速决 |
| 08 | CLOSE | fire_support → line_infantry | BLUE_WIN 960 | 0:5 | 21:34 | 无 | 红三次达劣势阈值无撤点，均 `LAST_STAND` |
| 09 | OPEN 湖岸 | fire_support → assault | BLUE_WIN 440 | 2:4 | 32:26 | **红方，force_ratio** | 下令时红 2 人 vs 蓝 5 人，比值 2.50 |
| 10 | OPEN 湖岸 | assault → fire_support | BLUE_WIN 2400 | 3:4 | 39:40 | 无 | 达到 2400 tick 上限，按剩余生命判定；不是全灭 |

### 4.1 撤离规则实机核对

- **10 场仅 1 场实际执行整队撤离**，且下令依据是纯战力比：第09场 `FORCE_ASSESS tick=561194 squad=ebe8ec ownPower=2.00 enemyPower=5.00 ratio=2.50 ownAlive=2 enemyAlive=5 critical=0 meanHealth=1.00 losses=5 decision=WITHDRAW_TEAM reason=force_ratio breach=false`，随后 `ORDER … order=WITHDRAW_TEAM`、`RETREAT_TEAM reason=force_ratio`，在 440 tick `WITHDRAW_COMPLETE alive=2`。红方剩余两人虽满血，但人数差已使敌方估计有效战力达到己方 2.5 倍；这是有撤点时真正放弃的唯一样本。上轮第04、05、08、09场的同配对/同场地类问题此轮均未再出现提前整队令。
- **5 条 `LAST_STAND/unsafe_rear`**：第01场 1 条（红方 2.42 vs 5.00，2.07 倍）、第05场 1 条（红方 2.71 vs 5.79，2.14 倍）、第08场 3 条（红方依次 2.15 vs 4.69、2.15 vs 4.69、1.42 vs 3.03，约 2.13–2.18 倍）。它们达到“获胜无望”的阈值尝试找路，但未通过撤点验证，所以日志是固守而非撤队；第01场后来敌我力量逆转，记回 `HOLD/can_fight` 并最终只剩 2 人获胜。不能把 `LAST_STAND` 计作成功撤退，也不能把第08场最后一人时 `no_command` 当作队长下令。
- **118 条 `FORCE_ASSESS`：112 HOLD、1 WITHDRAW_TEAM、5 LAST_STAND。** 其中 46 条 HOLD 同时 `lostSpecialist=true`；有 `breach=true` 的 HOLD 分别是第09场蓝方 6.00 vs 4.34、比值 0.72（6人占优）和第10场红方 3.71 vs 5.13、比值 1.38（4 对 6 尚未到 2 倍），以及第08场仅剩 1 人且无指挥的一条。上轮会触发撤离的突破/失专家，这轮在仍有胜算或不能下令时保持 HOLD，随后继续真实交火。
- 本轮未出现“全员生命 ≤30%”这一分支的实机样本；它由 `ForceBalancePolicyTest` 的临界、全员、仍有低战力敌人等纯策略用例验证，不能写成已实机观察。
- 这些证据证明规则按双方估计力量工作，不证明 2.0 倍或 30% 是最终平衡值；敌方血量不可见，估算只能基于人数、真实己方战果和观测，环境/其他来源伤害可能让它高估敌方剩余战力。

### 4.2 其它观测与不能掩盖的问题

- 新系列红 3:蓝 7。红/蓝两侧各抽到过不同教条，不能据此断言固定红方或某地形偏向；样本仍小。fires总共 523 条，等于各场双方 `redShots+blueShots` 合计。MG 在 7 场有实弹，共 58 条（11.1%），523 条全部 `WALK`。保留 MG 的发挥仍随射界/存活变化，第01/07/09场为零。
- **第10场超时是真实未解问题**：7 人打至 3 对 4，双方在 2400 tick 上限时还剩 65.00 / 79.59 总血，蓝方按规则判胜但并非全灭。红方队长约 tick 561981 阵亡后进入无指挥残余战斗；双方并非停止开火，79 条 FIRE 中后期仍有零星交火，但后段多为站位、探头/掩体循环而无新增伤亡。该场 `TERRAIN_REPLAN=589`（514 为 `goal_changed`）、`TERRAIN_BLOCKED=101`（95 为 `vanilla_rejected`）、`TERRAIN_RECOVER=68`、`COVER_COMPROMISED=321`、`TERRAIN_STUCK=0`；上轮湖岸旧构建也有较高重规划率，因此不能把超时单因果归咎于本轮缓存/寻路，但也绝不能称作性能已解决。下一轮应针对 `vanilla_rejected → goal_changed` 的战术目标抖动与残局搜索/指挥退化做独立实机采样。
- 寻路优化有离线延迟/分配/节点收益，不代表整局 TPS 或 STUCK 已下降。新十场有 **1 次 `TERRAIN_STUCK`**（第03场红方 MG `18f9df` 在密林真实坡面/树木碰撞），同一场后续记录显示继续移动；其余场为零。实际全程 WADE 只在第10场出现 1 次，湿路仍不是宽泛实机结论。

## 5. 两条持续优化线的最终收益

### 5.1 寻路算法：四轮，三轮通用搜索 + 一轮合法快路径

原范围未改跟随器、战术目标、动态安全检查或旧测试。JDK 21、五轮预热、九轮交错中位数，较忙的计数进程与关闭插桩的独立进程分别记录：

| 纯寻路场景 | 基线 → 最终 ns/op | 降幅 | 备注 |
|---|---:|---:|---|
| 7v7 森林完整路径回放 229 条 | 9,817.6 → 1,346.3 ns | **−86.3%** | 70,884 → 约 427 B/次，分配约 −99.4% |
| 5v5 密林回放 124 条 | 9,254.7 → 1,038.8 ns | **−88.8%** | 同上；短程微秒级只代表路由函数 |
| 长程森林 73×73 | 219,154.8 → 130,417.3 ns | −40.5% | 展开 50,600 → 50,600 |
| 六道窄门 | 947,603.6 → 450,707.1 ns | −52.4% | 展开不变；去大量对象/过期队列 |
| 不可避免涉水 | 329,542.9 → 135,164.3 ns | −59.0% | 步成本、禁入、绕角与结果保持一致 |
| 崖墙 partial 断路 | 783,428.6 → 93,707.1 ns | −88.0% | 展开 36,792 → 8,219；无路 strict 36,792 → 0 |

1. 保留：线程隔离的有界原始数组 + 代号 open/closed 标记，不再每次填 5329 格、也不在地图/成员之间缓存路线；大图超上限临时分配。
2. 保留：索引二叉堆，每格至多一项、维持 f/g/索引确定性排序；处理了 g 改善但 f 因舍入不变时优先级反而下降的下沉特例。
3. 保留：干地/含水连通分区与精确 partial 终止，只搜索已证明能改善直线距离的候选，所有等近者定型后按原成本规则选择。含水分区首次需要才建，按 TerrainMap 实例发布；原图冻结，不持有可变世界动态。
4. 保留：仅正轴与 45° 的干路先逐格检查，任一格、边、高差、斜角双肩不合法就回退完整 A*；并非绕过实时校验。拒绝跟随器“上一条路径前缀复用”：两组日志换目标仅1/90条满足复用形状，风险不划算。
5. 主代理初审曾对 partial 干岸被河隔开路径提出回归疑问；恢复后的 Astra 加了三组专项用例并统一 weighted partial 的 `Nearest.EXACT / nearestImprovement` 分支。最终跨河完整路径仍精确到目标，断路只返回到达的更近位置。5 个新测试含独立 Dijkstra 对拍 300 张小图×12 请求 = 3,600 对随机请求、14 工作者共享/等大不同地图隔离。

完整四轮假设/拒绝/中间数据、复现命令与剩余瓶颈见 [PATH_OPTIMIZATION_LOG.md](PATH_OPTIMIZATION_LOG.md)；可复核代码在 `benchmark/PathOptimization.java` 与 `benchmark/PathOptimizationBenchmark.java`。注：基线使用归档地图，无高度，不代表真实 TPS。

### 5.2 战场态势判断：受限观测、覆盖公平与更少无效重建

1. **受击/侧翼扫描预算**（默认）：14 人混合名单、13 次交错任务，旧→新实际射线 22→26/26，任务去重后有效检查 21→26；第4次任务检出2→4/8，全检出第13→8次。代价是混合名单更常用满射线预算，不声称空耗更少。每次仍最多 2 条侧翼射线，先真实 LOS 才写眼位；不按隐藏坐标排序。
2. **队友同相轮询**（默认）：首次按编制槽位错峰。7 人高度重叠视锥、14 个未遮挡敌候选，首轮覆盖由 28/182 人次升至 182/182；这是理想上界，分散站位不等比收益，后续仍独立游标，不读取隐藏实体。
3. **BeliefField 分帧回放一致性**（默认）：固定12帧、5×5、每帧预算1–24 与整帧25对比。旧单 pending 槽丢失较早报告，600格中552格偏差大于1e-12、最大0.258822、MAE0.073208、23/24侦察候选记录不同。新实现只在同格跨帧追赶时分配有界历史队列，同帧取同一时刻较强报告；复测 **0/600格不同、最大/平均误差0、候选差异0/24**。单次应用常用的小图不分配历史；极端积压超过96历史帧不承诺逐帧等价，这是正确性/多源准备优化，不是已测得战局胜率提升。
4. **眼位证据与防御快照缓存**（默认）：主眼位在 `Perception.observe` 真实目击确认时记录准确眼睛，不再稍后重解析实时实体；真实 LOS 仍由候选检查确认。`CoverCoordinator` 每 tick 照常做过期、名单剔除、目标切换与主目标足位回退，只在地理内容变化时重建不可变威胁列表。600 tick 独立全排序基准新建次数600→192（−68%，内容差异0）；单条报告在主/侧翼真实窗口仍81/49 tick，没有延长风险记忆。这个数只统计列表新建，不是总CPU下降幅度。
5. **受击扇区/历史目击一致性**：只有同一目标、同一八向扇区、历史水平距离≥8格且年龄11–39 tick 时才将旧目击轻微拉向当前扇区；前10 tick保留原目击，≥40 tick完全回到实际受击扇区。最终落盘是“距离决定可能横移、不确定性达半扇区即不再偏历史”的版本。9,000个慢漂样本扇区中心 MAE **11.2444°→9.1416°**（旧目击硬锁仅3.6000°，那是过度自信）；9,000个反向对抗样本 **22.4889°→13.8590°**，但仍差于完全忽略历史（11.2444°），最坏误差29.5°。近距10格/25 tick 慢漂网格2025样本，扇区中心11.2444°，与仅按时间衰减历史得到的11.4822°相比拒绝牵引，最终保持11.2444°。因此它只是搜索提示的受限折中，绝不写眼位或授权开火，不声称实机搜索时间已下降。

态势代理在平台中断前的收尾轮完成了代码/日志落盘；主代理以最终工作树复跑52/420通过。其第5节的最终度量和决策以上述为准，全部实验步骤、指标定义与前几轮拒绝方向见 [SITUATION_OPTIMIZATION_LOG.md](SITUATION_OPTIMIZATION_LOG.md)。

## 6. 产物与原始证据

- [新系列指标 CSV](live-force-7v7-series.csv)；相对撤离规则 [FORCE_WITHDRAWAL.md](FORCE_WITHDRAWAL.md)；地形流派 [TERRAIN_DOCTRINE_AFFINITY.md](TERRAIN_DOCTRINE_AFFINITY.md)。
- 寻路与态势优化日志：[PATH_OPTIMIZATION_LOG.md](PATH_OPTIMIZATION_LOG.md)、[SITUATION_OPTIMIZATION_LOG.md](SITUATION_OPTIMIZATION_LOG.md)。
- 新十场原始轨迹，每场从启动前切片，含完整 `FORCE_ASSESS` 与最终 `ARENA_RESULT`：

| 场 | 原始轨迹 |
|---:|---|
|01|[live-force-7v7-01-close-fire_support-vs-assault.log](live-force-7v7-01-close-fire_support-vs-assault.log)|
|02|[live-force-7v7-02-close-assault-vs-fire_support.log](live-force-7v7-02-close-assault-vs-fire_support.log)|
|03|[live-force-7v7-03-close-fire_support-mirror.log](live-force-7v7-03-close-fire_support-mirror.log)|
|04|[live-force-7v7-04-close-assault-mirror.log](live-force-7v7-04-close-assault-mirror.log)|
|05|[live-force-7v7-05-close-line_infantry-vs-overwatch.log](live-force-7v7-05-close-line_infantry-vs-overwatch.log)|
|06|[live-force-7v7-06-close-overwatch-vs-line_infantry.log](live-force-7v7-06-close-overwatch-vs-line_infantry.log)|
|07|[live-force-7v7-07-close-assault-vs-line_infantry.log](live-force-7v7-07-close-assault-vs-line_infantry.log)|
|08|[live-force-7v7-08-close-fire_support-vs-line_infantry.log](live-force-7v7-08-close-fire_support-vs-line_infantry.log)|
|09|[live-force-7v7-09-open-fire_support-vs-assault.log](live-force-7v7-09-open-fire_support-vs-assault.log)|
|10|[live-force-7v7-10-open-assault-vs-fire_support.log](live-force-7v7-10-open-assault-vs-fire_support.log)|

限制汇总：自然生成地形加权未实机刷怪；敌方力量是可观测估计而非真读血量；7v7 系列仍是每组合少量随机样本，不能给稳定胜率或精调阈值；OPEN 第10场2400 tick 残局未解决，原版路径拒绝与目标抖动是后续重点；态势优化仅离线合成/回放指标，未证明实机胜率/帧率。代码与文档提交见仓库最新提交。

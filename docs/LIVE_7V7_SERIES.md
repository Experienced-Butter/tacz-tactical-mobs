# 7v7 大组批量实机报告（2026-12-30 晚）

本报告只记录测试与分析，不代表又修改了战术实现。对象为已提交 `68fa6df` 的构建（JAR 401,799 字节、SHA-256 `6D504706242699137C7B6DE28B35F2A6B0B8ED41447FB061B449D9CD764B4115`），专用服务器 + 真实客户端旁观 `Dev`（spectator，仅观察）。新运行 9 场，加上同构建的首场共 **10 场 7v7**：8 场极密林 `CLOSE (80,-48)`、2 场湖岸 `OPEN (16,48)`。全部自然地形，无填土/掩体搭建；每场之间有自动清场，均正常 `ARENA_RESULT`，没有手工中止。

原始逐事件日志：首场 [live-large-7v7-weight-trace.log](live-large-7v7-weight-trace.log)，新增九场 [live-7v7-01-assault-vs-fire_support.log](live-7v7-01-assault-vs-fire_support.log) 至 [live-7v7-09-lake-open-assault-vs-fire_support.log](live-7v7-09-lake-open-assault-vs-fire_support.log)。结构化数据见 [live-7v7-series.csv](live-7v7-series.csv)。

## 1. 十场结果

`生命`为结果行的 redHealth/blueHealth；`开火`/`命中`均红:蓝，使用 `ARENA_RESULT` 计数。`FIRE` 为事件行条数（含同一枪多段 FIRE 日志）；`MG` 为其中 `role=MACHINE_GUNNER` 的条数。

| 场 | 环境 | 红 vs 蓝 | 胜/败（tick） | 存活 红:蓝 | 生命 红:蓝 | 开火 / 命中 | FIRE / MG | 退出整队 |
|---:|---|---|---|---|---|---|---|---|
| 00 | CLOSE | fire_support vs assault | RED_WIN 773 | 5:0 | 95.5:0 | 33:24 / 21:11 | 57 / 8 | 无 |
| 01 | CLOSE | assault vs fire_support | BLUE_WIN 260 | 0:5 | 0:100 | 15:41 / 9:27 | 56 / 5 | 无 |
| 02 | CLOSE | line_infantry vs overwatch | RED_WIN 386 | 6:0 | 130:0 | 48:20 / 25:6 | 68 / 42 | 无 |
| 03 | CLOSE | overwatch vs line_infantry | BLUE_WIN 577 | 0:6 | 0:116 | 14:47 / 8:21 | 61 / 20 | 无 |
| 04 | CLOSE | fire_support 镜像 | BLUE_WIN 580 | 3:2 | 51.17:23.50 | 27:21 / 23:19 | 48 / 0 | 红方 |
| 05 | CLOSE | assault 镜像 | RED_WIN 305 | 3:4 | 60.78:96.00 | 10:15 / 7:8 | 25 / 0 | 蓝方 |
| 06 | CLOSE | assault vs line_infantry | RED_WIN 219 | 6:1 | 116:24 | 19:11 / 15:8 | 30 / 4 | 蓝方 |
| 07 | CLOSE | fire_support vs line_infantry | RED_WIN 277 | 5:4 | 99:96 | 16:15 / 9:10 | 31 / 2 | 蓝方 |
| 08 | OPEN | fire_support vs assault（湖岸） | BLUE_WIN 168 | 6:6 | 103.23:131.21 | 35:13 / 6:5 | 48 / 0 | 红方 |
| 09 | OPEN | assault vs fire_support（湖岸） | BLUE_WIN 432 | 4:2 | 82:27 | 27:22 / 17:10 | 49 / 0 | 红方 |

新增九场墙钟耗时约 **11.9–32.4 秒/场**（工具计时含轮询取整）；最长577 tick（28.9 秒理想战斗时长）+倒计时，无场达到2400 tick。十场总 `FIRE=473`，按角色/枪型：ASSAULTER 165 发、CAPTAIN 115、RIFLEMAN 77、MACHINE_GUNNER 81（全部 M249）、SHOTGUNNER 35。实际枪型：M4A1 192、MP5A5 89、M249 81、Glock17 76、M1014 35。

## 2. 大组保留机枪手：实际有没有用

- **编制 20/20 支队伍都保留 MACHINE_GUNNER 与 CAPTAIN**（十场每场两队），即使密林无可靠长射界，蓝方原无 MG 模板也会补入；7 人 CLOSE 实际名单为 1 CAPTAIN + 1 MG + 1 RIFLEMAN + 3 ASSAULTER + 1 SHOTGUNNER（槽位顺序随模板略变）。5 人队旧策略不在本系列。
- **机枪在 10 场中 6 场产生实弹开火，共81次，占全部 FIRE 事件的17.1%**；只统计8场 CLOSE 则 MG 在6场开火，81/376=21.5%。OPEN 两场 MG 均未开火，不能据此判定无用；可能被击杀/无合适视线，需要看个别日志。
- 单场差异很大：round02 机枪42次（双方 MG 均开火）、round03 20、round00 8、round01 5、round06 4、round07 2；round04/05 镜像与两场 OPEN 为0。MG 火力并不像 CQB 每场都主导，但在有窗口时能成为主要压制输出。
- 全场 `MOVE_MODE` 与 `FIRE.movement` 检查：**473 次 FIRE 的 movement 全为 WALK，无奔跑开火**；重 MG 的 `deliberateSupport=true` 约束没有在日志中表现为冲刺射击。
- 所有队伍开局 `LOADOUT_HANDLING` 读到默认角色实际枪型：MG=M249 8.00kg/HEAVY/settle+4，RIFLE/CAPTAIN=M4A1 3.50kg/STANDARD/+1，SHOTGUNNER=M1014 3.80kg/STANDARD/+1，ASSAULTER 使用 Glock17 1.00kg/LIGHT/0 或 MP5A5 2.50kg/LIGHT/0。本轮所有7人队均出现至少1名 MG；没有测试带配件/枪包替换。
- 全场139条 ORDER，其中131条 `baseOfFireRoles` 含 MACHINE_GUNNER。其余8条中7条是 `WITHDRAW_TEAM/DEFENSIVE` 撤离令，1条是 round01 蓝方 MG 阵亡后 `alive=6` 的常规 FLANK；不是把存活 MG 编入突击。`RELAY`/`CONTACT_SWEEP`/`SUPPORT_STEP` 属掩体/搜扫行为，实机未发现机枪手被战略分组授权为机动角色。

## 3. 流派与先后手：不能得出稳定强弱排名

- 总胜负 **红5 : 蓝5**，没有固定红蓝侧全局优势。
- `fire_support vs assault` 两场都由 fire_support 获胜，无论红蓝（00红胜、01蓝胜）；`line_infantry vs overwatch` 两场都由 line_infantry 获胜，无论红蓝（02红胜、03蓝胜）。这是有趣信号，但每对只有n=2。
- 但交叉赛打破“line/fire恒强”的简单结论：06 红 assault 胜蓝 line_infantry（219 tick），07 红 fire_support 胜蓝 line_infantry（277 tick）；均为红方胜，不能排除主客/位置/随机影响。
- 镜像：04 fire_support 镜像蓝胜580 tick；05 assault 镜像红胜305 tick。胜负并不由教条或位置单一决定。
- 两场湖岸 OPEN 都蓝方获胜（08/09），且都是红方最终整队撤离；n=2且撤离触发主导，不能说明蓝方地形优势。

## 4. 批量测试暴露的主要问题：整队撤离触发过宽，6/10 场由撤离决定

十场中 **6场**出现 redWithdrawn 或 blueWithdrawn 并直接决定胜者：04、05、06、07、08、09。更关键的是其中多场撤离方的战力并不差：

| 场 | 撤离方 | 撤离时/结果时的战力 | 对手战力 | 最终胜者 | 证据问题 |
|---:|---|---|---|---|---|
| 04 | 红 | 结果时仍 **3 人存活、51.17 血** | 蓝 2 人、23.50 血 | 蓝 | 红人数/总血都更高；ORDER reason=`breach_or_specialist_loss/alive=4 losses=3`，随后撤离途中再死1人仍完成 |
| 05 | 蓝 | 结果时 **4 人、96 血** | 红 3 人、60.78 血 | 红 | 蓝人数/总血都更高；CAPTAIN `reason=critical_health alive=7 losses=0 critical=2` 立即全队撤，之后队长阵亡、余4人完成撤离 |
| 08 | 红 | 下令时 **7 人全活、0 损失**；结果仍6人、103.23血 | 蓝6人、131.21血 | 蓝 | `WITHDRAW_TEAM reason=breach_or_specialist_loss alive=7 losses=0 critical=0`，仅因敌方逼近锚点(`breach=true`)便撤退；红开火35发也高于蓝13 |
| 09 | 红 | 结果时 **4 人、82 血** | 蓝2人、27 血 | 蓝 | 红人数、总血都更高；仍以 `breach=true lostSpecialist=true reason=breach_or_specialist_loss` 撤离，保送仅剩2人的蓝方 |

相对合理/可解释的案例：06 红6人 vs 蓝1人且蓝已损多名specialist/breach，蓝撤；07 蓝 4人96血 vs 红5人99血、差1人且失specialist，属边界决策。04/05/09三场结果时撤离方人数与总血都更高；08红方下令时7人全活、零损失，人数与蓝方相同(7:7)，完全不是崩溃状态。这四场表明现有 `WithdrawalPolicy` 把任何短时“breach”（敌方目击点距本方锚点<6格）或两人同时危重都当作全队不可固守的充分条件，**没有要求己方实际减员/总血处于劣势**；密集7人队的锚点更容易被近距CQB接触，导致健康大组仍撤回。尤其 OPEN 湖岸两场红方均因 breach 撤退，而红方开火/生命力不差。

这是本轮多测最有价值的发现：**当前大组胜负常被“整队撤退触发”而不是被压制/火力/机动决出，战术决策价值被规则副作用削弱。** 不应把十场5:5或 doctrine 2:0直接当作平衡结论；下一轮最优先的修正是重新校准整队撤离阈值（如保留 `breach` 作为局部压力/换位信号，要求己方减员/多人危重/队长失联或实际战力显著劣势才全队撤；少数危重者先局部后撤）。该修改涉及战术安全规则，本次只测试没有擅自改。

## 5. 其它观测与限制

- 7v7 全队均产生真实近距交火；枪械重量处理真实读到，但重 MG 在实际 `FIRE` 里都保持 WALK，无证据表明新增等待导致卡死；个别场 MG 0开火需要结合死亡/视线分析，不能据此说明机枪权重无效。
- `ROUND01` 0:5、`ROUND02` 6:0、`ROUND03` 0:6等一边倒局不少，说明单场小样本波动大；需要固定种子、更换东西方初始站点与更多重复。当前没有自动批量重播种，世界随机+时间演化影响初始模板。
- 事件 `FIRE` 条数高于 `redShots+blueShots`? 本报告已核对十场合计一致：57+56+...+49=473，等于各场结果开火总数之和（33+24 + ...）。`redHits`为计分命中（去重后），不能与 FIRE 条数直接相除当命中率。
- 本轮没有重新执行构建；测试的是已提交 `68fa6df` 的 JAR。代码未变，只新增归档日志与报告。

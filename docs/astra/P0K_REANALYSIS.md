# P0K：P0J 两次自然局复核及恢复机动修复

**结论：绕行分支确实被调用，但没有一条绕行通过。不能把开局差异归因于绕行替换正常路径，也不能从两局推断纯随机或排除性能回归。** 两局的共同问题是红方只剩超暴露长路，蓝方在更早的常规路径检查就已失败。修复优先覆盖有证据的候选遗漏和火力门槛不一致，不扩大可承受风险。

## 口径与历史对照

对本目录四个 `live-*.log` 的非空行按空格拆分 `key=value`，按完整 `event`、`squad` 和 `member` 分组。以 `ARENA_CONTACT.tick` 为 +0；恢复记录按 squad/member/start/focus 关联。文件名是人工观测长度，不是最后一条事件相对接触的时间。以下均为截取样本，未见 `ARENA_RESULT`；不能作为胜率或完整局时长。TEAM_DECISION_TRACE 有节流，不能把条数当作全部决策次数；TEAM_RECOVERY 不是移动获签，DAMAGE 也不是命中数。

|日志（去掉 live- 与 .log）|事件行|FIRE / DAMAGE / DEATH|正式阶段 / 准备 / HOLD 复核|移动签发 / 到达 / 结束 / 拒绝|
|---|---:|---:|---:|---:|
|p0h-relay-3715|6584|163 / 28 / 3|36 / 4 / 498|8 / 5 / 8 / 379|
|p0i-partial-4019|7005|160 / 27 / 3|47 / 11 / 699|10 / 7 / 10 / 373|
|p0j-detour-zero-fire-4021（A）|6030|0 / 0 / 0|0 / 0 / 0|4 / 3 / 4 / 510|
|p0j-detour-second-3795（B）|6561|100 / 4 / 0|20 / 3 / 410|5 / 3 / 5 / 430|

P0I 红 103 发（+148…1453），蓝 57 发（+196…1014）；末条 +4038。红自 +1537 起 167 次 EXPOSURE_LIMIT，167 条 SAFE 长路超限；蓝 190 次 EXPOSURE_LIMIT 合计 380 条 SCREENED、190 条 EXPOSED 超限，另有 7 次 NO_SAFE_LEG；这 197 次蓝方拒绝均跳过长途候选。旧版也会长时间停火，并非 P0J 首次出现。

## A：有人进入射程，但没有有效通道

L20 开战，L63 接触 823351（蓝先看到），末条 +4051。红 56e43e / 蓝 4984e5，TARGET 分别于 +0、95、195 和 −1、98、197 切换，最终互盯 54336a / 0bfd94。两队 421 条 TRACE：红 13 NOT_RUN、198 NO_ACTIVE_FIRE；蓝 13、197。+650 后各 170 帧均 7 ready、7 live、0 active。2765 条 READINESS 无一次 direct 或 area PASS：红 OUTOFRANGE/OUTOFRANGE 802、NOLOS/BLOCK 389、BLOCK/ALLY 194、ALLY/ALLY 1；蓝 OUTOFRANGE/OUTOFRANGE 1186、NOLOS/BLOCK 193。末帧 L6006–6025 两边机枪均 75 发且有硬掩体、NOLOS/BLOCK，红步枪 0bfd94 为 BLOCK/ALLY。不是无人目击、不是全部超距，也没有换弹或准备阶段证据。人工停局快照双方 7 人、各 168 HP。

下表距离为签发起点→预计终点 / 角色火力上限；括号中为实测抵达距离。A/B 所有签发均 `detour=false,detourChecks=0,window=false,retry=false`，`defaultExposed=exposed`，所有 END 也为 `detour=false`。

|签发行 / 相对 tick|成员 / 焦点前缀|用途 / 起点|距离|ETA / 暴露|结果|
|---|---|---|---|---|---|
|260 / +101|红 1f783a / 72bab3|SEEK_COVER / EXPOSED|50.02→50.79 / 46|21 / 0.32|+108 重采样 (50.64)|
|272 / +104|蓝 111e6b / 1f783a|FORWARD / SCREENED|48.60→44.88 / 12|42 / 0|+111 no_command_or_observation，未抵达|
|384 / +203|蓝 d1edef / 0bfd94|FORWARD / SCREENED|46.54→41.87 / 46|50 / 0|+224 重采样 (41.56，L405，已在射程内)|
|443 / +240|蓝 111e6b / 0bfd94|SEEK_COVER / EXPOSED|43.29→43.53 / 12|27 / 0|+251 重采样 (43.65)，焦点已变，不是让位重试|

红 L373…6015（+201…4041）257 次 EXPOSURE_LIMIT，检查 514、badLeg 257、可达 257 全为 SAFE 长路超暴露；绕行检查/未找到/整路再拒为 **257/257/0**。长途检查 514、跳过 514。蓝 L500…6028（+267…4047）253 次 NO_SAFE_LEG，4048 次检查全为 badLeg，长途检查 1518、跳过 253，绕行 0。蓝的问题不可能仅靠优化超暴露重搜解决。

## B：两名射手支撑整轮，射击早于首次绕行结束

L20 开战，L59 接触 827753（红先看到），末条 +3833。红 cea9bb 在 −1 锁定 dbd9c1、+146 改 dcb12a；蓝 74d853 自 +7 锁定 8c2d6b。红 TRACE 11 NOT_RUN / 9 PLANNED / 169 NO_ACTIVE_FIRE，蓝 10 / 11 / 172。正式阶段红 1 LIMITED_ADVANCE + 8 HOLD_FIRE，蓝 3 + 8；准备红 1 蓝 2；HOLD 复核红 224 蓝 186。合计 140 TEAM_ASSIGN、2 TEAM_MOVE_START、7 TEAM_EXPOSURE_SKIPPED、100 TEAM_SHOT、117 NEAR_MISS_PRESSURE、1304 TEAM_RECOVERY，20 个阶段和 3 次准备均有结束事件。

蓝步枪 dcb12a 在 +150…558（L338…1553）独自打出蓝方 30 发，其中 7 发 suppress=true。红机枪 8c2d6b 在 +155…553（L393…1536）独自打出红方 70 发，全部 suppress=true。100 条 FIRE 均 SUCCESS。蓝 dcb12a 在 +482、+513 各有两笔伤害（L1372–1373、1441–1442，显示值 3.85+1.65、5.78+2.48，逐项有舍入），与人工快照红 2 中蓝 0 中、红 168 蓝 154.25 HP、双方 7 人一致，不应记作 4 中。最后一次射击后日志还延续 **3275 tick**。

|签发行 / 相对 tick|成员 / 焦点前缀|用途 / 起点|距离|ETA / 暴露|结果|
|---|---|---|---|---|---|
|1023 / +360|红 3089cd / dcb12a|SEEK_COVER / EXPOSED|36.81→35.97 / 42|25 / 0|+363 stationary_lane_restored，无抵达；EXPOSED 不享让位重试|
|1578 / +565|蓝 d1981a / 8c2d6b|SEEK_COVER / EXPOSED|40.93→38.33 / 21|32 / 0|+571 path_exposure_or_unknown，非绕行|
|1621 / +587|蓝 4445d2 / 8c2d6b|SEEK_COVER / EXPOSED|43.65→44.52 / 21|32 / 0|+600 重采样 (44.61)|
|1626 / +590|红 b74f12 / dcb12a|FORWARD / SCREENED|37.67→31.93 / 21|59 / 0|+610 重采样 (32.14)|
|1691 / +626|红 b74f12 / dcb12a|RELAY / SAFE，step 2|31.80→28.88 / 21|40 / 1.00|+640 重采样 (28.99)，仍超射程|

蓝 +269 一次 NO_ELIGIBLE_MOVER；L1684…6554（+616…3826）215 次 NO_SAFE_LEG，检查 2150，1935 badLeg、215 pathEtaReject，长途检查 645、跳过 215，无绕行。红 +560 起两次 FILTERED_CANDIDATES；L1747…6533（+656…3821）212 次 EXPOSURE_LIMIT，检查 848、636 badLeg、212 可达全为 SAFE 长路超暴露；绕行检查/未找到/整路再拒 **212/212/0**；长途检查 424、跳过 0。因此长途轮换不能单独解决 B 红。

L6537–6553：红 7 ready/live，但机枪 5 发 BLOCK/PASS，直接射击受阻、压制不足 6 发；另两人 NOLOS/BLOCK、四人双超距。蓝 6 ready/live：唯一 PASS/PASS 的 dcb12a 弹量 0、hardCover=false，+607 起 162 次 NO_HARD_COVER 拒换弹，无换弹开始/完成；机枪 75 发 ALLY/ALLY，五人双超距。+650 后各 159 条 TRACE 均维持同一焦点、上述人数和 0 active。空枪与无硬掩体换弹禁令不能靠绕行或更低压制阈值绕过。

## 代码归因与 P0K 修复

1. 对照 00696d5，P0J 将原有最近威胁投影和眼/躯干三分段采样抽至 RecoveryDetourPolicy；原路仍走 createPath、原 ETA、routeCost、grantRoute 和原执行预算。绕行专用 Path、额外节点占位、零暴露和替换检查仅在 alternate 非空时生效。新增持久游标 detourOffset 只影响超限后的检查序号，不改 5 tick 决策重试、15 tick 恢复退避或正式计划。未见该差异新增 catch/吞异常。两局共 **469 次检查，469 miss，0 rejected，0 绕行签发、抵达或后续开火**；并非 469 条独立路线。A 首次 +201 已晚于开局无通道及最后 TARGET，B 首次 +656 比最后一枪晚 98 tick。不能把早期分化归于绕行搜索或执行；旧日志不区分区块、图搜索、复核失败，也没有服务端耗时与异常全日志，不能断言每次都真正进入 PathFinder、证明无路或消除一切副作用。
2. A/B 与 P0I 的地形统计、出生点和间距 48.55 一致，但 A/B 红机枪分别在槽 4/6，红槽 1 分别为 Glock/MP5，最早目击方、目标切换、射手构成都不同，早于绕行。配装、站位和感知分叉有证据，具体因果、随机源和服务器切换无受控复现；不能据此诊断确定回归或确定纯方差。
3. 可复现遗漏：CoverField.candidates 按 dryCosts 固定排序；P0I/J 每次 tryRecovery 重置 extra，长途永远只查每位前两项，detourOffset 无法影响这些未入选项。A 两队及 B 蓝在上述 **725** 次拒绝里共跳过 **982** 个长途候选次；聚合日志不证明每次为同一人、同一终点或尾部必有安全路径。P0K 先排除 leg 原本必拒的不同高度终点，再在廉价过滤后的长途池按成员、焦点、起脚格循环选两项；短途不挤占名额，原遍历次序、评分和安全复核不变。仅保存游标，不保存路径/授权。稳定池 n 项最多 ceil(n/2) 轮覆盖；变化池不作此保证。每队二次搜索仍限 3，访问上限 32，未改暴露、ETA、射程、撤退、换弹、占位、抵达与四步上限。
4. 另一个确定的不一致：tryRecovery 和正式规划只把 live 且能直射或至少 6 发能压制视为有效火力，fitToMove 却对任意 suppressionLane 一票否决。B 末帧红机枪正是 5 发且仅 area PASS。二者现共用 hasUsableLane；1–5 发仅压制通道者可参与无武器机动筛选，仍须通过全部其它门槛，不代表一定可走。直接通道、可用压制、空枪仍不能这样移动。未授权低弹压制，未改正式火力或让位规则。

## 复验与限制

在工作区独占执行 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`（使用工程内 wrapper），exit 0，BUILD SUCCESSFUL in 55s，4 个任务执行、3 个 up-to-date。JUnit XML 91 套件 563 项，失败/错误/跳过均 0；新增 RecoverySearchWindowTest 5 项，覆盖 0–32 池、换焦点/起脚格、成员隔离与缩池、空枪/直射/5 与 6 发边界、尾项不得突破暴露与截止。git diff --check 无空白错误，仅行尾提示；Gradle 有弃用警告。未改旧测试，未启动游戏或提交。

下一轮在 GRANT / DENY 核对 `heightReject`（提前排除，不再计 badLeg）、`extendedTailChecks`（长途池第 3 项及以后实际检查量）、`lowSuppressStarts`（入围而非获签）、`detourMiss = detourRegion + detourGraph + detourRecheck`（区块、无完整同起终点路径、完整路径未通过 leg）。`detourRejected` 仍单列整路 ETA/暴露校验失败。按 squad/member/start/focus 关联 GRANT、带 detour 的 ARRIVED、END 和后续实际 FIRE。优先对照相同配装槽位和首个目标，记录静默长度、重搜开销与真实终局；若高度拒绝占绝大多数，先分析跨层地形，不能直接撤销平地约束。离线测试未覆盖原版寻路和实机射击，不保证该图存在合格通路。

## 追加审查：ca45e98 与集成局（不含后续开发中的补搜逻辑）

对 `live-p0k-integrated-3956.log` 独立聚合。接触 832019，末条 +3976。红 85 发（最后 +687），蓝 75 发（最后 +1020），8 DAMAGE、1 DEATH，最后 2956 tick 无射击。四份恢复签发全部到达。L1834 红霰弹手 d94d9a 于 +694 获得 SCREENED 绕行，默认暴露 0.57 降至 0，L1886、1889 于 +721 零暴露抵达并重采样，实距 32.28。L1925、1948 第二段普通接力至 29.22，火力上限 12，仍未开火。全局 GRANT + DENY 共 216 次绕行检查，214 次为 GRAPH miss，REGION / RECHECK / rejected 均 0；余 2 次通过整路校验不等于 2 次获签。P0J 两轮未命中不代表实现无法工作；P0K 的确走完了一条替代路径，但红队最后开火早于此签发，不能将火力提升归功于它。

1. **已复现：两级轮换可能遗漏某些绕行。** RecoverySearchWindow.take 每次移动两位，RecoveryDetourPolicy.probe/nextOffset 却轮换本轮超限项的临时序号。设两个固定短途 S1/S2 在前，四个稳定长途 E0…E3 在后；每轮进入实际检查的四项都超暴露。按源码公式用 PowerShell 连续演算六轮，奇数轮 S1 S2 E0 E1 仅复查 S1 S2 E0，偶数轮 S1 S2 E2 E3 仅复查 E3。两轮后游标回到初始值，E1/E2 虽有常规检查，却不会获得绕行检查。已有测试分别验证各自固定池，没覆盖组合。建议以成员、焦点、起脚格、终点为键，优先复查未尝试或最久未尝试的当前有效项；仍只保存有限排序信息并当场重做安全验证。加入组合回归，保留每人 2、每队 3 的上限。该反例不是本局归因：全局 extendedSkipped、extendedTailChecks 同为 0。
2. **本局确定阻断。** 红 L2063…6989 的 212 次拒绝每次 1 badLeg、2 pathEtaReject、1 条可达但超暴露且 GRAPH miss；蓝 L2539…6987 的 195 次拒绝每次 11 个跨高终点被筛掉、3 次常规检查全 badLeg。蓝机枪 6f6c3e 空仓且无硬掩体，147 次 NO_HARD_COVER。红机枪 3954fe 在 +801 后 159 帧均 5 发、live、still、fit、BLOCK/PASS、无硬掩体，但全局 lowSuppressStarts=0。P0K 的个人通道判据与正式火力门槛一致，仍有其它起点或资格条件未满足；不能从聚合值断言该成员具体被哪一项拦下。补查个人失败阶段及 badLeg 分类比增加预算更有依据。
3. **执行风险，未在这三局观察到。** runRecovery 以距终点直线距离减少超过 0.1 刷新进度，updateRecovery 超过 10 tick 未刷新会结束。若真正绕路需先横移或远离终点，沿路径前进也可能被判 stalled。后续可对同一获签路径按节点推进和剩余路径长度判断，仍不重置截止与累计暴露，另测真正卡住必须结束。

本次仅追加审查记录，未改运行代码、旧测试或他人正在修改的文件；未重新运行 Gradle 或游戏。前述 563 项仅指 P0K 原验证，不为未提交改动背书。

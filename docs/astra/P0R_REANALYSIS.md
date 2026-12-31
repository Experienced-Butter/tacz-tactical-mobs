# P0R：末枪后 10,915 tick，蓝队长正式转移后仍被旧恢复落点挡住

基线 `784d954`，仅分析主代理在 P0Q 上采集的 `live-p0q-natural-timecap-12000.log`，不是本改动的实机结果。Node readline 流式解析 8,354,970 字节、17,102 行；下文时间为 tick − 859691，红 51034d、蓝 83145c。枪按 squad/member/tick 配 TEAM_SHOT，受伤按受害者和 tick 合并，恢复按 squad/member/start 配对；DENY 头部通常是队长，不等于被拒移动者。

## 开局、实弹和结算（日志事实）

L3 −30 DEPLOYED 红缺 5、蓝缺 7，双方锚点未 ticking；L4 +0 OPEN 各登记 7、Active 与锚点 ticking，两队缺员、无效、未 ticking 均 0。L5 同 tick 唯一 FIGHT，开距 48.55，maxTicks=12000。+24 首次 SIGHT，L44 +25 CONTACT。

|射手（slot）|武器|精瞄 / 压制|首…末 FIRE|末枪位置 x,y,z|
|---|---|---:|---|---|
|红 27fce2 (2) 队长|M4A1|10 / 8|385…536（L1123）|12.54,64,76.75|
|蓝 56420f (0) 步枪手|M4A1|21 / 9|624…1085（L2190）|−20.00,63,63.49|

其余 12 人零枪。48 个不同键均 SUCCESS、WALK，各恰有一个相符 TEAM_SHOT：31 AIMED_FIRE，17 SUPPRESS / SUPPRESSIVE_BURST，sortie 全 false。两队实弹时间窗甚至不重叠。23 条 NEAR_MISS_PRESSURE（红受 18 蓝受 5）不算命中。

25 条 DAMAGE 均为敌方 tacz.bullet。红源 15 条合 8 组：蓝 f5de1a (1) +387/389/398/474（L995 死）、36b679 (4) +470/480/506/538（L1133 死）。蓝源 10 条合 5 组：红 8d47a2 (1) +661/701/741/793（L1621 死）、94a989 (6) +1061 剩 15 HP。分段伤害条数不等于命中数；三条 DEATH，红杀 2 蓝杀 1。

末伤 +1061，末枪 +1085，L2195 +1086 最后一份计划因 gun_or_health 结束。外部 +4013 与约 +8950 快照数字和 L17080 +12000 RESULT 相同：红 6 人 135/168 HP、18 枪 8 命中，蓝 5 人 120/168 HP、30 枪 5 命中，换弹均 0、均未撤退。`RED_WIN` 是时间上限裁决，静默 **10,915 tick**，不是歼灭或逼退。+12000 AFTERMATH，L17102 +12060 STOP，projectiles=16，不能加到实弹或命中上。

## 正式计划、接班和侧探（日志事实）

- 红 5 份计划：HOLD_FIRE 3、LIMITED_ADVANCE 2；蓝 9 份：8、1。结束原因红/蓝：lease_roster_or_focus 2/5、arrived 1/1、search_react_or_withdraw 1/1、lane_lost 1/1、gun_or_health 0/1。分派 OVERWATCH 27/35、AIMED_FIRE 3/8、SUPPRESS 2/1、MOVE 2/1，无 RELOAD。正式 MOVE_START 仅红 5ffe9e +386→405（唯一 TEAM_RELIEF_ARRIVED）和蓝 33e8a8 +624→641，均未亲自开火。红最后计划 +879 已结束。HOLD_REVIEW 红 66 蓝 112 全为 NO_QUALIFYING_LANE。
- 六次准备按 members 而非队长头部匹配，全部 hold_ready，END 同 tick 转 HOLD，首发全精瞄。格式「开始→结束：首枪/该计划本人枪数」：红 27fce2 455→460：468/4、509→510：522/2；蓝 56420f 642→648：653/2、746→747：791/1、936→939：953/4、1042→1047：1059/3。没有第三人接枪。蓝该射手另有 5 次 TEAM_DIRECT_SAMPLE 中心 BLOCK、上部 PASS（+797/887/939/988/1047）。
- +406 红侧探提案 5ffe9e 未稳、8d47a2 无探位，另 5 人跳过（非警戒、缺硬掩体或连发限制）。PEEK_START 3、EXPOSE 1、CYCLE_DONE 3、CANCEL 2（team_phase、invalidated），启动与暴露均为红队长；+1007 后无这些动作。无可证 CQB 或侧探出击实弹，不能把普通过程事件当作成功射击授权。

## 恢复机动和 P0Q 预算（日志事实）

TEAM_RECOVERY 红 2282 蓝 2251，原因 NO_ACTIVE_FIRE。18 次 MOVE_GRANT 全配到 END，红 12 签发 11 到达、蓝 6 签发 4 到达。下表无括注为抵达，S=SEEK_COVER、F=FORWARD、R=RELAY、P=REPOSITION。

|队员|签发→结束|后续本人火力|
|---|---|---|
|红 630f04|F176→198、R214→228|无|
|红 8d47a2|S244→255、R271→289|无|
|红 27fce2|S305→315、R331→343；S614→622、P653→665、R681→693；F1021→1039（arrival_unprotected）|第一组后 +385 首枪；后两组无|
|红 5ffe9e|S551→559、R575→598|无|
|蓝 45978a|F174→179（path_exposure_or_unknown）|无|
|蓝 56420f|S195→201、P217→234、R250→267|+624 首枪，中间已换焦点|
|蓝 33e8a8|S283→289|无，后来正式推进|
|蓝 743b4f|S808→815（no_command_or_observation）|无|

仅两名抵达者后来开枪。若按「到达后、本人下次恢复签发前」计，仅红 +343、蓝 +267 两次，距首枪分别 42、357 tick，不能因先后关系认定全程在落点射击。红 +1039 虽下一次采样 +1040 已有硬掩体，也不追认失败到达。

1494 次 DENY：红 EXPOSURE_LIMIT 737、GUN_OR_PEEK_BUSY 11、FILTERED_CANDIDATES 1；蓝 NO_SAFE_LEG 734、COMMAND_OR_DANGER 8、FILTERED_CANDIDATES 3。合并 GRANT 和 DENY 共 1512 轮，detourChecks + departureChecks 为 0/1/2/3 的轮数分别 765/6/739/2，没有超 3。sparePool 大小累计红 14 蓝 1，非实际检查数。绕行检查全在红方，共 1489，GRAPH miss 1488，REGION 和 RECHECK 均 0，余 1 条 PRIMARY slot 1 EXPOSED SEEK_COVER 到 (9,64,78)，20/32 tick，总暴露 1.2122（到首格 0.2122）被拒。没有普通图绕行获签。

直出池只有红两轮各 1 项：L478 +244 已签普通路线，直出未查；L602 +305 **detourChecks=2、departureChecks=1、departureRecheck=0、departureUnsafe=0**，红队长 `directDeparture=true, detour=true, fallback=ETA`，31/32、暴露 0.33，到 (12,64,81) 并于 +315 抵达；+331 再中继。此处 detour 标记的是独立 Path，不能再算一次图绕行成功。确有直出复核和落地，但没有出现上局持续欠查的同类尾段，不能归功于预留席位；无预留的 2+1 也容得下。

## 稳态切片 +1200 至 +11999（日志事实，非逐 tick 位置）

两队各 540 次决策快照，红每人 540 条至 +11985、蓝每人 540 条至 +11987。全员 LINKED、fit、still，除蓝 0 外均 live，均未形成稳定瞄准。下表列余弹、硬掩体、direct/area 和最后可见 `pos` 样本；早期 TERRAIN_BLOCKED 等位置不是终场坐标。N=NOLOS/BLOCK、O=两项 OUTOFRANGE、P=两项 PASS。除红 6 剩 15 外其余按无其他受伤及终局总和推算均 24 HP。

|队/槽/成员|枪与余弹|硬掩体 / 线|最近 pos（相对 tick）|
|---|---|---|---|
|红 0 5ffe9e|M4A1 30|否 N|9.42,64,77.97 (+875)|
|红 2 27fce2|M4A1 12|是 N|9.73,64,78.36 (+1039)|
|红 3 b24ae9|M1014 6|否 O|14.32,64.25,85.25 (+160)|
|红 4 e2f0a0|M249 75|否 N|17.23,64.18,81.53 (+160)|
|红 5 630f04|M1014 6|是 O|7.66,64,75.64 (+228)|
|红 6 94a989|Glock 17 余 17|否 O|13.98,64,86.24 (+1061)|
|蓝 0 56420f|M4A1 0|否 P|−20.00,63,63.49 (+1085)|
|蓝 2 33e8a8|M4A1 30|是 N|−20.67,62,62.50 (+641)|
|蓝 3 cb4ca6|Glock 17 余 17|否 O|−27.20,62.02,64.55 (+146)|
|蓝 5 743b4f|M249 75|否 N|−23.53,62,62.31 (+815)|
|蓝 6 45978a|M4A1 30|否 O|−22.08,62,61.78 (+179)|

- 双方均有 TEAM_VISUAL_EYE。红 27fce2 指挥 6 人焦点 56420f，蓝 33e8a8 指挥 5 人焦点 94a989；末枪后 ownAge 非负的分别是红 6 和蓝 0。红 ready/live 6、蓝 4，activeFire 均 0，floor=1。蓝 0 唯一有线却 EMPTY/CANNOT_FIRE；全局 +1089…11989 的 546 条 TEAM_RELOAD_DENY 均是他、empty=true、recovery=true、NO_HARD_COVER。队长的硬掩体不能替空枪本人换弹。不是全队弹尽、体力耗竭或失联的证据。
- 稳态各 108 次 FORCE_ASSESS 均 HOLD/can_fight，critical=0，ratio 红 0.89 蓝 1.12；无依据判认输。SUPPRESS/stalled_cover 与 FLANK/stalled_bound 红各 150、蓝 112/113。下令不代表真正压制或移动。STATION UNREACHABLE 红队长/630f04 各 172/171，蓝队长/743b4f 各 161/161。
- 每队 2160 条 TEAM_RECOVERY、720 次拒绝，均无新签发。红固定 4 起点、47 候选、3 次路径检查，最接近超时的 slot 0 FORWARD 86/80，其余 2 可达但超暴露，1440 次图检查全 miss。蓝 1 起点、9 候选，8 直线已超时，余下 slot 3 SEEK_COVER 实路 34/32；+1092…11997 共 728 轮 NO_SAFE_LEG，稳态 noArrival=2、lostStart=1，双方尾段均无直出池。不可把超时或无解重分类为安全。

## 可修节点和证据边界

**确定的状态差异**：蓝 33e8a8 针对 94a989 在 L548 +283 获签，L558 +289 实际受保护抵达 (−24,62,63)。+618 换焦点 8d47a2；L1287…1297 +624 正式占位并从 (−23.64,62,63.52) 即旧回执格起跑。L1338…1340 +641 到 (−20.67,62,62.50)，释放 (−21,62,62)，正式计划以 arrived 结束。+796 回 94a989。旧 `Chain.permits` 只接受上次恢复成功的格子，而正式推进已验证新硬掩体却不更新旧格；即便仍在新格且满足其他条件，也进不了恢复候选。蓝队长有枪、有硬掩体、缺射线，旧格与新格不符，和持续 lostStart 高度一致。DENY 未逐人记录 lostStart，不能单凭队长头部将 720 次都精确归到他，也不能假设若纳入就一定有合格路线。

**P0R 改动**：`TeamPhaseDirector.move` 在正式路径获准启动时记实际脚格，后续进度更新保留它，计划结束清空。只有正式 MOVE 当前有效、有实际移动记录、到达且实测 protectedHere、仍持占位、实际脚格同时匹配预留格与命令硬掩体目的地，才调用 `RecoveryManeuverPolicy.transferLanding`。同一人的成功回执若恰在出发格，移到实到格（包括其他焦点下的对应回执）；不同人、漂移、无回执、中断、已满步数、活动恢复、同格均不迁移。只更新位置，绝不新建、退步数、延长租期、刷新退避或授予火力。下一轮仍须 SAFE 和原有所有资格、路径、时限、暴露及执行中复核。仅迁移成功记录 `TEAM_RECOVERY_LANDING_TRANSFER plan/from/feet/receipts`；不是恢复 ARRIVED。未改换弹、LOS、射程、火力下限、RUN 禁射、准备/CQB、撤退或胜负。

**验证与下一步**：独占 `gradlew.bat -p tacz-tactical-mobs test build --offline --console=plain`，Gradle 1m05s exit 0，XML 98 套 606 项，失败/错误/跳过均 0。新增 RecoveryLandingTransferTest 五项，覆盖实局格子迁移后重新竞争、误配/漂移、活动与失败链、退避与危险路径、反复迁移仍封顶。代码阶段 `git diff --check` exit 0（仅 LF/CRLF 提示）；JAR 689022 字节，含策略、指挥器及 Progress，不含新增测试类。未启动游戏。下一局按人核对 TRANSFER 前后的 MOVE_START、占位、旧焦点回归、lostStart 和候选是否改变、实到与后续 FIRE；仍需独立追踪空枪脱困和无路状态，不能宣称已解除静默。

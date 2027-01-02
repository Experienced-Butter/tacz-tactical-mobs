# R105 01｜第 4 局独立取证（改码前）

2027-01-02（上海），`astra/r105-line-infantry-red`，`.astra-worktrees/r105-line-infantry-red`；`git status --porcelain=v2 --branch` 初始干净，基线及 HEAD `50dfa46`。目标：区分未开火、没动、伤退与代码级阻塞。仅分析，未编译、未开游戏。草稿：本文件、STEPLOG。

## 取证方法及纠偏

独立按空格拆 `docs/astra/visible-r105-12v12-line-infantry-mirror-aa029c.log` 全部 4981 行键值，PowerShell `Group-Object squad,event,member`，按成员与事件取首末、分桶、状态。下列 @ = tick − 774722（首行）；开战 774752，故 @1521 对应战斗时长 1491。角色按成员 UUID 前六位归并（80a99d 的全 UUID 不是额外队员）。坐标取 pos，非 goal；无连续样本不外推。

* L4975–4981：RED_WIN，红 aa029c 存 11/12、203.75 HP，蓝 0458f9 存 0/12，均未撤，换弹 3:0；未见 playerInvolved。FIRE 18:56，按 ARENA_RESULT 的 Hits/Shots 是 14/18=77.78% 与 11/56=19.64%，不是逐发弹道核验。受击方 DAMAGE 红22/蓝27（tick+成员去重11/16）不可等同 Hits。300 tick 半开桶红 1,8,6,2,0,1 蓝 7,8,25,16,0,0；RUN_WINDUP 红 52,15,6,6,1,0 蓝 44,17,2,0,0,0。
* 红 7ab8c1 9 发@227–1131、80a99d 6 发@341–1519，各有 2 发 personal；2f4a90 2 发@465/584，@845 阵亡；df67e4 1 发。另 7bbbce、a23fd5、41cc12 及下表五人 0 发。蓝 df9d78 26、6fbd1f 19、8c4b73 6、fe8126 2、b558eb/0d7e6f/3fb7ce 各 1。双方开火者也无个人 TARGET 事件，不能据此断言 target 一直为空。
* 蓝阵亡 12 人：e5ae6c@229、b6128f@343、0d7e6f@470、4e350e@530、3fb7ce@600、8c4b73@603、b558eb@692、fe8126@796、97beac@825、df9d78@898、6fbd1f@1133、bb0c8f@1521（最后一人 L4977）。第 13 条来自红方。
* 按 squad 而不是行内其它 ID：COVER_UNAVAILABLE 红72/蓝48，均 UNREACHABLE；TERRAIN_BLOCKED 22/5、FORWARD_BRAKE 1/2、TEAM_RECOVERY 176/44、MOVE_DENY 54/15。TEAM_COMMAND_GAP 48、WOUNDED_LAST_STAND 3、STALEMATE_BREAKER 1 都在蓝方；ENDGAME_SCOUT、FORCED_ADVANCE 红各 1。

## 红六人行动

步枪手均在 @603、@1454 两次分配时 LINKED/fit/canFire（L2848–51、4776–79），均 0 发。@300–899 四人共 368 条 readiness、18 次找掩体失败、2 占领/2 释放、4 指派，未见新的跑动起步；符合中段滞留，但不能按无日志认定每 tick 静止。以下括号依次为掩体不可达/地形阻塞次数。晚段进入 SEARCH 时蓝仅余两人，@1133 后仅余远侧狙击手。

|成员|ENGAGED 早段→SEARCH / 晚段位置与任务|
|---|---|
|610137 (14/4)|@257 (-28.20,68,-14.50)，MOVE→OVERWATCH；@914 起搜索，@1189 x=-19.30，@1313 卧倒，@1339 (-1.81,67,-20.24)，无 SIGHT。|
|028010 (4/3)|@34 已有搜索派发，@106 (-22.88,67,-5.96)，MOVE→OVERWATCH；@1190 x=-4，@1394 (15.53,66.25,-21.75)，无 SIGHT。|
|aa1aa9 (14/2)|@166 (-21.52,67,-6.33)，OVERWATCH→AIMED_FIRE；@946 起搜索，@1192 x=-12.61；L4772 @1453 唯一 SIGHT 距 25.34，@1454 DIRECT_SAMPLE、分配、COVER_FRONT_HOLD return（L4795）并起跑；@1465 (17.78,66,-28.56)。有射击职责却未转化，暴露回撤是竞争因素，不证明可以安全开枪。|
|aab80a (3/1)|@77 (-20.50,67,-9.45)，两次 OVERWATCH；@950 起搜索，@1192 x=-14.35，@1458 ENGAGED 卧倒 (12.76,67,-30.51)，无 SIGHT。|
|c8c732|@35 (-18.50,67,-22.50) 开始共 5 SIGHT；@99–191 五次 MG_TARGET_CHECK no_contact、两次 WAIT 两次 PROBE。L1095 @217 (-17.97,68,-28.89) 伤退；L1390 @258 无路，L2881 @605 (-21.89,68,-22.41) 仍有 54.31 距离目击，@218 至 @1517 抽样不适战，75 发未动，无 TEAM_ASSIGN。|
|df67e4|@83 (-16.10,68,-23.10) 起共 4 SIGHT；5 次 no_contact、3 PROBE、1 REJECT；@476–526 两次站点跑动结束，@557 (-11.73,68,-27.52) SUPPRESS 仅一发，@603 SUPPRESS，@722–738 受击，L3292 @738 伤退，@749 最后目击；L3683 @842 到后方，@847 卧倒 (-30.81,68,-8.44)。@1131 aimAge=99，L4967 @1517 又为29，74发；并非连续瞄至结束。|

蓝两 MG 各 4 SIGHT，亦有 no_contact、站点驳回（2/6）。df9d78 @123–897、6fbd1f @432–1131；38 发 visibleTarget=true/HOLD、7 发 UNCHECKED/SUPPRESS，首次受击即阵亡 @898/1133。红唯一 MG 射击为 UNCHECKED/SUPPRESS。差异包括射界机会、先伤与指挥链，不足以归为随机、站点拦截或枪卡死。

## 代码证据及范围

1. 红 TEAM_RECOVERY 全为 NO_ACTIVE_FIRE、@95 已出现，非救护。5 次 MOVE_GRANT 都在 @100–203，3 次抵达；@217 首伤同时 deadline_command_or_danger，@238–1507 的 54 次 DENY 均 COMMAND_OR_DANGER。基线 TeamPhaseDirector:1484–1503 过滤掉不 fit 的伤员，Encounter:47–52 完整名册有意保留所有非狙击。两者直接相等是 TeamPhaseDirector:789–792、1143–45、1218 的硬条件，因而一个仍在册的重伤员足以让健康者的无火力恢复机动全过程失效，甚至在他已停稳后；不是 54 次各自寻路失败。安全/防御条件也可独立拒绝，不能断言每次都能走。
2. WoundedCombat:69–115、228–271：非 RETREAT 仍执行 defend，恢复健康才退出；STRANDED 也属 rear。观察、枪况、姿态、距离、火线、压制配额与健康支援均有独立约束。不是永久禁射；日志不能确定是哪一道拒绝。CoverFront:86–104、TeamPhaseDirector:3053 的暴露防护不宜因一次 SIGHT 取消。
3. 下一步：仅为无火力单人机动区分在册与健康联络队伍，对差集逐一核实受指挥、已停稳的重伤员并锁定身份；保留队伍规模、伤退中断、卸载/失联、避险、路径、占位、火控等门槛。不改全局 roster 或治疗。不保证每人有射界。拟改 RecoveryManeuverPolicy、TeamPhaseDirector 并新建 JUnit 类。可直接接手，尚无代码提交。

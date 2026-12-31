# P0S：主线修复恢复复核预算的动态候选遗漏

用户要求暂时不要创建 Astra 子代理后，由主代理直接处理前一位 Astra 已复现的两个确定性调度缺陷。没有启动游戏，本次是离线策略修复；实机效果尚未验证。

## 修复

`RecoveryProbeBudget` 原先只保存一个全局焦点。两个焦点逐轮交替时，每次 `begin` 都把游标与欠查清零，导致两个焦点永远只检查各自前几项。现在按焦点 UUID 保存有界状态（最多4个，超出淘汰最旧），每个焦点独立保留游标与欠查；切到新焦点仍从零开始，切回近期焦点则继续此前进度。状态只含游标和标志，不保存路径、授权或游戏对象。

第二个确定缺陷是主候选池大小交替变化（如4、3交替）时，游标可能停在3；池缩为3后本轮没有可检查项，旧逻辑随后把游标归零，下一轮大池又重新检查前三项，第四项永远轮不到。现在仅在“本轮零主检查且旧游标已不小于当前池大小”时，将游标旋转到当前池内的下一位置，让后续大池从内部继续覆盖尾部；不清除已用次数、退避或任何安全条件，检查上限仍为每轮三项。

## 未纳入：间歇出现的出发池

前一位 Astra 的补充复核还提出“出发候选每三轮出现一次，前两次缺席时欠查丢失”的反例。主代理尝试把出发欠查跨缺席保留，但已有回归 `disappearingDepartureDoesNotDiscardDeferredPrimary` 明确要求：出发队列消失时应释放占用名额、让主检查恢复三项。这是既有契约，不能为追加修复而修改旧测试或悄悄违背它。该债务逻辑已恢复原样；若要同时服务间歇池，需要运行时在流式主检查开始前预先告知本轮池是否存在，属于更大的接线改动，未在本轮冒险并入。

## 验证

新增`RecoveryProbeBudgetDynamicTest`三项纯Java回归：

1. 两个焦点交替12轮，各自都能在每轮≤3检查下覆盖5个主候选；
2. 主候选池4/3交替8轮，第四个候选不再永久饥饿，覆盖全部0..3；
3. 历史焦点超过4个后，最旧状态被淘汰，新焦点从头开始，而近期焦点保留自己的游标。

原有 `RecoveryProbeBudgetTest` 8项断言未修改。主代理执行 `gradlew.bat test build --offline --console=plain --rerun-tasks`，exit 0，99套件609项，0失败/错误/跳过。JAR 690059字节，SHA-256 `CEAB49007E4587AD38D534310FD50A41BC631E2FE7004C3CD82E0493BD5BBCB6`。这些测试只证明调度覆盖与上限，不证明实机可找到安全路线或会开火。

## 主线实机采集（P0S）

用户要求不创建Astra期间，主代理在P0S构建上启动全新真实专服，首次arena start即正常通过就绪门：`DEPLOYED`时红missing=0、蓝missing=7，到`OPEN`双方均missing=0后才`FIGHT`。运行约201秒到开战后4026 tick仍ONGOING，人工停止并归档 [live-p0s-budget-4026.log](astra/live-p0s-budget-4026.log)。最终快照红6、蓝4；红138/168、蓝87/168；红61发12命中、蓝51发4命中；换弹均0，无自然结算。

原始日志统计：FIRE=112（同人同tick配对TEAM_SHOT=110；主代理未进一步对账差额），DAMAGE=30、DEATH=4；红杀3蓝杀1（按DEATH队别，序列为蓝RIFLEMAN +563、蓝SHOTGUNNER +688、蓝ASSAULTER +760、红CAPTAIN +847）。正式计划35/结束35；准备GRANT6/END6；HOLD复核446；恢复GRANT11/ARRIVED9/END11/DENY200；出现step2、step3接力；`TEAM_RECOVERY_LANDING_TRANSFER=0`，本局没有触发P0R回执迁移或P0S动态焦点游标分支，因此只证明该构建能正常冷启动并产生较强双方交火，不证明P0S新调度分支的实机效果。FIRE含精瞄与区域压制，不能从发弹数推断压制效果；日志无ARENA_RESULT，目标未完成。

## 主线完整12000 tick自然时长运行

主代理在同一P0S构建上启动全新专服并运行到系统自动结算，不再人工停止；完整原始记录 [live-p0s-natural-timecap-12000.log](astra/live-p0s-natural-timecap-12000.log)，10853行（从最后ARENA_START起）。冷启动`DEPLOYED`时红missing=5蓝missing=7，到`OPEN`双方missing=0才开战。ARENA_FIGHT tick881114，ARENA_RESULT tick893114：**winner=BLUE_WIN ticks=12000 redAlive=5 blueAlive=6 redHealth=120/168 blueHealth=132/168 redShots=74 blueShots=43 redHits=5 blueHits=7 redReloads=blueReloads=0 redWithdrawn=false blueWithdrawn=false**，之后ARENA_STOP。仍是时间上限按剩余生命裁决，不是全灭/主动撤退；终局与约4817 tick现场快照相同，说明后段无进一步有效战果。

原始事件汇总：FIRE117、TEAM_SHOT115（差额2未对账），DAMAGE23、DEATH3；阵亡为红MACHINE_GUNNER +665、蓝RIFLEMAN +760、红CAPTAIN +840。FIRE含精瞄与区域压制（非压制：红MG18、红CAPTAIN9、蓝RIFLEMAN23、蓝CAPTAIN8；其余压制），不能仅按FIRE数断言压制效果。正式计划/结束32/32；准备GRANT/END6/6；HOLD复核425；RELOAD_GRANT0、RELOAD_DENY0；恢复GRANT4/ARRIVED3/END4/DENY740（蓝EXPOSURE_LIMIT736、NO_SAFE_LEG1；红GUN_OR_PEEK_BUSY1、COMMAND_OR_DANGER2）。`TEAM_RECOVERY_LANDING_TRANSFER=0`，P0R迁移与P0S新游标分支仍未在该局实机触发。

本局首次采到此前长期为零的团队暴露/备位事件：`TEAM_EXPOSURE_OFFER_ACCEPTED=3`，均为红CAPTAIN `14a396`，接敌后+323/+378/+427，source=TEAM_AREA、reporter=5283d0fa...、sampleAge=1、side=RIGHT；三次均实际进入`TEAM_EXPOSURE ready`，随后分别因`floor_lost`、`early_exposure`、`floor_lost`在下一tick以`protected_return`结束，shots=0、没有授权开火或造成伤害。`TEAM_RELIEF_ARRIVED=1`：红CAPTAIN `14a396`，+306抵达Foot[x_7,y_64,z_75]，随后获得上述侧探机会，但仍然没有从侧探产生实弹。CQB_*事件仍为0。故只能确认授权侧探与备位到达状态首次真实发生，不能宣称侧探解除压制、精瞄或CQB实弹闭环。

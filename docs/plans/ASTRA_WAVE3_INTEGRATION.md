# Astra第三波续派与最新实机验证

第二轮续派继续复用已有Astra会话/隔离分支，未新增代理。P2-next在累计约28步、上下文约92%时按止损规则停止，无新提交；其余三名交回真实增量。

| 任务 | Astra / 新提交（cherry-pick到main） | 内容 | 边界 |
|---|---|---|---|
| P1-product续派 | astra/p1-product `b618706` → `79388c3` | `OpenReloadMode.readStartup`一次读取两键，读取异常fail-closed；`TeamPhaseDirector`启动原因只读日志`OPEN_RELOAD_MODE … startup=`；新增4测试 | 默认仍OFF、仅arena，不记录原值/异常文本，不开放sprint |
| P2-next续派 | 无 | 92%止损；确认`checks=0`不等于未扫描，需候选生成阶段分段计数 | 无代码/构建/声称改善；原`14b910b`保持 |
| P3-exposure续派 | astra/p3-exposure `6aa882c` → `e75ee07` | 给既有`TEAM_EXPOSURE_REVIEW`追加`supportAudit`（复用只读`floorAudit`），无新门槛/排序/测试文件 | 只读诊断；代理工作树XML解析异常不影响main验证 |
| P4-cqb续派 | astra/p4-cqb `db54c46` → `27f427f` | 新增arena追踪专用`PROXIMITY_SCAN`及`ProximityAudit`，区分UNOBSERVED/OUTSIDE_ENVELOPE/NO_COMMON_HARD/COMMAND_BLOCKED/OUT_OF_COMMAND_RANGE/LINKED_HARD；4测试 | 只在arena&&TacticalTrace启用时旁路扫描；失联/blocked成员只入审计，不能成目击/枪线/订单 |

代理自报：P1-product本轮10工作步、累计30步；P3累计26步以上的新续派（其最终未重报总数，仍按一步一工具规则交付）；P4本轮约17步、累计约46步。主线不把这些自报替代真实diff/构建审核。

## 主线集成强制验证

在main含全部上述提交后执行：

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **117套件、724项，0失败/0错误/0跳过**（前次716 + P1启动测试4 + P4邻距审计测试4；P3续派无新增测试文件）。
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：**772,075字节**。
- SHA-256：`3955D3004BB5FBEC1A5EC6E031D1CA0B51FCF6141A81333282E2DD9054D60F78`。
- 最新代码提交`27f427f`；未推送、未部署。

## 最新构建真实专服（含P1 startup、P3 supportAudit、P4 PROXIMITY_SCAN）

原始日志：[live-wave3-diagnostics-and-exposure-7474.log](../astra/live-wave3-diagnostics-and-exposure-7474.log)。人工岛恢复端部石墙真实部署line_infantry镜像后清内部墙，JVM显式`openReload=true,walk=true`。红`59b301`蓝`b9d08f`，约367s到开战约7474tick手动停：红4蓝6、红74/168蓝103.91/168、红80发11中蓝126发17中；FIRE206、TEAM_SHOT167、DAMAGE53、DEATH4、无ARENA_RESULT。

### 新诊断真实生效

- P1：两条`OPEN_RELOAD_MODE`均为`mode=WALK_INTENT startup=WALK_OPT_IN`，说明显式双开被正确识别且没有误启用非arena。
- P3：`TEAM_EXPOSURE_REVIEW=65`；真实示例既有`supported=true supportAudit=SUPPORTED`，也有`supported=false supportAudit=need_1,shooters_uuid:RELOCATING+NOT_SETTLED+NOT_READY+RECEIPT_AGE_2;…`，能解释地板尚不满足的原因。
- P4：`PROXIMITY_SCAN=153`，全部`status=OUTSIDE_ENVELOPE`（gate=OPEN 80、gate=NO_CAPTAIN 73），`near=0,hardPairs=0,linkedHard=0`且`opponent=-`。证明审计实际运行且没有造假近距接触；只反映采样帧，仍不证明整局从未接近。

### P3真实授权→提前暴露证据（仍非实弹正向）

- `TEAM_EXPOSURE_OFFER_ACCEPTED=3`，全部为红CAPTAIN `7ad380`（slot2），计划分别`94876/94924/94978`，`offered=true source=TEAM_AREA side=RIGHT`，reporter为其他成员近期真实观察。没有伪造授权。
- 三次均有`TEAM_EXPOSURE_EARLY phase=PEEK_OUT`，`firingPoint=NOT_ARRIVED`、`protection=HEAD_CLEAR`、`shots=0`：
  1. plan94876 tick94894：`grantedAge=6 entryAge=7`，实际`pos=26.00,62,59.62`，出口foot`(25,62,59)`格心`25.50,62,59.50`；
  2. plan94924 tick94937：`grantedAge=5 entryAge=6`，`pos=26.03,62,59.59`；
  3. plan94978 tick94991：`grantedAge=5 entryAge=6`，`pos=26.05,62,59.60`。
- 三次实际点到出口格心水平距离约0.514/0.538/0.555格，均未进入`arrived`的0.32半径；实际位置保护检查发现头部射线已`CLEAR`而非被遮挡，因此在开火前以`early_exposure`退出。没有把该授权算作出弹。
- `TEAM_EXPOSURE=9`恰为3轮的`stage=start reason=ready`→`stage=retreat reason=early_exposure`→`stage=release reason=protected_return`，全部`shots=0 zero=true`。**没有任何`stage=attempt`、`SHOT/LAST_SHOT`、`burstRecorded=true`或对应DAMAGE。**
- `TEAM_EXPOSURE_RECHECK_REJECTED=0`；本局没有走到窗口重检失败，不能拿它当已观测。`P3真实出弹仍为0`。证据表明下一步应检查为何被授权成员在5–6tick内仍离出口格心约0.5格（移动目标/速度/转向），不能放宽保护或提前解除安全门。

### P1/P2/P4剩余

- P1：`OPEN_RELOAD_REQUEST=34`全为红CAPTAIN `UNSAFE_ROUTE cover=UNAVAILABLE safe=false`；`GRANT=0`、`RELOAD_START=0`、所有`RETURN_*=0`。仍没有同枪增弹后的合法返程正向；WALK实测延续已有旧样本，不新增sprint证据。
- P2：`TEAM_COMMAND_GAP=294`、`TEAM_RECOVERY_MOVE_DENY=465`（全`NO_COVER_CANDIDATE`）；新恢复优先级仍无可证真实命中，自然终局未证。
- P4：无任何`CQB_CONTACT/PLAN/PAIR_END/END/REJECT/CLOSE_FIRE`；`PROXIMITY_SCAN`只确认远距/无指挥，不能证明共同硬掩体被错误拒绝。真实CQB正向仍0。

任务板继续保持in_progress，主目标active。不得将新诊断/授权/early退出包装为实弹、复出或CQB成果。

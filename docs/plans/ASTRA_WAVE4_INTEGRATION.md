# Astra后续续派（第三/四波）与恢复扫描真实证据

本轮继续复用P3/P1既有Astra，并为P2新开一名Astra；主线只审核、集成、强制构建和真实专服验证。

| 任务 | Astra | 新提交 → main | 内容与边界 |
|---|---|---|---|
| P1复核 | astra-p1-product | `621a08f` → `a8dbf2a` | 仅文档：确认Wave3 34次请求全UNSAFE_ROUTE，`!route.safe`来自真实直退走廊安全检查；未发现可证实代码缺陷，不放宽；累计约40步/89%止损 |
| P3半程证据 | astra-p3-exposure | `f19487f` → `76d689c` | `TEAM_EXPOSURE_OUTBOUND`逐步运动、`TEAM_EXPOSURE_PATH_AUDIT`只在原保护检查已经拒绝的步骤追加等前进量/直线/轴投影/旧威胁只读对照；新增4测试；不提速、不提前解除、不改变授权；累计约58步/77% |
| P2候选审计 | astra-p2-recovery-audit（新） | `87f6eaa` → `c8b40ee` | `TEAM_RECOVERY_SCAN`分段只读审计，`CoverField.scan`等价重构并正确统计96/32真实截断；新增7测试；约20执行步/80–85% |

## 主线强制验证

`gradlew.bat test build --offline --console=plain --rerun-tasks`

- exitCode 0，BUILD SUCCESSFUL，7 tasks executed。
- **119套件、735项，0失败/0错误/0跳过**。
- `build/libs/tacztactical-0.1.0-alpha.1.jar`：**778,763字节**。
- SHA-256：`1979FBD9AB477E16AEE76218FA40361197D8140F21F6478AC2020DAA1BD5AEE7`。
- 最新代码提交`c8b40ee`；未推送、未部署。

## 最新构建真实专服（含P2 TEAM_RECOVERY_SCAN与P3 OUTBOUND/PATH_AUDIT）

原始日志：[live-wave4-recovery-scan-7475.log](../astra/live-wave4-recovery-scan-7475.log)。人工岛恢复端部石墙真实部署line_infantry镜像后清内部墙，JVM显式`openReload=true,walk=true`。红`8df0cf`蓝`fa12dc`，约366s到开战约7475tick手动停：红2蓝7、红42.50/168蓝144.62/168、红45发4中蓝113发22中；FIRE158、TEAM_SHOT130、DAMAGE48、DEATH5、无ARENA_RESULT。

### P2：首次得到掩体候选阶段真实分布

- `TEAM_RECOVERY_SCAN=70`。逐条核对 `adjacent == assessed + unassessed`、`assessed == noFace + badSegment + reserved + hides`，**70条违规0**。`TEAM_COMMAND_GAP=144`。
- 真实样例红`8df0cf` tick102830：`stage=ENDPOINT_FILTERED samples=6 origins=4 scans=4 dry=1070 adjacent=78 grouped=0 preferred=0 preferredSkipped=0 assessed=78 unassessed=0 checkCuts=0 hideCuts=0 noFace=74 badSegment=0 reserved=0 hides=4 probes=0 pathChecks=0`。即该采样尝试找到78个相邻格，评估78格，74格没有掩体面、4个hide，但全部被端点条件筛掉，没有进入探路。
- 蓝`fa12dc` tick103093：`stage=NO_ADJACENT samples=7 origins=5 scans=5 dry=1959 adjacent=0 … checkCuts=0 hideCuts=0 …`。在本次采样尝试中有大量可达格但没有一个通过硬障碍邻接初筛。
- 70条事件阶段分布：红`ENDPOINT_FILTERED=1`，蓝`NO_ADJACENT=69`。这直接解释了为什么旧拒绝行`checks=0/candidates=0`：许多尝试在探测路径前就没有可用掩体候选，而不是P2-next优先级截断；但不能外推整局每次attempt或所有地图。
- 这些采样为100tick限频的只读审计，不代表每次移动授权；本局没有证明自然终局或静默比例改善，恢复机制仍有真实供给瓶颈（缺可站掩体位/端点均不合格）。

### P1

- `OPEN_RELOAD_MODE`真实输出`mode=WALK_INTENT … startup=WALK_OPT_IN`。
- `OPEN_RELOAD_REQUEST=14`全为蓝MG `NO_COVERAGE cover=UNAVAILABLE safe=true`；`GRANT=0, RELOAD_START=0, RETURN_*=0`。仍无健康合法装填后返程复出实弹；既有旧成功后撤与trial4受伤撤销证据保持原边界。

### P3

- `TEAM_EXPOSURE_REVIEW=46`、`supportAudit`继续只读生效；本局未产生`OFFER_ACCEPTED`，所以`TEAM_EXPOSURE_OUTBOUND/PATH_AUDIT/EARLY/TEAM_EXPOSURE`均0。新轨迹诊断已通过纯测试，但在这局没有获得真实正向或early样本，不能声称实机已验证其输出。
- 真实侧探出弹总样本仍为0；上一局3次真实early退出仍是最强真实证据，P3第三轮代码只是为下一次授权解释移动/遮挡差异。

### P4

- `PROXIMITY_SCAN=152`全部`OUTSIDE_ENVELOPE`（OPEN80、NO_CAPTAIN72），无`near`/common hard；`CQB_*`全部0。仍没有真实共同硬掩体冲突或CQB正向。
- P4 `astra-p4-cqb`累计约46步/80%后未再续派重任务；真实CQB固定夹具仍待主线按文档操作。

任务板仍保持in_progress，目标active。本波提升的是实现健壮性与可观测性，未把诊断/离线测试冒充实机闭环。
